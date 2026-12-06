package com.mochi.env

import com.mochi.art.Json
import com.mochi.engine.WeatherKind
import java.time.Duration
import java.time.Instant

/** One weather reading, already reduced to what the sky and the behaviour system use. */
data class WeatherObservation(
    val kind: WeatherKind,
    /** WMO weather interpretation code as reported, kept for the settings screen. */
    val code: Int?,
    val windKmh: Double?,
    val observedAt: Instant,
) {
    /** Weather older than [maxAge] is not shown: the sky falls back to a neutral, weatherless view. */
    fun fresh(now: Instant, maxAge: Duration = Duration.ofHours(3)) =
        !now.isBefore(observedAt.minusSeconds(300)) && Duration.between(observedAt, now) <= maxAge
}

/**
 * Open-Meteo (no key, no account) for current conditions. Coordinates are sent rounded to 0.1°.
 * Anything unexpected — a network failure, a missing field, an unknown code — maps to UNKNOWN,
 * which every renderer draws as a calm sky rather than an error.
 */
object Weather {
    const val WIND_KMH = 30.0

    fun url(at: GeoPoint): String {
        val p = at.coarse()
        return "https://api.open-meteo.com/v1/forecast?latitude=${p.lat}&longitude=${p.lon}" +
            "&current=weather_code,wind_speed_10m&wind_speed_unit=kmh&timezone=UTC"
    }

    /** WMO 4677 code groups used by Open-Meteo. */
    fun kind(code: Int?, windKmh: Double? = null): WeatherKind {
        val base = when (code) {
            null -> WeatherKind.UNKNOWN
            0, 1 -> WeatherKind.CLEAR
            2, 3 -> WeatherKind.CLOUDY
            45, 48 -> WeatherKind.FOG
            in 51..67, in 80..82 -> WeatherKind.RAIN
            in 71..77, 85, 86 -> WeatherKind.SNOW
            in 95..99 -> WeatherKind.STORM
            else -> WeatherKind.UNKNOWN
        }
        val windy = (windKmh ?: 0.0) >= WIND_KMH
        return if (windy && (base == WeatherKind.CLEAR || base == WeatherKind.CLOUDY)) WeatherKind.WINDY else base
    }

    fun parseOpenMeteo(body: String, now: Instant): WeatherObservation? = runCatching {
        val root = Json.parse(body) as Map<*, *>
        val cur = root["current"] as Map<*, *>
        val code = (cur["weather_code"] as? Double)?.toInt()
        val wind = cur["wind_speed_10m"] as? Double
        WeatherObservation(kind(code, wind), code, wind, now)
    }.getOrNull()
}
