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
import android.graphics.Bitmap
import android.widget.ViewFlipper
import com.klaude.usage.QuotaPeriod
import com.klaude.usage.QuotaWindow
import com.klaude.usage.UsageSnapshot
import com.klaude.widget.WidgetUsage
import com.klaude.widget.UsageWidget
import com.klaude.widget.WidgetClock
import com.klaude.widget.MascotClip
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
            "captureWidgetSizes" to { captureWidgets(context) },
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
        val preferences = context.getSharedPreferences("sample_usage", Context.MODE_PRIVATE)
        check(preferences.edit().putLong("start", 1).putBoolean("enabled", true).commit())
        val scheduler = checkNotNull(context.getSystemService(JobScheduler::class.java))
        WidgetClock.updateSchedule(context, true)
        check(scheduler.getPendingJob(LocalData.USAGE_REFRESH_JOB_ID) != null)
        LocalData.disconnect(context)
        LocalData.disconnect(context)
        check(vault.read(LocalVault.Entry.CREDENTIAL) == LocalVault.Read.Missing)
        check(vault.read(LocalVault.Entry.USAGE) == LocalVault.Read.Missing)
        check(!keys().containsAlias(LocalVault.KEY_ALIAS))
        check(!File(context.noBackupFilesDir, "vault").exists())
        check(scheduler.getPendingJob(LocalData.USAGE_REFRESH_JOB_ID) == null)
        check(preferences.all == mapOf("disconnected" to true))
        val snapshot = UsageSnapshot(
            mapOf(QuotaPeriod.SESSION to QuotaWindow("5h", 62, null)),
            Instant.EPOCH,
        )
        runOnMainSync {
            val first = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
            val second = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
            second.eraseColor(android.graphics.Color.WHITE)
            val clip = MascotClip(listOf(first, second))
            val idle = com.klaude.widget.PetScene.clip(8, 75, null, 0, true, true)
            check(idle.playback(true).size == 20)
            val morning = idle.playback(false).single()
            for (other in listOf(
                com.klaude.widget.PetScene.clip(0, 75, null, 0, true, false),
                com.klaude.widget.PetScene.clip(8, 20, null, 0, true, false),
                com.klaude.widget.PetScene.clip(8, 75, 95, 0, true, false),
                com.klaude.widget.PetScene.clip(8, 75, null, 2, true, false),
            )) check(!morning.sameAs(other.playback(false).single()))
            val before = UsageWidget.views(context, -1, WidgetUsage.from(snapshot, Instant.EPOCH), clip = clip)
            val widget = before.apply(context, null)
            val flipper = widget.findViewById<ViewFlipper>(R.id.mascot_flip)
            check(if (android.os.Build.VERSION.SDK_INT >= 31) flipper?.childCount == 2 else flipper == null)
            check(clip.playback(false).size == 1)
            UsageWidget.views(context, 0, null, disconnected = true).reapply(context, widget)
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
        check(runCatching { UsageWidget.views(context, 0, display) }.exceptionOrNull() is IllegalArgumentException)
        runOnMainSync {
            val widget = UsageWidget.views(context, 0, null).apply(context, null)
            check(widget.findViewById<TextView>(R.id.widget_status).text == "Usage unavailable")
            check(widget.findViewById<TextView>(R.id.session_percent).text.isEmpty())
            check(widget.findViewById<TextView>(R.id.weekly_reset).text == "Reset unavailable")
        }
        check(context.checkSelfPermission("android.permission.ACCESS_FINE_LOCATION") == PackageManager.PERMISSION_DENIED)
    }

    private fun captureWidgets(context: Context) {
        val now = Instant.now()
        val input = org.json.JSONObject().put("captured_at", now.epochSecond).put("rate_limits",
            org.json.JSONObject().put("five_hour", org.json.JSONObject().put("used_percentage", 62).put("resets_at", now.epochSecond+8040))
                .put("seven_day", org.json.JSONObject().put("used_percentage", 38).put("resets_at", now.epochSecond+288000)))
        com.klaude.QuotaImport.save(context, input)
        val snapshot = checkNotNull(com.klaude.QuotaImport.read(context))
        check(snapshot.windows.size == 2)
        runOnMainSync {
            for ((name, mode) in listOf("light" to 16, "dark" to 32)) {
                val config = android.content.res.Configuration(context.resources.configuration)
                config.uiMode = (config.uiMode and 48.inv()) or mode
                val themed = context.createConfigurationContext(config)
                for ((size, width, height) in listOf(Triple("square",158,158), Triple("wide",318,158), Triple("large",318,318))) {
                    val layout = when(size) { "square" -> R.layout.widget_square; "large" -> R.layout.widget_large; else -> R.layout.usage_widget }
                    val host = android.widget.FrameLayout(themed)
                    val view = UsageWidget.views(themed, -1, WidgetUsage.from(snapshot, now, true), animate=false, previewLayout=layout).apply(themed,host)
                    val density = themed.resources.displayMetrics.density
                    val w = (width*density).toInt()
                    val h = (height*density).toInt()
                    view.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY))
                    view.layout(0,0,w,h)
                    check(view.findViewById<TextView>(R.id.session_percent).text == "62%")
                    val bitmap = Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888)
                    view.draw(android.graphics.Canvas(bitmap))
                    File(context.filesDir,"$size-$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG,100,it) }
                }
            }
        }
    }

    private fun keys() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
}
