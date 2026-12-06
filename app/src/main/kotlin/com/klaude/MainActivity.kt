package com.klaude

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.app.Activity
import android.app.AlertDialog
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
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
import android.view.animation.LinearInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import com.klaude.security.LocalData
import com.klaude.usage.QuotaPeriod
import com.klaude.widget.UsageWidget
import com.klaude.widget.TimeOfDay
import com.klaude.widget.WidgetArt
import com.klaude.widget.WidgetUsage
import java.time.Instant

class MainActivity : Activity() {
    private enum class Screen { WELCOME, CONNECT, OVERVIEW, PREVIEW, PIN, SETTINGS }

    private lateinit var sample: SampleUsage
    private lateinit var body: LinearLayout
    private lateinit var footer: LinearLayout
    private var screen = Screen.WELCOME
    private var previewPose = 0
    private var weekendPreview = false
    private var greeting: ValueAnimator? = null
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
        sample = SampleUsage(this)
        getPreferences(MODE_PRIVATE).edit().remove("started").apply()
        val savedScreen = savedInstanceState?.getString("screen")?.let(Screen::valueOf)
        previewPose = savedInstanceState?.getInt("previewPose") ?: 0
        weekendPreview = savedInstanceState?.getBoolean("weekendPreview") ?: false
        show(if (sample.isEnabled()) savedScreen ?: Screen.OVERVIEW else Screen.WELCOME)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.getBooleanExtra("overview", false)) {
            show(if (sample.isEnabled()) Screen.OVERVIEW else Screen.WELCOME)
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("screen", screen.name)
        outState.putInt("previewPose", previewPose)
        outState.putBoolean("weekendPreview", weekendPreview)
    }

    override fun onStart() {
        super.onStart()
        timer.post(tick)
    }

    override fun onStop() {
        greeting?.cancel()
        timer.removeCallbacks(tick)
        super.onStop()
    }

    private fun show(next: Screen) {
        greeting?.cancel()
        greeting = null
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
            Screen.CONNECT -> connect()
            Screen.OVERVIEW -> overview()
            Screen.PREVIEW -> preview()
            Screen.PIN -> pin()
            Screen.SETTINGS -> settings()
        }
    }

    private fun header(next: Screen) {
        val header = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        val back = when (next) {
            Screen.CONNECT -> Screen.WELCOME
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
            header.addView(label("KLAUDE · CLAUDE", 11, R.color.klaude_muted, true))
        }
        add(body, header, 0)
    }

    private fun welcome() {
        title("A little clarity.\nMore room to create.")
        add(body, ImageView(this).apply {
            setImageResource(R.drawable.mascot_welcome)
            scaleType = ImageView.ScaleType.FIT_CENTER
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, 12, dp(208))
        paragraph("See how much Claude you’ve used—and when each window resets.")
        card("5h session · 7d weekly", "Two independent windows. One quiet place to check them.")
        button(footer, "Get started") { show(Screen.CONNECT) }
        add(footer, label(getString(R.string.app_name), 12, R.color.klaude_muted), 8)
    }

    private fun connect() {
        title("Connect Claude")
        paragraph("See your current quota windows in Klaude.")
        card("Sample mode", "Try Klaude with sample usage and reset times.")
        card("What you can check", "See each quota window’s percentage used and independent reset countdown.")
        button(footer, "Continue with sample data") {
            sample.enable()
            UsageWidget.refresh(this)
            show(Screen.OVERVIEW)
        }
        button(footer, "Not now", quiet = true) { show(Screen.WELCOME) }
    }

    private fun overview() {
        title("Your usage")
        card("Claude · Sample data", "Offline demo")
        quotas()
        add(body, label("Sample values · independent quota windows.", 12, R.color.klaude_muted), 12)
        button(footer, "Choose widget appearance") { show(Screen.PREVIEW) }
        val row = LinearLayout(this)
        row.addView(action("Refresh usage", false) {
            sample.restart()
            UsageWidget.refresh(this)
            show(Screen.OVERVIEW)
        }, LinearLayout.LayoutParams(0, dp(52), 1f).apply { marginEnd = dp(6) })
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
        switchRow("Weekend", "Preview Klaude’s resting pose.", weekendPreview) {
            weekendPreview = it
            show(Screen.PREVIEW)
        }
        option("Ambient effects", "Lighting based on local time.", "ambient", true, Screen.PREVIEW)
        button(body, "Animation settings", quiet = true) { show(Screen.SETTINGS) }
        button(footer, "Use this appearance") { show(Screen.PIN) }
    }

    private fun pin() {
        title("A quieter home screen")
        widgetPreview()
        card("Ready for your home screen", "Klaude requests a 5 × 2 widget. Your Android launcher decides its exact size and position.")
        card("What happens next", "Confirm placement in Android’s widget picker.")
        button(footer, "Add to home screen", run = ::pinWidget)
        button(footer, "Edit appearance", primary = false) { show(Screen.PREVIEW) }
    }

    private fun settings() {
        title("Settings")
        card("Claude · Sample data", "Offline demo")
        option("Mascot animation", "Small reactions to touch.", "animation", true, Screen.SETTINGS)
        option("Ambient effects", "Lighting based on local time.", "ambient", true, Screen.SETTINGS)
        option("Reduced motion", "Keep Klaude still when the widget is tapped.", "reducedMotion", false, Screen.SETTINGS)
        button(body, "Disconnect / Wipe Data", quiet = true, run = ::confirmDisconnect)
        button(footer, "Done") { show(Screen.OVERVIEW) }
    }

    private fun quotas() {
        val windows = sample.snapshot().windows
        for ((period, title) in listOf(QuotaPeriod.SESSION to "Session", QuotaPeriod.WEEKLY to "Weekly")) {
            val quota = windows.getValue(period)
            val card = surface(20)
            val heading = LinearLayout(this)
            heading.addView(label("${quota.label} ${title.lowercase()}", 14, bold = true), LinearLayout.LayoutParams(0, -2, 1f))
            heading.addView(label("Used", 12, R.color.klaude_muted))
            add(card, heading, 0)
            add(card, label("${quota.usedPercent}%", 30, bold = true), 8)
            add(card, ImageView(this).apply {
                scaleType = ImageView.ScaleType.FIT_XY
                setImageBitmap(WidgetArt.meter(this@MainActivity, quota.usedPercent, 620, 12))
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }, 8, dp(6))
            val reset = label(quota.resetLabel(Instant.now()), 14, R.color.klaude_muted)
            add(card, reset, 9)
            countdowns.add { reset.text = quota.resetLabel(Instant.now()) }
            add(body, card, 12)
        }
    }

    private fun widgetPreview() {
        val now = Instant.now()
        val preview = FrameLayout(this)
        val pose = if (weekendPreview && previewPose != 10) 7 else previewPose
        val time = when (previewPose) {
            8 -> TimeOfDay.MORNING
            9 -> TimeOfDay.EVENING
            10 -> TimeOfDay.NIGHT
            else -> TimeOfDay.DAY
        }
        val views = UsageWidget.views(this, -1, WidgetUsage.from(sample.snapshot(now), now),
            pose, options.getBoolean("ambient", true), time)
        val widget = views.apply(this, preview)
        preview.addView(widget, FrameLayout.LayoutParams(-1, -1))
        widget.findViewById<ImageView>(R.id.mascot).setOnClickListener { view ->
            if (!UsageWidget.allowsMotion(this) || greeting?.isRunning == true) return@setOnClickListener
            val mascot = view as ImageView
            greeting = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = UsageWidget.GREETING_MS
                interpolator = LinearInterpolator()
                addUpdateListener { animation ->
                    val progress = animation.animatedValue as Float
                    mascot.setImageBitmap(WidgetArt.greetingFrame(this@MainActivity, pose, time == TimeOfDay.NIGHT, progress))
                }
                addListener(object : AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: Animator) {
                        mascot.setImageBitmap(WidgetArt.mascot(this@MainActivity, pose))
                    }
                })
                start()
            }
        }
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
            paragraph("Open your launcher’s widget picker and add Klaude.")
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
