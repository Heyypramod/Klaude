package com.klaude.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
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
    }

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) {
        render(context, manager, id)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action != WAVE || !SampleUsage(context).isEnabled()) return
        val manager = AppWidgetManager.getInstance(context)
        val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        if (id in manager.getAppWidgetIds(ComponentName(context, UsageWidget::class.java))) {
            val pending = goAsync()
            render(context, manager, id, tapped = true)
            android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                try {
                    render(context, manager, id)
                } finally {
                    pending.finish()
                }
            }, 1400)
        }
    }

    companion object {
        private const val WAVE = "com.klaude.widget.WAVE"

        fun refresh(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            manager.getAppWidgetIds(ComponentName(context, UsageWidget::class.java))
                .forEach { render(context, manager, it) }
        }

        fun showDisconnected(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            manager.getAppWidgetIds(ComponentName(context, UsageWidget::class.java))
                .forEach { id -> manager.updateAppWidget(id, views(context, id, null)) }
        }

        private fun render(context: Context, manager: AppWidgetManager, id: Int, tapped: Boolean = false) {
            val sample = SampleUsage(context)
            if (!sample.isEnabled()) {
                manager.updateAppWidget(id, views(context, id, null))
                return
            }
            val now = Instant.now()
            val usage = WidgetUsage.from(sample.snapshot(now), now)
            val local = LocalDateTime.now()
            val time = when (local.hour) {
                in 5..9 -> TimeOfDay.MORNING
                in 10..16 -> TimeOfDay.DAY
                in 17..20 -> TimeOfDay.EVENING
                else -> TimeOfDay.NIGHT
            }
            val settings = context.getSharedPreferences("sample_usage", Context.MODE_PRIVATE)
            val reduced = settings.getBoolean("reducedMotion", false) || !settings.getBoolean("animation", true)
            val state = mascotState(time, local.dayOfWeek.value >= 6, false, reduced, tapped)
            val pose = when {
                state.reaction == MascotReaction.WAVE -> 3
                state.reaction == MascotReaction.MUG_GREETING -> 15
                state.hasCoffee -> 10
                state.weekend -> 7
                time == TimeOfDay.MORNING && !reduced -> 8
                time == TimeOfDay.EVENING -> 9
                else -> 0
            }
            manager.updateAppWidget(id, views(context, id, usage, pose, settings.getBoolean("ambient", true), state.hasCoffee))
        }

        internal fun views(
            context: Context, id: Int, usage: WidgetUsage?, pose: Int = 0, ambient: Boolean = true,
            night: Boolean = false,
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
                setInt(R.id.atmosphere, "setBackgroundResource",
                    if (night) R.drawable.widget_atmosphere_night else R.drawable.widget_atmosphere_day)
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
