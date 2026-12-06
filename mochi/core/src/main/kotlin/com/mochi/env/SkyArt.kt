package com.mochi.env

import com.mochi.art.Argb
import com.mochi.art.Fill
import com.mochi.art.Ink
import com.mochi.art.PathData
import com.mochi.art.Recorder
import com.mochi.engine.Oklab
import com.mochi.engine.PetEngine
import com.mochi.engine.WeatherKind
import java.time.Instant
import java.time.ZoneId
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * What the sky looks like right now. With a location, sun and moon come from [Solar] and [Lunar];
 * without one, the sky follows the local clock and draws no sun or moon (no astronomy claims).
 */
data class SkyState(
    /** Sun elevation in degrees; estimated from the clock when [located] is false. */
    val sunElevation: Double,
    val sunAzimuth: Double?,
    val moon: MoonState,
    val weather: WeatherKind,
    val located: Boolean,
    val southern: Boolean = false,
) {
    val night: Boolean get() = sunElevation < -6
    val twilight: Boolean get() = sunElevation in -6.0..6.0

    companion object {
        fun at(t: Instant, zone: ZoneId, where: GeoPoint?, weather: WeatherKind): SkyState {
            if (where != null) {
                val sun = Solar.position(t, where)
                return SkyState(sun.elevation, sun.azimuth, Lunar.state(t, where), weather, true, where.lat < 0)
            }
            // Clock sky: a smooth day curve peaking at 13:00, below the horizon from ~19:00 to ~07:00.
            val h = t.atZone(zone).let { it.hour + it.minute / 60.0 }
            val e = 50 * cos((h - 13) / 24 * 2 * PI) - 8
            return SkyState(e, null, Lunar.state(t, null), weather, false)
        }
    }
}

/** The environment layers behind Mochi (spec §14): sky, sun, moon, stars, two cloud layers, rain, fog, snow. */
object SkyArt {
    private const val SUN = 0xFFFFD27A.toInt()
    private const val SUN_GLOW = 0xFFFFE7B0.toInt()
    private const val MOON = 0xFFF4F1E6.toInt()
    private const val MOON_DARK = 0xFF8C93B5.toInt()
    private const val STAR = 0xFFFFF8E7.toInt()
    private const val RAIN = 0xFF9FB8D6.toInt()
    private const val WHITE = 0xFFFFFFFF.toInt()
    private const val GREY = 0xFF9AA3AE.toInt()

    /** Top and bottom sky colours for a sun elevation. */
    fun skyColours(e: Double, weather: WeatherKind): IntArray {
        val night = intArrayOf(0xFF1C2546.toInt(), 0xFF34406B.toInt())
        val dusk = intArrayOf(0xFF4A4C86.toInt(), 0xFFEFA987.toInt())
        val golden = intArrayOf(0xFF86B6E6.toInt(), 0xFFFFD6A8.toInt())
        val day = intArrayOf(0xFF8CC3EE.toInt(), 0xFFDDF0FC.toInt())
        fun mix(a: IntArray, b: IntArray, k: Double) = intArrayOf(Oklab.mix(a[0], b[0], k.toFloat()), Oklab.mix(a[1], b[1], k.toFloat()))
        val c = when {
            e < -12 -> night
            e < -4 -> mix(night, dusk, (e + 12) / 8)
            e < 2 -> mix(dusk, golden, (e + 4) / 6)
            e < 12 -> mix(golden, day, (e - 2) / 10)
            else -> day
        }
        val overcast = when (weather) {
            WeatherKind.CLOUDY, WeatherKind.FOG -> 0.35f
            WeatherKind.RAIN, WeatherKind.SNOW -> 0.5f
            WeatherKind.STORM -> 0.65f
            else -> 0f
        }
        return if (overcast == 0f) c else intArrayOf(Oklab.mix(c[0], Oklab.mix(GREY, c[0], 0.3f), overcast),
            Oklab.mix(c[1], Oklab.mix(GREY, c[1], 0.4f), overcast))
    }

