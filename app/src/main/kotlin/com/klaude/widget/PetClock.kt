package com.klaude.widget

import android.content.Context
import java.net.URL
import java.time.ZoneId
import javax.net.ssl.HttpsURLConnection

internal object PetClock {
    private fun prefs(c: Context) = c.getSharedPreferences("sample_usage", Context.MODE_PRIVATE)
    fun zone(c: Context): ZoneId {
        val p = prefs(c)
        if (p.getBoolean("ipSky", false) && System.currentTimeMillis()-p.getLong("zoneAt",0) in 0..86_400_000L)
            p.getString("skyZone",null)?.let { return ZoneId.of(it) }
        return ZoneId.systemDefault()
    }

    @Synchronized fun update(c: Context) {
        val p = prefs(c)
        val generation = p.getLong("zoneGeneration",0)
        val now = System.currentTimeMillis()
        if (!p.getBoolean("ipSky", false) || now-p.getLong("zoneAttempt",0) in 0..3_600_000L) return
        p.edit().putLong("zoneAttempt", now).apply()
        val conn = URL("https://ipapi.co/timezone/").openConnection() as HttpsURLConnection
        try {
            conn.instanceFollowRedirects = false
            conn.connectTimeout = 2200
            conn.readTimeout = 2200
            if (conn.responseCode != 200) return
            val bytes = ByteArray(96)
            val value = conn.inputStream.use { input ->
                var count = 0
                while (count < bytes.size) {
                    val n = input.read(bytes,count,bytes.size-count)
                    if (n < 0) break
                    count += n
                }
                if (count == bytes.size) return
                String(bytes,0,count,Charsets.US_ASCII).trim()
            }
            if (value in ZoneId.getAvailableZoneIds() && p.getBoolean("ipSky",false) && p.getLong("zoneGeneration",0)==generation)
                p.edit().putString("skyZone",value).putLong("zoneAt",now).apply()
        } catch (_: java.io.IOException) {
            // Offline, timeout or rate limit: the device clock remains available.
        } finally { conn.disconnect() }
    }
}
