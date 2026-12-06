package com.mochi.engine

import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Subsystem priorities (spec §12). Higher wins; equal replaces. Everything below USER yields to touch.
 * Interaction > ritual > quota > music > coding > greeting > weather > idle activity > baseline.
 */
object Priority {
    const val USER = 100
    const val RITUAL = 90
    const val QUOTA = 60
    const val MUSIC = 50
    const val CODING = 45
    const val GREETING = 40
    const val WEATHER = 30
    const val IDLE = 20
}

/**
 * Deterministic, local, interruptible pet brain.
 * `reduce` is a pure function of its arguments: no clock, no I/O. "Random" choices (idle activities,
 * loop variants) are a hash of the time slot, so the same inputs always give the same plan.
 */
class PetEngine(val settings: PetSettings = PetSettings(), val zone: ZoneId = ZoneId.systemDefault()) {

    /** The resting behaviour when no reaction is playing. */
    private data class Base(val mood: Mood, val activity: Activity, val clip: String, val refreshAt: Instant? = null)

    fun dayPart(now: Instant): DayPart {
        val t = now.atZone(zone).toLocalTime()
        return when {
            t < settings.morningStart -> DayPart.NIGHT
            t < settings.dayStart -> DayPart.MORNING
            t < settings.eveningStart -> DayPart.DAY
            t < settings.nightStart -> DayPart.EVENING
            else -> DayPart.NIGHT
        }
    }

    fun weekend(now: Instant) = now.atZone(zone).dayOfWeek in settings.weekendDays

    private fun today(now: Instant): LocalDate = now.atZone(zone).toLocalDate()

    fun hearts(s: PetState, now: Instant): Float = Happiness.current(s.happiness, now, settings.happiness, zone)

    fun reduce(state: PetState, event: PetEvent, inputs: PetInputs, now: Instant): PetResult {
        // Expired reactions, and ones whose start is in the future after a clock change, are dropped.
        var s = state.active?.takeUnless { it.liveAt(now) }?.let { state.copy(active = null) } ?: state
        if (s.happiness.since == null) s = s.copy(happiness = Happiness.touch(s.happiness, now, settings.happiness, zone))
        if (!settings.enabled) return PetResult(s.copy(active = null), plan(s, inputs, now).copy(visible = false))

        val candidates = ArrayList<Reaction>(3)
        when (event) {
            is PetEvent.Direct -> {
                val (next, reaction) = direct(s, event, inputs, now) ?: return PetResult(s, plan(s, inputs, now))
                s = next
                reaction?.let(candidates::add)
            }
            PetEvent.QuotaChanged -> {
                val (next, reaction) = quota(s, inputs, now)
                s = next
                reaction?.let(candidates::add)
            }
            PetEvent.TaskError -> if (baseline(s, inputs, now).activity == Activity.FOCUS)
                candidates += react("task_error", null, "task_error", Priority.CODING, now)
            PetEvent.Resume -> greeting(s, inputs, now)?.let(candidates::add)
            PetEvent.Tick -> Unit
        }

        // Context subsystems run on every event: transitions, music reward, idle activities.
        val (afterContext, context) = context(s, inputs, now, busy = candidates.isNotEmpty())
        s = afterContext
        candidates += context

        for (c in candidates.sortedByDescending { it.priority }) if (accepts(s.active, c)) {
            s = s.copy(active = c)
            if (c.id == "missing") s = s.copy(missingShownFor = s.lastDirect)
            break
        }
        return PetResult(s, plan(s, inputs, now))
    }

    /** Hard gates, then priority. No backlog: a rejected reaction is simply dropped. */
    private fun accepts(active: Reaction?, incoming: Reaction): Boolean {
        if (settings.quiet && incoming.priority < Priority.RITUAL) return false
        return active == null || incoming.priority >= active.priority
    }

    /** A reaction; its mood is the clip's own palette when the clip has one (§05 colour table). */
    private fun react(id: String, mood: Mood?, clip: String, priority: Int, now: Instant, ms: Long = Clips.ms(clip)): Reaction {
        val m = Clips.spec(clip).mood ?: mood ?: Mood.NEUTRAL
        return Reaction(id, m, clip, priority, now, now.plusMillis(ms))
    }

    private fun ready(s: PetState, key: String, cooldown: Duration, now: Instant): Boolean {
        val last = s.cooldowns[key] ?: return true
        return now.isBefore(last) || Duration.between(last, now) >= cooldown
    }