    /**
     * Draw the sky into a `w × h` rounded panel. `horizon` is the y where the sky meets the ground
     * (usually the platform), `dim` (0…1) darkens it for the dark theme, `time` (seconds) drifts
     * clouds and precipitation in the app; widgets pass a fixed value.
     */
    fun draw(rec: Recorder, w: Float, h: Float, sky: SkyState, horizon: Float = h, radius: Float = 0f,
             dim: Float = 0f, time: Float = 0f, rich: Boolean = true) {
        val (top, bottom) = skyColours(sky.sunElevation, sky.weather).map { darken(it, dim) }
        val panel = if (radius > 0f) PathData.roundRect(0f, 0f, w, h, radius) else PathData.rect(0f, 0f, w, h)
        rec.draw(panel, Ink(Fill.Linear(0f, 0f, 0f, horizon, intArrayOf(top, bottom), floatArrayOf(0f, 1f))))
        val sizeRef = minOf(w, h)
        val clear = sky.weather in setOf(WeatherKind.CLEAR, WeatherKind.WINDY, WeatherKind.UNKNOWN)

        // Stars fade in through twilight; clouds and precipitation hide most of them.
        val starAlpha = (((-sky.sunElevation) - 4) / 8).coerceIn(0.0, 1.0).toFloat() * (if (clear) 1f else 0.25f) * (1 - dim * 0.3f)
        if (starAlpha > 0.02f) {
            val n = if (rich) 26 else 12
            for (i in 0 until n) {
                val r = PetEngine.hash(i * 7919L + 17)
                val x = (r % 10_000) / 10_000f * w
                val y = ((r / 10_000) % 10_000) / 10_000f * horizon * 0.8f
                val tw = if (rich) 0.65f + 0.35f * sin(time * (0.8f + i % 5 * 0.3f) + i).toFloat() else 1f
                val s = sizeRef * (0.006f + (r % 7) * 0.0012f)
                rec.draw(PathData.circle(x, y, s), Ink.solid(STAR, starAlpha * tw))
            }
        }

        fun place(az: Double?, elev: Double): Pair<Float, Float>? {
            if (az == null || elev < -2) return null
            // East on the left, west on the right (mirrored south of the equator, where the sun arcs north).
            val a = if (sky.southern) 360 - az else az
            val x = (((a - 60) / 240).coerceIn(0.0, 1.0) * w * 0.84 + w * 0.08).toFloat()
            val y = (horizon - (elev / 70).coerceIn(-0.05, 1.0) * horizon * 0.82).toFloat()
            return x to y
        }

        // Sun with a soft ambient glow.
        place(sky.sunAzimuth, sky.sunElevation)?.let { (x, y) ->
            val r = sizeRef * 0.09f
            val veil = if (clear) 1f else 0.35f
            rec.draw(PathData.circle(x, y, r * 3.2f), Ink(Fill.Radial(x, y, r * 3.2f,
                intArrayOf(Argb.withAlpha(SUN_GLOW, 0.45f * veil), Argb.withAlpha(SUN_GLOW, 0f)), floatArrayOf(0f, 1f))))
            rec.draw(PathData.circle(x, y, r), Ink.solid(darken(SUN, dim * 0.5f), veil))
        }

        // Moon, drawn in its real phase, only while above the horizon.
        val moon = sky.moon
        if (sky.located && moon.visible) place(moon.azimuth, moon.altitude ?: -90.0)?.let { (x, y) ->
            val r = sizeRef * 0.085f
            val veil = (if (clear) 1f else 0.4f) * if (sky.sunElevation > 0) 0.55f else 1f
            rec.draw(PathData.circle(x, y, r * 2.6f), Ink(Fill.Radial(x, y, r * 2.6f,
                intArrayOf(Argb.withAlpha(MOON, 0.18f * veil * moon.illumination.toFloat()), Argb.withAlpha(MOON, 0f)), floatArrayOf(0f, 1f))))
            rec.draw(PathData.circle(x, y, r), Ink.solid(MOON_DARK, 0.35f * veil))
            rec.draw(moonLit(x, y, r, moon.age, sky.southern), Ink.solid(MOON, veil))
        }

        // Two cloud layers: a far, slow, paler one and a nearer one.
        val clouds = when (sky.weather) {
            WeatherKind.CLEAR, WeatherKind.UNKNOWN -> 1
            WeatherKind.WINDY -> 2
            WeatherKind.FOG -> 2
            WeatherKind.CLOUDY -> 4
            WeatherKind.RAIN, WeatherKind.SNOW, WeatherKind.STORM -> 5
        }
        val speed = if (sky.weather == WeatherKind.WINDY) 3f else 1f
        for (layer in 0..1) {
            val count = if (layer == 0) (clouds + 1) / 2 else clouds / 2
            val tint = Oklab.mix(if (layer == 0) top else bottom, darken(if (sky.weather == WeatherKind.STORM) GREY else WHITE, dim),
                if (layer == 0) 0.55f else 0.8f)
            for (i in 0 until count) {
                val r = PetEngine.hash(layer * 101L + i * 31 + 5)
                val cw = w * (0.22f + (r % 100) / 100f * 0.16f) * (if (layer == 0) 0.85f else 1f)
                // Clouds stay inside the panel and drift slowly back and forth (no pop at a wrap-around).
                val span = (w - cw * 1.08f).coerceAtLeast(1f)
                val phase = ((r / 100) % 1000) / 1000f + time * speed * (if (layer == 0) 0.004f else 0.009f) * sizeRef / span
                val tri = 1f - abs((phase % 2f) - 1f)
                val x = cw * 0.02f + tri * span
                val y = horizon * (if (layer == 0) 0.18f else 0.34f) + ((r / 100_000) % 100) / 100f * horizon * 0.16f
                rec.draw(cloud(x, y, cw), Ink.solid(tint, if (layer == 0) 0.75f else 0.92f))
            }
        }

        if (!rich) return
        when (sky.weather) {
            WeatherKind.RAIN, WeatherKind.STORM -> {
                val n = if (sky.weather == WeatherKind.STORM) 34 else 22
                for (i in 0 until n) {
                    val r = PetEngine.hash(i * 13L + 3)
                    val x0 = (r % 1000) / 1000f * w
                    val y0 = ((((r / 1000) % 1000) / 1000f * horizon + time * sizeRef * 0.6f) % horizon)
                    val len = sizeRef * 0.06f
                    rec.draw(PathData().moveTo(x0, y0).lineTo(x0 - len * 0.3f, y0 + len),
                        Ink.line(darken(RAIN, dim * 0.4f), sizeRef * 0.008f, 0.55f))
                }
            }
            WeatherKind.SNOW -> for (i in 0 until 26) {
                val r = PetEngine.hash(i * 17L + 9)
                val x = ((r % 1000) / 1000f * w + sin(time * 0.7f + i).toFloat() * sizeRef * 0.02f)
                val y = (((r / 1000) % 1000) / 1000f * horizon + time * sizeRef * 0.06f) % horizon
                rec.draw(PathData.circle(x, y, sizeRef * (0.008f + (r % 3) * 0.003f)), Ink.solid(WHITE, 0.85f))
            }
            WeatherKind.FOG -> for (i in 0..2) {
                val y = horizon * (0.45f + i * 0.17f)
                rec.draw(PathData.roundRect(-w * 0.1f + sin(time * 0.2f + i).toFloat() * w * 0.04f, y, w * 1.1f, y + horizon * 0.09f, horizon * 0.045f),
                    Ink.solid(darken(WHITE, dim), 0.32f))
            }
            WeatherKind.WINDY -> for (i in 0..2) {
                val y = horizon * (0.3f + i * 0.2f)
                val x = ((time * sizeRef * 0.15f + i * w * 0.37f) % (w * 1.3f)) - w * 0.15f
                rec.draw(PathData().moveTo(x, y).quadTo(x + w * 0.08f, y - sizeRef * 0.02f, x + w * 0.16f, y),
                    Ink.line(darken(WHITE, dim), sizeRef * 0.01f, 0.5f))
            }
            else -> Unit
        }
    }

