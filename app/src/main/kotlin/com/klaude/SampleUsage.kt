package com.klaude

import com.klaude.usage.QuotaPeriod
import com.klaude.usage.QuotaWindow
import com.klaude.usage.UsageSnapshot
import java.time.Duration
import java.time.Instant

internal object PreviewUsage {
    fun snapshot(now: Instant): UsageSnapshot = UsageSnapshot(
        mapOf(
            QuotaPeriod.SESSION to QuotaWindow("5h", 62, now.plus(Duration.ofMinutes(134))),
            QuotaPeriod.WEEKLY to QuotaWindow("7d", 38, now.plus(Duration.ofHours(80))),
        ),
        now,
    )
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
