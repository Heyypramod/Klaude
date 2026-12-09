package com.mochi.art

/**
 * Keyframe motion for Mochi's independent layers (spec §06, §10).
 *
 * Channels are in artboard units (the Figma artboard, 180×160 or 220×180) and degrees.
 * Body scale is applied about the ground contact point, so squash never lifts Mochi off the
 * platform; the contact shadow is derived from the body channels and lift.
 */
enum class Ch(val rest: Float) {
    /** Body squash and stretch (about the ground contact), translation and lean. */
    SX(1f), SY(1f), DX(0f), DY(0f), ROT(0f),
    /** Face offset over the body (parallax), and eye look offset. */
    FACE_DX(0f), FACE_DY(0f), LOOK(0f),
    /** Eye openness 0…1 (1 = drawn as designed). */
    EYE(1f),
    /** Mouth openness multiplier (vertical scale about the mouth centre). */
    MOUTH(1f),
    /** Limb rotation about the shoulder, degrees, and hand offsets. */
    ARM_L(0f), ARM_R(0f), HAND_L(0f), HAND_R(0f),
    /** Prop group offset, rotation and scale (about the prop group centre). */
    PROP_DX(0f), PROP_DY(0f), PROP_ROT(0f), PROP_SCALE(1f),
    /** Effect presence 0…1 (hearts, notes, sparkles, steam, Z's) and their rise. */
    FX(1f), FX_RISE(0f),
}

enum class Ease {
    LINEAR, IN, OUT, IN_OUT,
    /** Overshoots the target by ~10% then settles: for landings and arrivals. */
    BACK,
    /** Holds the previous value then jumps: for instant reactions. */
    STEP;

    fun apply(x: Float): Float = when (this) {
        LINEAR -> x
        IN -> x * x * x
        OUT -> 1 - (1 - x) * (1 - x) * (1 - x)
        IN_OUT -> if (x < 0.5f) 4 * x * x * x else 1 - (-2 * x + 2).let { it * it * it } / 2
        BACK -> { val c1 = 1.70158f; val c3 = c1 + 1; 1 + c3 * (x - 1).let { it * it * it } + c1 * (x - 1) * (x - 1) }
        STEP -> if (x < 1f) 0f else 1f
    }
}

/** One key: value at normalised time `t`, reached from the previous key with `ease`. */
data class K(val t: Float, val v: Float, val ease: Ease = Ease.IN_OUT)

class Track(val keys: List<K>) {
    init {
        require(keys.isNotEmpty())
        require(keys.zipWithNext().all { (a, b) -> b.t >= a.t }) { "Keys must be time-ordered" }
    }

    fun sample(t: Float): Float {
        if (t <= keys.first().t) return keys.first().v
        if (t >= keys.last().t) return keys.last().v
        val i = keys.indexOfLast { it.t <= t }
        val a = keys[i]; val b = keys[i + 1]
        if (b.t == a.t) return b.v
        val k = b.ease.apply((t - a.t) / (b.t - a.t))
        return a.v + (b.v - a.v) * k
    }
}

/** A sampled pose: one value per channel. */
class Pose(private val values: FloatArray) {
    operator fun get(c: Ch) = values[c.ordinal]
    companion object {
        val REST = Pose(FloatArray(Ch.entries.size) { Ch.entries[it].rest })
    }
}

class Motion(val tracks: Map<Ch, Track>, val keyMoment: Float, val loop: Boolean) {
    fun sample(t: Float): Pose = Pose(FloatArray(Ch.entries.size) { i ->
        val c = Ch.entries[i]
        tracks[c]?.sample(t) ?: c.rest
    })
}

class MotionBuilder(private val loop: Boolean) {
    private val tracks = LinkedHashMap<Ch, List<K>>()
    var keyMoment = 0f

    /** Keys for one channel as (time, value) pairs, all eased with `ease`. */
    fun ch(c: Ch, vararg pts: Pair<Float, Float>, ease: Ease = Ease.IN_OUT) {
        tracks[c] = pts.map { K(it.first, it.second, ease) }
    }

    /** Keys with an explicit ease per key. */
    fun keys(c: Ch, vararg k: K) { tracks[c] = k.toList() }

    /** Append one key to a channel (keys may be added in any order; they are sorted on build). */
    fun at(c: Ch, t: Float, v: Float, ease: Ease = Ease.IN_OUT) {
        tracks[c] = ((tracks[c] ?: emptyList()) + K(t, v, ease)).sortedBy { it.t }
    }

    /**
     * The spec §10.4 jump between `t0` and `t1`: compress, take-off stretch, apex, falling stretch,
     * landing compress, overshoot, settle. The contact shadow shrinks with height automatically.
     */
    fun jump(t0: Float, t1: Float, height: Float, power: Float = 1f) {
        val d = t1 - t0
        fun k(f: Float) = t0 + d * f
        val p = power.coerceIn(0.3f, 1f)
        at(Ch.SX, t0, 1f); at(Ch.SY, t0, 1f); at(Ch.DY, t0, 0f)
        at(Ch.SX, k(0.18f), 1 + 0.12f * p); at(Ch.SY, k(0.18f), 1 - 0.13f * p)                       // anticipation
        at(Ch.SX, k(0.32f), 1 - 0.09f * p, Ease.OUT); at(Ch.SY, k(0.32f), 1 + 0.12f * p, Ease.OUT)     // take-off stretch
        at(Ch.DY, k(0.18f), 0f); at(Ch.DY, k(0.32f), -height * 0.55f, Ease.OUT)
        at(Ch.SX, k(0.5f), 0.98f, Ease.OUT); at(Ch.SY, k(0.5f), 1.03f, Ease.OUT); at(Ch.DY, k(0.5f), -height, Ease.OUT)
        at(Ch.SX, k(0.68f), 1 - 0.06f * p, Ease.IN); at(Ch.SY, k(0.68f), 1 + 0.08f * p, Ease.IN)       // falling stretch
        at(Ch.DY, k(0.68f), -height * 0.4f, Ease.IN)
        at(Ch.SX, k(0.78f), 1 + 0.14f * p, Ease.IN); at(Ch.SY, k(0.78f), 1 - 0.15f * p, Ease.IN)       // landing compress
        at(Ch.DY, k(0.78f), 0f, Ease.IN)
        at(Ch.SX, k(0.9f), 0.97f, Ease.OUT); at(Ch.SY, k(0.9f), 1.04f, Ease.OUT)                       // overshoot
        at(Ch.SX, t1, 1f); at(Ch.SY, t1, 1f); at(Ch.DY, t1, 0f)                                         // settle
    }

    /**
     * A smooth periodic oscillation (loops): `cycles` whole cycles over the clip, so the
     * start and end values and velocities match exactly.
     */
    fun osc(c: Ch, amp: Float, cycles: Int = 1, phase: Float = 0f, base: Float = c.rest, samples: Int = 8) {
        val n = samples * cycles
        tracks[c] = (0..n).map { i ->
            val t = i / n.toFloat()
            K(t, base + amp * kotlin.math.sin(2 * Math.PI * (cycles * t + phase)).toFloat(), Ease.LINEAR)
        }
    }

    fun build(): Motion {
        if (loop) for ((c, k) in tracks) {
            require(k.first().t == 0f && k.last().t == 1f && kotlin.math.abs(k.first().v - k.last().v) < 1e-3f) {
                "Loop channel $c must start and end on the same value"
            }
        }
        return Motion(tracks.mapValues { Track(it.value) }, keyMoment, loop)
    }
}

fun motion(loop: Boolean = false, block: MotionBuilder.() -> Unit): Motion = MotionBuilder(loop).apply(block).build()