    private fun PetState.rewarded(r: Reward, now: Instant) =
        copy(happiness = Happiness.reward(happiness, r, now, settings.happiness, zone))

    // ---- interaction (§9.3) ----------------------------------------------------------------

    private fun direct(s0: PetState, event: PetEvent.Direct, inputs: PetInputs, now: Instant): Pair<PetState, Reaction?>? {
        if (event == PetEvent.Tap && !ready(s0, "tap", TAP_DEBOUNCE, now)) return null
        // Absence is measured before this interaction is recorded.
        val base = baseline(s0, inputs, now)
        val away = s0.lastDirect?.let { Duration.between(it, now) }?.takeUnless { it.isNegative }
        var s = s0.copy(lastDirect = now, met = true)
        fun cool(key: String) { s = s.copy(cooldowns = s.cooldowns + (key to now)) }
        if (away != null && away >= settings.happiness.returnAfter) s = s.rewarded(Reward.RETURN, now)

        val reaction: Reaction? = when (event) {
            PetEvent.Tap -> {
                cool("tap")
                val start = s.burstStart
                val inBurst = start != null && !now.isBefore(start) && Duration.between(start, now) <= BURST_WINDOW
                val count = if (inBurst) s.burstCount + 1 else 1
                s = s.copy(burstStart = if (inBurst) start else now, burstCount = count)
                when {
                    // A long absence is greeted warmly even if Mochi was napping.
                    away != null && away >= settings.longAbsence -> react("welcome_back", null, "welcome_back", Priority.USER, now)
                    base.activity == Activity.SLEEP -> react("wake", null, "wake_up", Priority.USER, now)
                    count >= BURST_TAPS -> {
                        s = s.copy(burstStart = null, burstCount = 0)
                        react("grumpy", null, "playful_annoyance", Priority.USER, now)
                    }
                    !s0.met -> react("first_meet", null, "curious_look", Priority.USER, now)
                    away != null && away >= settings.missingAfter -> react("return", null, "happy_bounce", Priority.USER, now)
                    dayPart(now) == DayPart.MORNING && s.rituals["coffee"] != today(now) -> {
                        s = s.copy(rituals = s.rituals + ("coffee" to today(now))).rewarded(Reward.COFFEE, now)
                        react("coffee", null, "coffee_sip", Priority.RITUAL, now)
                    }
                    base.activity == Activity.FOCUS -> react("tap", null, "surprised", Priority.USER, now)
                    else -> react("tap", null, "tap_react", Priority.USER, now)
                }
            }
            PetEvent.DoubleTap, PetEvent.Play -> if (ready(s0, "double", Duration.ofSeconds(4), now)) {
                cool("double"); s = s.rewarded(Reward.PLAY, now)
                react("play", null, "happy_bounce", Priority.USER, now)
            } else null
            PetEvent.Stroke -> {
                s = s.rewarded(Reward.PET, now)
                react("stroke", null, "tickled", Priority.USER, now)
            }
            PetEvent.LongPress -> react("peekaboo", null, "peekaboo", Priority.USER, now)
            PetEvent.Hug -> if (ready(s0, "hug", Duration.ofSeconds(5), now)) {
                cool("hug"); s = s.rewarded(Reward.HUG, now)
                react("hug", null, "hug", Priority.USER, now)
            } else null
            PetEvent.CheerUp -> if (hearts(s0, now) < 1.5f) react("cheer_up", null, "sad_to_happy", Priority.USER, now)
                else react("cheer_up", null, "wave", Priority.USER, now)
            PetEvent.GoodJob -> react("good_job", null, "happy_jump", Priority.USER, now)
            PetEvent.ShowSad -> react("sad", Mood.SAD, "idle_breathe", Priority.USER, now, ms = 4000)
            PetEvent.Coffee -> {
                s = s.copy(rituals = s.rituals + ("coffee" to today(now))).rewarded(Reward.COFFEE, now)
                react("coffee", null, if (dayPart(now) == DayPart.NIGHT) "late_coffee" else "coffee_sip", Priority.RITUAL, now)
            }
            PetEvent.Celebrate -> {
                // The first toast of the day is a sip; later ones just raise the can.
                val again = s.rituals["toast"] == today(now)
                s = s.copy(rituals = s.rituals + ("toast" to today(now))).rewarded(Reward.DIET_COKE, now)
                react("toast", null, if (again) "coke_raise" else "coke_sip", Priority.RITUAL, now)
            }
            PetEvent.StartFocus -> { s = s.copy(focusSince = now); null }
            PetEvent.EndFocus -> { s = s.copy(focusSince = null); null }
        }
        return s to reaction
    }

