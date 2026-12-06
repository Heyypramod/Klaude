package com.klaude.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.widget.RemoteViews
import com.klaude.MainActivity
import com.klaude.R
import com.klaude.SampleUsage
import java.time.Instant
import java.time.LocalDateTime

class UsageWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        ids.forEach { render(context, manager, it) }
        updateClock(context, manager)
    }

    override fun onDisabled(context: Context) {
        WidgetClock.updateSchedule(context, false)
    }

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) {
        render(context, manager, id)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action != WAVE || !SampleUsage(context).isEnabled()) return
        val manager = AppWidgetManager.getInstance(context)
        val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        if (id !in manager.getAppWidgetIds(ComponentName(context, UsageWidget::class.java))) return
        if (!activeGreetings.add(id)) return
        render(context, manager, id)
        if (!allowsMotion(context)) {
            activeGreetings.remove(id)
            return
        }
        val pending = goAsync()
        val started = SystemClock.uptimeMillis()
        val scene = currentScene()
        handler.post(object : Runnable {
            override fun run() {
                var continues = false
                try {
                    if (!SampleUsage(context).isEnabled() || !allowsMotion(context)) return
                    val elapsed = SystemClock.uptimeMillis() - started
                    if (elapsed >= GREETING_MS) {
                        render(context, manager, id)
                        return
                    }
                    val frame = WidgetArt.greetingFrame(context, scene.pose, scene.time == TimeOfDay.NIGHT,
                        elapsed.toFloat() / GREETING_MS)
                    manager.partiallyUpdateAppWidget(id, RemoteViews(context.packageName, R.layout.usage_widget).apply {
                        setImageViewBitmap(R.id.mascot, frame)
                    })
                    continues = handler.postDelayed(this, 90)
                } finally {
                    if (!continues) {
                        activeGreetings.remove(id)
                        pending.finish()
                    }
                }
            }
        })
    }

    companion object {
        private const val WAVE = "com.klaude.widget.WAVE"
        internal const val GREETING_MS = 1450L
        private val handler = Handler(Looper.getMainLooper())
        private val activeGreetings = mutableSetOf<Int>()

        private data class Scene(val time: TimeOfDay, val pose: Int)

        internal fun allowsMotion(context: Context): Boolean {
            val settings = context.getSharedPreferences("sample_usage", Context.MODE_PRIVATE)
            return settings.getBoolean("animation", true) && !settings.getBoolean("reducedMotion", false)
        }

        private fun currentScene(): Scene {
            val local = LocalDateTime.now()
            val time = when (local.hour) {
                in 5..9 -> TimeOfDay.MORNING
                in 10..16 -> TimeOfDay.DAY
                in 17..20 -> TimeOfDay.EVENING
                else -> TimeOfDay.NIGHT
            }
            val state = mascotState(time, local.dayOfWeek.value >= 6, false, false)
            val pose = when {
                state.hasCoffee -> 10
                state.weekend -> 7
                time == TimeOfDay.MORNING -> 8
                time == TimeOfDay.EVENING -> 9
                else -> 0
            }
            return Scene(time, pose)
        }

        fun refresh(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            manager.getAppWidgetIds(ComponentName(context, UsageWidget::class.java))
                .forEach { render(context, manager, it) }
            updateClock(context, manager)
        }

        private fun updateClock(context: Context, manager: AppWidgetManager) {
            val hasWidget = manager.getAppWidgetIds(ComponentName(context, UsageWidget::class.java)).isNotEmpty()
            WidgetClock.updateSchedule(context, hasWidget && SampleUsage(context).isEnabled())
        }

        fun showDisconnected(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            manager.getAppWidgetIds(ComponentName(context, UsageWidget::class.java))
                .forEach { id -> manager.updateAppWidget(id, views(context, id, null)) }
        }

        private fun render(context: Context, manager: AppWidgetManager, id: Int) {
            val sample = SampleUsage(context)
            if (!sample.isEnabled()) {
                manager.updateAppWidget(id, views(context, id, null))
                return
            }
            val now = Instant.now()
            val usage = WidgetUsage.from(sample.snapshot(now), now)
            val scene = currentScene()
            val settings = context.getSharedPreferences("sample_usage", Context.MODE_PRIVATE)
            manager.updateAppWidget(id, views(context, id, usage, scene.pose,
                settings.getBoolean("ambient", true), scene.time))
        }

        internal fun views(
            context: Context, id: Int, usage: WidgetUsage?, pose: Int = 0, ambient: Boolean = true,
            time: TimeOfDay = TimeOfDay.DAY,
        ): RemoteViews {
            val open = PendingIntent.getActivity(
                context, 0, Intent(context, MainActivity::class.java).putExtra("overview", true),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val wave = PendingIntent.getBroadcast(
                context, id, Intent(context, UsageWidget::class.java).setAction(WAVE)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            return RemoteViews(context.packageName, R.layout.usage_widget).apply {
                setTextViewText(R.id.widget_status, if (usage == null) "Claude · Disconnected" else "Klaude · Claude")
                setViewVisibility(R.id.widget_sample, if (usage == null) View.GONE else View.VISIBLE)
                setViewVisibility(R.id.atmosphere, if (usage == null || !ambient) View.GONE else View.VISIBLE)
                setInt(R.id.atmosphere, "setBackgroundResource", when (time) {
                    TimeOfDay.MORNING -> R.drawable.widget_atmosphere_morning
                    TimeOfDay.DAY -> R.drawable.widget_atmosphere_day
                    TimeOfDay.EVENING -> R.drawable.widget_atmosphere_evening
                    TimeOfDay.NIGHT -> R.drawable.widget_atmosphere_night
                })
                setViewVisibility(R.id.widget_quotas, if (usage == null) View.GONE else View.VISIBLE)
                setViewVisibility(R.id.mascot, if (usage == null) View.GONE else View.VISIBLE)
                setTextViewText(R.id.session, usage?.session?.text?.substringBefore(" · ").orEmpty())
                setTextViewText(R.id.weekly, usage?.weekly?.text?.substringBefore(" · ").orEmpty())
                setTextViewText(R.id.session_percent, usage?.session?.text?.substringAfter(" · ", "").orEmpty())
                setTextViewText(R.id.weekly_percent, usage?.weekly?.text?.substringAfter(" · ", "").orEmpty())
                setTextViewText(R.id.session_reset, usage?.session?.reset.orEmpty())
                setTextViewText(R.id.weekly_reset, usage?.weekly?.reset.orEmpty())
                setImageViewBitmap(R.id.session_meter, usage?.let { WidgetArt.meter(context, it.session.percent, 480, 12) })
                setImageViewBitmap(R.id.weekly_meter, usage?.let { WidgetArt.meter(context, it.weekly.percent, 480, 12) })
                setImageViewBitmap(R.id.mascot, usage?.let { WidgetArt.mascot(context, pose) })
                setContentDescription(R.id.mascot, "Greet Klaude")
                setOnClickPendingIntent(R.id.usage, if (id < 0) null else open)
                setOnClickPendingIntent(R.id.mascot, if (usage == null || id < 0) null else wave)
            }
        }
    }
}
