package com.mochi.engine

/**
 * The behaviour library (spec §09): every clip Mochi can play, with its Figma pose, timing,
 * playback category (§11.2) and the mood it shows. Shared by the engine and every renderer.
 */
object Clips {
    enum class Kind { LOOP, ONESHOT, TRANSITION }

    enum class Family { IDLE, MORNING, CODING, INTERACTION, MUSIC, REST, WEATHER, CELEBRATION }

    /**
     * @param symbol Figma symbol name; null means "the current mood's own pose" (Mochi / Mood).
     * @param mood The mood this clip shows; null keeps the baseline mood.
     */
    data class Spec(
        val id: String,
        val family: Family,
        val symbol: String?,
        val ms: Long,
        val kind: Kind,
        val mood: Mood? = null,
        val label: String = id,
    ) {
        val loop: Boolean get() = kind == Kind.LOOP
    }

    private fun s(id: String, family: Family, symbol: String?, ms: Long, kind: Kind, mood: Mood?, label: String) =
        Spec(id, family, symbol?.let { "Action=$it" } ?: null, ms, kind, mood, label)

    private fun m(id: String, family: Family, moodSymbol: Mood?, ms: Long, kind: Kind, label: String) =
        Spec(id, family, moodSymbol?.let { "Mood=" + it.name.lowercase().replaceFirstChar { c -> c.uppercase() } },
            ms, kind, moodSymbol, label)

    private val L = Kind.LOOP
    private val O = Kind.ONESHOT
    private val T = Kind.TRANSITION

