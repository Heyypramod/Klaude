package com.klaude.widget

import com.klaude.usage.QuotaEvent
import com.klaude.usage.QuotaEventKind

enum class TimeOfDay { MORNING, DAY, EVENING, NIGHT }
enum class MascotRoutine { WAKING, WORKING, WINDING_DOWN, COFFEE, RELAXING }
enum class MascotReaction { WAVE, MUG_GREETING, GLANCE, CONCERN, BREAK, CELEBRATE, COFFEE_TOAST }

data class MascotState(
    val routine: MascotRoutine,
    val weekend: Boolean,
    val hasSpeaker: Boolean,
    val hasCoffee: Boolean,
    val reducedMotion: Boolean,
    val reaction: MascotReaction?,
    val quotaEvent: QuotaEvent?,
)

fun mascotState(
    time: TimeOfDay,
    weekend: Boolean,
    musicPlaying: Boolean,
    reducedMotion: Boolean,
    tapped: Boolean = false,
    quotaEvent: QuotaEvent? = null,
): MascotState {
    val coffee = time == TimeOfDay.NIGHT
    val routine = when {
        coffee -> MascotRoutine.COFFEE
        weekend -> MascotRoutine.RELAXING
        time == TimeOfDay.MORNING -> MascotRoutine.WAKING
        time == TimeOfDay.EVENING -> MascotRoutine.WINDING_DOWN
        else -> MascotRoutine.WORKING
    }
    val reaction = when {
        reducedMotion -> null
        tapped -> if (coffee) MascotReaction.MUG_GREETING else MascotReaction.WAVE
        else -> when (quotaEvent?.kind) {
            QuotaEventKind.USAGE_INCREASED -> MascotReaction.GLANCE
            QuotaEventKind.APPROACHING_LIMIT -> MascotReaction.CONCERN
            QuotaEventKind.EXHAUSTED -> MascotReaction.BREAK
            QuotaEventKind.RESET -> if (coffee) MascotReaction.COFFEE_TOAST else MascotReaction.CELEBRATE
            null -> null
        }
    }
    return MascotState(
        routine, weekend, musicPlaying, coffee, reducedMotion, reaction,
        quotaEvent.takeUnless { tapped || reducedMotion },
    )
}
