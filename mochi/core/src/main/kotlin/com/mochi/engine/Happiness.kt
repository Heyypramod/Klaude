package com.mochi.engine

import java.time.Duration
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId

/**
 * Mochi's happiness (spec §08): 0–3 hearts in fractional steps.
 *
 * Hearts fall slowly while nobody visits (0.5 heart per 12 hours by default, so 3 → 0 over 72 hours),
 * pause while the user sleeps, and rise with care. Low hearts only make Mochi look wistful; there is no
 * death, no punishment and no guilt-trip notification. Decay can be switched off.
 */
enum class Reward(val amount: Float, val cooldown: Duration) {
    PET(0.25f, Duration.ofMinutes(15)),
    PLAY(0.5f, Duration.ofMinutes(15)),
    HUG(0.5f, Duration.ofMinutes(15)),
    COFFEE(0.25f, Duration.ofHours(4)),
    DIET_COKE(0.5f, Duration.ofHours(4)),
    MUSIC(0.25f, Duration.ofHours(1)),
    /** Coming back after at least [HappinessConfig.returnAfter]. */
    RETURN(0.5f, Duration.ofHours(12)),
}

data class HappinessConfig(
    val decayEnabled: Boolean = true,
    /** Every `stepHours` of (awake) absence costs `stepDrop` hearts. */
    val stepHours: Long = 12,
    val stepDrop: Float = 0.5f,
    /** Decay pauses between these local times (the user's sleep hours). Equal values disable the pause. */
    val sleepStart: LocalTime = LocalTime.of(23, 0),
    val sleepEnd: LocalTime = LocalTime.of(7, 0),
    val pauseDuringSleep: Boolean = true,
    val returnAfter: Duration = Duration.ofHours(12),
) {
    init {
        require(stepHours > 0 && stepDrop >= 0f)
    }
}

/** What is persisted: the hearts at `since`, and when each reward last counted. */
data class HappinessState(
    val value: Float = Happiness.MAX,
    val since: Instant? = null,
    val lastReward: Map<Reward, Instant> = emptyMap(),
)

object Happiness {
    const val MAX = 3f

    /** Hearts now. */
    fun current(s: HappinessState, now: Instant, cfg: HappinessConfig, zone: ZoneId): Float {
        val since = s.since ?: return s.value.coerceIn(0f, MAX)
        if (!cfg.decayEnabled || !now.isAfter(since)) return s.value.coerceIn(0f, MAX)
        val hours = awakeDuration(since, now, cfg, zone).toMinutes() / 60.0
        val steps = kotlin.math.floor(hours / cfg.stepHours).toFloat()
        return (s.value - steps * cfg.stepDrop).coerceIn(0f, MAX)
    }

    fun ready(s: HappinessState, r: Reward, now: Instant): Boolean {
        val last = s.lastReward[r] ?: return true
        return now.isBefore(last) || Duration.between(last, now) >= r.cooldown
    }

    /** Apply a reward if its cooldown allows; otherwise the state is returned unchanged. */
    fun reward(s: HappinessState, r: Reward, now: Instant, cfg: HappinessConfig, zone: ZoneId): HappinessState {
        if (!ready(s, r, now)) return s
        val v = (current(s, now, cfg, zone) + r.amount).coerceAtMost(MAX)
        return HappinessState(v, now, s.lastReward + (r to now))
    }

    /** Start the clock without changing the value (first launch, or after settings change). */
    fun touch(s: HappinessState, now: Instant, cfg: HappinessConfig, zone: ZoneId): HappinessState =
        if (s.since == null) s.copy(since = now) else s.copy(value = current(s, now, cfg, zone), since = now)

    /** Time between `from` and `to` that falls outside the nightly sleep window. */
    fun awakeDuration(from: Instant, to: Instant, cfg: HappinessConfig, zone: ZoneId): Duration {
        val total = Duration.between(from, to)
        if (!cfg.pauseDuringSleep || cfg.sleepStart == cfg.sleepEnd || total.isNegative) return total
        var asleep = Duration.ZERO
        // Each night starts at sleepStart on some date; cover the day before `from` through `to`.
        var day = from.atZone(zone).toLocalDate().minusDays(1)
        val last = to.atZone(zone).toLocalDate()
        while (!day.isAfter(last)) {
            val start = day.atTime(cfg.sleepStart).atZone(zone).toInstant()
            val endDay = if (cfg.sleepEnd > cfg.sleepStart) day else day.plusDays(1)
            val end = endDay.atTime(cfg.sleepEnd).atZone(zone).toInstant()
            val a = maxOf(start, from); val b = minOf(end, to)
            if (b.isAfter(a)) asleep += Duration.between(a, b)
            day = day.plusDays(1)
        }
        return total - asleep
    }
}
