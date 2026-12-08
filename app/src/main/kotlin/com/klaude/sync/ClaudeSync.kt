package com.klaude.sync

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.CookieManager
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import com.klaude.Prefs
import com.klaude.QuotaImport
import com.klaude.Usage
import com.klaude.security.SafeLog
import com.klaude.usage.ClaudeLive
import com.klaude.usage.Provider
import com.klaude.usage.ServiceStatus
import com.klaude.usage.UsageSnapshot
import com.klaude.widget.UsageWidget
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Live Claude usage, straight from Anthropic with no server in between: the endpoint behind
 * claude.ai's usage page (web sign-in) or Claude Code's OAuth usage endpoint (token). These are not
 * public APIs; when they change, the sync reports an error and the last real numbers stay, marked
 * stale. Blocking: call from a background thread.
 */
internal object ClaudeSync {
    enum class Outcome(val message: String) {
        OK("Up to date"),
        SIGNED_OUT("Not signed in"),
        AUTH("Your Claude sign-in has expired. Sign in again."),
        NETWORK("Could not reach Claude. The last numbers stay, marked stale."),
        CHANGED("Claude's answer was not understood. The last numbers stay, marked stale."),
        NO_ORG("No Claude organisation was found for this account."),
    }

    private const val MIN_GAP_MS = 60_000L
    private const val TIMEOUT_MS = 15_000
    private val lock = Any()

    /** Cookies the off-screen WebView came back with (a renewed Cloudflare clearance), to keep. Guarded by [lock]. */
    private var renewedCookies: String? = null

    fun signedIn(context: Context) = ClaudeAccount.read(context) != null

    fun lastOutcome(context: Context): Outcome? =
        Prefs.of(context).getString("syncError", null)?.let { runCatching { Outcome.valueOf(it) }.getOrNull() }

    /**
     * Fetches, stores and redraws. Skips (returns null) when signed out or when the last try was less than a
     * minute ago, unless [force].
     */
    fun sync(context: Context, force: Boolean = false): Outcome? = synchronized(lock) {
        val app = context.applicationContext
        val credential = ClaudeAccount.read(app) ?: return null
        val prefs = Prefs.of(app)
        val now = System.currentTimeMillis()
        if (!force && now - prefs.getLong("syncTry", 0) < MIN_GAP_MS) return null
        prefs.edit().putLong("syncTry", now).apply()
        renewedCookies = null
        val (outcome, snapshot) = try {
            fetch(app, credential)
        } catch (e: OrgException) {
            e.outcome to null
        } catch (e: Exception) {
            SafeLog.warn("Claude sync failed", e)
            Outcome.NETWORK to null
        }
        renewedCookies?.let { fresh ->
            if (outcome == Outcome.OK) ClaudeAccount.read(app)?.let { ClaudeAccount.save(app, ClaudeAccount.Credential(it.mode, fresh, it.org)) }
            renewedCookies = null
        }
        if (snapshot != null) {
            QuotaImport.saveLive(app, snapshot)
            val edit = prefs.edit().remove("disconnected").remove("syncError")
            if (Usage.snapshot(app, Prefs.provider(app)) == null) edit.putString("provider", Provider.CLAUDE.name)
            edit.commit()
        } else prefs.edit().putString("syncError", outcome.name).apply()
        runCatching { refreshStatus(app) }
        runCatching { UsageWidget.refresh(app) }
        outcome
    }

