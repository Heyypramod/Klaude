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
                .forEach { id -> manager.updateAppWidget(id, views(context, id, null, "")) }
        }

        private fun render(context: Context, manager: AppWidgetManager, id: Int, tapped: Boolean = false) {
            val sample = SampleUsage(context)
            if (!sample.isEnabled()) {
                manager.updateAppWidget(id, views(context, id, null, ""))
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
            val state = mascotState(time, local.dayOfWeek.value >= 6, false, false, tapped)
            val icon = when {
                state.reaction == MascotReaction.WAVE -> "👋"
                state.hasCoffee -> "☕"
                else -> "●"
            }
            manager.updateAppWidget(id, views(context, id, usage, icon))
        }

        internal fun views(context: Context, id: Int, usage: WidgetUsage?, icon: String): RemoteViews {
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
                setTextViewText(R.id.widget_status, if (usage == null) "Claude · Disconnected" else "Claude · Sample data")
                setViewVisibility(R.id.widget_quotas, if (usage == null) View.GONE else View.VISIBLE)
                setViewVisibility(R.id.mascot, if (usage == null) View.GONE else View.VISIBLE)
                setTextViewText(R.id.session, usage?.session?.text.orEmpty())
                setTextViewText(R.id.weekly, usage?.weekly?.text.orEmpty())
                setTextViewText(R.id.session_reset, usage?.session?.reset.orEmpty())
                setTextViewText(R.id.weekly_reset, usage?.weekly?.reset.orEmpty())
                setProgressBar(R.id.session_meter, 100, usage?.session?.percent ?: 0, false)
                setProgressBar(R.id.weekly_meter, 100, usage?.weekly?.percent ?: 0, false)
                setTextViewText(R.id.mascot, icon)
                setContentDescription(R.id.mascot, "Greet Klaude")
                setOnClickPendingIntent(R.id.usage, open)
                setOnClickPendingIntent(R.id.mascot, if (usage == null) null else wave)
            }
        }
    }
}
