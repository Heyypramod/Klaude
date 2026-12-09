package com.klaude.update

import android.content.Context
import com.klaude.Prefs
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * Checks GitHub for a newer Klaude release. The request is public: no account, token or personal data is
 * sent (GitHub sees the phone's IP address, as with any download). The APK itself is downloaded by the
 * browser and installed by Android's own installer, so Klaude needs no install permission.
 */
object Updates {
    const val REPO = "heyypramod/klaude"
    private const val LATEST = "https://api.github.com/repos/$REPO/releases/latest"
    private const val FILE = "klaude_updates"
    private const val DAY_MS = 24 * 60 * 60 * 1000L
    /** The Settings switch, kept with the other settings. */
    const val AUTO_KEY = "autoUpdateCheck"

    data class Release(val version: String, val apkUrl: String?, val pageUrl: String)

    sealed interface Result {
        data class Available(val release: Release) : Result
        data class UpToDate(val version: String) : Result
        data class Failed(val reason: String) : Result
    }

    fun current(context: Context): String =
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "0"

    /** A newer release found by an earlier check, if there is one. */
    fun known(context: Context): Release? {
        val p = prefs(context)
        val version = p.getString("version", null) ?: return null
        if (!Versions.isNewer(version, current(context))) return null
        return Release(version, p.getString("apk", null), p.getString("page", null) ?: "https://github.com/$REPO/releases/latest")
    }

    fun lastChecked(context: Context): Long = prefs(context).getLong("checkedAt", 0)

    /** At most once a day, and only while "Check automatically" is on. */
    fun due(context: Context, nowMs: Long): Boolean =
        Prefs.of(context).getBoolean(AUTO_KEY, true) && nowMs - lastChecked(context) > DAY_MS

    /** Asks GitHub for the latest release. Blocking: call it off the main thread. */
    fun check(context: Context, nowMs: Long = System.currentTimeMillis()): Result {
        val body = try {
            val conn = URL(LATEST).openConnection() as HttpURLConnection
            try {
                conn.connectTimeout = 10_000
                conn.readTimeout = 10_000
                conn.instanceFollowRedirects = true
                conn.setRequestProperty("Accept", "application/vnd.github+json")
                conn.setRequestProperty("User-Agent", "Klaude-Android")
                when (val code = conn.responseCode) {
                    200 -> conn.inputStream.bufferedReader().use { r ->
                        // A release answer is a few kB; stop reading at 512 kB whatever arrives.
                        val text = StringBuilder()
                        val buf = CharArray(8192)
                        while (text.length < 512 * 1024) { val n = r.read(buf); if (n < 0) break; text.append(buf, 0, n) }
                        text.toString()
                    }
                    404 -> return Result.Failed("No releases are published yet.")
                    403, 429 -> return Result.Failed("GitHub is limiting requests. Try again later.")
                    else -> return Result.Failed("GitHub answered $code. Try again later.")
                }
            } finally {
                conn.disconnect()
            }
        } catch (_: IOException) {
            return Result.Failed("Couldn't reach GitHub. Check your connection.")
        }
        val release = parse(body) ?: return Result.Failed("GitHub's answer couldn't be read.")
        prefs(context).edit().putString("version", release.version).putString("apk", release.apkUrl)
            .putString("page", release.pageUrl).putLong("checkedAt", nowMs).apply()
        return if (Versions.isNewer(release.version, current(context))) Result.Available(release) else Result.UpToDate(current(context))
    }

    /** Reads GitHub's "latest release" answer. Only github.com links are kept. */
    internal fun parse(body: String): Release? = runCatching {
        val json = JSONObject(body)
        val tag = json.getString("tag_name").takeIf { Versions.parse(it) != null } ?: return null
        val page = json.optString("html_url").takeIf { it.startsWith("https://github.com/") } ?: "https://github.com/$REPO/releases/latest"
        val assets = json.optJSONArray("assets")
        val apk = (0 until (assets?.length() ?: 0)).map { assets!!.getJSONObject(it) }
            .firstOrNull { it.optString("name").endsWith(".apk", ignoreCase = true) }
            ?.optString("browser_download_url")?.takeIf { it.startsWith("https://github.com/") }
        Release(tag.trim().removePrefix("v").removePrefix("V"), apk, page)
    }.getOrNull()

    fun clear(context: Context) { prefs(context).edit().clear().commit() }

    private fun prefs(context: Context) = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
}
