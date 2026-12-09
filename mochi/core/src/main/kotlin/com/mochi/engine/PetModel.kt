package com.mochi.engine

import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

enum class DayPart { MORNING, DAY, EVENING, NIGHT }
enum class Activity { IDLE, FOCUS, SLEEP, GROOVE, WEATHER, ROAM }
enum class Playback { PLAYING, PAUSED, STOPPED, UNKNOWN }
enum class DataQuality { FRESH, STALE, UNAVAILABLE }

/** Weather as the behaviour system sees it. UNKNOWN (no data, no permission) behaves like a calm day. */
enum class WeatherKind { CLEAR, CLOUDY, FOG, RAIN, SNOW, STORM, WINDY, UNKNOWN }

/** One quota meter as the tracker reports it. The pet only reads this. */
data class Quota(
    val usedPct: Int?,
    val resetsAt: Instant?,
    val windowId: String?,
    val observedAt: Instant?,
    val quality: DataQuality,
    val capConfirmed: Boolean = false,
) {
    companion object {
        val UNAVAILABLE = Quota(null, null, null, null, DataQuality.UNAVAILABLE)
    }
}

/** Inputs that come from outside the pet: media, the tracker. */
data class PetInputs(
    val playback: Playback = Playback.UNKNOWN,
    val current: Quota = Quota.UNAVAILABLE,
    val weekly: Quota = Quota.UNAVAILABLE,
    val weather: WeatherKind = WeatherKind.UNKNOWN,
    /** True only from real signals (an explicit focus session or observed usage), never guessed. */
    val coding: Boolean = false,
)

/** Every value here is an editable default, not an observed habit (§12). */
data class PetSettings(
    val name: String = "Mochi",
    val enabled: Boolean = true,
    val morningStart: LocalTime = LocalTime.of(6, 0),
    val dayStart: LocalTime = LocalTime.of(10, 0),
    val eveningStart: LocalTime = LocalTime.of(17, 0),
    val nightStart: LocalTime = LocalTime.of(22, 0),
    val weekendDays: Set<DayOfWeek> = setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY),
    val sleepAfterInactivity: Duration = Duration.ofMinutes(30),
    val chillAfterInactivity: Duration = Duration.ofHours(2),
    val missingAfter: Duration = Duration.ofHours(8),
    val longAbsence: Duration = Duration.ofHours(24),
    val noticePct: Int = 70,
    val nearLimitPct: Int = 90,
    val hysteresisPct: Int = 5,
    val quiet: Boolean = false,
    val reduceMotion: Boolean = false,
    val forcedSleep: Boolean = false,
    val manualMusic: Boolean = false,
    /** Independent idle activities (walk, hop, explore …) between reactions. */
    val idleActivities: Boolean = true,
    val idleEvery: Duration = Duration.ofSeconds(75),
    /** Daytime inactivity after which Mochi takes a power nap. */
    val napAfterInactivity: Duration = Duration.ofHours(3),
    /** Mochi sleeps whenever the session meter is not rising, and roams the platform while it rises. */
    val sleepWhenUnused: Boolean = true,
    /** After a rise is observed, the user counts as active this much longer. */
    val usingGrace: Duration = Duration.ofMinutes(20),
    /** Two imports further apart than this do not prove the time between them was active. */
    val usingGapMax: Duration = Duration.ofHours(3),
    /** A touch keeps an unused Mochi awake this long. */
    val awakeAfterTouch: Duration = Duration.ofMinutes(5),
    val happiness: HappinessConfig = HappinessConfig(),
) {
    init {
        require(name.isNotBlank())
        require(noticePct in 1 until nearLimitPct && nearLimitPct < 100)
        require(hysteresisPct in 0 until noticePct)
    }
}

/** A momentary reaction layered over the baseline. It always expires. */
data class Reaction(
    val id: String,
    val mood: Mood,
    val clip: String,
    val priority: Int,
    val startedAt: Instant,
    val expiresAt: Instant,
) {
    fun liveAt(now: Instant) = !now.isBefore(startedAt) && now.isBefore(expiresAt)
}

/** What a renderer needs. Immutable; the engine publishes a new one when anything changes. */
data class RenderPlan(
    val mood: Mood,
    val activity: Activity,
    val clip: String,
    val reduceMotion: Boolean,
    val dayPart: DayPart,
    val weekend: Boolean,
    val visible: Boolean = true,
    /** Clip start, for renderers that animate. Null for loops that run from any phase. */
    val clipStartedAt: Instant? = null,
    /** When the renderer should ask for a fresh plan (reaction end, next idle slot or variant). */
    val refreshAt: Instant? = null,
    /** Happiness, 0–3 hearts. */
    val hearts: Float = Happiness.MAX,
    /** Where Mochi stands on the platform, 0 (left) to 1 (right). */
    val x: Float = PetState.HOME_X,
    /** True while the user is using Claude (the session meter is rising). */
    val using: Boolean = false,
)

/** The last session level seen and when it was captured, kept only to notice that it is rising. */
data class UsageMark(val windowId: String?, val level: Int, val at: Instant)

/** Threshold band memory for one meter, keyed by its window identity. */
data class MeterMemory(val windowId: String?, val band: Int)

/**
 * Everything the pet persists: timestamps, keys and counters only.
 * No gesture history, no quota values beyond the band it last reacted to.
 */
data class PetState(
    val met: Boolean = false,
    val lastDirect: Instant? = null,
    val active: Reaction? = null,
    val cooldowns: Map<String, Instant> = emptyMap(),
    val meters: Map<String, MeterMemory> = emptyMap(),
    val rituals: Map<String, LocalDate> = emptyMap(),
    val focusSince: Instant? = null,
    val burstStart: Instant? = null,
    val burstCount: Int = 0,
    val missingShownFor: Instant? = null,
    val happiness: HappinessState = HappinessState(),
    /** Last observed baseline activity and weather, to play transitions (headphones on, umbrella open …). */
    val lastActivity: Activity? = null,
    val lastWeather: WeatherKind? = null,
    /** When the current music or coding session started (drives loop variants). */
    val musicSince: Instant? = null,
    val codingSince: Instant? = null,
    /** The idle slot whose activity has been played or skipped. */
    val idleSlot: Long? = null,
    /** Usage observation: the last session level, and the latest stretch of active use. */
    val lastUsage: UsageMark? = null,
    val usingSpan: ActiveSpan? = null,
    /** Where Mochi last stopped roaming; Mochi sleeps there. */
    val restX: Float = HOME_X,
) {
    companion object {
        const val HOME_X = 0.5f
    }
}

sealed interface PetEvent {
    /** Direct, user-initiated interactions. */
    sealed interface Direct : PetEvent

    data object Tap : Direct
    data object DoubleTap : Direct
    data object Stroke : Direct
    data object LongPress : Direct
    data object Hug : Direct
    data object CheerUp : Direct
    data object GoodJob : Direct
    /** Explicit, user-chosen sad preview (§05). Never caused by absence. */
    data object ShowSad : Direct
    /** Explicit rituals. Replays are always allowed. */
    data object Coffee : Direct
    data object Celebrate : Direct
    data object StartFocus : Direct
    data object EndFocus : Direct
    data object Play : Direct

    /** Context changes. */
    data object Resume : PetEvent
    data object Tick : PetEvent
    data object QuotaChanged : PetEvent
    /** A coding task failed (from the tracker). */
    data object TaskError : PetEvent
}

data class PetResult(val state: PetState, val plan: RenderPlan)
