package com.klaude.security

import android.app.Activity
import android.app.Instrumentation
import android.app.job.JobScheduler
import android.content.Context
import android.os.Build
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.RemoteViews
import android.widget.TextView
import com.klaude.Prefs
import com.klaude.QuotaImport
import com.klaude.R
import com.klaude.env.EnvStore
import com.klaude.pet.PetHost
import com.klaude.sync.ClaudeAccount
import com.klaude.sync.ClaudeSync
import com.klaude.usage.ClaudeLive
import com.klaude.usage.Freshness
import com.klaude.usage.Provider
import com.klaude.usage.ProviderUsage
import com.klaude.usage.QuotaPeriod
import com.klaude.usage.QuotaWindow
import com.klaude.usage.Redact
import com.klaude.usage.UsageSnapshot
import com.klaude.usage.WindowLabels
import com.klaude.widget.UsageWidget
import com.klaude.widget.WidgetClock
import com.klaude.widget.WidgetModel
import com.klaude.widget.resetLabel
import com.mochi.android.PetStore
import com.mochi.engine.Clips
import com.mochi.engine.PetEvent
import com.mochi.engine.PetState
import com.mochi.engine.PetStateCodec
import com.mochi.env.GeoPoint
import com.mochi.env.Theme
import org.json.JSONObject
import java.io.File
import java.security.KeyStore
import java.time.Duration
import java.time.Instant

/**
 * On-device checks, run in CI on an emulator. Each case prints PASS or FAIL; the script counts them.
 * With `-e seed true` it instead leaves synthetic, clearly test-only data in place for app screenshots.
 */
class VaultTestRunner : Instrumentation() {
    private var seed = false

    override fun onCreate(arguments: Bundle?) {
        super.onCreate(arguments)
        seed = arguments?.getString("seed") == "true"
        start()
    }

