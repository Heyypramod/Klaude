package com.klaude.widget

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import com.klaude.security.LocalData

class WidgetClock : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        UsageWidget.refresh(this)
        return false
    }

    override fun onStopJob(params: JobParameters): Boolean = false

    companion object {
        internal fun updateSchedule(context: Context, enabled: Boolean) {
            val scheduler = context.getSystemService(JobScheduler::class.java) ?: return
            val id = LocalData.USAGE_REFRESH_JOB_ID
            if (!enabled) {
                scheduler.cancel(id)
            } else if (scheduler.getPendingJob(id) == null) {
                scheduler.schedule(JobInfo.Builder(id, ComponentName(context, WidgetClock::class.java))
                    .setPeriodic(15 * 60 * 1000L).build())
            }
        }
    }
}
