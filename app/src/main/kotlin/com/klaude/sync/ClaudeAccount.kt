package com.klaude.sync

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.CookieManager
import android.webkit.WebStorage
import com.klaude.Prefs
import com.klaude.security.LocalVault
import org.json.JSONObject

/**
 * The Claude sign-in, kept only in the encrypted vault (Android Keystore, AES-GCM, no backup).
 * Two kinds: the claude.ai web session (its cookies, captured once at sign-in and then removed from
 * the WebView) or an OAuth token the user pasted from `claude setup-token`. Neither is ever written
 * to preferences, logs, the widget or an export.
 */
internal object ClaudeAccount {
    enum class Mode { WEB, TOKEN }

    class Credential(val mode: Mode, val secret: String, val org: String?) {
        override fun toString() = "Credential($mode)" // never the secret
    }

    fun read(context: Context): Credential? = runCatching {
        val entry = LocalVault(context).read(LocalVault.Entry.CREDENTIAL) as? LocalVault.Read.Found ?: return null
        try {
            val j = JSONObject(String(entry.bytes, Charsets.UTF_8))
            Credential(Mode.valueOf(j.getString("mode")), j.getString("secret"), j.optString("org").ifEmpty { null })
        } finally { entry.bytes.fill(0) }
    }.getOrNull()

    fun mode(context: Context): Mode? = read(context)?.mode

    fun save(context: Context, credential: Credential) {
        val j = JSONObject().put("mode", credential.mode.name).put("secret", credential.secret)
        credential.org?.let { j.put("org", it) }
        val bytes = j.toString().toByteArray(Charsets.UTF_8)
        try { LocalVault(context).write(LocalVault.Entry.CREDENTIAL, bytes) } finally { bytes.fill(0) }
    }

    /** The plan name ("Pro", "Max 20x") is not secret; it is kept for display. */
    fun plan(context: Context): String? = Prefs.of(context).getString("claudePlan", null)

    fun setPlan(context: Context, plan: String?) {
        Prefs.of(context).edit().apply { if (plan == null) remove("claudePlan") else putString("claudePlan", plan) }.apply()
    }

    /** Removes the sign-in: the vault entry and anything the sign-in page left in the WebView. */
    fun signOut(context: Context) {
        val removal = runCatching { LocalVault(context).delete(LocalVault.Entry.CREDENTIAL) }
        Prefs.of(context).edit().remove("claudePlan").remove("syncError").remove("syncTry").apply()
        clearWebData()
        removal.getOrThrow()
    }

    /** Cookies and web storage of the sign-in page. Safe from any thread. */
    fun clearWebData() {
        val main = Handler(Looper.getMainLooper())
        val work = Runnable {
            runCatching { CookieManager.getInstance().removeAllCookies(null); CookieManager.getInstance().flush() }
            runCatching { WebStorage.getInstance().deleteAllData() }
        }
        if (Looper.myLooper() == Looper.getMainLooper()) work.run() else main.post(work)
    }
}