    // ---- usage (§9.2, §16) -------------------------------------------------------------------

    /** One deduplicated informational reaction per threshold crossing or verified reset. */
    private fun quota(s: PetState, inputs: PetInputs, now: Instant): Pair<PetState, Reaction?> {
        var meters = s.meters
        var best: Pair<Int, Reaction>? = null
        for ((key, q) in listOf("current" to inputs.current, "weekly" to inputs.weekly)) {
            val pct = q.usedPct
            if (q.quality != DataQuality.FRESH || pct == null || q.observedAt == null) continue
            val previous = meters[key]
            val newWindow = previous != null && q.windowId != previous.windowId
            val reset = newWindow && previous?.windowId != null && q.windowId != null
            val band = band(pct, q.capConfirmed, if (previous == null || newWindow) 0 else previous.band)
            meters = meters + (key to MeterMemory(q.windowId, band))
            val reaction = when {
                previous == null -> null // first sighting is a baseline, not a crossing
                reset -> if (key == "weekly") react("reset_$key", null, "confetti", Priority.QUOTA, now)
                    else react("reset_$key", null, "quota_reset", Priority.QUOTA, now)
                newWindow -> null
                band > previous.band -> when (band) {
                    3 -> react("cap_$key", null, "relax", Priority.QUOTA, now)
                    2 -> react("near_$key", null, "limit_warning", Priority.QUOTA, now)
                    else -> react("notice_$key", null, "curious_look", Priority.QUOTA, now)
                }
                else -> null
            }
            if (reaction != null) {
                val r = if (reaction.id.startsWith("reset")) 0 else band
                if (best == null || r > best.first) best = r to reaction
            }
        }
        return s.copy(meters = meters) to best?.second
    }

    /** Bands: 0 normal, 1 notice, 2 near limit, 3 capped. Falling needs the hysteresis margin. */
    fun band(pct: Int, capped: Boolean, previous: Int): Int {
        val raw = when {
            capped || pct >= 100 -> 3
            pct >= settings.nearLimitPct -> 2
            pct >= settings.noticePct -> 1
            else -> 0
        }
        if (raw >= previous) return raw
        val floor = when (previous) { 3 -> 100; 2 -> settings.nearLimitPct; else -> settings.noticePct }
        return if (pct < floor - settings.hysteresisPct) raw else previous
    }

    private fun greeting(s: PetState, inputs: PetInputs, now: Instant): Reaction? {
        val last = s.lastDirect ?: return null // first run is neutral, never "missing"
        if (s.missingShownFor == last || now.isBefore(last)) return null
        if (Duration.between(last, now) < settings.missingAfter) return null
        if (baseline(s, inputs, now).activity == Activity.SLEEP) return null
        return react("missing", null, "missing_glance", Priority.GREETING, now)
    }

    // ---- context: transitions, music, weather, idle -------------------------------------------

