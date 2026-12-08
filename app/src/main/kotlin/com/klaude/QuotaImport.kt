package com.klaude

import android.content.Context
import com.klaude.security.LocalVault
import com.klaude.usage.*
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import kotlin.math.roundToInt

/**
 * Claude usage in the encrypted vault: from an exported file (the status-line script) or from the
 * live sync. Only quota fields are stored. A window whose reset has passed is dropped on read, so the
 * widget never shows a finished window as current.
 */
internal object QuotaImport {
    private val periods = mapOf("five_hour" to QuotaPeriod.SESSION, "seven_day" to QuotaPeriod.WEEKLY)

    private fun parse(source: JSONObject, now: Instant): UsageSnapshot {
        val captured = Instant.ofEpochSecond(source.getLong("captured_at"))
        require(!captured.isAfter(now.plusSeconds(60)))
        val limits = source.getJSONObject("rate_limits")
        val windows = periods.mapNotNull { (field, period) ->
            val item = limits.optJSONObject(field) ?: return@mapNotNull null
            val duration = if (period == QuotaPeriod.SESSION) 18000L else 604800L
            val w = window(item, if (period == QuotaPeriod.SESSION) WindowLabels.SESSION else WindowLabels.WEEKLY,
                captured, duration, now) ?: return@mapNotNull null
            period to w
        }.toMap()
        val scoped = source.optJSONArray("scoped")?.let { list ->
            (0 until list.length()).mapNotNull { i ->
                val o = list.optJSONObject(i) ?: return@mapNotNull null
                window(o, o.getString("label"), captured, 604800L, now)
            }
        }.orEmpty()
        return UsageSnapshot(windows, captured, scoped)
    }

    /** One stored window. `resets_at` may be absent only for a window that has not started (no usage yet). */
    private fun window(item: JSONObject, label: String, captured: Instant, duration: Long, now: Instant): QuotaWindow? {
        val percent = item.getDouble("used_percentage")
        require(percent in 0.0..100.0)
        if (!item.has("resets_at") || item.isNull("resets_at")) return QuotaWindow(label, percent.roundToInt(), null)
        val reset = Instant.ofEpochSecond(item.getLong("resets_at"))
        if (!reset.isAfter(now)) return null
        require(reset <= captured.plusSeconds(duration + 300))
        return QuotaWindow(label, percent.roundToInt(), reset)
    }

    private fun encode(w: QuotaWindow) = JSONObject().put("used_percentage", w.usedPercent)
        .apply { w.resetsAt?.let { put("resets_at", it.epochSecond) } }

    private fun store(context: Context, snapshot: UsageSnapshot) {
        val limits = JSONObject()
        for ((key, period) in periods) snapshot.windows[period]?.let { limits.put(key, encode(it)) }
        val data = JSONObject().put("captured_at", snapshot.syncedAt.epochSecond).put("rate_limits", limits)
        if (snapshot.scoped.isNotEmpty()) data.put("scoped", JSONArray().apply {
            snapshot.scoped.take(8).forEach { put(encode(it).put("label", it.label.take(40))) }
        })
        parse(data, Instant.now()) // the stored form must read back
        LocalVault(context).write(LocalVault.Entry.USAGE, data.toString().toByteArray())
    }

    /** An exported file: resets are required, as the status line always has them. */
    fun save(context: Context, source: JSONObject) {
        val snapshot = parse(source, Instant.now())
        require(snapshot.windows.isNotEmpty())
        require(snapshot.windows.values.all { it.resetsAt != null })
        store(context, snapshot.copy(scoped = emptyList()))
    }

    /** Numbers fetched just now by the live sync. */
    fun saveLive(context: Context, snapshot: UsageSnapshot) {
        require(snapshot.windows.isNotEmpty() || snapshot.scoped.isNotEmpty())
        store(context, snapshot)
    }

    fun read(context: Context): UsageSnapshot? = runCatching {
        val entry = LocalVault(context).read(LocalVault.Entry.USAGE) as? LocalVault.Read.Found ?: return null
        try { parse(JSONObject(String(entry.bytes, Charsets.UTF_8)), Instant.now()).takeIf { it.windows.isNotEmpty() || it.scoped.isNotEmpty() } }
        finally { entry.bytes.fill(0) }
    }.getOrNull()
}
