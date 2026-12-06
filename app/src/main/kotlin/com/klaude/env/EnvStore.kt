package com.klaude.env

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.Build
import com.klaude.Prefs
import com.klaude.security.SafeLog
import com.mochi.art.Json
import com.mochi.engine.WeatherKind
import com.mochi.env.GeoPoint
import com.mochi.env.SkyState
import com.mochi.env.Weather
import com.mochi.env.WeatherObservation
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Where the sky is drawn for, and its weather. Location is optional and only ever coarse:
 * - OFF: no location. The sky follows the clock and draws no sun or moon.
 * - APPROXIMATE: Android's coarse location, asked for only when this mode is chosen.
 * - MANUAL: a place the user typed in.
 * - IP: an estimate from ipapi.co.
 * Every point is rounded to 0.1° (about 11 km) before it is stored or sent anywhere.
 * If permission is denied or a request fails, the widget keeps working with the clock sky.
 */
internal object EnvStore {
    enum class Mode(val label: String) { OFF("Off"), APPROXIMATE("Approximate"), MANUAL("Manual"), IP("IP estimate") }

    private const val FILE = "klaude_env"
    private val WEATHER_EVERY: Duration = Duration.ofHours(1)
    private val LOCATION_EVERY: Duration = Duration.ofHours(6)

    private fun env(context: Context) = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun mode(context: Context): Mode {
        val p = Prefs.of(context)
        p.getString("locationMode", null)?.let { name -> return runCatching { Mode.valueOf(name) }.getOrDefault(Mode.OFF) }
        // Earlier versions had one "Use local sky" switch backed by an IP estimate.
        return if (p.getBoolean("localSky", false)) Mode.IP else Mode.OFF
    }

    fun setMode(context: Context, mode: Mode) {
        Prefs.of(context).edit().putString("locationMode", mode.name).remove("localSky").apply()
        env(context).edit().clear().apply() // a new source never reuses the old place or its weather
    }

    fun setManual(context: Context, point: GeoPoint) {
        val c = point.coarse()
        Prefs.of(context).edit().putString("locationMode", Mode.MANUAL.name).remove("localSky")
            .putFloat("manualLat", c.lat.toFloat()).putFloat("manualLon", c.lon.toFloat()).apply()
        env(context).edit().clear().apply()
    }

    fun manual(context: Context): GeoPoint? {
        val p = Prefs.of(context)
        if (!p.contains("manualLat") || !p.contains("manualLon")) return null
        return runCatching { GeoPoint(p.getFloat("manualLat", 0f).toDouble(), p.getFloat("manualLon", 0f).toDouble()).coarse() }.getOrNull()
    }

    fun permissionGranted(context: Context) =
        context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    /** The stored coarse point for the current mode, or null (no location: clock sky). */
    fun location(context: Context): GeoPoint? = when (mode(context)) {
        Mode.OFF -> null
        Mode.MANUAL -> manual(context)
        Mode.APPROXIMATE, Mode.IP -> {
            val e = env(context)
            if (!e.contains("lat")) null
            else runCatching { GeoPoint(e.getFloat("lat", 0f).toDouble(), e.getFloat("lon", 0f).toDouble()) }.getOrNull()
        }
    }

    /** The cached weather, if it is recent enough to show. */
    fun weather(context: Context, now: Instant = Instant.now()): WeatherObservation? {
        val e = env(context)
        if (location(context) == null || !e.contains("weatherAt")) return null
        val code = if (e.contains("weatherCode")) e.getInt("weatherCode", 0) else null
        val wind = if (e.contains("wind")) e.getFloat("wind", 0f).toDouble() else null
        return WeatherObservation(Weather.kind(code, wind), code, wind, Instant.ofEpochMilli(e.getLong("weatherAt", 0)))
            .takeIf { it.fresh(now) }
    }

    fun weatherKind(context: Context, now: Instant = Instant.now()): WeatherKind = weather(context, now)?.kind ?: WeatherKind.UNKNOWN

    fun sky(context: Context, now: Instant = Instant.now()): SkyState =
        SkyState.at(now, ZoneId.systemDefault(), location(context), weatherKind(context, now))

    /** Blocking (network). Call from a worker thread. Returns true if anything changed. */
    fun refreshIfDue(context: Context, now: Instant = Instant.now()): Boolean {
        val mode = mode(context)
        if (mode == Mode.OFF) return false
        val e = env(context)
        var changed = false
        if (mode == Mode.APPROXIMATE || mode == Mode.IP) {
            val at = e.getLong("locationAt", 0)
            if (!e.contains("lat") || now.toEpochMilli() - at > LOCATION_EVERY.toMillis()) {
                val point = if (mode == Mode.APPROXIMATE) deviceLocation(context) else ipLocation()
                if (point != null) {
                    val c = point.coarse()
                    e.edit().putFloat("lat", c.lat.toFloat()).putFloat("lon", c.lon.toFloat())
                        .putLong("locationAt", now.toEpochMilli()).apply()
                    changed = true
                }
            }
        }
        val where = location(context) ?: return changed
        if (now.toEpochMilli() - e.getLong("weatherAt", 0) > WEATHER_EVERY.toMillis()) {
            val obs = get(Weather.url(where))?.let { Weather.parseOpenMeteo(it, now) }
            if (obs != null) {
                e.edit().putLong("weatherAt", obs.observedAt.toEpochMilli()).apply {
                    if (obs.code != null) putInt("weatherCode", obs.code!!) else remove("weatherCode")
                    if (obs.windKmh != null) putFloat("wind", obs.windKmh!!.toFloat()) else remove("wind")
                }.apply()
                changed = true
            }
        }
        return changed
    }

    /** Android's last known coarse fix, or one fresh network fix. Null without permission. */
    @SuppressLint("MissingPermission") // checked by permissionGranted() on the first line
    private fun deviceLocation(context: Context): GeoPoint? {
        if (!permissionGranted(context)) return null
        val lm = context.getSystemService(LocationManager::class.java) ?: return null
        return try {
            val known = lm.getProviders(true).mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }
                .maxByOrNull { it.time }
            val fix = known ?: if (Build.VERSION.SDK_INT >= 30 && lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                var result: Location? = null
                val done = CountDownLatch(1)
                lm.getCurrentLocation(LocationManager.NETWORK_PROVIDER, null, context.mainExecutor) { result = it; done.countDown() }
                done.await(10, TimeUnit.SECONDS)
                result
            } else null
            fix?.let { GeoPoint(it.latitude, it.longitude).coarse() }
        } catch (e: SecurityException) {
            SafeLog.warn("Location unavailable", e)
            null
        }
    }

    private fun ipLocation(): GeoPoint? {
        val body = get("https://ipapi.co/json/") ?: return null
        return runCatching {
            val root = Json.parse(body) as Map<*, *>
            GeoPoint(root["latitude"] as Double, root["longitude"] as Double).coarse()
        }.getOrNull()
    }

    private fun get(url: String): String? = try {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 8000; c.readTimeout = 8000
        c.setRequestProperty("Accept", "application/json")
        c.setRequestProperty("User-Agent", "Klaude")
        try {
            if (c.responseCode != 200) null
            else c.inputStream.use { input ->
                val out = ByteArrayOutputStream()
                val buf = ByteArray(4096)
                while (out.size() < 64 * 1024) { val n = input.read(buf); if (n < 0) break; out.write(buf, 0, n) }
                out.toString("UTF-8")
            }
        } finally { c.disconnect() }
    } catch (e: Exception) {
        SafeLog.warn("Environment request failed", e)
        null
    }

    fun clear(context: Context) { env(context).edit().clear().apply() }
}