    private fun context(s0: PetState, inputs: PetInputs, now: Instant, busy: Boolean): Pair<PetState, List<Reaction>> {
        var s = s0
        val out = ArrayList<Reaction>(2)
        val music = musicOn(inputs)
        val coding = codingOn(s, inputs)

        // Session clocks for loop variants.
        if (music && s.musicSince == null) s = s.copy(musicSince = now)
        if (!music && s.musicSince != null) s = s.copy(musicSince = null)
        if (coding && s.codingSince == null) s = s.copy(codingSince = now)
        if (!coding && s.codingSince != null) s = s.copy(codingSince = null)
        if (music) s = s.rewarded(Reward.MUSIC, now)

        val base = baseline(s, inputs, now)
        val prev = s.lastActivity
        if (prev != null && prev != base.activity) {
            when {
                base.activity == Activity.GROOVE -> out += react("headphones_on", null, "headphones_on", Priority.MUSIC, now)
                prev == Activity.GROOVE -> out += react("headphones_off", null, "headphones_off", Priority.MUSIC, now)
            }
            when {
                base.activity == Activity.FOCUS -> out += if (dayPart(now) == DayPart.NIGHT)
                    react("late_coffee", null, "late_coffee", Priority.CODING, now)
                else react("open_laptop", null, "open_laptop", Priority.CODING, now)
                prev == Activity.FOCUS -> out += react("close_laptop", null, "close_laptop", Priority.CODING, now)
            }
            if (prev == Activity.SLEEP && base.activity != Activity.SLEEP)
                out += react("wake_up", null, "wake_up", Priority.GREETING, now)
        }
        val w = inputs.weather
        val pw = s.lastWeather
        if (pw != null && pw != w && base.activity != Activity.SLEEP) {
            when {
                w.rainy && !pw.rainy -> out += react("umbrella_open", null, "umbrella_open", Priority.WEATHER, now)
                pw.rainy && !w.rainy -> out += react("puddle_jump", null, "puddle_jump", Priority.WEATHER, now)
                w == WeatherKind.WINDY -> out += react("wind_react", null, "wind_react", Priority.WEATHER, now)
            }
        }
        s = s.copy(lastActivity = base.activity, lastWeather = w)

        // Independent idle activities: at most one per slot, only when nothing else is playing.
        if (settings.idleActivities && !settings.quiet && !busy && out.isEmpty() && s.active == null &&
            (base.activity == Activity.IDLE || base.activity == Activity.GROOVE)) {
            val slot = slotOf(now)
            if (s.idleSlot != slot) {
                s = s.copy(idleSlot = slot)
                val pick = if (base.activity == Activity.GROOVE) {
                    "dance_spin".takeIf { hash(slot) % 100 >= 70 && ready(s, "idle:dance_spin", IDLE_COOLDOWN, now) }
                } else pickIdle(s, inputs, now, slot)
                pick?.let { id ->
                    s = s.copy(cooldowns = s.cooldowns + ("idle:$id" to now))
                    out += react("idle:$id", base.mood, id, Priority.IDLE, now)
                }
            }
        }
        return s to out
    }

    private val WeatherKind.rainy get() = this == WeatherKind.RAIN || this == WeatherKind.STORM

    private fun musicOn(inputs: PetInputs) = (settings.manualMusic || inputs.playback == Playback.PLAYING) && !settings.quiet

    private fun codingOn(s: PetState, inputs: PetInputs) = s.focusSince != null || inputs.coding

    private fun slotOf(now: Instant): Long = Math.floorDiv(now.epochSecond, settings.idleEvery.seconds.coerceAtLeast(1))

    /** Weighted idle choice for this slot, with per-activity cooldowns. Roughly half the slots stay calm. */
    private fun pickIdle(s: PetState, inputs: PetInputs, now: Instant, slot: Long): String? {
        val r = hash(slot)
        if (r % 100 < 45) return null
        val part = dayPart(now)
        val weekend = weekend(now)
        val clear = inputs.weather == WeatherKind.CLEAR
        val pool = buildList {
            add("walk" to 4); add("hop" to 3); add("explore" to 3); add("curious_look" to 1)
            if (part == DayPart.MORNING) {
                add("stretch" to 3); add("yawn" to 2); add("brush_teeth" to 2); add("breakfast" to 2); add("water_plants" to 2)
            }
            if (weekend && part == DayPart.DAY) { add("weekend_reading" to 3); if (clear) add("sunbathing" to 3) }
            if (part == DayPart.EVENING && clear) add("stargazing" to 2)
            if (hearts(s, now) >= 2.75f) add("milestone" to 1)
        }.filter { (id, _) -> ready(s, "idle:$id", IDLE_COOLDOWN, now) }
        if (pool.isEmpty()) return null
        var x = ((r ushr 8) % pool.sumOf { it.second }).toInt()
        for ((id, wgt) in pool) { if (x < wgt) return id; x -= wgt }
        return pool.last().first
    }

    // ---- baseline -------------------------------------------------------------------------------

