package com.klaude.widget

import com.klaude.usage.Freshness
import com.klaude.usage.Provider
import com.klaude.usage.ProviderUsage
import com.klaude.usage.QuotaPeriod
import com.klaude.usage.QuotaWindow
import com.klaude.usage.WindowLabels
import java.time.Duration
import java.time.Instant

/** "Resets in 2h 14m", from the window's real reset time only. */
fun resetLabel(reset: Instant?, now: Instant): String {
    val left = reset?.takeIf { it.isAfter(now) }?.let { Duration.between(now, it) } ?: return "Reset time unavailable"
    val minutes = (left.seconds + 59) / 60
    val d = minutes / 1440; val h = minutes % 1440 / 60; val m = minutes % 60
    return when {
        d > 0 -> "Resets in ${d}d ${h}h"
        h > 0 -> "Resets in ${h}h ${m}m"
        else -> "Resets in ${m}m"
    }
}

fun QuotaWindow.resetLabel(now: Instant): String = resetLabel(resetsAt, now)

/** "Updated 42m ago". */
fun ageLabel(at: Instant, now: Instant): String {
    val m = Duration.between(at, now).toMinutes().coerceAtLeast(0)
    return when {
        m < 1 -> "Updated just now"
        m < 60 -> "Updated ${m}m ago"
        m < 48 * 60 -> "Updated ${m / 60}h ago"
        else -> "Updated ${m / 1440}d ago"
    }
}

/**
 * Everything the widget writes as text, derived only from imported numbers. With no data it says
 * so; it never fills in example values.
 */
data class WidgetModel(
    val status: String,
    val sessionLabel: String,
    val sessionPercent: String,
    val sessionReset: String,
    val sessionFraction: Float?,
    val weeklyLabel: String,
    val weeklyPercent: String,
    val weeklyReset: String,
    val weeklyFraction: Float?,
    val updated: String,
    val freshness: Freshness,
    val disconnected: Boolean,
) {
    val stale: Boolean get() = freshness == Freshness.STALE
    val available: Boolean get() = freshness != Freshness.UNAVAILABLE && !disconnected

    /** Every visible string, for checks that nothing unexpected (a credential, "daily") is shown. */
    fun texts(): List<String> = listOf(status, sessionLabel, sessionPercent, sessionReset, weeklyLabel, weeklyPercent, weeklyReset, updated)

    companion object {
        fun of(usage: ProviderUsage, now: Instant, disconnected: Boolean = false): WidgetModel {
            val p = usage.provider
            val defaultSession = if (p == Provider.CLAUDE) WindowLabels.SESSION else "Session"
            if (disconnected) return WidgetModel("${p.label} · Disconnected", "", "", "", null, "", "", "", null,
                "Open Klaude to import usage", Freshness.UNAVAILABLE, true)
            val snap = usage.snapshot
            if (usage.freshness == Freshness.UNAVAILABLE || snap == null) return WidgetModel(p.label,
                defaultSession, "–", "No data", null, WindowLabels.WEEKLY, "–", "No data", null,
                "No usage imported yet", Freshness.UNAVAILABLE, false)
            val s = snap.windows[QuotaPeriod.SESSION]
            val w = snap.windows[QuotaPeriod.WEEKLY]
            return WidgetModel(
                status = p.label,
                sessionLabel = s?.label ?: defaultSession,
                sessionPercent = s?.let { "${it.usedPercent}%" } ?: "–",
                sessionReset = s?.resetLabel(now) ?: "No current window",
                sessionFraction = s?.usedPercent?.div(100f),
                weeklyLabel = w?.label ?: WindowLabels.WEEKLY,
                weeklyPercent = w?.let { "${it.usedPercent}%" } ?: "–",
                weeklyReset = w?.resetLabel(now) ?: "No current window",
                weeklyFraction = w?.usedPercent?.div(100f),
                updated = if (usage.freshness == Freshness.STALE) ageLabel(snap.syncedAt, now) else "",
                freshness = usage.freshness,
                disconnected = false,
            )
        }
    }
}
