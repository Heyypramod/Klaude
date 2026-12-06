package com.klaude.security

import android.app.job.JobScheduler
import android.content.Context
import com.klaude.widget.UsageWidget

internal object LocalData {
    // Reserved for a future local refresh JobService. Demo mode never enqueues it.
    const val USAGE_REFRESH_JOB_ID = 0x4B4C

    fun disconnect(context: Context) {
        context.getSystemService(JobScheduler::class.java)?.cancel(USAGE_REFRESH_JOB_ID)
        val sample = runCatching {
            val prefs = context.getSharedPreferences("sample_usage", Context.MODE_PRIVATE)
            check(prefs.edit().clear().putBoolean("disconnected", true).commit())
        }
        val vault = runCatching { LocalVault(context).wipe() }
        UsageWidget.showDisconnected(context)
        sample.getOrThrow()
        vault.getOrThrow()
    }
}