    private fun baseline(s: PetState, inputs: PetInputs, now: Instant): Base {
        val part = dayPart(now)
        val idle = s.lastDirect?.let { Duration.between(it, now) }?.takeUnless { it.isNegative }
        val recentlyWoken = idle != null && idle < settings.sleepAfterInactivity
        if (!recentlyWoken && (settings.forcedSleep || part == DayPart.NIGHT)) {
            val clip = if (settings.forcedSleep || inputs.weather == WeatherKind.SNOW) "blanket_nap" else "night_sleep"
            return Base(Mood.ASLEEP, Activity.SLEEP, clip)
        }
        if (musicOn(inputs)) {
            val (clip, next) = variant(MUSIC_LOOPS, s.musicSince ?: now, now, MUSIC_VARIANT)
            return Base(Mood.CHILL, Activity.GROOVE, clip, next)
        }
        if (codingOn(s, inputs)) {
            val (clip, next) = variant(CODING_LOOPS, s.codingSince ?: s.focusSince ?: now, now, CODING_VARIANT)
            return Base(Mood.FOCUSED, Activity.FOCUS, clip, next)
        }
        if (part == DayPart.NIGHT) return Base(Mood.SLEEPY, Activity.IDLE, "breathe_slow")
        when (inputs.weather) {
            WeatherKind.RAIN, WeatherKind.STORM -> return Base(Mood.NEUTRAL, Activity.WEATHER, "umbrella_walk")
            WeatherKind.WINDY, WeatherKind.SNOW -> return Base(Mood.NEUTRAL, Activity.WEATHER, "windy_scarf")
            else -> Unit
        }
        if (part == DayPart.DAY && idle != null && idle >= settings.napAfterInactivity)
            return Base(Mood.SLEEPY, Activity.SLEEP, "power_nap")
        val capped = listOf(inputs.current, inputs.weekly).any {
            it.quality == DataQuality.FRESH && (it.capConfirmed || (it.usedPct ?: 0) >= 100)
        }
        val next = Instant.ofEpochSecond((slotOf(now) + 1) * settings.idleEvery.seconds)
        if (part == DayPart.EVENING || capped || (idle != null && idle >= settings.chillAfterInactivity))
            return Base(Mood.CHILL, Activity.IDLE, "relax", next)
        val h = hearts(s, now)
        val mood = when {
            h < 0.5f -> Mood.SAD
            h < 1.5f -> Mood.MISSING
            h >= 2.75f && weekend(now) -> Mood.HAPPY
            else -> Mood.NEUTRAL
        }
        return Base(mood, Activity.IDLE, "idle_breathe", next)
    }

    /** A loop variant chosen per time slot since the session began, and when the next one starts. */
    private fun variant(pool: List<String>, since: Instant, now: Instant, every: Duration): Pair<String, Instant> {
        val elapsed = maxOf(Duration.between(since, now).seconds, 0L)
        val n = elapsed / every.seconds
        // The first slot is always the signature loop.
        val clip = if (n == 0L) pool.first() else pool[(hash(since.epochSecond + n) % pool.size).toInt()]
        return clip to since.plusSeconds((n + 1) * every.seconds)
    }

    private fun plan(s: PetState, inputs: PetInputs, now: Instant): RenderPlan {
        val base = baseline(s, inputs, now)
        val spec = Clips.spec(base.clip)
        // Action poses carry their own palette; mood poses show the baseline mood.
        val mood = if (spec.symbol != null && spec.mood != null) spec.mood else base.mood
        val common = RenderPlan(mood, base.activity, base.clip, settings.reduceMotion, dayPart(now), weekend(now),
            refreshAt = base.refreshAt, hearts = hearts(s, now))
        val a = s.active ?: return common
        return common.copy(mood = a.mood, clip = a.clip, clipStartedAt = a.startedAt, refreshAt = a.expiresAt)
    }

    companion object {
        val TAP_DEBOUNCE: Duration = Duration.ofMillis(400)
        val BURST_WINDOW: Duration = Duration.ofSeconds(2)
        const val BURST_TAPS = 5
        val IDLE_COOLDOWN: Duration = Duration.ofMinutes(10)
        val MUSIC_VARIANT: Duration = Duration.ofSeconds(24)
        val CODING_VARIANT: Duration = Duration.ofSeconds(40)
        val MUSIC_LOOPS = listOf("groove", "head_bob", "groove", "air_guitar", "singing", "chill_beats")
        val CODING_LOOPS = listOf("typing", "typing", "reading_docs", "thinking", "typing", "debugging")

        /** SplitMix64 finaliser: a well-mixed, stable hash for deterministic choices (non-negative). */
        fun hash(x: Long): Long {
            var z = x + -0x61c8864680b583ebL
            z = (z xor (z ushr 30)) * -0x40a7b892e31b1a47L
            z = (z xor (z ushr 27)) * -0x6b2fb644ecceee15L
            return (z xor (z ushr 31)) ushr 1
        }
    }
}
