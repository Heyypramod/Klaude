package com.klaude

import android.app.Activity
import android.app.AlertDialog
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Bundle
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import com.klaude.security.LocalData
import com.klaude.widget.UsageWidget
import com.klaude.widget.MascotClip
import com.klaude.widget.TimeOfDay
import com.klaude.widget.WidgetUsage
import java.time.Instant

class MainActivity : Activity() {
    private enum class Screen { WELCOME, OVERVIEW, PREVIEW, PIN, SETTINGS }

    private lateinit var body: LinearLayout
    private lateinit var footer: LinearLayout
    private var screen = Screen.WELCOME
    private var previewPose = 0
    private var showPreviewValues = false
    private var testPlayback = false
    private val internalBuild get() = applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
    private val inter by lazy { resources.getFont(R.font.inter) }
    private val interSemibold by lazy {
        if (Build.VERSION.SDK_INT >= 28) Typeface.create(inter, 600, false)
        else Typeface.create(inter, Typeface.BOLD)
    }
    private val options get() = getSharedPreferences("sample_usage", MODE_PRIVATE)
    private val timer = Handler(Looper.getMainLooper())
    private val countdowns = mutableListOf<() -> Unit>()
    private val tick = object : Runnable {
        override fun run() {
            countdowns.forEach { it() }
            timer.postDelayed(this, 1_000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        options.edit().remove("enabled").remove("start").apply()
        com.klaude.widget.WidgetClock.updateSchedule(this, false)
        getPreferences(MODE_PRIVATE).edit().remove("started").apply()
        val savedScreen = savedInstanceState?.getString("screen")?.let(Screen::valueOf)
        previewPose = savedInstanceState?.getInt("previewPose") ?: 0
        showPreviewValues = savedInstanceState?.getBoolean("showPreviewValues") ?: false
        show(savedScreen ?: if (intent.getBooleanExtra("overview", false)) Screen.OVERVIEW else Screen.WELCOME)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.getBooleanExtra("overview", false)) {
            show(Screen.OVERVIEW)
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("screen", screen.name)
        outState.putInt("previewPose", previewPose)
        outState.putBoolean("showPreviewValues", showPreviewValues)
    }

    override fun onStart() {
        super.onStart()
        timer.post(tick)
    }

    override fun onStop() {
        timer.removeCallbacks(tick)
        super.onStop()
    }

    private fun show(next: Screen) {
        screen = next
        countdowns.clear()
        val page = column().apply {
            setBackgroundColor(getColor(R.color.klaude_background))
            setPadding(dp(24), dp(12), dp(24), dp(12))
            setOnApplyWindowInsetsListener { view, insets ->
                @Suppress("DEPRECATION")
                view.setPadding(
                    dp(24) + insets.systemWindowInsetLeft, dp(12) + insets.systemWindowInsetTop,
                    dp(24) + insets.systemWindowInsetRight, dp(12) + insets.systemWindowInsetBottom,
                )
                insets
            }
        }
        window.statusBarColor = getColor(R.color.klaude_background)
        window.navigationBarColor = getColor(R.color.klaude_background)
        body = column()
        footer = column()
        page.addView(ScrollView(this).apply {
            isFillViewport = false
            clipToPadding = false
            isVerticalScrollBarEnabled = false
            addView(body)
        }, LinearLayout.LayoutParams(-1, 0, 1f))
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
    }

    private fun header(next: Screen) {
        val header = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        val back = when (next) {
            Screen.PREVIEW, Screen.SETTINGS -> Screen.OVERVIEW
            Screen.PIN -> Screen.PREVIEW
            else -> null
        }
        val first = label(if (back == null) "KLAUDE" else "Back", 12, R.color.klaude_muted)
        if (back != null) {
            first.minimumHeight = dp(44)
            first.gravity = Gravity.CENTER_VERTICAL
            first.setOnClickListener { show(back) }
        }
        header.addView(first, LinearLayout.LayoutParams(0, -2, 1f))
        if (next == Screen.WELCOME || next == Screen.PIN) {
            header.addView(label("KLAUDE Â· CLAUDE", 11, R.color.klaude_muted, true))
        }
        add(body, header, 0)
    }

    private fun welcome() {
        title("Check your Claude limits")
        paragraph("Sign in on Claude’s usage page to see your session and weekly limits. Klaude cannot sync those values automatically.")
        button(footer, "Open Claude usage", run = ::openClaudeUsage)
        button(footer, "Set up widget", primary = false) { show(Screen.PREVIEW) }
        add(footer, label(getString(R.string.app_name), 12, R.color.klaude_muted), 8)
    }

    private fun openClaudeUsage() {
        val page = android.net.Uri.parse("https://claude.ai/settings/usage")
        try {
            startActivity(Intent(Intent.ACTION_VIEW, page).addCategory(Intent.CATEGORY_BROWSABLE))
        } catch (_: android.content.ActivityNotFoundException) {
            paragraph("Open claude.ai/settings/usage in your browser.")
        }
    }

    private fun overview() {
        title("Your usage")
        card("Usage unavailable", "A live Claude usage source is not connected.")
        button(body, "Open Claude usage", run = ::openClaudeUsage)
        button(footer, "Choose widget appearance") { show(Screen.PREVIEW) }
        val row = LinearLayout(this)
        row.addView(action("Settings", false) { show(Screen.SETTINGS) },
            LinearLayout.LayoutParams(0, dp(52), 1f).apply { marginStart = dp(6) })
        add(footer, row, 10)
    }

    private fun preview() {
        title("Make it yours")
        widgetPreview()
        val row = LinearLayout(this)
        for ((name, pose) in listOf("Morning" to 8, "Day" to 0, "Evening" to 9, "Night" to 10)) {
            val chip = action(name, previewPose == pose) {
                previewPose = pose
                show(Screen.PREVIEW)
            }
            row.addView(chip, LinearLayout.LayoutParams(0, dp(44), 1f).apply {
                marginEnd = if (pose == 10) 0 else dp(6)
            })
        }
        add(body, row, 12)
        if (internalBuild) {
            switchRow("Internal preview data", "Illustrative quota values in this preview only.", showPreviewValues) {
                showPreviewValues = it
                show(Screen.PREVIEW)
            }
            switchRow("Playback test", "Use a moving dot to test the widgetâ€™s frame sequence.", testPlayback) {
                testPlayback = it
                show(Screen.PREVIEW)
            }
        }
        option("Ambient effects", "Lighting based on local time.", "ambient", true, Screen.PREVIEW)
        button(body, "Animation settings", quiet = true) { show(Screen.SETTINGS) }
        button(footer, "Use this appearance") { show(Screen.PIN) }
    }

    private fun pin() {
        title("A quieter home screen")
        widgetPreview()
        card("Ready for your home screen", "Klaude requests a 5 Ã— 2 widget. Your Android launcher decides its exact size and position.")
        card("What happens next", "Confirm placement in Androidâ€™s widget picker.")
        button(footer, "Add to home screen", run = ::pinWidget)
        button(footer, "Edit appearance", primary = false) { show(Screen.PREVIEW) }
    }

    private fun settings() {
        title("Settings")
        card("Usage unavailable", "A live Claude usage source is not connected.")
        switchRow("Use IP time zone", "ipapi.co receives your public IP to find the local time zone. Offline, Klaude uses the device clock when the cached zone expires.", options.getBoolean("ipSky", false)) { enabled ->
            options.edit().putBoolean("ipSky", enabled).putLong("zoneGeneration", System.nanoTime())
                .remove("skyZone").remove("zoneAt").remove("zoneAttempt").apply()
            val app = applicationContext
            Thread {
                if (enabled) com.klaude.widget.PetClock.update(app)
                UsageWidget.refresh(app)
            }.start()
        }
        option("Mascot animation", "Small reactions to touch.", "animation", true, Screen.SETTINGS)
        option("Ambient effects", "Lighting based on local time.", "ambient", true, Screen.SETTINGS)
        option("Reduced motion", "Keep Klaude still when the widget is tapped.", "reducedMotion", false, Screen.SETTINGS)
        button(body, "Disconnect / Wipe Data", quiet = true, run = ::confirmDisconnect)
        button(footer, "Done") { show(Screen.OVERVIEW) }
    }

    private fun widgetPreview() {
        val now = Instant.now()
        val preview = FrameLayout(this)
        val time = when (previewPose) {
            8 -> TimeOfDay.MORNING
            9 -> TimeOfDay.EVENING
            10 -> TimeOfDay.NIGHT
            else -> TimeOfDay.DAY
        }
        val usage = if (internalBuild && screen == Screen.PREVIEW && showPreviewValues) {
            WidgetUsage.from(PreviewUsage.snapshot(now), now)
        } else null
        val views = UsageWidget.views(this, -1, usage,
            ambient = options.getBoolean("ambient", true), time = time,
            clip = if (internalBuild && screen == Screen.PREVIEW && testPlayback) {
                MascotClip.testMarker(getColor(R.color.klaude_meter_fill))
            } else null,
            animate = options.getBoolean("animation", true) && !options.getBoolean("reducedMotion", false))
        preview.addView(views.apply(this, preview), FrameLayout.LayoutParams(-1, -1))
        add(body, preview, 16, dp(148))
    }

    private fun option(title: String, summary: String, key: String, default: Boolean, current: Screen) {
        switchRow(title, summary, options.getBoolean(key, default)) {
            options.edit().putBoolean(key, it).apply()
            UsageWidget.refresh(this)
            if (current == Screen.PREVIEW) show(current)
        }
    }

    private fun switchRow(title: String, summary: String, checked: Boolean, onChanged: (Boolean) -> Unit) {
        val row = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        val copy = column()
        add(copy, label(title, 14, bold = true), 0)
        add(copy, label(summary, 12, R.color.klaude_muted), 5)
        row.addView(copy, LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(Switch(this).apply {
            isChecked = checked
            contentDescription = title
            val states = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf())
            thumbTintList = ColorStateList(states, intArrayOf(getColor(R.color.klaude_on_accent), getColor(R.color.klaude_text)))
            trackTintList = ColorStateList(states, intArrayOf(getColor(R.color.klaude_accent), getColor(R.color.klaude_raised)))
            setOnCheckedChangeListener { _, on -> onChanged(on) }
        })
        add(body, row, 16)
    }

    private fun confirmDisconnect() {
        AlertDialog.Builder(this)
            .setTitle("Disconnect and wipe local data?")
            .setMessage("This clears saved usage and resets your home-screen widget.")
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Wipe data") { _, _ ->
                val result = runCatching { LocalData.disconnect(this) }
                showPreviewValues = false
                testPlayback = false
                show(Screen.WELCOME)
                if (result.isFailure) {
                    paragraph("Some local data could not be removed. Try wiping again.")
                    button(body, "Retry wipe", run = ::confirmDisconnect)
                }
            }
            .show()
    }

    private fun pinWidget() {
        val provider = ComponentName(this, UsageWidget::class.java)
        val manager = AppWidgetManager.getInstance(this)
        if (!manager.isRequestPinAppWidgetSupported || !manager.requestPinAppWidget(provider, null, null)) {
            paragraph("Open your launcherâ€™s widget picker and add Klaude.")
        }
    }

    private fun title(value: String) = add(body, label(value, 30, bold = true), 18)

    private fun paragraph(value: String) = add(body, label(value, 14, R.color.klaude_muted), 10)

    private fun card(title: String, summary: String) {
        val surface = surface()
        add(surface, label(title, 14, bold = true), 0)
        add(surface, label(summary, 14, R.color.klaude_muted), 8)
        add(body, surface, 16)
    }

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
        parent: LinearLayout, title: String, primary: Boolean = true, quiet: Boolean = false, run: () -> Unit,
    ) = add(parent, action(title, primary, quiet, run), 10, dp(52))

    private fun action(title: String, primary: Boolean, quiet: Boolean = false, run: () -> Unit) =
        label(title, 14, if (primary && !quiet) R.color.klaude_on_accent else R.color.klaude_text, true).apply {
            gravity = Gravity.CENTER
            isFocusable = true
            background = RippleDrawable(
                ColorStateList.valueOf(0x22000000),
                if (quiet) null else shape(if (primary) R.color.klaude_accent else R.color.klaude_raised, 16),
                shape(R.color.klaude_accent, 16),
            )
            accessibilityDelegate = object : View.AccessibilityDelegate() {
                override fun onInitializeAccessibilityNodeInfo(host: View, info: android.view.accessibility.AccessibilityNodeInfo) {
                    super.onInitializeAccessibilityNodeInfo(host, info)
                    info.className = "android.widget.Button"
                }
            }
            setOnClickListener { run() }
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
}
