package com.mochi.env

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.tan

private fun rad(d: Double) = d * PI / 180
private fun deg(r: Double) = r * 180 / PI
private fun norm360(d: Double) = ((d % 360) + 360) % 360

/** Julian day number (fractional) for an instant. */
fun julianDay(t: Instant): Double = t.toEpochMilli() / 86_400_000.0 + 2440587.5

/** A position on Earth, in degrees. Callers should round it; no more precision is needed for the sky. */
data class GeoPoint(val lat: Double, val lon: Double) {
    init { require(lat in -90.0..90.0 && lon in -180.0..180.0) }
    /** About 11 km precision: enough for sunrise and weather, without tracking anyone. */
    fun coarse(): GeoPoint = GeoPoint(Math.round(lat * 10) / 10.0, Math.round(lon * 10) / 10.0)
}

data class SunPosition(val elevation: Double, val azimuth: Double, val eclipticLongitude: Double)

/** Sunrise and sunset for one UTC date; null for polar day or night. */
data class SunTimes(val sunrise: Instant?, val sunset: Instant?, val solarNoon: Instant)

/**
 * The NOAA solar calculator (Meeus-based). Accurate to well under a minute for sunrise and sunset
 * between 1901 and 2099 at non-polar latitudes, which is far more than the sky drawing needs.
 */
object Solar {
    private class Core(val decl: Double, val eqTime: Double, val lambda: Double)

    private fun core(jd: Double): Core {
        val t = (jd - 2451545.0) / 36525.0
        val l0 = norm360(280.46646 + t * (36000.76983 + t * 0.0003032))
        val m = 357.52911 + t * (35999.05029 - 0.0001537 * t)
        val e = 0.016708634 - t * (0.000042037 + 0.0000001267 * t)
        val c = sin(rad(m)) * (1.914602 - t * (0.004817 + 0.000014 * t)) +
            sin(rad(2 * m)) * (0.019993 - 0.000101 * t) + sin(rad(3 * m)) * 0.000289
        val omega = 125.04 - 1934.136 * t
        val lambda = l0 + c - 0.00569 - 0.00478 * sin(rad(omega))
        val eps0 = 23 + (26 + (21.448 - t * (46.815 + t * (0.00059 - t * 0.001813))) / 60) / 60
        val eps = eps0 + 0.00256 * cos(rad(omega))
        val decl = deg(asin(sin(rad(eps)) * sin(rad(lambda))))
        val y = tan(rad(eps / 2)).let { it * it }
        val eq = 4 * deg(
            y * sin(2 * rad(l0)) - 2 * e * sin(rad(m)) + 4 * e * y * sin(rad(m)) * cos(2 * rad(l0)) -
                0.5 * y * y * sin(4 * rad(l0)) - 1.25 * e * e * sin(2 * rad(m))
        )
        return Core(decl, eq, norm360(lambda))
    }

    fun position(t: Instant, at: GeoPoint): SunPosition {
        val c = core(julianDay(t))
        val utcMin = (t.epochSecond % 86_400 + 86_400) % 86_400 / 60.0
        val tst = utcMin + c.eqTime + 4 * at.lon
        val ha = tst / 4 - 180
        val lat = rad(at.lat); val dec = rad(c.decl)
        val cosZ = (sin(lat) * sin(dec) + cos(lat) * cos(dec) * cos(rad(ha))).coerceIn(-1.0, 1.0)
        val zenith = acos(cosZ)
        val elevation = 90 - deg(zenith)
        val az = norm360(deg(atan2(sin(rad(ha)), cos(rad(ha)) * sin(lat) - tan(dec) * cos(lat))) + 180)
        return SunPosition(elevation + refraction(elevation), az, c.lambda)
    }

    /** Ecliptic longitude of the Sun, for the lunar phase. */
    fun eclipticLongitude(t: Instant): Double = core(julianDay(t)).lambda

    fun times(date: LocalDate, at: GeoPoint): SunTimes {
        val midnight = date.atStartOfDay().toInstant(ZoneOffset.UTC)
        fun noonMin(jd: Double) = 720 - 4 * at.lon - core(jd).eqTime
        val jd0 = julianDay(midnight)
        val noon = noonMin(jd0 + 0.5 - at.lon / 360).let { noonMin(jd0 + it / 1440) }
        fun event(rise: Boolean): Instant? {
            var minutes = noon
            repeat(2) {
                val c = core(jd0 + minutes / 1440)
                val lat = rad(at.lat); val dec = rad(c.decl)
                val cosHa = (cos(rad(90.833)) / (cos(lat) * cos(dec)) - tan(lat) * tan(dec))
                if (cosHa !in -1.0..1.0) return null
                val ha = deg(acos(cosHa))
                minutes = 720 - 4 * (at.lon + if (rise) ha else -ha) - c.eqTime
            }
            return midnight.plusMillis((minutes * 60_000).toLong())
        }
        return SunTimes(event(true), event(false), midnight.plusMillis((noon * 60_000).toLong()))
    }

