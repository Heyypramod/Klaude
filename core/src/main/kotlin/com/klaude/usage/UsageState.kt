package com.klaude.usage

import java.time.Duration
import java.time.Instant

enum class QuotaPeriod { SESSION, WEEKLY }

data class QuotaWindow(
    val label: String,
    val usedPercent: Int,
    val resetsAt: Instant?,
) {
    init {
        require(label.isNotBlank())
        require(usedPercent in 0..100)
        require(!label.contains("daily", ignoreCase = true)) { "Quota windows are rolling, not daily" }
    }

    fun timeUntilReset(now: Instant): Duration? =
        resetsAt?.takeIf { it.isAfter(now) }?.let { Duration.between(now, it) }
}

enum class Connection { CONNECTED, OFFLINE, EXPIRED }

data class UsageSnapshot(
    val windows: Map<QuotaPeriod, QuotaWindow>,
    val syncedAt: Instant,
    /** Extra weekly limits scoped to one model ("Fable · weekly"), when the provider reports them. */
    val scoped: List<QuotaWindow> = emptyList(),
)

data class UsageState(
    val snapshot: UsageSnapshot?,
    val connection: Connection,
) {
    fun isStale(now: Instant, maxAge: Duration): Boolean {
        require(!maxAge.isNegative)
        val syncedAt = snapshot?.syncedAt ?: return false
        return connection != Connection.CONNECTED || Duration.between(syncedAt, now) >= maxAge
    }
}

enum class QuotaEventKind { USAGE_INCREASED, APPROACHING_LIMIT, EXHAUSTED, RESET }

data class QuotaEvent(val period: QuotaPeriod, val kind: QuotaEventKind)

fun quotaEvents(
    previous: UsageSnapshot?,
    fresh: UsageSnapshot,
    warningPercent: Int = 85,
): List<QuotaEvent> {
    require(warningPercent in 1..99)
    if (previous == null || !fresh.syncedAt.isAfter(previous.syncedAt)) return emptyList()

    return QuotaPeriod.entries.mapNotNull { period ->
        val before = previous.windows[period] ?: return@mapNotNull null
        val after = fresh.windows[period] ?: return@mapNotNull null
        val oldReset = before.resetsAt
        val nextReset = after.resetsAt
        val kind = when {
            oldReset != null && nextReset != null &&
                !fresh.syncedAt.isBefore(oldReset) && nextReset.isAfter(oldReset) ->
                QuotaEventKind.RESET
            before.usedPercent < 100 && after.usedPercent == 100 -> QuotaEventKind.EXHAUSTED
            before.usedPercent < warningPercent && after.usedPercent >= warningPercent ->
                QuotaEventKind.APPROACHING_LIMIT
            after.usedPercent > before.usedPercent -> QuotaEventKind.USAGE_INCREASED
            else -> return@mapNotNull null
        }
        QuotaEvent(period, kind)
    }
}
