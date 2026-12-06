package com.mochi.engine

/**
 * A body palette: the four radial stops of the Figma body-volume gradient
 * (highlight 0.00, light 0.39, base 0.73, shade 1.00) plus the face ink drawn over it.
 */
data class Palette(val highlight: Int, val light: Int, val base: Int, val shade: Int, val ink: Int = INK) {
    val stops: IntArray get() = intArrayOf(highlight, light, base, shade)

    fun mix(other: Palette, t: Float): Palette = Palette(
        Oklab.mix(highlight, other.highlight, t),
        Oklab.mix(light, other.light, t),
        Oklab.mix(base, other.base, t),
        Oklab.mix(shade, other.shade, t),
        Oklab.mix(ink, other.ink, t),
    )
}

/** Face ink from the Figma file (#382A29, dark brown). */
const val INK = 0xFF382A29.toInt()

/** Gradient stop positions of the Figma body-volume fill. */
val BODY_STOPS = floatArrayOf(0f, 0.39f, 0.73f, 1f)

/**
 * The 16 emotional states with their exact Figma body palettes (Mochi / Mood, node 2:10).
 * Spec §07 colour directions: neutral warm orange, happy golden orange, loved peach-pink, excited
 * bright apricot, focused rich amber, chill muted peach, shy soft pink, sleepy lavender, asleep soft
 * purple, missing grey-lavender, sad powder blue, grumpy coral, celebrate golden yellow-orange.
 * Every palette keeps four stops, so a mood change never flattens the 2.5D material.
 */
enum class Mood(hi: Long, light: Long, base: Long, shade: Long) {
    NEUTRAL(0xFFFFE6B9, 0xFFFFBA78, 0xFFF49652, 0xFFCA7244),
    HAPPY(0xFFFFF0C6, 0xFFFFC17B, 0xFFF6A049, 0xFFD2803E),
    LOVED(0xFFFFE1CE, 0xFFFFAF96, 0xFFED8D7D, 0xFFCA6A66),
    EXCITED(0xFFFFF1CA, 0xFFFFB76B, 0xFFFA9148, 0xFFD2743D),
    CURIOUS(0xFFFFE5B8, 0xFFFFBC78, 0xFFF5A05B, 0xFFC87B47),
    FOCUSED(0xFFFFE1B8, 0xFFFFB775, 0xFFE99557, 0xFFBC7047),
    CHILL(0xFFFFE7C7, 0xFFF8B890, 0xFFD78B68, 0xFFB47560),
    SHY(0xFFFFE8E5, 0xFFF9BCD0, 0xFFDA91AB, 0xFFB97696),
    SLEEPY(0xFFEDE7FF, 0xFFBFB4E1, 0xFFA295C7, 0xFF7E739F),
    ASLEEP(0xFFE1DBFF, 0xFFB1A4D9, 0xFF9382C0, 0xFF6A5C9B),
    MISSING(0xFFF1F0F6, 0xFFC5C4D5, 0xFFAAA9C2, 0xFF80819F),
    SAD(0xFFE7F4FC, 0xFFAFCCDF, 0xFF85A8C3, 0xFF64849F),
    SURPRISED(0xFFFFE6C7, 0xFFFFB979, 0xFFF6A061, 0xFFCC7848),
    CONCERNED(0xFFFFE8CA, 0xFFF9BD83, 0xFFE9A063, 0xFFC47E53),
    GRUMPY(0xFFFFE3CD, 0xFFF9A68B, 0xFFE78570, 0xFFBE6057),
    CELEBRATE(0xFFFFF0C8, 0xFFFFC078, 0xFFF79442, 0xFFD17A3D);

    /** What Mochi wears in this mood. */
    val palette = Palette(hi.toInt(), light.toInt(), base.toInt(), shade.toInt())

    /** Cool moods (lilac, grey, blue) get a cooler reflected light. */
    val cool: Boolean get() = this in setOf(SLEEPY, ASLEEP, MISSING, SAD)

    companion object {
        /** The mood whose palette matches these gradient stops exactly, if any. */
        fun ofStops(colors: IntArray): Mood? = entries.firstOrNull { it.palette.stops.contentEquals(colors) }

        /** Spec §5.3 reference identity values: highlight, primary orange, shadow. */
        val IDENTITY: Palette = NEUTRAL.palette
    }
}

/** Perceptual colour interpolation (OKLab), clamped so no stop overshoots. */
object Oklab {
    fun mix(a: Int, b: Int, t: Float): Int {
        val k = t.coerceIn(0f, 1f)
        if (k == 0f) return a
        if (k == 1f) return b
        val la = toLab(a)
        val lb = toLab(b)
        val alpha = ((a ushr 24) + ((b ushr 24) - (a ushr 24)) * k).toInt()
        return fromLab(
            la[0] + (lb[0] - la[0]) * k,
            la[1] + (lb[1] - la[1]) * k,
            la[2] + (lb[2] - la[2]) * k,
            alpha,
        )
    }

    private fun toLinear(c: Int): Double {
        val s = c / 255.0
        return if (s <= 0.04045) s / 12.92 else Math.pow((s + 0.055) / 1.055, 2.4)
    }

    private fun toSrgb(l: Double): Int {
        val v = l.coerceIn(0.0, 1.0)
        val s = if (v <= 0.0031308) v * 12.92 else 1.055 * Math.pow(v, 1 / 2.4) - 0.055
        return Math.round(s * 255).toInt().coerceIn(0, 255)
    }

    fun toLab(argb: Int): DoubleArray {
        val r = toLinear(argb shr 16 and 0xFF)
        val g = toLinear(argb shr 8 and 0xFF)
        val b = toLinear(argb and 0xFF)
        val l = Math.cbrt(0.4122214708 * r + 0.5363325363 * g + 0.0514459929 * b)
        val m = Math.cbrt(0.2119034982 * r + 0.6806995451 * g + 0.1073969566 * b)
        val s = Math.cbrt(0.0883024619 * r + 0.2817188376 * g + 0.6299787005 * b)
        return doubleArrayOf(
            0.2104542553 * l + 0.7936177850 * m - 0.0040720468 * s,
            1.9779984951 * l - 2.4285922050 * m + 0.4505937099 * s,
            0.0259040371 * l + 0.7827717662 * m - 0.8086757660 * s,
        )
    }

    private fun fromLab(lightness: Double, a: Double, b: Double, alpha: Int): Int {
        val l = (lightness + 0.3963377774 * a + 0.2158037573 * b).let { it * it * it }
        val m = (lightness - 0.1055613458 * a - 0.0638541728 * b).let { it * it * it }
        val s = (lightness - 0.0894841775 * a - 1.2914855480 * b).let { it * it * it }
        val r = toSrgb(4.0767416621 * l - 3.3077115913 * m + 0.2309699292 * s)
        val g = toSrgb(-1.2684380046 * l + 2.6097574011 * m - 0.3413193965 * s)
        val bl = toSrgb(-0.0041960863 * l - 0.7034186147 * m + 1.7076147010 * s)
        return (alpha.coerceIn(0, 255) shl 24) or (r shl 16) or (g shl 8) or bl
    }
}