    /** Standard atmospheric refraction (Bennett), degrees; small near the zenith, ~0.5° at the horizon. */
    private fun refraction(e: Double): Double =
        if (e < -1) 0.0 else 1.02 / tan(rad(e + 10.3 / (e + 5.11))) / 60
}

enum class MoonPhase(val label: String) {
    NEW("New moon"), WAXING_CRESCENT("Waxing crescent"), FIRST_QUARTER("First quarter"),
    WAXING_GIBBOUS("Waxing gibbous"), FULL("Full moon"), WANING_GIBBOUS("Waning gibbous"),
    LAST_QUARTER("Last quarter"), WANING_CRESCENT("Waning crescent"),
}

/**
 * @param age elongation from the Sun, 0…360° (0 new, 180 full).
 * @param illumination lit fraction of the disc, 0…1.
 * @param altitude degrees above the horizon, or null without a location.
 */
data class MoonState(val age: Double, val illumination: Double, val phase: MoonPhase, val altitude: Double?, val azimuth: Double?) {
    val waxing: Boolean get() = age < 180
    val visible: Boolean get() = (altitude ?: -90.0) > 0 && illumination > 0.02
}

/**
 * Low-precision lunar ephemeris (main periodic terms from Meeus ch. 47): longitude to about 0.3°,
 * which places phases within a few hours and the Moon's position well within its own diameter.
 */
object Lunar {
    fun state(t: Instant, at: GeoPoint? = null): MoonState {
        val d = julianDay(t) - 2451545.0
        val lp = norm360(218.3164477 + 13.17639648 * d)            // mean longitude
        val dd = norm360(297.8501921 + 12.19074912 * d)            // mean elongation
        val m = norm360(357.5291092 + 0.98560028 * d)              // Sun's mean anomaly
        val mp = norm360(134.9633964 + 13.06499295 * d)            // Moon's mean anomaly
        val f = norm360(93.2720950 + 13.22935024 * d)              // argument of latitude
        val lon = lp + 6.288774 * sin(rad(mp)) + 1.274027 * sin(rad(2 * dd - mp)) + 0.658314 * sin(rad(2 * dd)) +
            0.213618 * sin(rad(2 * mp)) - 0.185116 * sin(rad(m)) - 0.114332 * sin(rad(2 * f)) +
            0.058793 * sin(rad(2 * dd - 2 * mp)) + 0.057066 * sin(rad(2 * dd - m - mp)) +
            0.053322 * sin(rad(2 * dd + mp)) + 0.045758 * sin(rad(2 * dd - m))
        val lat = 5.128122 * sin(rad(f)) + 0.280602 * sin(rad(mp + f)) + 0.277693 * sin(rad(mp - f)) +
            0.173237 * sin(rad(2 * dd - f))
        val age = norm360(lon - Solar.eclipticLongitude(t))
        val illum = (1 - cos(rad(age))) / 2
        val phase = MoonPhase.entries[(floor((age + 22.5) / 45).toInt()) % 8]
        if (at == null) return MoonState(age, illum, phase, null, null)
        // Ecliptic → equatorial → horizontal.
        val eps = rad(23.4393 - 0.0000004 * d)
        val l = rad(norm360(lon)); val b = rad(lat)
        val ra = atan2(sin(l) * cos(eps) - tan(b) * sin(eps), cos(l))
        val dec = asin(sin(b) * cos(eps) + cos(b) * sin(eps) * sin(l))
        val gmst = norm360(280.46061837 + 360.98564736629 * d)
        val ha = rad(norm360(gmst + at.lon - deg(ra)))
        val phi = rad(at.lat)
        val alt = asin(sin(phi) * sin(dec) + cos(phi) * cos(dec) * cos(ha))
        val az = norm360(deg(atan2(sin(ha), cos(ha) * sin(phi) - tan(dec) * cos(phi))) + 180)
        // Parallax lowers the Moon by up to ~1°.
        return MoonState(age, illum, phase, deg(alt) - 0.95 * cos(alt), az)
    }
}