    /** Checks a new sign-in before it is stored: returns the outcome and, on success, keeps it. */
    fun verifyAndSave(context: Context, credential: ClaudeAccount.Credential): Outcome = synchronized(lock) {
        val app = context.applicationContext
        renewedCookies = null
        val (outcome, snapshot, org) = try {
            when (credential.mode) {
                ClaudeAccount.Mode.WEB -> {
                    val chosen = organization(app, credential.secret)
                    if (chosen == null) Triple(Outcome.NO_ORG, null, null) else {
                        val withOrg = ClaudeAccount.Credential(credential.mode, credential.secret, chosen.id)
                        val (o, s) = fetch(app, withOrg)
                        ClaudeAccount.setPlan(app, chosen.plan)
                        Triple(o, s, chosen.id)
                    }
                }
                ClaudeAccount.Mode.TOKEN -> {
                    val (o, s) = fetch(app, credential)
                    if (o == Outcome.OK) ClaudeAccount.setPlan(app, tokenPlan(credential.secret))
                    Triple(o, s, null)
                }
            }
        } catch (e: OrgException) {
            Triple(e.outcome, null, null)
        } catch (e: Exception) {
            SafeLog.warn("Claude sign-in check failed", e)
            Triple(Outcome.NETWORK, null, null)
        }
        val secret = renewedCookies ?: credential.secret
        renewedCookies = null
        if (outcome != Outcome.OK || snapshot == null) return outcome
        ClaudeAccount.save(app, ClaudeAccount.Credential(credential.mode, secret, org))
        QuotaImport.saveLive(app, snapshot)
        Prefs.of(app).edit().remove("disconnected").remove("syncError").putLong("syncTry", System.currentTimeMillis())
            .putString("provider", Provider.CLAUDE.name).commit()
        runCatching { refreshStatus(app) }
        runCatching { UsageWidget.refresh(app) }
        outcome
    }

    private class OrgException(val outcome: Outcome) : Exception(outcome.name)

    private fun fetch(context: Context, c: ClaudeAccount.Credential): Pair<Outcome, UsageSnapshot?> = when (c.mode) {
        ClaudeAccount.Mode.TOKEN -> {
            val r = get("https://api.anthropic.com/api/oauth/usage", tokenHeaders(c.secret))
            interpret(r)
        }
        ClaudeAccount.Mode.WEB -> {
            val org = c.org ?: organization(context, c.secret)?.id ?: return Outcome.NO_ORG to null
            val r = web(context, c.secret, "/api/organizations/$org/usage")
            if (r.code == 404 && c.org != null) {
                // The organisation changed: look it up again once.
                val again = organization(context, c.secret) ?: return Outcome.NO_ORG to null
                ClaudeAccount.save(context, ClaudeAccount.Credential(c.mode, c.secret, again.id))
                ClaudeAccount.setPlan(context, again.plan)
                interpret(web(context, c.secret, "/api/organizations/${again.id}/usage"))
            } else interpret(r)
        }
    }

    private fun interpret(r: Response): Pair<Outcome, UsageSnapshot?> = when {
        r.code == 401 || r.code == 403 && looksJson(r.body) -> Outcome.AUTH to null
        r.code !in 200..299 || !looksJson(r.body) -> Outcome.NETWORK to null
        else -> runCatching { Outcome.OK to ClaudeLive.parseUsage(r.body, Instant.now()) }
            .getOrElse { SafeLog.warn("Claude usage answer not understood", it); Outcome.CHANGED to null }
    }

    private fun organization(context: Context, cookies: String): ClaudeLive.Organization? {
        val r = web(context, cookies, "/api/organizations")
        if (r.code == 401 || r.code == 403 && looksJson(r.body)) throw OrgException(Outcome.AUTH)
        if (r.code !in 200..299 || !looksJson(r.body)) throw OrgException(Outcome.NETWORK)
        return runCatching { ClaudeLive.pickOrganization(r.body) }.getOrNull()
    }

    private fun tokenHeaders(token: String) = mapOf("Authorization" to "Bearer ${token.trim()}", "anthropic-beta" to "oauth-2025-04-20")

    private fun tokenPlan(token: String): String? = runCatching {
        val r = get("https://api.anthropic.com/api/oauth/profile", tokenHeaders(token))
        if (r.code in 200..299 && looksJson(r.body)) ClaudeLive.profilePlan(r.body) else null
    }.getOrNull()

    // ---- service status --------------------------------------------------------------------------

    fun status(context: Context): ServiceStatus? {
        val p = Prefs.of(context)
        val indicator = p.getString("statusIndicator", null) ?: return null
        val at = Instant.ofEpochMilli(p.getLong("statusAt", 0))
        if (at.isBefore(Instant.now().minusSeconds(3 * 3600))) return null
        return ServiceStatus(indicator, p.getString("statusText", "") ?: "", emptyList(), at)
    }

