package com.klaude

import android.content.Context
import com.klaude.security.LocalVault
import com.klaude.usage.*
import org.json.JSONObject
import java.time.Instant
import kotlin.math.roundToInt

internal object QuotaImport {
    private val periods = mapOf("five_hour" to QuotaPeriod.SESSION, "seven_day" to QuotaPeriod.WEEKLY)

    private fun parse(source: JSONObject, now: Instant): UsageSnapshot {
        val captured = Instant.ofEpochSecond(source.getLong("captured_at"))
        require(!captured.isAfter(now.plusSeconds(60)))
        val limits = source.getJSONObject("rate_limits")
        val windows = periods.mapNotNull { (field, period) ->
            val item = limits.optJSONObject(field) ?: return@mapNotNull null
            val percent = item.getDouble("used_percentage")
            require(percent in 0.0..100.0)
            val reset = Instant.ofEpochSecond(item.getLong("resets_at"))
            if (!reset.isAfter(now)) return@mapNotNull null
            val duration = if (period == QuotaPeriod.SESSION) 18000L else 604800L
            require(reset <= captured.plusSeconds(duration + 300))
            period to QuotaWindow(if (period == QuotaPeriod.SESSION) WindowLabels.SESSION else WindowLabels.WEEKLY, percent.roundToInt(), reset)
        }.toMap()
        return UsageSnapshot(windows, captured)
    }

    fun save(context: Context, source: JSONObject) {
        val snapshot = parse(source, Instant.now())
        require(snapshot.windows.isNotEmpty())
        val limits = JSONObject()
        for ((key, period) in periods) snapshot.windows[period]?.let {
            limits.put(key, JSONObject().put("used_percentage", it.usedPercent).put("resets_at", it.resetsAt!!.epochSecond))
        }
        val data = JSONObject().put("captured_at", snapshot.syncedAt.epochSecond).put("rate_limits", limits)
        LocalVault(context).write(LocalVault.Entry.USAGE, data.toString().toByteArray())
    }

    fun read(context: Context): UsageSnapshot? = runCatching {
        val entry = LocalVault(context).read(LocalVault.Entry.USAGE) as? LocalVault.Read.Found ?: return null
        try { parse(JSONObject(String(entry.bytes, Charsets.UTF_8)), Instant.now()).takeIf { it.windows.isNotEmpty() } }
        finally { entry.bytes.fill(0) }
    }.getOrNull()
}
