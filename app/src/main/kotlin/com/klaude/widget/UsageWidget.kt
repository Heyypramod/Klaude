package com.klaude.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.RemoteViews
import com.klaude.MainActivity
import com.klaude.R
import java.time.LocalTime

class SquareWidget : UsageWidget()
class LargeWidget : UsageWidget()

open class UsageWidget : AppWidgetProvider() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != PET) {
            super.onReceive(context, intent)
            return
        }
        val prefs = context.getSharedPreferences("sample_usage", Context.MODE_PRIVATE)
        if (prefs.getBoolean("disconnected", false)) return
        val now = System.currentTimeMillis()
        val last = prefs.getLong("petAt", 0)
        if (now - last in 0..250) return
        val reaction = if (prefs.getInt("petReaction", 2) == 2) 1 else 2
        prefs.edit().putLong("petAt", now).putInt("petHealth", (health(context, now) + 12).coerceAtMost(100))
            .putInt("petReaction", reaction).apply()
        refresh(context)
        val pending = goAsync()
        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
            try { refresh(context) } finally { pending.finish() }
        }, 2000)
    }

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val prefs = context.getSharedPreferences("sample_usage", Context.MODE_PRIVATE)
        if (!prefs.contains("petBorn") && !prefs.getBoolean("disconnected", false))
            prefs.edit().putLong("petBorn", System.currentTimeMillis()).apply()
        ids.forEach { render(context, manager, it) }
        if (prefs.getBoolean("localSky", false)) {
            val pending = goAsync()
            Thread {
                try { PetClock.update(context); refresh(context) } finally { pending.finish() }
            }.start()
        }
    }

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) {
        render(context, manager, id)
    }

    override fun onDisabled(context: Context) = WidgetClock.updateSchedule(context, false)

    companion object {
        private const val PET = "com.klaude.PET"
        private fun health(context: Context, now: Long): Int {
            val p = context.getSharedPreferences("sample_usage", Context.MODE_PRIVATE)
            val age = (now - p.getLong("petAt", p.getLong("petBorn", now))).coerceAtLeast(0)
            return (p.getInt("petHealth", 75) - (age / 3_600_000L).coerceAtMost(100).toInt()).coerceAtLeast(15)
        }

        private fun allIds(context: Context, manager: AppWidgetManager) =
            listOf(UsageWidget::class.java, SquareWidget::class.java, LargeWidget::class.java)
                .flatMap { manager.getAppWidgetIds(ComponentName(context, it)).toList() }

        fun refresh(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            allIds(context, manager)
                .forEach { render(context, manager, it) }
        }

        fun showDisconnected(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            allIds(context, manager).forEach { id ->
                manager.updateAppWidget(id, views(context, id, null, disconnected = true))
            }
        }

        private fun render(context: Context, manager: AppWidgetManager, id: Int) {
            val hour = LocalTime.now(PetClock.zone(context)).hour
            val time = when (hour) {
                in 5..9 -> TimeOfDay.MORNING
                in 10..16 -> TimeOfDay.DAY
                in 17..20 -> TimeOfDay.EVENING
                else -> TimeOfDay.NIGHT
            }
            val prefs = context.getSharedPreferences("sample_usage", Context.MODE_PRIVATE)
            val display = com.klaude.QuotaImport.read(context)?.let { WidgetUsage.from(it, java.time.Instant.now(), imported = true) }
            manager.updateAppWidget(id, views(context, id, display,
                hour = hour, animate = prefs.getBoolean("animation",true) && !prefs.getBoolean("reducedMotion",false),
                ambient = prefs.getBoolean("ambient", true), time = PetClock.daylight(context, java.time.Instant.now(), time),
                disconnected = prefs.getBoolean("disconnected", false)))
        }

        internal fun views(
            context: Context,
            id: Int,
            usage: WidgetUsage?,
            ambient: Boolean = true,
            time: TimeOfDay = TimeOfDay.DAY,
            hour: Int = when (time) { TimeOfDay.MORNING -> 8; TimeOfDay.DAY -> 14; TimeOfDay.EVENING -> 18; TimeOfDay.NIGHT -> 23 },
            disconnected: Boolean = false,
            clip: MascotClip? = null,
            animate: Boolean = true,
            previewLayout: Int = R.layout.usage_widget,
        ): RemoteViews {
            require(id < 0 || usage == null || usage.imported) { "Preview usage must stay in the app" }
            val open = PendingIntent.getActivity(
                context, 0, Intent(context, MainActivity::class.java).putExtra("overview", true),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val layout = if (id < 0) previewLayout else {
                val manager = AppWidgetManager.getInstance(context)
                val options = manager.getAppWidgetOptions(id)
                val width = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH)
                val height = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT)
                when {
                    width in 1..175 -> R.layout.widget_square
                    height >= 215 -> R.layout.widget_large
                    else -> R.layout.usage_widget
                }
            }
            return RemoteViews(context.packageName, layout).apply {
                setTextViewText(R.id.widget_status, when {
                    disconnected -> "Claude · Disconnected"
                    usage == null -> "Usage unavailable"
                    else -> "Klaude · Claude"
                })
                setViewVisibility(R.id.widget_sample, if (usage == null || usage.imported) View.GONE else View.VISIBLE)
                setViewVisibility(R.id.atmosphere, if (!ambient || disconnected) View.GONE else View.VISIBLE)
                setInt(R.id.atmosphere, "setBackgroundResource", when (time) {
                    TimeOfDay.MORNING -> R.drawable.widget_atmosphere_morning
                    TimeOfDay.DAY -> R.drawable.widget_atmosphere_day
                    TimeOfDay.EVENING -> R.drawable.widget_atmosphere_evening
                    TimeOfDay.NIGHT -> R.drawable.widget_atmosphere_night
                })
                setViewVisibility(R.id.widget_quotas, if (disconnected) View.GONE else View.VISIBLE)
                setTextViewText(R.id.session, if (disconnected) "" else "5h session")
                setTextViewText(R.id.weekly, if (disconnected) "" else "7d weekly")
                setTextViewText(R.id.session_percent, usage?.session?.text?.substringAfter(" · ", "").orEmpty())
                setTextViewText(R.id.weekly_percent, usage?.weekly?.text?.substringAfter(" · ", "").orEmpty())
                setTextViewText(R.id.session_reset, if (disconnected) "" else usage?.session?.reset ?: "Reset unavailable")
                setTextViewText(R.id.weekly_reset, if (disconnected) "" else usage?.weekly?.reset ?: "Reset unavailable")
                setViewVisibility(R.id.session_meter, if (usage == null || usage.session.reset == "Unavailable") View.GONE else View.VISIBLE)
                setViewVisibility(R.id.weekly_meter, if (usage == null || usage.weekly.reset == "Unavailable") View.GONE else View.VISIBLE)
                setViewVisibility(R.id.session_used, if (usage == null || usage.session.reset == "Unavailable") View.GONE else View.VISIBLE)
                setViewVisibility(R.id.weekly_used, if (usage == null || usage.weekly.reset == "Unavailable") View.GONE else View.VISIBLE)
                setImageViewBitmap(R.id.session_meter, usage?.let { WidgetArt.meter(context, it.session.percent, 480, 12) })
                setImageViewBitmap(R.id.weekly_meter, usage?.let { WidgetArt.meter(context, it.weekly.percent, 480, 12) })
                val prefs = context.getSharedPreferences("sample_usage", Context.MODE_PRIVATE)
                val now = System.currentTimeMillis()
                val reaction = if (now - prefs.getLong("petAt", 0) in 0 until 2000)
                    prefs.getInt("petReaction", 0) else 0
                val motion = animate && android.animation.ValueAnimator.areAnimatorsEnabled() && Build.VERSION.SDK_INT >= 31
                val frames = if (disconnected) null else clip ?: PetScene.clip(hour, health(context, now),
                    usage?.session?.percent, reaction, ambient, motion,
                    weekend = java.time.LocalDate.now(PetClock.zone(context)).dayOfWeek.value >= 6,
                    music = prefs.getBoolean("music", false), weather = PetClock.weather(context), night = time == TimeOfDay.NIGHT)
                if (!disconnected && id >= 0) {
                    setContentDescription(R.id.mascot, "Pet your companion")
                    setOnClickPendingIntent(R.id.mascot, PendingIntent.getBroadcast(context, 1,
                        Intent(context, UsageWidget::class.java).setAction(PET), PendingIntent.FLAG_IMMUTABLE))
                }
                removeAllViews(R.id.mascot)
                setViewVisibility(R.id.mascot, if (frames == null) View.GONE else View.VISIBLE)
                if (frames != null) {
                    val playback = frames.playback(animate && Build.VERSION.SDK_INT >= 31)
                    if (playback.size == 1) {
                        addView(R.id.mascot, frameView(context, playback.single()))
                    } else {
                        addView(R.id.mascot, RemoteViews(context.packageName, R.layout.widget_flipbook).apply {
                            setInt(R.id.mascot_flip, "setFlipInterval", frames.intervalMs)
                            playback.forEach { addView(R.id.mascot_flip, frameView(context, it)) }
                        })
                    }
                }
                setOnClickPendingIntent(R.id.usage, if (id < 0) null else open)
            }
        }

        private fun frameView(context: Context, bitmap: android.graphics.Bitmap) =
            RemoteViews(context.packageName, R.layout.widget_frame).apply {
                setImageViewBitmap(R.id.mascot_frame, bitmap)
            }
    }
}
