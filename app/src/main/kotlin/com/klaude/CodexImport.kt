package com.klaude

import android.content.Context
import com.klaude.security.LocalVault
import com.klaude.usage.CodexLimits
import com.klaude.usage.UsageSnapshot
import org.json.JSONObject
import java.time.Instant

/**
 * Codex usage from a file the user exports with tools/export_codex_usage.py. Only the quota fields
 * are kept: anything else in the file (paths, ids, tokens by mistake) is dropped before storage,
 * and what is kept lives in the encrypted vault like Claude's data.
 */
internal object CodexImport {
    private val keys = listOf("primary", "secondary")

    /** Validates [text] (throws on anything malformed or already expired) and stores the normalised form. */
    fun save(context: Context, text: String, now: Instant = Instant.now()) {
        val snapshot = CodexLimits.parse(text, now)
        require(snapshot.windows.isNotEmpty()) { "No current Codex window" }
        val source = JSONObject(text)
        val captured = source.getLong("captured_at")
        val limits = source.getJSONObject("rate_limits")
        val out = JSONObject()
        for (key in keys) {
            val w = limits.optJSONObject(key) ?: continue
            val reset = if (w.has("resets_at")) w.getLong("resets_at")
                else if (w.has("resets_in_seconds")) captured + w.getLong("resets_in_seconds") else continue
            out.put(key, JSONObject()
                .put("used_percent", w.getDouble("used_percent"))
                .put("window_minutes", w.getLong("window_minutes"))
                .put("resets_at", reset))
        }
        val data = JSONObject().put("captured_at", captured).put("rate_limits", out).toString()
        CodexLimits.parse(data, now) // the stored form must read back
        LocalVault(context).write(LocalVault.Entry.CODEX, data.toByteArray(Charsets.UTF_8))
    }

    fun read(context: Context, now: Instant = Instant.now()): UsageSnapshot? = runCatching {
        val entry = LocalVault(context).read(LocalVault.Entry.CODEX) as? LocalVault.Read.Found ?: return null
        try { CodexLimits.parse(String(entry.bytes, Charsets.UTF_8), now).takeIf { it.windows.isNotEmpty() } }
        finally { entry.bytes.fill(0) }
    }.getOrNull()
}
