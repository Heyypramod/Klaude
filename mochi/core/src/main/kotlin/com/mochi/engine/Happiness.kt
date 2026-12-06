package com.mochi.engine

import java.time.Duration
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId

/**
 * Mochi's happiness (spec §08): 0–3 hearts in fractional steps.
 *
 * Hearts follow Mochi's day with you. While you are using Claude (the session meter is rising), one
 * heart lasts an hour and drops by a third every 20 minutes. While Mochi rests (no usage, or the
 * user's night hours), one heart lasts four hours: a third every 80 minutes. Care tops them up.
 * Low hearts only make Mochi look wistful; there is no death, no punishment and no guilt-trip
 * notification. Fading can be switched off.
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
    /** How long one heart lasts while the user is using Claude. */
    val activeHeart: Duration = Duration.ofHours(1),
    /** How long one heart lasts while Mochi rests (no usage, or night). */
    val restHeart: Duration = Duration.ofHours(4),
    /** Each heart fades in this many equal parts. */
    val partsPerHeart: Int = 3,
    /** The user's night: always resting time, whatever the meters do. Equal values mean no night. */
    val sleepStart: LocalTime = LocalTime.of(23, 0),
    val sleepEnd: LocalTime = LocalTime.of(7, 0),
    val returnAfter: Duration = Duration.ofHours(12),
) {
    init {
        require(!activeHeart.isNegative && !activeHeart.isZero && !restHeart.isNegative && !restHeart.isZero)
        require(partsPerHeart >= 1)
    }

    /** Seconds of active use that cost one part of a heart. Resting time counts at activeHeart / restHeart speed. */
    internal val partSeconds: Double get() = activeHeart.seconds.toDouble() / partsPerHeart
    internal val restWeight: Double get() = activeHeart.seconds.toDouble() / restHeart.seconds
}

/** A stretch of time during which the user was using Claude (observed from a rising session meter). */
data class ActiveSpan(val from: Instant, val until: Instant)

/**
 * What is persisted: the hearts at `since`, the part of a heart already worn down (in active-use
 * seconds), and when each reward last counted.
 */
data class HappinessState(
    val value: Float = Happiness.MAX,
    val since: Instant? = null,
    val lastReward: Map<Reward, Instant> = emptyMap(),
    val worn: Double = 0.0,
)

object Happiness {
    const val MAX = 3f

    /** Hearts now. `active` is the most recent stretch of usage, if any. */
    fun current(s: HappinessState, now: Instant, cfg: HappinessConfig, zone: ZoneId, active: ActiveSpan? = null): Float =
        fold(s, now, cfg, zone, active).value

    fun ready(s: HappinessState, r: Reward, now: Instant): Boolean {
        val last = s.lastReward[r] ?: return true
        return now.isBefore(last) || Duration.between(last, now) >= r.cooldown
    }

    /** Apply a reward if its cooldown allows; otherwise the state is returned unchanged. */
    fun reward(s: HappinessState, r: Reward, now: Instant, cfg: HappinessConfig, zone: ZoneId, active: ActiveSpan? = null): HappinessState {
        if (!ready(s, r, now)) return s
        val f = fold(s, now, cfg, zone, active).let { if (it.since == null) it.copy(since = now) else it }
        val v = (f.value + r.amount).coerceAtMost(MAX)
        return f.copy(value = v, worn = if (v >= MAX) 0.0 else f.worn, lastReward = s.lastReward + (r to now))
    }

    /** Bring the stored value up to `now` (first launch, settings change, or before the active span changes). */
    fun touch(s: HappinessState, now: Instant, cfg: HappinessConfig, zone: ZoneId, active: ActiveSpan? = null): HappinessState =
        if (s.since == null) s.copy(since = now) else fold(s, now, cfg, zone, active)

    /** The state at `to`: whole parts worn since `since` are taken off, the remainder carried. */
    fun fold(s: HappinessState, to: Instant, cfg: HappinessConfig, zone: ZoneId, active: ActiveSpan?): HappinessState {
        val since = s.since ?: return s.copy(value = s.value.coerceIn(0f, MAX))
        if (!cfg.decayEnabled || !to.isAfter(since)) return s.copy(value = s.value.coerceIn(0f, MAX))
        val worn = s.worn + wear(since, to, cfg, zone, active)
        val parts = kotlin.math.floor(worn / cfg.partSeconds)
        val value = (s.value - (parts / cfg.partsPerHeart).toFloat()).coerceIn(0f, MAX)
        val carry = if (value <= 0f) 0.0 else worn - parts * cfg.partSeconds
        return s.copy(value = value, since = to, worn = carry)
    }

    /** Wear between two instants, in active-use seconds: active time counts fully, resting time at restWeight. */
    fun wear(from: Instant, to: Instant, cfg: HappinessConfig, zone: ZoneId, active: ActiveSpan?): Double {
        val total = Duration.between(from, to).seconds.coerceAtLeast(0)
        val activeSec = activeDuration(from, to, cfg, zone, active).seconds
        return activeSec + (total - activeSec) * cfg.restWeight
    }

    /** Time between `from` and `to` that was active use and outside the user's night. */
    fun activeDuration(from: Instant, to: Instant, cfg: HappinessConfig, zone: ZoneId, active: ActiveSpan?): Duration {
        if (active == null) return Duration.ZERO
        val a = maxOf(from, active.from); val b = minOf(to, active.until)
        if (!b.isAfter(a)) return Duration.ZERO
        return Duration.between(a, b) - nightWithin(a, b, cfg, zone)
    }

    /** Whether `t` falls in the user's night. */
    fun isNight(t: Instant, cfg: HappinessConfig, zone: ZoneId): Boolean =
        nightWithin(t, t.plusSeconds(1), cfg, zone) > Duration.ZERO

    /** How much of `from`–`to` falls inside the nightly window. */
    fun nightWithin(from: Instant, to: Instant, cfg: HappinessConfig, zone: ZoneId): Duration {
        if (cfg.sleepStart == cfg.sleepEnd || !to.isAfter(from)) return Duration.ZERO
        var night = Duration.ZERO
        // Each night starts at sleepStart on some date; cover the day before `from` through `to`.
        var day = from.atZone(zone).toLocalDate().minusDays(1)
        val last = to.atZone(zone).toLocalDate()
        while (!day.isAfter(last)) {
            val start = day.atTime(cfg.sleepStart).atZone(zone).toInstant()
            val endDay = if (cfg.sleepEnd > cfg.sleepStart) day else day.plusDays(1)
            val end = endDay.atTime(cfg.sleepEnd).atZone(zone).toInstant()
            val a = maxOf(start, from); val b = minOf(end, to)
            if (b.isAfter(a)) night += Duration.between(a, b)
            day = day.plusDays(1)
        }
        return night
    }
}
