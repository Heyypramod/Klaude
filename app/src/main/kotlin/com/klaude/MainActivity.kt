package com.klaude

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.StateListDrawable
import android.animation.ValueAnimator
import android.view.MotionEvent
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import com.klaude.env.EnvStore
import com.klaude.pet.PetHost
import com.klaude.security.LocalData
import com.klaude.security.SafeLog
import com.klaude.sync.ClaudeAccount
import com.klaude.sync.ClaudeSync
import com.klaude.sync.SignInActivity
import com.klaude.usage.Freshness
import com.klaude.usage.Provider
import com.klaude.widget.LargeWidget
import com.klaude.widget.SquareWidget
import com.klaude.widget.UsageWidget
import com.klaude.widget.WidgetClock
import com.klaude.widget.WidgetModel
import com.klaude.clawd.ClawdSprites
import com.klaude.clawd.ClawdView
import com.klaude.ui.MeterView
import com.klaude.update.Updates
import com.mochi.engine.PetEvent
import com.mochi.engine.RenderPlan
import com.mochi.env.GeoPoint
import com.mochi.env.HeartsArt
import java.time.Instant

class MainActivity : Activity() {
    private enum class Screen { WELCOME, OVERVIEW, PREVIEW, PIN, SETTINGS }
    private enum class Size(val label: String, val layout: Int, val heightDp: Int) {
        WIDE("Wide", R.layout.usage_widget, 158), SQUARE("Square", R.layout.widget_square, 158), LARGE("Large", R.layout.widget_large, 318)
    }

