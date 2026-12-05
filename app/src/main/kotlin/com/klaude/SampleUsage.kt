package com.klaude

import android.content.Context
import com.klaude.usage.QuotaPeriod
import com.klaude.usage.QuotaWindow
import com.klaude.usage.UsageSnapshot
import java.time.Duration
import java.time.Instant

internal class SampleUsage(context: Context) {
    private val preferences = context.getSharedPreferences("sample_usage", Context.MODE_PRIVATE)

    fun isEnabled(): Boolean = preferences.getBoolean("enabled", false)

    fun enable() {
        check(preferences.edit().putBoolean("enabled", true).commit())
    }

    fun clear() {
        check(preferences.edit().clear().commit())
    }

    fun snapshot(now: Instant = Instant.now()): UsageSnapshot {
        var start = preferences.getLong("start", 0)
        if (start == 0L) {
            start = now.toEpochMilli()
            preferences.edit().putLong("start", start).apply()
        }
        val anchor = Instant.ofEpochMilli(start)
        return UsageSnapshot(
            mapOf(
                QuotaPeriod.SESSION to QuotaWindow("5h", 62, anchor.plus(Duration.ofMinutes(134))),
                QuotaPeriod.WEEKLY to QuotaWindow("7d", 38, anchor.plus(Duration.ofHours(80))),
            ),
            anchor,
        )
    }

    fun restart() {
        preferences.edit().putLong("start", Instant.now().toEpochMilli()).apply()
    }
}

internal fun QuotaWindow.resetLabel(now: Instant): String {
    val remaining = timeUntilReset(now) ?: return if (resetsAt == null) {
        "Reset unavailable"
    } else {
        "Reset due"
    }
    val minutes = (remaining.seconds + 59) / 60
    val hours = minutes / 60
    return when {
        minutes < 1 -> "Resets in <1m"
        hours >= 24 -> "Resets in ${hours / 24}d ${hours % 24}h"
        hours >= 1 -> "Resets in ${hours}h ${minutes % 60}m"
        else -> "Resets in ${minutes}m"
    }
}