    /** status.claude.com, at most every ten minutes. Public; no account data is sent. */
    fun refreshStatus(context: Context) {
        val p = Prefs.of(context)
        if (System.currentTimeMillis() - p.getLong("statusAt", 0) < 10 * 60_000L) return
        val r = get(ServiceStatus.URL, emptyMap())
        if (r.code !in 200..299) return
        val s = ServiceStatus.parse(r.body, Instant.now())
        p.edit().putString("statusIndicator", s.indicator).putString("statusText", s.description)
            .putLong("statusAt", s.at.toEpochMilli()).apply()
    }

    // ---- HTTP ------------------------------------------------------------------------------------

    private class Response(val code: Int, val body: String)

    private fun looksJson(s: String) = s.trimStart().let { it.startsWith("{") || it.startsWith("[") }

    private fun get(url: String, headers: Map<String, String>): Response {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = TIMEOUT_MS
            c.readTimeout = TIMEOUT_MS
            c.instanceFollowRedirects = false
            c.setRequestProperty("User-Agent", "Klaude")
            c.setRequestProperty("Accept", "application/json")
            for ((k, v) in headers) c.setRequestProperty(k, v)
            val code = c.responseCode
            val stream = if (code in 200..299) c.inputStream else c.errorStream
            val body = stream?.bufferedReader()?.use { r ->
                val buf = CharArray(256 * 1024); var n = 0
                while (n < buf.size) { val k = r.read(buf, n, buf.size - n); if (k < 0) break; n += k }
                String(buf, 0, n)
            } ?: ""
            return Response(code, body)
        } finally {
            c.disconnect()
        }
    }

    fun userAgent(context: Context): String = runCatching { WebSettings.getDefaultUserAgent(context) }.getOrDefault("Klaude")

    /**
     * A claude.ai API path as the signed-in browser asks for it: its cookies and user agent. When Cloudflare
     * answers with a challenge page instead of JSON, the path is loaded once in an off-screen WebView, which
     * passes the challenge as a browser does; the cookies are put there only for that load and removed after.
     */
    private fun web(context: Context, cookies: String, path: String): Response {
        val url = "https://claude.ai$path"
        val direct = runCatching {
            get(url, mapOf("Cookie" to cookies, "User-Agent" to userAgent(context), "Referer" to "https://claude.ai/",
                "anthropic-client-platform" to "web_claude_ai"))
        }.getOrNull()
        if (direct != null && direct.code in 200..299 && looksJson(direct.body)) return direct
        if (direct != null && (direct.code == 401 || direct.code == 404 || direct.code == 403 && looksJson(direct.body))) return direct
        return webViewFetch(context, url, cookies) ?: direct ?: Response(0, "")
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun webViewFetch(context: Context, url: String, cookies: String): Response? {
        check(Looper.myLooper() != Looper.getMainLooper()) { "Blocking fetch on the main thread" }
        val done = CountDownLatch(1)
        var result: Response? = null
        var view: WebView? = null
        val main = Handler(Looper.getMainLooper())
        main.post {
            runCatching {
                val manager = CookieManager.getInstance()
                for (part in cookies.split(';')) part.trim().takeIf { '=' in it }?.let { manager.setCookie("https://claude.ai", it) }
                val wv = WebView(context.applicationContext)
                view = wv
                wv.settings.javaScriptEnabled = true
                wv.settings.domStorageEnabled = true
                wv.settings.userAgentString = userAgent(context)
                wv.webViewClient = object : WebViewClient() {
                    override fun onPageFinished(v: WebView, u: String) {
                        v.evaluateJavascript("(document.body && document.body.innerText) || ''") { raw ->
                            val text = runCatching { JSONArray("[$raw]").getString(0) }.getOrDefault("")
                            // A challenge page finishes first; the JSON comes with the next load.
                            if (looksJson(text) && result == null) { result = Response(200, text); done.countDown() }
                        }
                    }
                }
                wv.loadUrl(url)
            }.onFailure { done.countDown() }
        }
        done.await(25, TimeUnit.SECONDS)
        val cleaned = CountDownLatch(1)
        main.post {
            if (result != null) runCatching {
                CookieManager.getInstance().getCookie("https://claude.ai")?.takeIf { "sessionKey=" in it }?.let { renewedCookies = it }
            }
            runCatching { view?.stopLoading(); view?.destroy() }
            ClaudeAccount.clearWebData()
            cleaned.countDown()
        }
        cleaned.await(5, TimeUnit.SECONDS)
        return result
    }
}
