package com.klaude.widget

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import com.klaude.env.EnvStore
import com.klaude.security.LocalData
import com.klaude.security.SafeLog
import com.klaude.sync.ClaudeSync

/**
 * A 15-minute inexact job while a widget is placed or you are signed in: fetches live Claude usage,
 * refreshes the reset countdowns, Clawd's baseline (time of day, sleep, hearts) and, when a location
 * is set, the hourly weather.
 */
class WidgetClock : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        val app = applicationContext
        Thread {
            try {
                EnvStore.refreshIfDue(app)
                // Signed in: fetch live numbers (this also redraws). Otherwise just redraw.
                if (ClaudeSync.sync(app) == null) UsageWidget.refresh(app)
            } catch (e: Exception) {
                SafeLog.warn("Scheduled refresh failed", e)
            } finally {
                jobFinished(params, false)
            }
        }.start()
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean = false

    companion object {
        internal fun updateSchedule(context: Context, enabled: Boolean) {
            val scheduler = context.getSystemService(JobScheduler::class.java) ?: return
            val id = LocalData.USAGE_REFRESH_JOB_ID
            if (!enabled) {
                scheduler.cancel(id)
            } else if (scheduler.getPendingJob(id) == null) {
                // Not persisted (no boot permission): after a restart, a placed widget's first update or opening
                // the app schedules it again.
                scheduler.schedule(JobInfo.Builder(id, ComponentName(context, WidgetClock::class.java))
                    .setPeriodic(15 * 60 * 1000L).setPersisted(false).build())
            }
        }

        /** Signed in or a widget placed: keep the 15-minute job (Android's shortest period). */
        internal fun sync(context: Context, widgets: Boolean) = updateSchedule(context, widgets || ClaudeSync.signedIn(context))
    }
}