    override fun onStart() {
        val context = targetContext
        if (seed) {
            val result = runCatching { seedForScreens(context) }
            finish(if (result.isSuccess) Activity.RESULT_OK else Activity.RESULT_CANCELED,
                Bundle().apply { putString("stream", "\n" + (if (result.isSuccess) "SEEDED" else "SEED FAILED: ${result.exceptionOrNull()}") + "\n") })
            return
        }
        val vault = LocalVault(context)
        val cases = linkedMapOf<String, () -> Unit>(
            "roundTripAndFreshNonce" to { roundTrip(context, vault) },
            "missingAndReplacedKey" to { missingAndReplacedKey(vault) },
            "disconnectWipesLocalData" to { disconnect(context, vault) },
            "captureWidgetSizes" to { captureWidgets(context) },
            "widgetBoundaryAndPermissions" to { boundary(context) },
            "happinessPersistsAcrossRestart" to { happiness(context) },
            "credentialsNeverReachWidgetOrLogs" to { credentials(context, vault) },
            "providerFreshnessStates" to { freshness(context) },
            "themeComesFromSettingNotClock" to { theme(context) },
            "liveSignInEncryptedAndSignOutClears" to { liveSignIn(context, vault) },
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

    // ---- vault ---------------------------------------------------------------------------------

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
        connect(context)
        vault.write(LocalVault.Entry.CREDENTIAL, "synthetic credential".encodeToByteArray())
        vault.write(LocalVault.Entry.USAGE, "synthetic usage snapshot".encodeToByteArray())
        // A file left behind by the removed Codex feature still goes with everything else.
        File(context.noBackupFilesDir, "vault/codex").writeBytes(byteArrayOf(1, 2, 3))
        check(Prefs.of(context).edit().putLong("start", 1).putString("theme", "DARK").commit())
        PetHost.send(context, PetEvent.Hug)
        EnvStore.setManual(context, GeoPoint(51.5, -0.1))
        context.getSharedPreferences("klaude_music", Context.MODE_PRIVATE).edit().putBoolean("playing", true).commit() // left by an older build
        val scheduler = checkNotNull(context.getSystemService(JobScheduler::class.java))
        WidgetClock.updateSchedule(context, true)
        check(scheduler.getPendingJob(LocalData.USAGE_REFRESH_JOB_ID) != null)
        LocalData.disconnect(context)
        LocalData.disconnect(context)
        for (entry in LocalVault.Entry.entries) check(vault.read(entry) == LocalVault.Read.Missing) { "$entry survived" }
        check(!keys().containsAlias(LocalVault.KEY_ALIAS))
        check(!File(context.noBackupFilesDir, "vault").exists())
        check(scheduler.getPendingJob(LocalData.USAGE_REFRESH_JOB_ID) == null)
        check(Prefs.of(context).all == mapOf("disconnected" to true)) { "Settings survived: ${Prefs.of(context).all.keys}" }
        for (file in listOf("mochi", "klaude_env", "klaude_music"))
            check(context.getSharedPreferences(file, Context.MODE_PRIVATE).all.isEmpty()) { "$file survived" }
        onMain {
            val frame = UsageWidget.frame(context, PetEvent.Tick, Instant.now())
            val widget = UsageWidget.views(context, R.layout.usage_widget, 318, 158, frame, Prefs.ThemeMode.LIGHT, false).apply(context, null)
            check(widget.findViewById<TextView>(R.id.widget_status)!!.text == "Disconnected")
            check(widget.findViewById<View>(R.id.widget_logo)!!.contentDescription == "Claude usage, Disconnected")
            check(widget.findViewById<View>(R.id.widget_headline)!!.visibility == View.GONE)
            check(widget.findViewById<View>(R.id.widget_quotas)!!.visibility == View.GONE)
            check(widget.findViewById<View>(R.id.hearts)!!.visibility == View.GONE)
            check(widget.findViewById<TextView>(R.id.widget_updated)!!.text == "Open Klaude to import")
        }
        check(context.getSharedPreferences("mochi", Context.MODE_PRIVATE).all.isEmpty()) { "Rendering recreated the pet" }
    }

    // ---- widget --------------------------------------------------------------------------------

    private fun claudeFile(captured: Instant, session: Int, sessionReset: Long, weekly: Int, weeklyReset: Long) =
        JSONObject().put("captured_at", captured.epochSecond).put("rate_limits", JSONObject()
            .put("five_hour", JSONObject().put("used_percentage", session).put("resets_at", sessionReset))
            .put("seven_day", JSONObject().put("used_percentage", weekly).put("resets_at", weeklyReset)))

    private fun connect(context: Context) = check(Prefs.of(context).edit().remove("disconnected").commit())

    private fun render(context: Context, size: String, mode: Prefs.ThemeMode, night: Boolean, frame: UsageWidget.Frame): View {
        val (layout, w, h) = when (size) {
            "square" -> Triple(R.layout.widget_square, 158, 158)
            "large" -> Triple(R.layout.widget_large, 318, 318)
            else -> Triple(R.layout.usage_widget, 318, 158)
        }
        return renderAt(context, layout, w, h, mode, night, frame)
    }

    private fun renderAt(context: Context, layout: Int, w: Int, h: Int, mode: Prefs.ThemeMode, night: Boolean, frame: UsageWidget.Frame): View {
        val config = android.content.res.Configuration(context.resources.configuration)
        config.uiMode = (config.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK.inv()) or
            (if (night) android.content.res.Configuration.UI_MODE_NIGHT_YES else android.content.res.Configuration.UI_MODE_NIGHT_NO)
        config.densityDpi = 420 // a typical phone, so captures are sharp whatever the emulator's density
        val themed = context.createConfigurationContext(config)
        val view = UsageWidget.views(themed, layout, w, h, frame, mode, false).apply(themed, FrameLayout(themed))
        val density = themed.resources.displayMetrics.density
        val pw = (w * density).toInt(); val ph = (h * density).toInt()
        view.measure(View.MeasureSpec.makeMeasureSpec(pw, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(ph, View.MeasureSpec.EXACTLY))
        view.layout(0, 0, pw, ph)
        return view
    }

    private fun save(context: Context, view: View, name: String) {
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(android.graphics.Canvas(bitmap))
        File(context.filesDir, "captures").mkdirs()
        File(context.filesDir, "captures/$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private val ROOM_PHRASES = listOf("plenty left", "over halfway", "running low", "nearly out", "limit reached")

    /** The headline's text (its content description) when shown, else null. */
    private fun headline(view: View): String? = view.findViewById<View>(R.id.widget_headline)!!
        .takeIf { it.visibility == View.VISIBLE }?.contentDescription?.toString()

    /** The headline is drawn in Newsreader into an image; it must be laid out at its full width. */
    private fun checkHeadlineFits(view: View, what: String) {
        val iv = view.findViewById<android.widget.ImageView>(R.id.widget_headline)!!
        if (iv.visibility != View.VISIBLE) return
        val d = checkNotNull(iv.drawable) { "$what: headline has no image" }
        check(d.intrinsicHeight in 1..(40 * iv.resources.displayMetrics.density).toInt()) { "$what: headline ${d.intrinsicHeight}px tall" }
        check(iv.width >= d.intrinsicWidth - 1) { "$what: headline clipped to ${iv.width} of ${d.intrinsicWidth}px (${headline(view)})" }
    }

    private fun texts(view: View): List<String> = when (view) {
        is TextView -> listOf(view.text.toString())
        is ViewGroup -> (0 until view.childCount).flatMap { texts(view.getChildAt(it)) }
        else -> emptyList()
    } + listOfNotNull(view.contentDescription?.toString())

    private fun captureWidgets(context: Context) {
        connect(context)
        val now = Instant.now()
        EnvStore.setManual(context, GeoPoint(51.5, -0.1))
        val states = linkedMapOf<String, () -> Unit>(
            "fresh" to { QuotaImport.save(context, claudeFile(now, 62, now.epochSecond + 8040, 38, now.epochSecond + 288000)) },
            "stale" to { QuotaImport.save(context, claudeFile(now.minus(Duration.ofHours(2)), 47, now.epochSecond + 3600, 71, now.epochSecond + 200000)) },
            "near-limit" to { QuotaImport.save(context, claudeFile(now, 94, now.epochSecond + 1500, 88, now.epochSecond + 90000)) },
            "rain" to {
                QuotaImport.save(context, claudeFile(now, 35, now.epochSecond + 12000, 22, now.epochSecond + 400000))
                context.getSharedPreferences("klaude_env", Context.MODE_PRIVATE).edit()
                    .putLong("weatherAt", now.toEpochMilli()).putInt("weatherCode", 63).putFloat("wind", 12f).commit()
            },
            "nodata" to { LocalVault(context).delete(LocalVault.Entry.USAGE) },
        )
        PetHost.clear(context)
        for ((state, setup) in states) {
            setup()
            val frame = UsageWidget.frame(context, PetEvent.QuotaChanged, Instant.now())
            // One import shows no change in usage, so Clawd sleeps instead of following the fill.
            if (state == "fresh") check(frame.plan?.activity == com.mochi.engine.Activity.SLEEP && frame.plan?.using == false) { "${frame.plan}" }
            if (state != "nodata") check(frame.model.freshness == if (state == "stale") Freshness.STALE else Freshness.FRESH) { "$state: ${frame.model.freshness}" }
            else check(frame.model.freshness == Freshness.UNAVAILABLE && frame.model.sessionPercent == "–")
            onMain {
                for ((theme, night) in listOf("light" to false, "dark" to true)) for (size in listOf("square", "wide", "large")) {
                    val mode = if (night) Prefs.ThemeMode.DARK else Prefs.ThemeMode.LIGHT
                    val view = render(context, size, mode, night, frame)
                    val shown = texts(view)
                    when (state) {
                        "fresh" -> check(view.findViewById<TextView>(R.id.session_percent)!!.text == "62%" && "5-hour session" in shown) { "$size $shown" }
                        "stale" -> check(view.findViewById<View>(R.id.widget_updated)!!.visibility == View.VISIBLE &&
                            view.findViewById<TextView>(R.id.widget_updated)!!.text.startsWith("Updated 2h ago"))
                        "nodata" -> check(view.findViewById<TextView>(R.id.session_reset)!!.text == "No data")
                    }
                    if (size != "square") {
                        // Never cut short: a part that doesn't fit is left out, so the drawn line is never clipped.
                        checkHeadlineFits(view, "$size $state")
                        val line = headline(view)
                        when (state) {
                            "fresh" -> if (size == "large") check(line != null && line.endsWith(", over halfway")) { "$size $line" }
                            "near-limit" -> if (size == "large") check(line != null && line.endsWith(", nearly out")) { "$size $line" }
                            "stale", "nodata" -> check(line == null || ROOM_PHRASES.none { it in line }) { "$size $state: $line" }
                        }
                        if (state == "fresh" && size == "wide") {
                            // At a typical phone's 4×2 size the whole line fits.
                            val config = android.content.res.Configuration(context.resources.configuration).apply { densityDpi = 420 }
                            val themed = context.createConfigurationContext(config)
                            val roomy = UsageWidget.views(themed, R.layout.usage_widget, 420, 190, frame, mode, false).apply(themed, FrameLayout(themed))
                            check(headline(roomy)?.endsWith(", over halfway") == true) { "420dp wide widget dropped the phrase: ${headline(roomy)}" }
                        }
                    }
                    save(context, view, "$size-$theme-$state")
                    if (state == "fresh") save(context, view, "$size-$theme") // the names earlier releases used
                }
                // The size a Pixel-size phone's launcher gives a 4×2 widget (358 × 224 dp, measured from the
                // pinned widget in CI): it must get the wide layout with a full-height picture, not a strip.
                if (state == "fresh") for ((theme, night) in listOf("light" to false, "dark" to true)) {
                    check(com.klaude.widget.WidgetShape.of(358, 224) == com.klaude.widget.WidgetShape.WIDE)
                    val view = renderAt(context, R.layout.usage_widget, 358, 224, if (night) Prefs.ThemeMode.DARK else Prefs.ThemeMode.LIGHT, night, frame)
                    val d = view.resources.displayMetrics.density
                    val stage = view.findViewById<View>(R.id.stage)!!
                    check(stage.height >= (190 * d).toInt() && stage.width >= (150 * d).toInt()) { "4×2 tile ${stage.width / d}×${stage.height / d} dp" }
                    checkHeadlineFits(view, "4×2")
                    save(context, view, "wide-4x2-$theme")
                }
                // System theme: on Android 12+ both versions travel with the widget and the launcher picks.
                for (night in listOf(false, true)) save(context, render(context, "wide", Prefs.ThemeMode.SYSTEM, night, frame),
                    "wide-system-${if (night) "dark" else "light"}-$state")
            }
            if (state == "rain") context.getSharedPreferences("klaude_env", Context.MODE_PRIVATE).edit().clear().commit()
        }
        // The widget picker's previews (previewLayout): they must inflate as RemoteViews and show no numbers.
        onMain {
            for ((name, layout, w, h) in listOf(Quad("wide", R.layout.widget_preview_wide, 318, 158),
                    Quad("square", R.layout.widget_preview_square, 158, 158), Quad("large", R.layout.widget_preview_large, 318, 318)))
                for (night in listOf(false, true)) {
                    val config = android.content.res.Configuration(context.resources.configuration)
                    config.uiMode = (config.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK.inv()) or
                        (if (night) android.content.res.Configuration.UI_MODE_NIGHT_YES else android.content.res.Configuration.UI_MODE_NIGHT_NO)
                    config.densityDpi = 420
                    val themed = context.createConfigurationContext(config)
                    val view = RemoteViews(context.packageName, layout).apply(themed, FrameLayout(themed))
                    val d = themed.resources.displayMetrics.density
                    view.measure(View.MeasureSpec.makeMeasureSpec((w * d).toInt(), View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec((h * d).toInt(), View.MeasureSpec.EXACTLY))
                    view.layout(0, 0, view.measuredWidth, view.measuredHeight)
                    check(texts(view).none { "%" in it }) { "A percentage in the $name preview: ${texts(view)}" }
                    save(context, view, "picker-$name-${if (night) "dark" else "light"}")
                }
        }
        // Usage rising between two imports: Clawd wakes and roams the platform.
        PetHost.clear(context)
        check(Prefs.of(context).edit().putString("provider", "CLAUDE").commit())
        QuotaImport.save(context, claudeFile(now.minus(Duration.ofMinutes(10)), 55, now.epochSecond + 8040, 38, now.epochSecond + 288000))
        UsageWidget.frame(context, PetEvent.QuotaChanged, Instant.now())
        QuotaImport.save(context, claudeFile(now, 62, now.epochSecond + 8040, 38, now.epochSecond + 288000))
        val roaming = UsageWidget.frame(context, PetEvent.QuotaChanged, Instant.now())
        // While Claude is in use Clawd roams, day or night, and pulls random ClawdMoji moves at his stops.
        check(roaming.plan?.using == true && roaming.plan?.activity == com.mochi.engine.Activity.ROAM) { "${roaming.plan}" }
        val stops = (0 until 40).map { com.klaude.clawd.ClawdSprites.nameFor(roaming.plan!!.copy(
            clip = "walk", clipStartedAt = Instant.ofEpochSecond(1_800_000_000L + it * 8L))) }
        val moves = com.klaude.clawd.ClawdSprites.MOVES.map { it.first }.toSet()
        check(stops.count { it in moves } in 8..32 && stops.none { it == "sleep" }) { "Roaming stops: $stops" }
        check(stops.filter { it in moves }.toSet().size >= 5) { "Too few different moves: $stops" }
        onMain {
            for ((theme, night) in listOf("light" to false, "dark" to true)) for (size in listOf("square", "wide", "large"))
                save(context, render(context, size, if (night) Prefs.ThemeMode.DARK else Prefs.ThemeMode.LIGHT, night, roaming), "$size-$theme-roaming")
        }
        // Behaviour poses on the real widget, for visual review.
        check(Prefs.of(context).edit().putString("provider", "CLAUDE").commit())
        QuotaImport.save(context, claudeFile(now, 62, now.epochSecond + 8040, 38, now.epochSecond + 288000))
        val base = UsageWidget.frame(context, PetEvent.Tick, Instant.now())
        onMain {
            for (clip in listOf("idle_breathe", "happy_bounce", "coffee_sip", "groove", "typing", "limit_warning",
                    "night_sleep", "umbrella_walk", "hug", "confetti")) {
                val plan = base.plan!!.copy(clip = clip, mood = Clips.spec(clip).mood ?: base.plan!!.mood)
                val frame = UsageWidget.Frame(base.model, plan, base.hearts, base.sky, base.now)
                save(context, render(context, "wide", Prefs.ThemeMode.LIGHT, false, frame), "pose-$clip")
            }
            for (hearts in listOf(3f, 1.75f, 0.5f)) {
                val frame = UsageWidget.Frame(base.model, base.plan!!.copy(hearts = hearts), hearts, base.sky, base.now)
                save(context, render(context, "square", Prefs.ThemeMode.LIGHT, false, frame), "hearts-$hearts")
            }
        }
    }

    private fun boundary(context: Context) {
        connect(context)
        check(runCatching { QuotaWindow("Daily limit", 10, null) }.exceptionOrNull() is IllegalArgumentException)
        check(WindowLabels.SESSION == "5-hour session" && WindowLabels.forMinutes(300) == "5-hour session")
        val now = Instant.now()
        QuotaImport.save(context, claudeFile(now, 62, now.epochSecond + 3600, 38, now.epochSecond + 288000))
        val claude = checkNotNull(QuotaImport.read(context))
        check(claude.windows[QuotaPeriod.SESSION]?.label == "5-hour session")
        val frame = UsageWidget.frame(context, PetEvent.Tick, now)
        onMain {
            for (size in listOf("square", "wide", "large")) {
                val shown = texts(render(context, size, Prefs.ThemeMode.LIGHT, false, frame))
                check(shown.none { it.contains("daily", ignoreCase = true) }) { "Daily label: $shown" }
            }
        }
        // Permissions: network and optional coarse location only. No microphone, no fine location.
        val info = context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)
        val requested = info.requestedPermissions.orEmpty().toSet()
        check(requested == setOf("android.permission.INTERNET", "android.permission.ACCESS_COARSE_LOCATION")) { "$requested" }
        check("android.permission.RECORD_AUDIO" !in requested)
        check(context.checkSelfPermission("android.permission.ACCESS_FINE_LOCATION") == PackageManager.PERMISSION_DENIED)
        check(context.checkSelfPermission("android.permission.RECORD_AUDIO") == PackageManager.PERMISSION_DENIED)
        // Denied location: the app keeps working with the clock sky and makes no astronomy claims.
        check(context.checkSelfPermission("android.permission.ACCESS_COARSE_LOCATION") == PackageManager.PERMISSION_DENIED)
        EnvStore.setMode(context, EnvStore.Mode.APPROXIMATE)
        check(!EnvStore.refreshIfDue(context))
        check(EnvStore.location(context) == null)
        val sky = EnvStore.sky(context)
        check(!sky.located && sky.sunAzimuth == null && sky.moon.altitude == null)
        check(UsageWidget.frame(context, PetEvent.Tick, Instant.now()).plan != null)
        // Manual entry is rounded before it is stored.
        EnvStore.setManual(context, GeoPoint(51.50735, -0.12776))
        check(EnvStore.location(context) == GeoPoint(51.5, -0.1)) { "${EnvStore.location(context)}" }
        check(EnvStore.sky(context).located)
    }

    // ---- Clawd ---------------------------------------------------------------------------------

    private fun happiness(context: Context) {
        connect(context)
        val t0 = Instant.now()
        PetHost.send(context, PetEvent.Tap, t0)
        PetHost.send(context, PetEvent.Hug, t0.plusSeconds(2))
        // A new store reads what the old one wrote, as after a process restart.
        val restored = PetStore(context).load()
        check(restored.met && restored.happiness.since != null && restored.lastDirect != null) { "$restored" }
        check(PetStateCodec.decode(PetStateCodec.encode(restored)) == restored)
        check(PetHost.hearts(context, t0.plusSeconds(3)) == 3f)
        // Resting, a heart lasts four hours: a third is gone after 80 minutes, never below zero, never a "death" state.
        check(PetHost.hearts(context, t0.plus(Duration.ofMinutes(79))) == 3f)
        val third = PetHost.hearts(context, t0.plus(Duration.ofMinutes(81)))
        check(third < 3f && third > 2.6f) { "$third" }
        val later = PetHost.hearts(context, t0.plus(Duration.ofDays(4)))
        check(later < 3f && later >= 0f) { "$later" }
        // Decay can be switched off.
        check(Prefs.of(context).edit().putBoolean("decay", false).commit())
        check(PetHost.hearts(context, t0.plus(Duration.ofDays(4))) == 3f)
        // Low hearts change the mood gently; the plan stays visible and drawable.
        val plan = PetHost.send(context, PetEvent.Tick, t0.plus(Duration.ofDays(4)))
        check(plan.visible)
        // Clearing pet data starts fresh without touching usage or settings.
        PetHost.clear(context)
        check(PetStore(context).load() == PetState())
        check(!Prefs.of(context).getBoolean("decay", true))
    }

    private fun credentials(context: Context, vault: LocalVault) {
        connect(context)
        val secrets = listOf(
            "sk-ant-api03-AbCdEfGhIjKlMnOpQrSt", "sk-proj-0123456789abcdefABCDEF",
            "eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiIxMjM0NTY3ODkwIn0.dozjgNryP4J3jVmNHl0w5N_XgL0n3I9PlFUP0THsR8U",
        )
        for (s in secrets) check(s !in Redact.text("failed with $s here")) { "Not redacted: $s" }
        check("abc.def.ghi" !in Redact.text("Authorization: Bearer abc.def.ghi"))
        check("hunter2secret" !in Redact.text("""{"sessionKey": "hunter2secret"}"""))
        // An import with stray secrets keeps only quota fields.
        val now = Instant.now()
        val file = claudeFile(now, 50, now.epochSecond + 3600, 20, now.epochSecond + 200000)
            .put("sessionKey", secrets[0]).put("oauth", JSONObject().put("access_token", secrets[1]))
        QuotaImport.save(context, file)
        val stored = vault.read(LocalVault.Entry.USAGE) as LocalVault.Read.Found
        val text = stored.bytes.decodeToString(); stored.bytes.fill(0)
        check(secrets.none { it in text } && "sessionKey" !in text)
        // Widget text, pet state and logs never carry them.
        val frame = UsageWidget.frame(context, PetEvent.Tap, Instant.now())
        onMain {
            for (size in listOf("square", "wide", "large")) {
                val shown = texts(render(context, size, Prefs.ThemeMode.DARK, true, frame)).joinToString("\n")
                check(secrets.none { it in shown } && "sk-" !in shown)
            }
        }
        check(secrets.none { it in PetStateCodec.encode(PetStore(context).load()) })
        SafeLog.warn("Synthetic failure token=${secrets[0]} ${secrets[2]}", IllegalStateException(secrets[1]))
        Thread.sleep(300)
        val log = Runtime.getRuntime().exec(arrayOf("logcat", "-d", "-s", "Klaude:W")).inputStream.bufferedReader().readText()
        check("Synthetic failure" in log) { "Log line not found" }
        check(secrets.none { it in log }) { "Secret reached the log" }
    }

    /**
     * The live Claude sign-in: stored only encrypted, never in preferences, widget text or logs; the usage it
     * fetches reaches the widget (including per-model limits and a not-yet-started window); sign-out removes
     * the credential and the WebView's cookies. No network: the server's answer is a recorded shape.
     */
    private fun liveSignIn(context: Context, vault: LocalVault) {
        val sessionKey = "sk-ant-sid01-TestOnlyNotARealSession0123456789"
        val cookies = "sessionKey=$sessionKey; cf_clearance=TestOnlyClearance987654321"
        check(ClaudeSync.sync(context, force = true) == null) { "Synced while signed out" }
        ClaudeAccount.save(context, ClaudeAccount.Credential(ClaudeAccount.Mode.WEB, cookies, "aaaa-1111-bbbb"))
        ClaudeAccount.setPlan(context, "Pro")
        val back = ClaudeAccount.read(context)!!
        check(back.mode == ClaudeAccount.Mode.WEB && back.secret == cookies && back.org == "aaaa-1111-bbbb")
        check(sessionKey !in back.toString())
        // At rest: the vault file is ciphertext, and no preferences file holds the secret.
        val raw = File(context.noBackupFilesDir, "vault/credential").readBytes().decodeToString()
        check(sessionKey !in raw && "sessionKey" !in raw && "cf_clearance" !in raw) { "Credential stored in clear" }
        val prefsDir = File(context.applicationInfo.dataDir, "shared_prefs")
        prefsDir.listFiles().orEmpty().forEach { f -> check(sessionKey !in f.readText()) { "Secret in ${f.name}" } }

        val now = Instant.now()
        fun iso(seconds: Long) = java.time.OffsetDateTime.ofInstant(now.plusSeconds(seconds), java.time.ZoneOffset.UTC).toString()
        val answer = """{"five_hour":{"utilization":42.4,"resets_at":"${iso(7200)}"},"seven_day":{"utilization":18,"resets_at":"${iso(300000)}"},
            "seven_day_oauth_apps":null,"seven_day_fable":{"utilization":0,"resets_at":null},"seven_day_opus":{"utilization":7,"resets_at":"${iso(300000)}"}}"""
        QuotaImport.saveLive(context, ClaudeLive.parseUsage(answer, now))
        connect(context)
        val usage = com.klaude.Usage.of(context, Provider.CLAUDE)
        check(usage.freshness == Freshness.FRESH)
        val snap = usage.snapshot!!
        check(snap.windows[QuotaPeriod.SESSION]!!.usedPercent == 42 && snap.windows[QuotaPeriod.WEEKLY]!!.usedPercent == 18)
        check(snap.scoped.map { it.label } == listOf("Fable · weekly", "Opus · weekly")) { snap.scoped.toString() }
        check(snap.scoped[0].resetsAt == null)
        val frame = UsageWidget.frame(context, PetEvent.QuotaChanged, Instant.now())
        check(frame.model.sessionPercent == "42%") { frame.model.toString() }
        onMain {
            for (size in listOf("square", "wide", "large")) {
                val shown = texts(render(context, size, Prefs.ThemeMode.LIGHT, false, frame)).joinToString("\n")
                check(sessionKey !in shown && "sessionKey" !in shown && "cf_clearance" !in shown)
            }
        }
        SafeLog.warn("Synthetic sync failure Cookie: $cookies", IllegalStateException("sessionKey=$sessionKey"))
        Thread.sleep(300)
        val log = Runtime.getRuntime().exec(arrayOf("logcat", "-d", "-s", "Klaude:W")).inputStream.bufferedReader().readText()
        check("Synthetic sync failure" in log) { "Log line not found" }
        check(sessionKey !in log && "TestOnlyClearance" !in log) { "Secret reached the log" }

        // Sign-out: credential and WebView cookies go; the last numbers stay until a wipe.
        onMain { android.webkit.CookieManager.getInstance().setCookie("https://claude.ai", "sessionKey=$sessionKey") }
        ClaudeAccount.signOut(context)
        check(ClaudeAccount.read(context) == null && !ClaudeSync.signedIn(context))
        check(!File(context.noBackupFilesDir, "vault/credential").exists())
        check(ClaudeAccount.plan(context) == null)
        Thread.sleep(500)
        var cookie: String? = "unset"
        onMain { cookie = android.webkit.CookieManager.getInstance().getCookie("https://claude.ai") }
        check(cookie.isNullOrEmpty() || "sessionKey" !in cookie!!) { "Cookie left after sign-out" }
        check(QuotaImport.read(context) != null)
        // A wipe removes a credential too.
        ClaudeAccount.save(context, ClaudeAccount.Credential(ClaudeAccount.Mode.TOKEN, "sk-ant-oat01-TestOnlyToken0123456789abcdef", null))
        LocalData.disconnect(context)
        check(ClaudeAccount.read(context) == null && vault.read(LocalVault.Entry.CREDENTIAL) == LocalVault.Read.Missing)
    }

    private fun freshness(context: Context) {
        val now = Instant.parse("2026-12-06T12:00:00Z")
        val window = QuotaWindow("5-hour session", 62, now.plus(Duration.ofMinutes(121)))
        val fresh = ProviderUsage.of(Provider.CLAUDE, UsageSnapshot(mapOf(QuotaPeriod.SESSION to window), now.minusSeconds(300)), now)
        val stale = ProviderUsage.of(Provider.CLAUDE, UsageSnapshot(mapOf(QuotaPeriod.SESSION to window), now.minus(Duration.ofMinutes(45))), now)
        val empty = ProviderUsage.of(Provider.CLAUDE, UsageSnapshot(emptyMap(), now), now)
        val none = ProviderUsage.of(Provider.CLAUDE, null, now)
        check(fresh.freshness == Freshness.FRESH && stale.freshness == Freshness.STALE)
        check(empty.freshness == Freshness.UNAVAILABLE && none.freshness == Freshness.UNAVAILABLE)
        val f = WidgetModel.of(fresh, now)
        check(f.sessionPercent == "62%" && f.sessionReset == "Resets in 2h 1m" && f.updated.isEmpty() && f.sessionFraction == 0.62f)
        check(f.weeklyPercent == "–" && f.weeklyFraction == null) // no weekly window: nothing invented
        val s = WidgetModel.of(stale, now)
        check(s.stale && s.updated == "Updated 45m ago" && s.sessionPercent == "62%")
        val n = WidgetModel.of(none, now)
        check(!n.available && n.sessionPercent == "–" && n.sessionReset == "No data" && n.sessionFraction == null)
        check(resetLabel(now.plus(Duration.ofHours(76)), now) == "Resets in 3d 4h")
        check(resetLabel(now.minusSeconds(1), now) == "Reset time unavailable")
        onMain {
            for ((usage, visible) in listOf(fresh to View.GONE, stale to View.VISIBLE, none to View.GONE)) {
                val frame = UsageWidget.Frame(WidgetModel.of(usage, now), null, 3f, EnvStore.sky(context, now), now)
                val view = render(context, "wide", Prefs.ThemeMode.LIGHT, false, frame)
                check(view.findViewById<View>(R.id.widget_updated)!!.visibility == visible)
            }
        }
    }

    private fun theme(context: Context) {
        connect(context)
        fun themed(night: Boolean): Context {
            val config = android.content.res.Configuration(context.resources.configuration)
            config.uiMode = (config.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK.inv()) or
                (if (night) android.content.res.Configuration.UI_MODE_NIGHT_YES else android.content.res.Configuration.UI_MODE_NIGHT_NO)
            return context.createConfigurationContext(config)
        }
        for (night in listOf(false, true)) {
            check(Prefs.theme(themed(night), Prefs.ThemeMode.LIGHT) == Theme.LIGHT)
            check(Prefs.theme(themed(night), Prefs.ThemeMode.DARK) == Theme.DARK)
            check(Prefs.theme(themed(night), Prefs.ThemeMode.SYSTEM) == if (night) Theme.DARK else Theme.LIGHT)
        }
        val now = Instant.now()
        val frame = UsageWidget.frame(context, PetEvent.Tick, now)
        onMain {
            // Rendered against the opposite system mode: the colours must follow the setting.
            fun color(res: Int) = context.getColor(res)
            val light = render(context, "wide", Prefs.ThemeMode.LIGHT, true, frame)
            check(light.findViewById<TextView>(R.id.session_percent)!!.currentTextColor == color(R.color.m3_light_on_surface))
            check(light.findViewById<TextView>(R.id.session_reset)!!.currentTextColor == color(R.color.m3_light_on_surface_variant))
            val dark = render(context, "wide", Prefs.ThemeMode.DARK, false, frame)
            check(dark.findViewById<TextView>(R.id.session_percent)!!.currentTextColor == color(R.color.m3_dark_on_surface))
            check(dark.findViewById<TextView>(R.id.session_reset)!!.currentTextColor == color(R.color.m3_dark_on_surface_variant))
            // System follows the mode it is rendered in, through the layout's own colour tokens.
            for ((night, onSurface) in listOf(false to R.color.m3_light_on_surface, true to R.color.m3_dark_on_surface)) {
                val v = render(context, "wide", Prefs.ThemeMode.SYSTEM, night, frame)
                check(v.findViewById<TextView>(R.id.session_percent)!!.currentTextColor == color(onSurface)) { "System, night=$night" }
            }
        }
        // Material You: on Android 12+ the scheme is the wallpaper's dynamic palette.
        if (Build.VERSION.SDK_INT >= 31) {
            check(context.getColor(R.color.m3_light_primary) == context.getColor(android.R.color.system_accent1_600))
            check(context.getColor(R.color.m3_dark_widget_background) == context.getColor(android.R.color.system_neutral1_900))
            check(UsageWidget.scheme(context, Theme.LIGHT).session == context.getColor(android.R.color.system_accent1_600))
        }
    }

    /** Runs [block] on the main thread and rethrows its failure here, so one failing check fails one test, not the runner. */
    private fun onMain(block: () -> Unit) {
        var failure: Throwable? = null
        runOnMainSync { try { block() } catch (t: Throwable) { failure = t } }
        failure?.let { throw it }
    }

        // ---- screenshots ---------------------------------------------------------------------------

    /** Leaves synthetic data in place so CI can screenshot the app. Never part of a normal install. */
    private fun seedForScreens(context: Context) {
        LocalData.disconnect(context)
        connect(context)
        val now = Instant.now()
        check(Prefs.of(context).edit().putString("provider", "CLAUDE").commit())
        EnvStore.setManual(context, GeoPoint(51.5, -0.1))
        // Two captures with the session rising, so Clawd is awake and roaming for the screenshots.
        QuotaImport.save(context, claudeFile(now.minus(Duration.ofMinutes(15)), 55, now.epochSecond + 8040, 38, now.epochSecond + 288000))
        PetHost.send(context, PetEvent.QuotaChanged, now.minusSeconds(60))
        QuotaImport.save(context, claudeFile(now, 62, now.epochSecond + 8040, 38, now.epochSecond + 288000))
        PetHost.send(context, PetEvent.QuotaChanged, now)
        PetHost.send(context, PetEvent.Tap, now.minusSeconds(30))
    }

    private fun keys() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
}

private data class Quad(val name: String, val layout: Int, val w: Int, val h: Int)
