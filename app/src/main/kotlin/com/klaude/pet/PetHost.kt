package com.klaude.pet

import android.content.Context
import com.klaude.Prefs
import com.klaude.Usage
import com.klaude.env.EnvStore
import com.klaude.music.MusicState
import com.klaude.usage.Freshness
import com.klaude.usage.ProviderUsage
import com.klaude.usage.QuotaPeriod
import com.mochi.android.PetStore
import com.mochi.engine.DataQuality
import com.mochi.engine.HappinessConfig
import com.mochi.engine.PetEngine
import com.mochi.engine.PetEvent
import com.mochi.engine.PetInputs
import com.mochi.engine.PetSettings
import com.mochi.engine.Quota
import com.mochi.engine.RenderPlan
import java.time.Instant
import java.time.LocalTime

/**
 * Connects the pet behaviour engine to the app: settings from preferences, inputs from the selected
 * provider's real usage, the music listener and the cached weather; state persisted in PetStore.
 * One lock serialises the widget, the app and the music listener.
 */
internal object PetHost {
    private val lock = Any()

    /**
     * Whether hearts fade. When on, one heart lasts an hour while you use Claude (a third every
     * 20 minutes) and four hours while Clawd rests (no usage, or your sleep hours).
     */
    enum class Fade(val label: String, val summary: String) {
        OFF("Off", "Hearts stay where they are."),
        ON("On", "While you use Claude, a heart lasts 1 hour (a third every 20 minutes). " +
            "While Clawd rests, or during your sleep hours, a heart lasts 4 hours."),
    }

    fun fade(context: Context): Fade {
        val p = Prefs.of(context)
        when (p.getString("heartsFade", null)) {
            "OFF" -> return Fade.OFF
            "ON", "GENTLE", "NORMAL" -> return Fade.ON
        }
        return if (p.getBoolean("decay", true)) Fade.ON else Fade.OFF
    }

    fun settings(context: Context): PetSettings {
        val p = Prefs.of(context)
        fun hour(key: String, default: Int) = p.getInt(key, default).coerceIn(0, 23)
        return PetSettings(
            quiet = p.getBoolean("quiet", false),
            reduceMotion = p.getBoolean("reducedMotion", false) || !p.getBoolean("animation", true),
            manualMusic = p.getBoolean("music", false),
            happiness = HappinessConfig(
                decayEnabled = fade(context) == Fade.ON,
                sleepStart = LocalTime.of(hour("sleepStart", 23), 0),
                sleepEnd = LocalTime.of(hour("sleepEnd", 7), 0),
            ),
        )
    }

    /** One meter as the engine sees it. The window id changes when the provider starts a new window. */
    fun quota(usage: ProviderUsage, period: QuotaPeriod): Quota {
        val snap = usage.snapshot ?: return Quota.UNAVAILABLE
        val w = snap.windows[period] ?: return Quota.UNAVAILABLE
        val id = w.resetsAt?.let { "${usage.provider.name}:${period.name}:${it.epochSecond / 600}" }
        return Quota(w.usedPercent, w.resetsAt, id, snap.syncedAt,
            if (usage.freshness == Freshness.FRESH) DataQuality.FRESH else DataQuality.STALE, capConfirmed = w.usedPercent >= 100)
    }

    fun inputs(context: Context, usage: ProviderUsage, now: Instant): PetInputs = PetInputs(
        playback = MusicState.playback(context),
        current = quota(usage, QuotaPeriod.SESSION),
        weekly = quota(usage, QuotaPeriod.WEEKLY),
        weather = EnvStore.weatherKind(context, now),
    )

    /** Feeds one event through the engine, saves the new state and returns what to draw. */
    fun send(context: Context, event: PetEvent, now: Instant = Instant.now()): RenderPlan = synchronized(lock) {
        val store = PetStore(context)
        val engine = PetEngine(settings(context))
        val result = engine.reduce(store.load(), event, inputs(context, Usage.current(context, now), now), now)
        store.save(result.state)
        result.plan
    }

    fun hearts(context: Context, now: Instant = Instant.now()): Float = synchronized(lock) {
        PetEngine(settings(context)).hearts(PetStore(context).load(), now)
    }

    fun focusing(context: Context): Boolean = synchronized(lock) { PetStore(context).load().focusSince != null }

    fun clear(context: Context) = synchronized(lock) { PetStore(context).clear() }
}
