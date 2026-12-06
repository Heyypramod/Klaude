package com.klaude

import android.content.Context
import android.content.SharedPreferences
import android.content.res.Configuration
import com.klaude.usage.Provider
import com.mochi.env.Theme

/**
 * App settings. They live in the existing "sample_usage" preferences file so settings from earlier
 * versions (animation, reduced motion, ambient sky, speaker groove, local sky) carry over.
 */
internal object Prefs {
    const val FILE = "sample_usage"

    enum class ThemeMode { SYSTEM, LIGHT, DARK }

    fun of(context: Context): SharedPreferences = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun provider(context: Context): Provider =
        runCatching { Provider.valueOf(of(context).getString("provider", null) ?: "CLAUDE") }.getOrDefault(Provider.CLAUDE)

    fun themeMode(context: Context): ThemeMode =
        runCatching { ThemeMode.valueOf(of(context).getString("theme", null) ?: "SYSTEM") }.getOrDefault(ThemeMode.SYSTEM)

    /** The theme for a context's configuration: an explicit setting, or the system's dark mode. Never the clock. */
    fun theme(context: Context, mode: ThemeMode = themeMode(context)): Theme = when (mode) {
        ThemeMode.LIGHT -> Theme.LIGHT
        ThemeMode.DARK -> Theme.DARK
        ThemeMode.SYSTEM -> if (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK ==
            Configuration.UI_MODE_NIGHT_YES) Theme.DARK else Theme.LIGHT
    }

    fun disconnected(context: Context) = of(context).getBoolean("disconnected", false)
    fun ambient(context: Context) = of(context).getBoolean("ambient", true)
}
