package com.klaude.security

import android.app.job.JobScheduler
import android.content.Context
import com.klaude.Prefs
import com.klaude.env.EnvStore
import com.klaude.pet.PetHost
import com.klaude.widget.UsageWidget

internal object LocalData {
    /** The widget's periodic refresh job. */
    const val USAGE_REFRESH_JOB_ID = 0x4B4C

    /** Wipes everything Klaude stored: the Claude sign-in, usage, settings, the pet, location and weather. */
    fun disconnect(context: Context) {
        context.getSystemService(JobScheduler::class.java)?.cancel(USAGE_REFRESH_JOB_ID)
        val sample = runCatching {
            check(Prefs.of(context).edit().clear().putBoolean("disconnected", true).commit())
        }
        val vault = runCatching { LocalVault(context).wipe() }
        com.klaude.sync.ClaudeAccount.clearWebData()
        val local = runCatching {
            PetHost.clear(context)
            EnvStore.clear(context)
            com.klaude.update.Updates.clear(context)
            context.getSharedPreferences("klaude_music", Context.MODE_PRIVATE).edit().clear().commit() // older builds
        }
        UsageWidget.showDisconnected(context)
        sample.getOrThrow()
        vault.getOrThrow()
        local.getOrThrow()
    }
}
