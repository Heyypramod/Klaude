package com.klaude.security

import android.app.Activity
import android.app.Instrumentation
import android.app.job.JobScheduler
import android.content.Context
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.View
import android.widget.TextView
import com.klaude.R
import com.klaude.SampleUsage
import com.klaude.usage.QuotaPeriod
import com.klaude.usage.QuotaWindow
import com.klaude.usage.UsageSnapshot
import com.klaude.widget.WidgetUsage
import com.klaude.widget.UsageWidget
import com.klaude.widget.WidgetClock
import java.io.File
import java.security.KeyStore
import java.time.Instant

class VaultTestRunner : Instrumentation() {
    override fun onCreate(arguments: Bundle?) {
        super.onCreate(arguments)
        start()
    }

    override fun onStart() {
        val context = targetContext
        val vault = LocalVault(context)
        val cases = linkedMapOf<String, () -> Unit>(
            "roundTripAndFreshNonce" to { roundTrip(context, vault) },
            "missingAndReplacedKey" to { missingAndReplacedKey(vault) },
            "disconnectWipesLocalData" to { disconnect(context, vault) },
            "widgetBoundaryAndNetworkPermission" to { boundary(context) },
        )
        val report = StringBuilder()
        var failed = false
        for ((name, test) in cases) {
            val result = runCatching {
                LocalData.disconnect(context)
                try {
                    test()
                } finally {
                    LocalData.disconnect(context)
                }
            }
            if (result.isFailure) failed = true
            report.appendLine(if (result.isSuccess) "PASS $name" else "FAIL $name: ${result.exceptionOrNull()}")
        }
        finish(if (failed) Activity.RESULT_CANCELED else Activity.RESULT_OK, Bundle().apply {
            putString("stream", "\n$report")
        })
    }

    private fun roundTrip(context: Context, vault: LocalVault) {
        val token = "synthetic token used by the vault test".encodeToByteArray()
        val file = File(context.noBackupFilesDir, "vault/credential")
        vault.write(LocalVault.Entry.CREDENTIAL, token)
        val first = file.readBytes()
        vault.write(LocalVault.Entry.CREDENTIAL, token)
        val second = file.readBytes()
        check(!first.copyOfRange(1, 13).contentEquals(second.copyOfRange(1, 13))) { "Nonce reused" }
        check(!second.decodeToString().contains(token.decodeToString())) { "Plaintext stored" }
        val read = vault.read(LocalVault.Entry.CREDENTIAL) as LocalVault.Read.Found
        check(read.bytes.contentEquals(token)) { "Recovered payload differs" }
        read.bytes.fill(0)
        val key = keys().getKey(LocalVault.KEY_ALIAS, null)
        check(key != null && key.encoded == null) { "Key must be non-exportable" }
        second[second.lastIndex] = (second.last().toInt() xor 1).toByte()
        file.writeBytes(second)
        check(vault.read(LocalVault.Entry.CREDENTIAL) == LocalVault.Read.ReconnectRequired)
    }

    private fun missingAndReplacedKey(vault: LocalVault) {
        vault.write(LocalVault.Entry.CREDENTIAL, "synthetic credential".encodeToByteArray())
        keys().deleteEntry(LocalVault.KEY_ALIAS)
        check(vault.read(LocalVault.Entry.CREDENTIAL) == LocalVault.Read.ReconnectRequired)
        vault.write(LocalVault.Entry.USAGE, "synthetic usage snapshot".encodeToByteArray())
        check(vault.read(LocalVault.Entry.CREDENTIAL) == LocalVault.Read.ReconnectRequired)
        vault.wipe()
        vault.write(LocalVault.Entry.CREDENTIAL, "reconnected".encodeToByteArray())
        val recovered = vault.read(LocalVault.Entry.CREDENTIAL) as LocalVault.Read.Found
        check(recovered.bytes.decodeToString() == "reconnected")
        recovered.bytes.fill(0)
    }

    private fun disconnect(context: Context, vault: LocalVault) {
        vault.write(LocalVault.Entry.CREDENTIAL, "synthetic credential".encodeToByteArray())
        vault.write(LocalVault.Entry.USAGE, "synthetic usage snapshot".encodeToByteArray())
        val demo = SampleUsage(context)
        demo.enable()
        demo.snapshot()
        val scheduler = checkNotNull(context.getSystemService(JobScheduler::class.java))
        WidgetClock.updateSchedule(context, true)
        check(scheduler.getPendingJob(LocalData.USAGE_REFRESH_JOB_ID) != null)
        LocalData.disconnect(context)
        LocalData.disconnect(context)
        check(vault.read(LocalVault.Entry.CREDENTIAL) == LocalVault.Read.Missing)
        check(vault.read(LocalVault.Entry.USAGE) == LocalVault.Read.Missing)
        check(!keys().containsAlias(LocalVault.KEY_ALIAS))
        check(!File(context.noBackupFilesDir, "vault").exists())
        check(!demo.isEnabled())
        check(scheduler.getPendingJob(LocalData.USAGE_REFRESH_JOB_ID) == null)
        check(context.getSharedPreferences("sample_usage", Context.MODE_PRIVATE).all.isEmpty())
        val snapshot = UsageSnapshot(
            mapOf(QuotaPeriod.SESSION to QuotaWindow("5h", 62, null)),
            Instant.EPOCH,
        )
        runOnMainSync {
            val before = UsageWidget.views(context, 0, WidgetUsage.from(snapshot, Instant.EPOCH))
            val widget = before.apply(context, null)
            UsageWidget.views(context, 0, null).reapply(context, widget)
            check(widget.findViewById<TextView>(R.id.widget_status).text == "Claude · Disconnected")
            check(widget.findViewById<View>(R.id.widget_quotas).visibility == View.GONE)
            check(widget.findViewById<TextView>(R.id.session).text.isEmpty())
            check(widget.findViewById<TextView>(R.id.weekly_reset).text.isEmpty())
        }
    }

    private fun boundary(context: Context) {
        val now = Instant.parse("2026-12-01T00:00:00Z")
        val snapshot = UsageSnapshot(
            mapOf(QuotaPeriod.SESSION to QuotaWindow("<synthetic account metadata>", 62, now.plusSeconds(3600))),
            now,
        )
        val display = WidgetUsage.from(snapshot, now)
        check(display.session == WidgetUsage.Meter("5h session · 62%", 62, "Resets in 1h 0m"))
        check(display.weekly == WidgetUsage.Meter("7d weekly", 0, "Unavailable"))
        check(context.checkSelfPermission("android.permission.INTERNET") == PackageManager.PERMISSION_DENIED)
    }

    private fun keys() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
}
