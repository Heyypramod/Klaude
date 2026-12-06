package com.klaude.widget

import android.content.Context
import java.net.URL
import java.time.*
import javax.net.ssl.HttpsURLConnection
import org.json.JSONObject
import kotlin.math.roundToInt

internal object PetClock {
    private fun prefs(c: Context) = c.getSharedPreferences("sample_usage", Context.MODE_PRIVATE)
    private fun fresh(c: Context): Boolean {
        val p = prefs(c)
        return p.getBoolean("localSky", false) && System.currentTimeMillis()-p.getLong("zoneAt",0) in 0..10_800_000L
    }
    fun zone(c: Context): ZoneId = if (fresh(c)) ZoneId.of(prefs(c).getString("skyZone","UTC")) else ZoneId.systemDefault()
    fun weather(c: Context): Int = if (fresh(c)) prefs(c).getInt("weather",-1) else -1

    fun daylight(c: Context, now: Instant, fallback: TimeOfDay): TimeOfDay {
        if (!fresh(c)) return fallback
        val p = prefs(c)
        val rise = p.getLong("sunrise",0)
        val set = p.getLong("sunset",0)
        if (rise <= 0 || set <= rise || Instant.ofEpochSecond(rise).atZone(zone(c)).toLocalDate() != now.atZone(zone(c)).toLocalDate()) return fallback
        return when (now.epochSecond) {
            in rise until minOf(set,rise+10800) -> TimeOfDay.MORNING
            in (set-7200) until set -> TimeOfDay.EVENING
            in rise until set -> TimeOfDay.DAY
            else -> TimeOfDay.NIGHT
        }
    }

    private fun json(url: String): JSONObject {
        val conn = URL(url).openConnection() as HttpsURLConnection
        try {
            conn.instanceFollowRedirects = false
            conn.connectTimeout = 1500
            conn.readTimeout = 1500
            check(conn.responseCode == 200)
            val buffer = ByteArray(8192)
            val size = conn.inputStream.use { input ->
                var count = 0
                while (count < buffer.size) {
                    val n = input.read(buffer,count,buffer.size-count)
                    if (n < 0) break
                    count += n
                }
                count
            }
            require(size < buffer.size)
            return JSONObject(String(buffer,0,size,Charsets.UTF_8))
        } finally { conn.disconnect() }
    }

    @Synchronized fun update(c: Context) {
        val p = prefs(c)
        val generation = p.getLong("zoneGeneration",0)
        val now = System.currentTimeMillis()
        fun enabled() = p.getBoolean("localSky",false) && generation == p.getLong("zoneGeneration",0)
        if (!enabled() || now-p.getLong("zoneAttempt",0) in 0..3_600_000L) return
        p.edit().putLong("zoneAttempt",now).apply()
        runCatching {
            val geo = json("https://ipapi.co/json/")
            val zone = ZoneId.of(geo.getString("timezone"))
            val lat = geo.getDouble("latitude").roundToInt()
            val lon = geo.getDouble("longitude").roundToInt()
            require(lat in -90..90 && lon in -180..180)
            if (!enabled()) return
            val forecast = json("https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon&current=weather_code&daily=sunrise,sunset&forecast_days=1&timezone=auto&timeformat=unixtime")
            val daily = forecast.getJSONObject("daily")
            if (enabled()) p.edit().putString("skyZone",zone.id).putLong("zoneAt",now)
                .putLong("sunrise",daily.getJSONArray("sunrise").optLong(0))
                .putLong("sunset",daily.getJSONArray("sunset").optLong(0))
                .putInt("weather",forecast.getJSONObject("current").getInt("weather_code")).apply()
        }
    }
}