    private lateinit var body: LinearLayout
    private lateinit var footer: LinearLayout
    private var screen = Screen.WELCOME
    private var previewSize = Size.WIDE
    private var locationDenied = false
    private var syncing = false
    private var mochi: ClawdView? = null
    /** The Updates part of Settings, refilled in place when a check finishes (re-showing would scroll to the top). */
    private var updateBox: LinearLayout? = null
    private var updateMessage: String? = null
    private var checkingUpdates = false
    private val handler = Handler(Looper.getMainLooper())
    private val tick = Runnable { pet(PetEvent.Tick) }
    private val liveTick = object : Runnable { override fun run() { syncLive(force = false); handler.postDelayed(this, LIVE_EVERY_MS) } }
    private val inter by lazy { resources.getFont(R.font.inter) }
    private val interSemibold by lazy {
        if (Build.VERSION.SDK_INT >= 28) Typeface.create(inter, 600, false)
        else Typeface.create(inter, Typeface.BOLD)
    }
    private val options get() = Prefs.of(this)
    private var group: LinearLayout? = null
    private val dark get() = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        options.edit().remove("enabled").remove("start").remove("provider").remove("music").apply()
        // Music reactions were removed: forget an older build's playback state.
        getSharedPreferences("klaude_music", MODE_PRIVATE).edit().clear().apply()
        // Codex support was removed: its encrypted usage file from an older build has no reader now.
        java.io.File(noBackupFilesDir, "vault/codex").delete()
        getPreferences(MODE_PRIVATE).edit().remove("started").apply()
        WidgetClock.sync(this, widgetsPlaced())
        previewSize = savedInstanceState?.getString("previewSize")?.let(Size::valueOf) ?: Size.WIDE
        val requested = savedInstanceState?.getString("screen") ?: intent.getStringExtra("screen")
        val start = requested?.let { runCatching { Screen.valueOf(it) }.getOrNull() }
            ?: if (intent.getBooleanExtra("overview", false) || hasAnyData()) Screen.OVERVIEW else Screen.WELCOME
        show(start)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        val requested = intent.getStringExtra("screen")?.let { runCatching { Screen.valueOf(it) }.getOrNull() }
        if (requested != null) show(requested) else if (intent.getBooleanExtra("overview", false)) show(Screen.OVERVIEW)
    }

    override fun onResume() {
        super.onResume()
        // Once a day at most, while "Check automatically" is on: ask GitHub for a newer release.
        if (!checkingUpdates && Updates.due(this, System.currentTimeMillis())) checkUpdates(quiet = true)
        if (screen == Screen.OVERVIEW) pet(PetEvent.Resume)
        handler.removeCallbacks(liveTick)
        handler.post(liveTick)
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(tick)
        handler.removeCallbacks(liveTick)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("screen", screen.name)
        outState.putString("previewSize", previewSize.name)
    }

    private fun widgetsPlaced() = runCatching { UsageWidget.allIds(this, AppWidgetManager.getInstance(this)).isNotEmpty() }.getOrDefault(false)

    private fun hasAnyData() = !Prefs.disconnected(this) &&
        Provider.entries.any { Usage.snapshot(this, it) != null }

    private fun depth(s: Screen) = when (s) { Screen.WELCOME, Screen.OVERVIEW -> 0; Screen.PREVIEW, Screen.SETTINGS -> 1; Screen.PIN -> 2 }

    private fun show(next: Screen) {
        val from = screen
        val firstShow = !::body.isInitialized
        screen = next
        group = null
        mochi = null
        updateBox = null
        handler.removeCallbacks(tick)
        val light = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_NO
        window.decorView.systemUiVisibility = if (light) View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR else 0
        val page = column().apply {
            setBackgroundColor(getColor(R.color.klaude_background))
            setPadding(dp(20), dp(8), dp(20), dp(12))
            setOnApplyWindowInsetsListener { view, insets ->
                @Suppress("DEPRECATION")
                view.setPadding(
                    dp(20) + insets.systemWindowInsetLeft, dp(8) + insets.systemWindowInsetTop,
                    dp(20) + insets.systemWindowInsetRight, dp(12) + insets.systemWindowInsetBottom,
                )
                insets
            }
        }
        window.statusBarColor = getColor(R.color.klaude_background)
        window.navigationBarColor = getColor(R.color.klaude_background)
        body = column()
        footer = column()
        val scroller = ScrollView(this).apply {
            isFillViewport = false
            clipToPadding = false
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
            addView(body)
        }
        page.addView(scroller, LinearLayout.LayoutParams(-1, 0, 1f))
        page.addView(footer, LinearLayout.LayoutParams(-1, -2))
        setContentView(page)

        header(next)
        when (next) {
            Screen.WELCOME -> welcome()
            Screen.OVERVIEW -> overview()
            Screen.PREVIEW -> preview()
            Screen.PIN -> pin()
            Screen.SETTINGS -> settings()
        }
        // A push or pop between screens, like a navigation stack. Re-showing the same screen stays put.
        if (!firstShow && from != next && ValueAnimator.areAnimatorsEnabled()) {
            val dir = if (depth(next) >= depth(from)) 1 else -1
            for (v in listOf(scroller, footer)) {
                v.alpha = 0f
                v.translationX = dp(56) * dir.toFloat()
                v.animate().alpha(1f).translationX(0f).setDuration(340).setInterpolator(DecelerateInterpolator(2.2f)).start()
            }
        }
    }

    private fun header(next: Screen) {
        val header = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        val back = when (next) {
            Screen.PREVIEW, Screen.SETTINGS -> Screen.OVERVIEW
            Screen.PIN -> Screen.PREVIEW
            else -> null
        }
        val first = if (back == null) label("KLAUDE", 12, R.color.klaude_muted, true).apply { letterSpacing = 0.12f }
        else label("\u2039 Back", 17, R.color.klaude_accent).apply {
            minimumHeight = dp(44)
            gravity = Gravity.CENTER_VERTICAL
            isFocusable = true
            contentDescription = "Back"
            setOnClickListener { show(back) }
            springy(this)
        }
        header.addView(first, LinearLayout.LayoutParams(0, -2, 1f))
        if (next == Screen.WELCOME || next == Screen.PIN) {
            header.addView(label("CLAUDE", 11, R.color.klaude_muted, true))
        }
        add(body, header, 0)
    }

    // ---- screens -------------------------------------------------------------------------------

    private fun welcome() {
        title("Check your Claude limits")
        paragraph("Klaude shows your real session and weekly limits on your home screen, with Clawd keeping you company. " +
            "Sign in to Claude and the numbers stay up to date by themselves, straight from Anthropic with no server in between.")
        button(body, "Sign in with Claude", run = ::signIn)
        button(body, "Use an OAuth token", primary = false, run = ::askToken)
        button(body, "Import Claude file instead", quiet = true) { pickFile(REQUEST_CLAUDE) }
        button(footer, "Open Claude usage", run = ::openClaudeUsage)
        button(footer, "Set up widget", primary = false) { show(Screen.PREVIEW) }
        add(footer, label(getString(R.string.app_name), 12, R.color.klaude_muted), 8)
    }

    private fun overview() {
        title("Your usage")
        Updates.known(this)?.let { release ->
            row("Klaude ${release.version} is available", "Tap to download it, then open the file to install.") { download(release) }
            group = null
        }
        val view = ClawdView(this).apply {
            contentDescription = "Clawd. Tap, double-tap, stroke or long-press to interact."
            onPetEvent = { event -> pet(event) }
        }
        mochi = view
        add(body, view, 14, dp(210))
        val hearts = label("", 13, R.color.klaude_muted).apply { gravity = Gravity.CENTER; tag = "hearts" }
        add(body, hearts, 8)
        actions(listOf(
            "Pet" to { pet(PetEvent.Stroke) }, "Play" to { pet(PetEvent.Play) }, "Hug" to { pet(PetEvent.Hug) },
        ))
        moves(view)
        // Coffee, Diet Coke and Focus are gone: ClawdMoji has no coffee, can or laptop art. Focus mode left on
        // by an older build is switched off so Clawd isn't stuck in it.
        if (PetHost.focusing(this)) pet(PetEvent.EndFocus)
        pet(PetEvent.Resume)

        val now = Instant.now()
        val disconnected = Prefs.disconnected(this)
        val live = ClaudeSync.signedIn(this)
        for (provider in Provider.entries) {
            val usage = Usage.of(this, provider, now)
            val m = WidgetModel.of(usage, now, disconnected)
            val isLive = live && provider == Provider.CLAUDE
            val plan = if (isLive) ClaudeAccount.plan(this) else null
            val title = provider.label + (plan?.let { " $it" } ?: "")
            val badges = listOfNotNull(if (isLive) "LIVE" else null)
            val outcome = if (isLive) ClaudeSync.lastOutcome(this) else null
            val lines = when {
                disconnected || !m.available -> when {
                    isLive -> outcome?.message ?: "Fetching your usage…"
                    else -> "Not signed in. Sign in to Claude, or import a usage file."
                }
                else -> (usage.snapshot!!.scoped.map { "${it.label}: ${it.usedPercent}% · " +
                    com.klaude.widget.resetLabel(it.resetsAt, now).replace("Reset time unavailable", "No current window") } + listOf(
                    when {
                        outcome != null && outcome != ClaudeSync.Outcome.OK -> outcome.message
                        usage.freshness == Freshness.STALE && isLive -> "Stale: ${m.updated.lowercase()}. Refreshing when online."
                        usage.freshness == Freshness.STALE -> "Stale: ${m.updated.lowercase()}. Export again for current numbers."
                        else -> "Up to date"
                    },
                    (if (isLive) "Last update: " else "Last import: ") +
                        java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT)
                        .format(java.util.Date.from(usage.snapshot.syncedAt)),
                )).joinToString("\n")
            }
            usageCard(title, badges, if (disconnected || !m.available) null else m, lines)
        }
        ClaudeSync.status(this)?.takeIf { !it.ok }?.let {
            card("Claude service status", it.description.ifEmpty { "Some Claude services have problems." } + "\nFrom status.claude.com")
        }
        if (live) button(body, "Refresh now") { syncLive(force = true) }
        else button(body, "Sign in with Claude", run = ::signIn)
        if (!live) button(body, "Import Claude file", quiet = true) { pickFile(REQUEST_CLAUDE) }
        button(body, "Open Claude usage", quiet = true, run = ::openClaudeUsage)
        button(footer, "Widget appearance") { show(Screen.PREVIEW) }
        button(footer, "Settings", primary = false) { show(Screen.SETTINGS) }
    }

    private fun preview() {
        title("Make it yours")
        widgetPreview()
        chips(Size.entries.map { it.label }, Size.entries.indexOf(previewSize)) { previewSize = Size.entries[it]; show(Screen.PREVIEW) }
        add(body, label("Theme", 14, bold = true), 18)
        themeChips(Screen.PREVIEW)
        option("Show environment", "Clawd's sky always follows the time of day. On, it adds your weather and real sun and moon positions.", "ambient", true, Screen.PREVIEW)
        button(footer, "Use this appearance") { show(Screen.PIN) }
    }

    private fun pin() {
        title("A quieter home screen")
        widgetPreview()
        card("Ready for your home screen", "Your Android launcher decides the widget's exact size and position. Tap Clawd on the widget to pet him.")
        button(footer, "Add to home screen", run = ::pinWidget)
        button(footer, "Edit appearance", primary = false) { show(Screen.PREVIEW) }
    }

    private fun settings() {
        title("Settings")

        section("Claude account")
        when (ClaudeAccount.mode(this)) {
            null -> {
                add(body, label("Not signed in. Sign in and Klaude fetches your limits every 15 minutes, and every " +
                    "minute while the app is open.", 13, R.color.klaude_muted), 8)
                button(body, "Sign in with Claude", run = ::signIn)
                button(body, "Use an OAuth token", primary = false, run = ::askToken)
            }
            else -> {
                val how = if (ClaudeAccount.mode(this) == ClaudeAccount.Mode.WEB) "claude.ai" else "an OAuth token"
                add(body, label("Signed in with $how" + (ClaudeAccount.plan(this)?.let { " · $it" } ?: "") +
                    ". The sign-in is encrypted on this phone and is only sent to Anthropic.", 13, R.color.klaude_muted), 8)
                button(body, "Sign out", primary = false, destructive = true, run = ::confirmSignOut)
            }
        }
        add(body, label("Klaude reads the same numbers as claude.ai's usage page. Anthropic does not offer this as a " +
            "public API, so it can stop working when Claude changes; your last real numbers then stay, marked stale.",
            12, R.color.klaude_muted), 8)

        section("Widget")
        add(body, label("Theme", 14, bold = true), 12)
        themeChips(Screen.SETTINGS)
        option("Show environment", "Adds your weather and real sun and moon positions to Clawd's sky.", "ambient", true, Screen.SETTINGS)

        section("Clawd")
        val hearts = PetHost.hearts(this)
        add(body, label("${HeartsArt.describe(hearts)}. Hearts come back when you spend time together.", 13, R.color.klaude_muted), 8)
        add(body, label("Clawd sleeps while your session usage is not changing, and roams the platform while it rises. " +
            "A tap wakes Clawd for a few minutes.", 13, R.color.klaude_muted), 8)
        add(body, label("Hearts fade", 14, bold = true), 16)
        val fades = PetHost.Fade.entries
        chips(fades.map { it.label }, fades.indexOf(PetHost.fade(this))) {
            options.edit().putString("heartsFade", fades[it].name).putBoolean("decay", fades[it] != PetHost.Fade.OFF).apply()
            UsageWidget.refreshAsync(this)
            show(Screen.SETTINGS)
        }
        add(body, label(PetHost.fade(this).summary, 12, R.color.klaude_muted), 6)
        option("Character animation", "Animate Clawd in the app. Off shows still poses.", "animation", true, Screen.SETTINGS)
        val start = options.getInt("sleepStart", 23); val end = options.getInt("sleepEnd", 7)
        row("Sleep hours", "%02d:00 – %02d:00. Clawd rests: a heart lasts 4 hours.".format(start, end), ::pickSleepHours)
        option("Reduced motion", "Hold still poses instead of animating.", "reducedMotion", false, Screen.SETTINGS)
        option("Quiet mode", "Only reactions you start yourself.", "quiet", false, Screen.SETTINGS)
        button(body, "Clear Clawd's data", quiet = true, destructive = true) {
            PetHost.clear(this); UsageWidget.refreshAsync(this); show(Screen.SETTINGS)
        }

        section("Sky location")
        val mode = EnvStore.mode(this)
        chips(EnvStore.Mode.entries.map { it.label }, EnvStore.Mode.entries.indexOf(mode)) { pickLocationMode(EnvStore.Mode.entries[it]) }
        val where = EnvStore.location(this)
        val status = when {
            mode == EnvStore.Mode.OFF -> "No location is used. The sky follows your clock, without sun or moon positions."
            mode == EnvStore.Mode.APPROXIMATE && !EnvStore.permissionGranted(this) ->
                (if (locationDenied) "Location permission was denied. " else "Location permission is needed. ") +
                    "The sky follows your clock until you allow it, or choose Manual."
            where == null -> "Waiting for a location. Until then the sky follows your clock."
            else -> "Using about %.1f, %.1f (rounded to ~11 km). Weather from Open-Meteo.".format(where.lat, where.lon)
        }
        add(body, label(status, 12, R.color.klaude_muted), 8)
        if (mode == EnvStore.Mode.MANUAL) button(body, "Set location", primary = false, run = ::askManualLocation)
        if (mode == EnvStore.Mode.IP) add(body, label("ipapi.co estimates your area from your IP address.", 12, R.color.klaude_muted), 6)

        section("This build")
        add(body, label(getString(R.string.app_name), 14, bold = true), 8)
        add(body, label("Version ${Updates.current(this)}. Free and open source.", 12, R.color.klaude_muted), 6)

        section("Updates")
        val box = column()
        add(body, box, 8)
        updateBox = box
        fillUpdates()
        group = null
        option("Check automatically", "Once a day when you open Klaude. Klaude asks GitHub for the latest release; " +
            "nothing about you or your account is sent.", Updates.AUTO_KEY, true, Screen.SETTINGS)
        group = null

        section("Support us")
        for ((label, url) in listOf(
            "PayPal" to "https://www.paypal.me/heyypramod",
            "Ko-fi" to "https://ko-fi.com/heypramod",
            "Website" to "https://heyypramod.social",
            "Instagram" to "https://www.instagram.com/heypramod.of/",
            "GitHub" to "https://github.com/Heyypramod",
        )) button(body, label, quiet = true) { openPage(url) }
        group = null
        section("Data")
        button(body, "Disconnect / Wipe Data", quiet = true, destructive = true, run = ::confirmDisconnect)
        button(footer, "Done") { show(Screen.OVERVIEW) }
    }

    // ---- Updates -------------------------------------------------------------------------------

    /** Status line, and a download or check button, in Settings' Updates part. */
    private fun fillUpdates() {
        val box = updateBox ?: return
        box.removeAllViews()
        val release = Updates.known(this)
        val checked = Updates.lastChecked(this)
        val status = when {
            checkingUpdates -> "Checking for updates…"
            release != null -> "Klaude ${release.version} is available. You have ${Updates.current(this)}."
            updateMessage != null -> updateMessage!!
            checked > 0 -> "You're up to date. Last checked " +
                java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT).format(java.util.Date(checked)) + "."
            else -> "Klaude hasn't checked for updates yet."
        }
        box.addView(label(status, 13, R.color.klaude_muted))
        if (release != null) {
            add(box, action("Download Klaude ${release.version}", primary = true) { download(release) }, 10, dp(50))
            add(box, label("Your browser downloads the APK. Open it to install: it replaces this version and keeps your " +
                "sign-in, settings and hearts.", 12, R.color.klaude_muted), 8)
        }
        add(box, action(if (checkingUpdates) "Checking…" else "Check for updates", primary = false) {
            if (!checkingUpdates) checkUpdates(quiet = false)
        }.apply { isEnabled = !checkingUpdates; alpha = if (checkingUpdates) 0.6f else 1f }, 10, dp(50))
    }

    /** Asks GitHub for the latest release off the main thread. Quiet checks only speak up when there is an update. */
    private fun checkUpdates(quiet: Boolean) {
        checkingUpdates = true
        if (!quiet) { updateMessage = null; fillUpdates() }
        Thread {
            val result = runCatching { Updates.check(applicationContext) }
                .getOrElse { Updates.Result.Failed("Couldn't check for updates.") }
            runOnUiThread {
                checkingUpdates = false
                if (isDestroyed || isFinishing) return@runOnUiThread
                updateMessage = when (result) {
                    is Updates.Result.Failed -> result.reason
                    is Updates.Result.UpToDate -> null
                    is Updates.Result.Available -> null
                }
                if (screen == Screen.SETTINGS) fillUpdates()
                else if (result is Updates.Result.Available && screen == Screen.OVERVIEW) show(Screen.OVERVIEW)
            }
        }.start()
    }

    private fun download(release: Updates.Release) = openPage(release.apkUrl ?: release.pageUrl)

    // ---- Clawd ---------------------------------------------------------------------------------

    /** Sends an interaction to Clawd off the main thread, then updates the live view and the widget. */
    private fun pet(event: PetEvent) {
        val app = applicationContext
        Thread {
            val plan = runCatching { PetHost.send(app, event) }.getOrNull() ?: return@Thread
            runOnUiThread { showPlan(plan) }
            if (event != PetEvent.Tick && event != PetEvent.Resume) UsageWidget.refreshAsync(app)
        }.start()
    }

    private fun showPlan(plan: RenderPlan) {
        if (isDestroyed || isFinishing) return
        val view = mochi ?: return
        view.plan = plan
        (window.decorView.findViewWithTag<TextView>("hearts"))?.text = HeartsArt.describe(plan.hearts) +
            if (plan.hearts < 1.5f) " · Clawd would love a little time with you" else ""
        handler.removeCallbacks(tick)
        val wait = plan.refreshAt?.let { it.toEpochMilli() - System.currentTimeMillis() } ?: 60_000L
        handler.postDelayed(tick, wait.coerceIn(500L, 10 * 60_000L))
    }

    // ---- widget preview ------------------------------------------------------------------------

    private fun widgetPreview() {
        val holder = FrameLayout(this)
        val width = (resources.displayMetrics.widthPixels / resources.displayMetrics.density).toInt() - 48
        val w = if (previewSize == Size.SQUARE) 158 else width.coerceAtMost(360)
        fun render() {
            val frame = UsageWidget.frame(this, PetEvent.Tick, Instant.now())
            val views = UsageWidget.views(this, previewSize.layout, w, previewSize.heightDp, frame, Prefs.themeMode(this), interactive = false)
            holder.removeAllViews()
            val rendered = views.apply(this, holder)
            holder.addView(rendered, FrameLayout.LayoutParams(dp(w), dp(previewSize.heightDp)).apply { gravity = Gravity.CENTER_HORIZONTAL })
        }
        render()
        holder.setOnClickListener {
            Thread { runCatching { PetHost.send(applicationContext, PetEvent.Tap) }; runOnUiThread { if (!isDestroyed) render() } }.start()
        }
        holder.contentDescription = "Widget preview. Tap to pet Clawd."
        add(body, holder, 16, dp(previewSize.heightDp))
    }

    private fun themeChips(current: Screen) {
        val modes = Prefs.ThemeMode.entries
        chips(listOf("System", "Light", "Dark"), modes.indexOf(Prefs.themeMode(this))) {
            options.edit().putString("theme", modes[it].name).apply()
            UsageWidget.refreshAsync(this)
            show(current)
        }
    }

    private fun pinWidget() {
        val cls = when (previewSize) { Size.SQUARE -> SquareWidget::class.java; Size.LARGE -> LargeWidget::class.java; else -> UsageWidget::class.java }
        val manager = AppWidgetManager.getInstance(this)
        if (!manager.isRequestPinAppWidgetSupported || !manager.requestPinAppWidget(ComponentName(this, cls), null, null)) {
            paragraph("Open your launcher’s widget picker and add Klaude.")
        }
    }

    // ---- Claude sign-in and live sync -----------------------------------------------------------

    private fun signIn() {
        startActivityForResult(Intent(this, SignInActivity::class.java), REQUEST_SIGN_IN)
    }

    private fun askToken() {
        val form = column().apply { setPadding(dp(24), dp(8), dp(24), 0) }
        val field = EditText(this).apply {
            hint = "Token"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            isSingleLine = true
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
        }
        form.addView(field)
        AlertDialog.Builder(this)
            .setTitle("Sign in with a token")
            .setMessage("On your computer, run `claude setup-token` and paste the token here. Klaude uses it only to read your " +
                "usage from Anthropic, and keeps it encrypted on this phone.")
            .setView(form)
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Sign in") { _, _ ->
                val token = field.text.toString().trim()
                field.text.clear()
                if (token.length !in 20..4096 || token.any { it.isWhitespace() }) { paragraph("That does not look like a token."); return@setPositiveButton }
                verify(ClaudeAccount.Credential(ClaudeAccount.Mode.TOKEN, token, null))
            }
            .show()
    }

    private fun verify(credential: ClaudeAccount.Credential) {
        val app = applicationContext
        paragraph("Checking…")
        Thread {
            val outcome = ClaudeSync.verifyAndSave(app, credential)
            runOnUiThread {
                if (isDestroyed || isFinishing) return@runOnUiThread
                if (outcome == ClaudeSync.Outcome.OK) { WidgetClock.sync(app, widgetsPlaced()); show(Screen.OVERVIEW) }
                else { show(screen); paragraph(outcome.message) }
            }
        }.start()
    }

    /** Fetches live numbers in the background and redraws this screen if they changed anything. */
    private fun syncLive(force: Boolean) {
        if (syncing || !ClaudeSync.signedIn(this)) return
        syncing = true
        val app = applicationContext
        val shown = screen
        Thread {
            val outcome = runCatching { ClaudeSync.sync(app, force) }.getOrNull()
            runOnUiThread {
                syncing = false
                if (!isDestroyed && !isFinishing && outcome != null && screen == shown && shown == Screen.OVERVIEW) show(Screen.OVERVIEW)
            }
        }.start()
    }

    private fun confirmSignOut() {
        AlertDialog.Builder(this)
            .setTitle("Sign out of Claude?")
            .setMessage("Klaude removes the saved sign-in from this phone. Your last numbers stay until you wipe data.")
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Sign out") { _, _ ->
                val result = runCatching { ClaudeAccount.signOut(this) }
                WidgetClock.sync(this, widgetsPlaced())
                UsageWidget.refreshAsync(this)
                show(Screen.SETTINGS)
                if (result.isFailure) paragraph("The sign-in could not be removed. Try again, or use Disconnect / Wipe Data.")
            }
            .show()
    }

    // ---- imports -------------------------------------------------------------------------------

    private fun pickFile(request: Int) {
        startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE), request)
    }

    @Deprecated("Platform activity result callback")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_SIGN_IN) {
            if (resultCode == RESULT_OK) { WidgetClock.sync(this, widgetsPlaced()); show(Screen.OVERVIEW) }
            return
        }
        val uri = data?.data ?: return
        if (requestCode != REQUEST_CLAUDE || resultCode != RESULT_OK || uri.scheme != "content") return
        val app = applicationContext
        Thread {
            val result = runCatching {
                val input = ByteArray(8193)
                val length = contentResolver.openInputStream(uri)!!.use { stream ->
                    var n = 0
                    while (n < input.size) {
                        val count = stream.read(input, n, input.size - n)
                        if (count < 0) break
                        n += count
                    }
                    n
                }
                require(length in 1..8192)
                val text = String(input, 0, length, Charsets.UTF_8)
                input.fill(0)
                QuotaImport.save(app, org.json.JSONObject(text))
                Prefs.of(app).edit().remove("disconnected").commit()
                if (widgetsPlaced()) WidgetClock.updateSchedule(app, true)
                UsageWidget.refresh(app)
            }
            result.exceptionOrNull()?.let { SafeLog.warn("Import rejected", it) }
            runOnUiThread {
                if (!isDestroyed && !isFinishing) {
                    show(Screen.OVERVIEW)
                    if (result.isFailure) paragraph("Choose a current quota export from the Klaude status-line script.")
                }
            }
        }.start()
    }

    private fun openClaudeUsage() = openPage("https://claude.ai/settings/usage")

    private fun openPage(url: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE))
        } catch (_: android.content.ActivityNotFoundException) {
            paragraph("Open $url in your browser.")
        }
    }

    // ---- settings actions ----------------------------------------------------------------------

    private fun pickSleepHours() {
        val hours = (0..23).map { "%02d:00".format(it) }.toTypedArray()
        AlertDialog.Builder(this).setTitle("Clawd goes to sleep at").setItems(hours) { _, start ->
            AlertDialog.Builder(this).setTitle("…and wakes up at").setItems(hours) { _, end ->
                options.edit().putInt("sleepStart", start).putInt("sleepEnd", end).apply()
                UsageWidget.refreshAsync(this)
                show(Screen.SETTINGS)
            }.show()
        }.show()
    }

    private fun pickLocationMode(mode: EnvStore.Mode) {
        EnvStore.setMode(this, mode)
        locationDenied = false
        if (mode == EnvStore.Mode.MANUAL && EnvStore.manual(this) == null) { askManualLocation(); return }
        if (mode == EnvStore.Mode.APPROXIMATE && !EnvStore.permissionGranted(this)) {
            requestPermissions(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION), REQUEST_LOCATION)
            show(Screen.SETTINGS)
            return
        }
        refreshEnvironment()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != REQUEST_LOCATION) return
        locationDenied = grantResults.firstOrNull() != PackageManager.PERMISSION_GRANTED
        refreshEnvironment()
    }

    private fun refreshEnvironment() {
        val app = applicationContext
        show(Screen.SETTINGS)
        Thread {
            runCatching { EnvStore.refreshIfDue(app); UsageWidget.refresh(app) }
            runOnUiThread { if (!isDestroyed && screen == Screen.SETTINGS) show(Screen.SETTINGS) }
        }.start()
    }

    private fun askManualLocation() {
        val form = column().apply { setPadding(dp(24), dp(8), dp(24), 0) }
        fun field(hint: String) = EditText(this).apply {
            this.hint = hint
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL or InputType.TYPE_NUMBER_FLAG_SIGNED
        }
        val lat = field("Latitude, e.g. 51.5")
        val lon = field("Longitude, e.g. -0.1")
        form.addView(lat); form.addView(lon)
        EnvStore.manual(this)?.let { lat.setText(it.lat.toString()); lon.setText(it.lon.toString()) }
        AlertDialog.Builder(this)
            .setTitle("Your area")
            .setMessage("Rounded to one decimal place (about 11 km). Used only for sunrise, sunset, the moon and weather.")
            .setView(form)
            .setNegativeButton("Cancel") { _, _ -> show(Screen.SETTINGS) }
            .setPositiveButton("Save") { _, _ ->
                val point = runCatching { GeoPoint(lat.text.toString().trim().toDouble(), lon.text.toString().trim().toDouble()) }.getOrNull()
                if (point == null) { show(Screen.SETTINGS); paragraph("Enter a latitude between -90 and 90 and a longitude between -180 and 180.") }
                else { EnvStore.setManual(this, point); refreshEnvironment() }
            }
            .show()
    }

    private fun confirmDisconnect() {
        AlertDialog.Builder(this)
            .setTitle("Disconnect and wipe local data?")
            .setMessage("This signs you out and clears saved usage, settings, Clawd's hearts and location, and resets your home-screen widget.")
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Wipe data") { _, _ ->
                val result = runCatching { LocalData.disconnect(this) }
                show(Screen.WELCOME)
                if (result.isFailure) {
                    paragraph("Some local data could not be removed. Try wiping again.")
                    button(body, "Retry wipe", run = ::confirmDisconnect)
                }
            }
            .show()
    }

    // ---- building blocks -----------------------------------------------------------------------

    private fun option(title: String, summary: String, key: String, default: Boolean, current: Screen) {
        switchRow(title, summary, options.getBoolean(key, default)) {
            options.edit().putBoolean(key, it).apply()
            UsageWidget.refreshAsync(this)
            if (current == Screen.PREVIEW) show(current)
        }
    }

    private fun switchRow(title: String, summary: String, checked: Boolean, onChanged: (Boolean) -> Unit) {
        val row = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(52)
            setPadding(dp(16), dp(11), dp(12), dp(11))
        }
        val copy = column()
        add(copy, label(title, 16), 0)
        add(copy, label(summary, 13, R.color.klaude_muted), 3)
        row.addView(copy, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(12) })
        row.addView(iosSwitch(checked, title, onChanged))
        groupRow(row)
    }

    /** An iOS-style switch: a 51 × 31 pill with a white, shadowed knob. */
    private fun iosSwitch(checked: Boolean, title: String, onChanged: (Boolean) -> Unit) = Switch(this).apply {
        isChecked = checked
        contentDescription = title
        showText = false
        thumbTintList = null
        val knob = LayerDrawable(arrayOf(
            GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(0x1F000000); setSize(dp(31), dp(31)) },
            GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(0xFFFFFFFF.toInt()); setSize(dp(27), dp(27)) },
        )).apply {
            setLayerInset(0, 0, dp(1), 0, 0)
            setLayerInset(1, dp(2), dp(2), dp(2), dp(2))
        }
        thumbDrawable = knob
        trackDrawable = GradientDrawable().apply { cornerRadius = dp(16).toFloat(); setSize(dp(51), dp(31)); setColor(0xFFFFFFFF.toInt()) }
        val states = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf())
        trackTintList = ColorStateList(states, intArrayOf(getColor(R.color.klaude_accent), getColor(if (dark) R.color.klaude_raised else R.color.klaude_segment)))
        switchMinWidth = dp(51)
        setOnCheckedChangeListener { _, on -> onChanged(on) }
    }

    /** A tappable settings row with a title, a summary and a chevron. */
    private fun row(title: String, summary: String, run: () -> Unit) {
        val row = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(52)
            setPadding(dp(16), dp(11), dp(14), dp(11))
            isFocusable = true
            background = pressable()
            setOnClickListener { run() }
        }
        val copy = column()
        add(copy, label(title, 16), 0)
        add(copy, label(summary, 13, R.color.klaude_muted), 3)
        row.addView(copy, LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(label("\u203A", 22, R.color.klaude_muted).apply { importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO })
        groupRow(row)
    }

    /** A row of accent (or destructive) text inside a group, iOS's way of showing a plain action. */
    private fun linkRow(title: String, destructive: Boolean, run: () -> Unit) {
        val row = label(title, 16, if (destructive) R.color.klaude_destructive else R.color.klaude_accent).apply {
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(48)
            setPadding(dp(16), dp(12), dp(16), dp(12))
            isFocusable = true
            background = pressable()
            asButton(this)
            setOnClickListener { run() }
        }
        groupRow(row)
    }

    /** Adds [view] to the current inset group, starting one if the last thing on the page is not a group. */
    private fun groupRow(view: View) {
        var g = group
        if (g == null || body.childCount == 0 || body.getChildAt(body.childCount - 1) !== g) {
            g = column().apply { background = shape(R.color.klaude_surface, 14); clipToOutline = true }
            add(body, g, 10)
            group = g
        } else {
            g.addView(View(this).apply { setBackgroundColor(getColor(R.color.klaude_separator)) },
                LinearLayout.LayoutParams(-1, 1).apply { marginStart = dp(16) })
        }
        g.addView(view, LinearLayout.LayoutParams(-1, -2))
    }

    private fun pressable() = StateListDrawable().apply {
        addState(intArrayOf(android.R.attr.state_pressed), GradientDrawable().apply { setColor(getColor(R.color.klaude_pressed)) })
        addState(intArrayOf(), GradientDrawable().apply { setColor(0) })
        setExitFadeDuration(220)
    }

    private fun section(name: String) = add(body, label(name.uppercase(), 13, R.color.klaude_muted).apply {
        letterSpacing = 0.03f
        setPadding(dp(16), 0, dp(16), 0)
    }, 30)

    /** An iOS segmented control. */
    private fun chips(labels: List<String>, selected: Int, onPick: (Int) -> Unit) {
        val bar = LinearLayout(this).apply {
            background = shape(R.color.klaude_segment, 11)
            setPadding(dp(3), dp(3), dp(3), dp(3))
        }
        labels.forEachIndexed { i, name ->
            val on = i == selected
            val seg = label(name, 14, R.color.klaude_text, on).apply {
                gravity = Gravity.CENTER
                isFocusable = true
                isSelected = on
                if (on) {
                    background = shape(R.color.klaude_segment_selected, 9)
                    elevation = dp(2).toFloat()
                    outlineAmbientShadowColor(this)
                }
                asButton(this)
                setOnClickListener { if (!on) onPick(i) }
            }
            bar.addView(seg, LinearLayout.LayoutParams(0, -1, 1f))
        }
        add(body, bar, 10, dp(44))
    }

    private fun outlineAmbientShadowColor(v: View) {
        if (Build.VERSION.SDK_INT >= 28) { v.outlineAmbientShadowColor = 0x40000000; v.outlineSpotShadowColor = 0x40000000 }
    }

    private fun actions(items: List<Pair<String, () -> Unit>>) {
        val row = LinearLayout(this)
        items.forEachIndexed { i, (name, run) ->
            row.addView(action(name, false, run = run).apply { textSize = 15f },
                LinearLayout.LayoutParams(0, dp(44), 1f).apply { marginEnd = if (i == items.lastIndex) 0 else dp(8) })
        }
        add(body, row, 10)
    }

    /** Every ClawdMoji animation as a pill in a sideways-scrolling row; tapping one plays it on Clawd. */
    private fun moves(view: ClawdView) {
        val row = LinearLayout(this)
        for ((i, move) in ClawdSprites.MOVES.withIndex()) {
            val (sprite, name) = move
            row.addView(action(name, false) { view.play(sprite) }.apply {
                textSize = 14f
                setPadding(dp(14), 0, dp(14), 0)
                contentDescription = "Play $name"
            }, LinearLayout.LayoutParams(-2, dp(36)).apply { marginEnd = if (i == ClawdSprites.MOVES.lastIndex) 0 else dp(8) })
        }
        val scroller = android.widget.HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            clipToPadding = false
            addView(row)
        }
        add(body, label("ClawdMoji moves", 13, R.color.klaude_muted, true), 14)
        add(body, scroller, 6)
    }

    private fun title(value: String) = add(body, label(value, 34, bold = true).apply { letterSpacing = -0.02f }, 6)

    private fun paragraph(value: String) = add(body, label(value, 15, R.color.klaude_muted), 10)

    private fun card(title: String, summary: String) {
        val surface = surface()
        add(surface, label(title, 16, bold = true), 0)
        add(surface, label(summary, 14, R.color.klaude_muted), 6)
        add(body, surface, 14)
    }

    /** A usage card: the provider, badges, then each limit with its glass meter, then notes. */
    private fun usageCard(title: String, badges: List<String>, m: WidgetModel?, notes: String) {
        val surface = surface(18)
        val head = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        head.addView(label(title, 17, bold = true), LinearLayout.LayoutParams(0, -2, 1f))
        for (b in badges) head.addView(label(b, 11, R.color.klaude_accent, true).apply {
            letterSpacing = 0.06f
            background = shape(R.color.klaude_accent_tint, 8)
            setPadding(dp(8), dp(4), dp(8), dp(4))
        }, LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(6) })
        add(surface, head, 0)
        if (m != null) {
            for ((name, pct, reset, fraction) in listOf(
                Quad(m.sessionLabel, m.sessionPercent, m.sessionReset, m.sessionFraction),
                Quad(m.weeklyLabel, m.weeklyPercent, m.weeklyReset, m.weeklyFraction),
            )) {
                val line = LinearLayout(this).apply { gravity = Gravity.BOTTOM }
                line.addView(label(name, 14, R.color.klaude_muted), LinearLayout.LayoutParams(0, -2, 1f))
                line.addView(label(pct, 22, bold = true).apply { letterSpacing = -0.01f })
                add(surface, line, 14)
                add(surface, MeterView(this, fraction, m.stale), 6, dp(8))
                add(surface, label(reset, 13, R.color.klaude_muted), 6)
                surface.getChildAt(surface.childCount - 3).contentDescription = "$name $pct"
            }
        }
        if (notes.isNotEmpty()) add(surface, label(notes, 13, R.color.klaude_muted), if (m != null) 14 else 8)
        add(body, surface, 14)
    }

    private data class Quad(val a: String, val b: String, val c: String, val d: Float?)

    private fun surface(radius: Int = 16) = column().apply {
        background = shape(R.color.klaude_surface, radius)
        setPadding(dp(16), dp(16), dp(16), dp(16))
    }

    private fun label(value: String, size: Int, color: Int = R.color.klaude_text, bold: Boolean = false) =
        TextView(this).apply {
            text = value
            textSize = size.toFloat()
            includeFontPadding = false
            setTextColor(getColor(color))
            typeface = if (bold) interSemibold else inter
            setLineSpacing(dp(if (size >= 30) 2 else 3).toFloat(), 1f)
        }

    private fun button(
        parent: LinearLayout, title: String, primary: Boolean = true, quiet: Boolean = false, destructive: Boolean = false,
        run: () -> Unit,
    ) {
        if (quiet && parent === body) linkRow(title, destructive, run)
        else add(parent, action(title, primary, quiet, run).apply {
            if (destructive) setTextColor(getColor(R.color.klaude_destructive))
        }, 10, dp(50))
    }

    /** A filled (primary), tinted (secondary) or plain (quiet) button with a springy press. */
    private fun action(title: String, primary: Boolean, quiet: Boolean = false, run: () -> Unit) =
        label(title, 16, if (primary && !quiet) R.color.klaude_on_accent else R.color.klaude_accent, true).apply {
            gravity = Gravity.CENTER
            isFocusable = true
            background = when {
                quiet -> null
                primary -> shape(R.color.klaude_accent, 14)
                else -> shape(R.color.klaude_accent_tint, 14)
            }
            asButton(this)
            springy(this)
            setOnClickListener { run() }
        }

    private fun asButton(v: View) {
        v.accessibilityDelegate = object : View.AccessibilityDelegate() {
            override fun onInitializeAccessibilityNodeInfo(host: View, info: android.view.accessibility.AccessibilityNodeInfo) {
                super.onInitializeAccessibilityNodeInfo(host, info)
                info.className = "android.widget.Button"
            }
        }
    }

    /** Shrinks a little under the finger and springs back on release; does not consume the touch. */
    @Suppress("ClickableViewAccessibility")
    private fun springy(v: View) {
        v.setOnTouchListener { view, e ->
            if (!ValueAnimator.areAnimatorsEnabled()) return@setOnTouchListener false
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> view.animate().scaleX(0.96f).scaleY(0.96f).alpha(0.82f)
                    .setDuration(110).setInterpolator(DecelerateInterpolator()).start()
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> view.animate().scaleX(1f).scaleY(1f).alpha(1f)
                    .setDuration(420).setInterpolator(OvershootInterpolator(3f)).start()
            }
            false
        }
    }

    private fun shape(color: Int, radius: Int) = GradientDrawable().apply {
        setColor(getColor(color))
        cornerRadius = dp(radius).toFloat()
    }

    private fun column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

    private fun add(parent: LinearLayout, view: View, top: Int, height: Int = -2) {
        parent.addView(view, LinearLayout.LayoutParams(-1, height).apply { topMargin = dp(top) })
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density + 0.5f).toInt()

    private companion object {
        const val REQUEST_CLAUDE = 52
        const val REQUEST_LOCATION = 61
        const val REQUEST_SIGN_IN = 55
        const val LIVE_EVERY_MS = 60_000L
    }
}