    private fun darken(c: Int, dim: Float) = if (dim <= 0f) c else Oklab.mix(c, 0xFF101320.toInt(), dim * 0.55f)

    /** A soft cumulus: flat base, three bumps. */
    fun cloud(x: Float, y: Float, w: Float): PathData {
        val h = w * 0.42f
        val b = y + h * 0.5f
        return PathData().moveTo(x + w * 0.12f, b)
            .cubicTo(x - w * 0.02f, b, x - w * 0.02f, y + h * 0.05f, x + w * 0.2f, y + h * 0.08f)
            .cubicTo(x + w * 0.22f, y - h * 0.45f, x + w * 0.52f, y - h * 0.55f, x + w * 0.6f, y - h * 0.1f)
            .cubicTo(x + w * 0.72f, y - h * 0.35f, x + w * 1.02f, y - h * 0.1f, x + w * 0.9f, y + h * 0.15f)
            .cubicTo(x + w * 1.05f, y + h * 0.2f, x + w * 1.05f, b, x + w * 0.88f, b)
            .close()
    }

    /**
     * The lit part of the Moon for an elongation `age` (0 new … 180 full … 360 new): the bright limb is a
     * semicircle and the terminator a half-ellipse whose width follows cos(age). Waxing is lit on the
     * right in the northern hemisphere and on the left in the southern.
     */
    fun moonLit(cx: Float, cy: Float, r: Float, age: Double, southern: Boolean = false): PathData {
        val k = 0.5523f
        val waxing = age < 180
        val rightLit = waxing != southern
        val s = if (rightLit) 1f else -1f
        // Terminator x-radius: +r at new (coincides with the limb), 0 at quarter, −r at full.
        val tx = (r * cos(age * PI / 180)).toFloat() * s
        return PathData().moveTo(cx, cy - r)
            .cubicTo(cx + s * r * k, cy - r, cx + s * r, cy - r * k, cx + s * r, cy)
            .cubicTo(cx + s * r, cy + r * k, cx + s * r * k, cy + r, cx, cy + r)
            .cubicTo(cx + tx * k, cy + r, cx + tx, cy + r * k, cx + tx, cy)
            .cubicTo(cx + tx, cy - r * k, cx + tx * k, cy - r, cx, cy - r)
            .close()
    }

    /** Lit area fraction of [moonLit], for tests: matches (1 − cos age) / 2. */
    fun litFraction(age: Double): Double = (1 - cos(age * PI / 180)) / 2
}
