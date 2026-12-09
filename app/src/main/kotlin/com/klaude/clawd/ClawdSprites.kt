package com.klaude.clawd

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.mochi.engine.Activity
import com.mochi.engine.PetEngine
import com.mochi.engine.RenderPlan
import org.json.JSONObject

/**
 * Clawd's sprites: horizontal strips of 128×128 pixel-art frames in assets/clawd, made by
 * tools/clawd/make_sprites.py from ClawdMoji (MIT). The behaviour engine still decides what Clawd does
 * (asleep while usage is still, roaming while it rises, reactions, weather); this maps each of its clips to
 * a sprite.
 */
internal object ClawdSprites {
    class Sprite(val name: String, val frames: Int, val size: Int, val ms: IntArray, val ground: Int) {
        val cycle = ms.sum().coerceAtLeast(1)

        /** The frame shown [elapsed] ms into the sprite; it loops. */
        fun frameAt(elapsed: Long): Int {
            var t = (elapsed % cycle).toInt()
            for (i in ms.indices) { if (t < ms[i]) return i; t -= ms[i] }
            return frames - 1
        }
    }

    private var meta: Map<String, Sprite>? = null
    private val strips = object : LinkedHashMap<String, Bitmap>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Bitmap>) = size > 6
    }

    fun sprite(context: Context, name: String): Sprite = synchronized(this) {
        val all = meta ?: load(context).also { meta = it }
        all[name] ?: all.getValue("idle")
    }

    private fun load(context: Context): Map<String, Sprite> {
        val j = JSONObject(context.assets.open("clawd/sprites.json").bufferedReader().use { it.readText() })
        return j.keys().asSequence().associateWith { k ->
            val o = j.getJSONObject(k)
            val ms = o.getJSONArray("ms")
            Sprite(k, o.getInt("frames"), o.getInt("size"), IntArray(ms.length()) { ms.getInt(it) }, o.getInt("ground"))
        }
    }

    /** The strip for [sprite]; a few recent strips stay decoded. */
    fun strip(context: Context, sprite: Sprite): Bitmap = synchronized(this) {
        strips[sprite.name]?.takeIf { !it.isRecycled } ?: context.assets.open("clawd/${sprite.name}.png").use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inScaled = false; inPreferredConfig = Bitmap.Config.ARGB_8888 })!!
        }.also { strips[sprite.name] = it }
    }

    /** ClawdMoji's animations offered as buttons in the app, with their button names. */
    val MOVES = listOf(
        "love" to "Love", "dealwithit" to "Deal with it", "mariachi" to "Mariachi", "surf" to "Surf",
        "cakeaboo" to "Cake", "birthday" to "Birthday", "detective" to "Detective", "bugcatcher" to "Bug catcher",
        "clown" to "Clown", "sushi" to "Sushi", "corkhat" to "Cork hat", "robinhood" to "Robin Hood",
        "santa" to "Santa", "barbie" to "Barbie", "unclesam" to "Uncle Sam", "rain" to "Rain",
        "fire" to "On fire", "mad" to "Mad", "melting" to "Melting", "notclawd" to "Not Clawd",
    )

    /** Fun reactions for a tap, one picked per tap. */
    private val TAPS = listOf("dealwithit", "love", "notclawd", "clown", "happy", "detective", "corkhat", "robinhood")

    /**
     * While Claude is in use Clawd roams; at about half of his stops (one every 8 s) he pulls a random
     * ClawdMoji move instead of the plain roaming pose. The pick is stable for the stop, so the app and the
     * widget agree, and reactions (taps, hugs) are never replaced.
     */
    fun roamingMove(plan: RenderPlan): String? {
        if (plan.activity != Activity.ROAM || !plan.using || plan.clip !in ROAMING) return null
        val stop = plan.clipStartedAt?.epochSecond ?: return null
        val r = PetEngine.hash(stop xor 0x6D6F766573L)
        return if (r % 2L == 0L) MOVES[((r ushr 8) % MOVES.size).toInt()].first else null
    }

    private val ROAMING = PetEngine.ROAM_CLIPS.toSet() + setOf("umbrella_walk", "windy_scarf")

    /** Which sprite plays for the engine's clip. */
    fun nameFor(plan: RenderPlan): String = roamingMove(plan) ?: when (plan.clip) {
        "walk", "explore" -> "walk"
        "hop", "happy_jump", "surprised" -> "hop"
        "curious_look", "typing", "open_laptop", "close_laptop", "thinking" -> "look"
        "reading_docs", "debugging" -> "detective"
        "task_error" -> "melting"
        "playful_annoyance" -> "mad"
        "limit_warning" -> "fire"
        "sad_to_happy", "happy_bounce", "wake_up", "stretch", "yawn", "brush_teeth" -> "happy"
        "wave", "welcome_back" -> "wave"
        "hug", "tickled" -> "love"
        "peekaboo" -> "notclawd"
        "tap_react" -> TAPS[((plan.clipStartedAt?.epochSecond ?: 0L) % TAPS.size).toInt()]
        "milestone", "quota_reset", "confetti" -> "cakeaboo"
        "coke_sip", "coke_raise" -> "birthday"
        "coffee_sip", "late_coffee" -> "corkhat"
        "breakfast" -> "sushi"
        "water_plants" -> "bugcatcher"
        "headphones_on", "groove", "head_bob", "air_guitar", "singing", "dance_spin", "headphones_off" -> "mariachi"
        "chill_beats", "sunbathing" -> "surf"
        "umbrella_open", "umbrella_walk", "puddle_jump" -> "rain"
        "windy_scarf", "wind_react" -> "unclesam"
        "night_sleep", "power_nap", "breathe_slow", "stargazing", "relax" -> "sleep"
        "blanket_nap" -> "santa"
        else -> "idle"
    }

    /** A sprite frame that reads well as a still (the widget shows one pose per update). */
    fun stillFrame(sprite: Sprite): Int = when (sprite.name) {
        "idle", "walk", "look" -> 0
        else -> sprite.frames / 2
    }
}
