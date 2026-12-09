package com.klaude.widget

/**
 * The line after the Claude logo, e.g. "Late night, plenty left": a greeting from the local clock (it
 * matches Clawd's sky) and, when the numbers are current, how much room is left. The phrase reads the
 * fuller of the session and weekly limits, so it never says "plenty left" while the week is nearly used.
 */
object Headline {
    fun greeting(hour: Int): String = when (hour) {
        in 5..11 -> "Good morning"
        in 12..16 -> "Good afternoon"
        in 17..21 -> "Good evening"
        else -> "Late night"
    }

    /** Null when there is nothing current to say: no data, stale numbers or a disconnected account. */
    fun room(model: WidgetModel): String? {
        if (!model.available || model.stale || model.disconnected) return null
        val used = listOfNotNull(model.sessionFraction, model.weeklyFraction).maxOrNull() ?: return null
        return when {
            used >= 1f -> "limit reached"
            used >= 0.9f -> "almost at your limit"
            used >= 0.75f -> "running low"
            used >= 0.5f -> "over halfway"
            else -> "plenty left"
        }
    }
}
