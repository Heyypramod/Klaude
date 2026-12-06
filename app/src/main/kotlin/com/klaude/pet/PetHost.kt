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
 * Connects Mochi's pure engine to the app: settings from preferences, inputs from the selected
 * provider's real usage, the music listener and the cached weather; state persisted in PetStore.
 * One lock serialises the widget, the app and the music listener.
 */
internal object PetHost {
    private val lock = Any()

    /** How fast hearts fade while the user is away (spec §8.2; Normal is the spec's table). */
    enum class Fade(val label: String, val stepHours: Long, val summary: String) {
        OFF("Off", 12, "Hearts stay where they are."),
        GENTLE("Gentle", 24, "Half a heart per 24 waking hours away. Sleep hours do not count."),
        NORMAL("Normal", 12, "Half a heart per 12 waking hours away. Sleep hours do not count."),
    }

    fun fade(context: Context): Fade {
        val p = Prefs.of(context)
        p.getString("heartsFade", null)?.let { n -> runCatching { Fade.valueOf(n) }.getOrNull()?.let { return it } }
        return if (p.getBoolean("decay", true)) Fade.NORMAL else Fade.OFF
    }

    fun settings(context: Context): PetSettings {
        val p = Prefs.of(context)
        fun hour(key: String, default: Int) = p.getInt(key, default).coerceIn(0, 23)
        return PetSettings(
            quiet = p.getBoolean("quiet", false),
            reduceMotion = p.getBoolean("reducedMotion", false) || !p.getBoolean("animation", true),
            manualMusic = p.getBoolean("music", false),
            happiness = HappinessConfig(
                decayEnabled = fade(context) != Fade.OFF,
                stepHours = fade(context).stepHours,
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
