package com.klaude.usage

import com.mochi.art.Json
import java.time.Duration
import java.time.Instant
import kotlin.math.roundToInt

/** Where usage numbers come from. Only Claude: it only ever shows its own real windows. */
enum class Provider(val label: String) { CLAUDE("Claude") }

enum class Freshness { FRESH, STALE, UNAVAILABLE }

/** A provider's latest snapshot and how much to trust it right now. */
data class ProviderUsage(val provider: Provider, val snapshot: UsageSnapshot?, val freshness: Freshness) {
    companion object {
        /** Numbers older than [STALE_AFTER] are still shown, but marked with their age. */
        val STALE_AFTER: Duration = Duration.ofMinutes(30)

        fun of(provider: Provider, snapshot: UsageSnapshot?, now: Instant): ProviderUsage {
            val usable = snapshot?.takeIf { it.windows.isNotEmpty() }
            val freshness = when {
                usable == null -> Freshness.UNAVAILABLE
                Duration.between(usable.syncedAt, now) >= STALE_AFTER -> Freshness.STALE
                else -> Freshness.FRESH
            }
            return ProviderUsage(provider, usable, freshness)
        }
    }
}

/**
 * Human labels for quota windows. Claude's short window is a five-hour rolling session, never a
 * "daily" quota; other lengths are named by their actual duration.
 */
object WindowLabels {
    fun forMinutes(minutes: Long): String = when {
        minutes == 300L -> "5-hour session"
        minutes == 10_080L -> "Weekly"
        minutes % 1440L == 0L -> "${minutes / 1440}-day window"
        minutes % 60L == 0L -> "${minutes / 60}-hour window"
        else -> "$minutes-minute window"
    }

    val SESSION = forMinutes(300)
    val WEEKLY = forMinutes(10_080)
}

/** Removes anything that looks like a credential before text reaches a log, an error message or an export. */
object Redact {
    private val patterns = listOf(
        Regex("sk-ant-[A-Za-z0-9_\\-]{8,}"),
        Regex("sk-[A-Za-z0-9_\\-]{16,}"),
        Regex("(?i)bearer\\s+[A-Za-z0-9._~+/\\-]+=*"),
        Regex("(?i)(session[_-]?key|cf_clearance|__cf_bm|access[_-]?token|refresh[_-]?token|api[_-]?key|token|cookie|authorization|password)" +
            "([\"']?\\s*[:=]\\s*[\"']?)[^\"'\\s,;}]+"),
        Regex("eyJ[A-Za-z0-9_\\-]{10,}\\.[A-Za-z0-9_\\-]{10,}\\.[A-Za-z0-9_\\-]{10,}"), // JWT
        Regex("\\b[A-Fa-f0-9]{40,}\\b"),
        Regex("(?i)\\b(cookie|set-cookie)\\s*:[^\\n]*"), // a whole cookie header line
    )

    fun text(s: String): String {
        var out = s
        for ((i, p) in patterns.withIndex()) out = if (i == 3) p.replace(out) { "${it.groupValues[1]}${it.groupValues[2]}[redacted]" }
            else p.replace(out, "[redacted]")
        return out
    }
}