    val all: Map<String, Spec> = listOf(
        // Idle and independent activities (§9.8). Durations of the breathing loops follow the Figma timelines.
        m("idle_breathe", Family.IDLE, null, 2400, L, "Idle breathing"),
        m("walk", Family.IDLE, null, 4800, O, "Walk along the platform"),
        m("hop", Family.IDLE, null, 1200, O, "Hop"),
        m("explore", Family.IDLE, null, 3600, O, "Explore the platform"),
        m("curious_look", Family.INTERACTION, Mood.CURIOUS, 2200, O, "Curious reaction"),
        m("surprised", Family.INTERACTION, Mood.SURPRISED, 900, O, "Surprised reaction"),
        m("playful_annoyance", Family.INTERACTION, Mood.GRUMPY, 1100, O, "Playful annoyance"),
        m("sad_to_happy", Family.IDLE, Mood.HAPPY, 1400, T, "Sad to happy"),
        m("relax", Family.REST, Mood.CHILL, 3000, L, "Relax"),
        m("breathe_slow", Family.REST, Mood.SLEEPY, 3200, L, "Slow breathing"),
        m("milestone", Family.CELEBRATION, Mood.CELEBRATE, 1800, O, "Milestone"),
        m("missing_glance", Family.IDLE, Mood.MISSING, 2400, O, "Missing the user"),

        // Morning (§9.1)
        s("wake_up", Family.MORNING, "Wake & stretch", 2200, T, Mood.NEUTRAL, "Wake up"),
        s("stretch", Family.MORNING, "Wake & stretch", 1800, O, Mood.NEUTRAL, "Stretch"),
        s("coffee_sip", Family.MORNING, "Coffee sip", 3200, O, Mood.NEUTRAL, "Drink coffee"),
        s("yawn", Family.MORNING, "Big yawn", 1800, O, Mood.SLEEPY, "Yawn"),
        s("brush_teeth", Family.MORNING, "Brush teeth", 3000, O, Mood.NEUTRAL, "Brush teeth"),
        s("breakfast", Family.MORNING, "Breakfast", 3000, O, Mood.NEUTRAL, "Eat breakfast"),
        s("water_plants", Family.MORNING, "Water plants", 3200, O, Mood.NEUTRAL, "Water plants"),

        // Coding (§9.2)
        s("open_laptop", Family.CODING, "Typing", 900, T, Mood.NEUTRAL, "Open laptop"),
        s("typing", Family.CODING, "Typing", 1200, L, Mood.NEUTRAL, "Type on laptop"),
        s("reading_docs", Family.CODING, "Reading docs", 3600, L, Mood.NEUTRAL, "Read documentation"),
        s("thinking", Family.CODING, "Thinking", 3000, L, Mood.NEUTRAL, "Think"),
        s("debugging", Family.CODING, "Debugging", 2400, L, Mood.NEUTRAL, "Debug"),
        s("task_error", Family.CODING, "Debugging", 1400, O, Mood.NEUTRAL, "React to a task error"),
        s("limit_warning", Family.CODING, "Limit warning", 1800, O, Mood.LOVED, "Approaching usage limit"),
        s("quota_reset", Family.CELEBRATION, "Quota reset", 1800, O, Mood.NEUTRAL, "Celebrate usage reset"),
        s("close_laptop", Family.CODING, "Typing", 900, T, Mood.NEUTRAL, "Coding to rest"),

        // Interaction (§9.3)
        s("tap_react", Family.INTERACTION, "Tap reaction", 950, O, Mood.NEUTRAL, "Single-tap reaction"),
        s("happy_bounce", Family.INTERACTION, "Happy bounce", 1400, O, Mood.NEUTRAL, "Happy bounce"),
        s("wave", Family.INTERACTION, "Wave hello", 1600, O, Mood.NEUTRAL, "Wave"),
        s("hug", Family.INTERACTION, "Hug", 1800, O, Mood.LOVED, "Hug"),
        s("peekaboo", Family.INTERACTION, "Peekaboo", 2200, O, Mood.NEUTRAL, "Peekaboo"),
        s("tickled", Family.INTERACTION, "Tickled", 1400, O, Mood.LOVED, "Ticklish reaction"),
        s("welcome_back", Family.INTERACTION, "Wave hello", 2000, O, Mood.NEUTRAL, "Welcome back"),

        // Music (§9.4)
        s("headphones_on", Family.MUSIC, "Headphone groove", 900, T, Mood.NEUTRAL, "Put on headphones"),
        s("groove", Family.MUSIC, "Headphone groove", 1600, L, Mood.NEUTRAL, "Groove"),
        s("head_bob", Family.MUSIC, "Head bob", 1000, L, Mood.NEUTRAL, "Move head to the rhythm"),
        s("air_guitar", Family.MUSIC, "Air guitar", 1200, L, Mood.NEUTRAL, "Air guitar"),
        s("singing", Family.MUSIC, "Singing", 1600, L, Mood.NEUTRAL, "Sing along"),
        s("dance_spin", Family.MUSIC, "Dance spin", 1600, O, Mood.NEUTRAL, "Spin"),
        s("chill_beats", Family.MUSIC, "Chill beats", 2400, L, Mood.LOVED, "Relax to music"),
        s("headphones_off", Family.MUSIC, "Headphone groove", 900, T, Mood.NEUTRAL, "Remove headphones"),

        // Rest (§9.5). Sleeping is restful, never sad.
        s("night_sleep", Family.REST, "Night sleep", 3200, L, Mood.SLEEPY, "Sleep with a nightcap"),
        s("blanket_nap", Family.REST, "Blanket nap", 3600, L, Mood.SLEEPY, "Sleep under a blanket"),
        s("power_nap", Family.REST, "Power nap", 3400, L, Mood.SLEEPY, "Power nap"),
        s("late_coffee", Family.REST, "Late-night coffee", 3200, O, Mood.SLEEPY, "Late-night coffee"),
        s("stargazing", Family.REST, "Stargazing", 4000, L, Mood.SLEEPY, "Watch the stars"),
        s("weekend_reading", Family.REST, "Weekend reading", 4200, L, Mood.NEUTRAL, "Weekend reading"),

        // Weather (§9.6)
        s("umbrella_open", Family.WEATHER, "Rain umbrella", 1000, T, Mood.NEUTRAL, "Open umbrella"),
        s("umbrella_walk", Family.WEATHER, "Rain umbrella", 2400, L, Mood.NEUTRAL, "Walk with umbrella"),
        s("puddle_jump", Family.WEATHER, "Puddle jump", 1400, O, Mood.NEUTRAL, "Jump in puddles"),
        s("windy_scarf", Family.WEATHER, "Windy scarf", 1600, L, Mood.NEUTRAL, "Wear a scarf"),
        s("wind_react", Family.WEATHER, "Windy scarf", 1200, O, Mood.NEUTRAL, "React to wind"),
        s("sunbathing", Family.WEATHER, "Sunbathing", 4000, L, Mood.NEUTRAL, "Sunbathe"),

        // Celebration (§9.7)
        s("coke_sip", Family.CELEBRATION, "Diet Coke toast", 3000, O, Mood.NEUTRAL, "Drink Diet Coke"),
        s("coke_raise", Family.CELEBRATION, "Diet Coke toast", 1600, O, Mood.NEUTRAL, "Raise the can"),
        s("happy_jump", Family.CELEBRATION, "Happy bounce", 1200, O, Mood.NEUTRAL, "Happy jump"),
        s("confetti", Family.CELEBRATION, "Confetti party", 2000, O, Mood.LOVED, "Confetti celebration"),
    ).associateBy { it.id }

    fun spec(id: String): Spec = all[id] ?: error("Unknown clip '$id'")
    fun ms(id: String): Long = spec(id).ms

    /** The Figma symbol a clip draws, resolving mood-pose clips against the shown mood. */
    fun symbolFor(id: String, mood: Mood): String =
        spec(id).symbol ?: ("Mood=" + mood.name.lowercase().replaceFirstChar { it.uppercase() })
}
