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

class UsageWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        ids.forEach { render(context, manager, it) }
    }

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) {
        render(context, manager, id)
    }

    override fun onDisabled(context: Context) = WidgetClock.updateSchedule(context, false)

    companion object {
        fun refresh(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            manager.getAppWidgetIds(ComponentName(context, UsageWidget::class.java))
                .forEach { render(context, manager, it) }
        }

        fun showDisconnected(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            manager.getAppWidgetIds(ComponentName(context, UsageWidget::class.java)).forEach { id ->
                manager.updateAppWidget(id, views(context, id, null, disconnected = true))
            }
        }

        private fun render(context: Context, manager: AppWidgetManager, id: Int) {
            val hour = LocalTime.now().hour
            val time = when (hour) {
                in 5..9 -> TimeOfDay.MORNING
                in 10..16 -> TimeOfDay.DAY
                in 17..20 -> TimeOfDay.EVENING
                else -> TimeOfDay.NIGHT
            }
            val prefs = context.getSharedPreferences("sample_usage", Context.MODE_PRIVATE)
            manager.updateAppWidget(id, views(context, id, null,
                ambient = prefs.getBoolean("ambient", true), time = time,
                disconnected = prefs.getBoolean("disconnected", false)))
        }

        internal fun views(
            context: Context,
            id: Int,
            usage: WidgetUsage?,
            ambient: Boolean = true,
            time: TimeOfDay = TimeOfDay.DAY,
            disconnected: Boolean = false,
            clip: MascotClip? = null,
            animate: Boolean = true,
        ): RemoteViews {
            require(id < 0 || usage == null) { "Preview usage must stay in the app" }
            val open = PendingIntent.getActivity(
                context, 0, Intent(context, MainActivity::class.java).putExtra("overview", true),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            return RemoteViews(context.packageName, R.layout.usage_widget).apply {
                setTextViewText(R.id.widget_status, when {
                    disconnected -> "Claude · Disconnected"
                    usage == null -> "Usage unavailable"
                    else -> "Klaude · Claude"
                })
                setViewVisibility(R.id.widget_sample, if (usage == null) View.GONE else View.VISIBLE)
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
                setViewVisibility(R.id.session_meter, if (usage == null) View.GONE else View.VISIBLE)
                setViewVisibility(R.id.weekly_meter, if (usage == null) View.GONE else View.VISIBLE)
                setViewVisibility(R.id.session_used, if (usage == null) View.GONE else View.VISIBLE)
                setViewVisibility(R.id.weekly_used, if (usage == null) View.GONE else View.VISIBLE)
                setImageViewBitmap(R.id.session_meter, usage?.let { WidgetArt.meter(context, it.session.percent, 480, 12) })
                setImageViewBitmap(R.id.weekly_meter, usage?.let { WidgetArt.meter(context, it.weekly.percent, 480, 12) })
                val frames = if (disconnected) null else clip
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
