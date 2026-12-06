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
import android.content.res.Configuration
import android.view.MotionEvent
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import com.klaude.security.LocalData
import com.klaude.widget.UsageWidget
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
    private val internalBuild get() = applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
    private val inter by lazy { resources.getFont(R.font.inter) }
    private val interSemibold by lazy {
        if (Build.VERSION.SDK_INT >= 28) Typeface.create(inter, 600, false)
        else Typeface.create(inter, Typeface.BOLD)
    }
    private val options get() = getSharedPreferences("sample_usage", MODE_PRIVATE)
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

    private fun show(next: Screen) {
        screen = next
        val light = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_NO
        window.decorView.systemUiVisibility = if (light) View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR else 0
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
            header.addView(label("KLAUDE · CLAUDE", 11, R.color.klaude_muted, true))
        }
        add(body, header, 0)
    }

    private fun welcome() {
        title("Check your Claude limits")
        paragraph("Sign in on Claude�s usage page to see your session and weekly limits. Klaude cannot sync those values automatically.")
        button(body, "Import quota file", run = ::pickQuotaFile)
        button(footer, "Open Claude usage", run = ::openClaudeUsage)
        button(footer, "Set up widget", primary = false) { show(Screen.PREVIEW) }
        add(footer, label(getString(R.string.app_name), 12, R.color.klaude_muted), 8)
    }

    private fun openClaudeUsage() {
        openPage("https://claude.ai/settings/usage")
    }

    private fun openPage(url: String) {
        val page = android.net.Uri.parse(url)
        try {
            startActivity(Intent(Intent.ACTION_VIEW, page).addCategory(Intent.CATEGORY_BROWSABLE))
        } catch (_: android.content.ActivityNotFoundException) {
            paragraph("Open $url in your browser.")
        }
    }

    private fun pickQuotaFile() {
        startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*")
            .addCategory(Intent.CATEGORY_OPENABLE), 52)
    }

    @Deprecated("Platform activity result callback")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val uri = data?.data ?: return
        if (requestCode != 52 || resultCode != RESULT_OK || uri.scheme != "content") return
        Thread {
            val result = runCatching {
                val input = ByteArray(8193)
                val length = contentResolver.openInputStream(uri)!!.use { stream ->
                    var n = 0
                    while (n < input.size) {
                        val count = stream.read(input, n, input.size-n)
                        if (count < 0) break
                        n += count
                    }
                    n
                }
                require(length in 1..8192)
                QuotaImport.save(this, org.json.JSONObject(String(input, 0, length, Charsets.UTF_8)))
                options.edit().remove("disconnected").apply()
                UsageWidget.refresh(this)
            }
            runOnUiThread {
                if (!isDestroyed && !isFinishing) {
                    show(Screen.OVERVIEW)
                    if (result.isFailure) paragraph("Choose a current quota export from the Klaude status-line script.")
                }
            }
        }.start()
    }

    private fun overview() {
        title("Your usage")
        val imported = QuotaImport.read(this)
        if (imported == null) card("Usage unavailable", "Import the quota export from your Claude Code status line.")
        else {
            for (window in imported.windows.values) card("${window.label} � ${window.usedPercent}%", window.resetLabel(Instant.now()))
            paragraph("Last import: " + java.text.DateFormat.getDateTimeInstance().format(java.util.Date.from(imported.syncedAt)))
        }
        button(body, "Import quota file", run = ::pickQuotaFile)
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

        switchRow("Use local sky", "ipapi.co estimates your area from your IP. Open-Meteo receives rounded coordinates for weather and sunlight. Offline, the sky follows your clock.", options.getBoolean("localSky", false)) { enabled ->
            options.edit().putBoolean("localSky", enabled).putLong("zoneGeneration", System.nanoTime())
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
        option("Speaker groove", "Let your pet carry a portable speaker and dance.", "music", false, Screen.SETTINGS)
        title("Support us")
        for ((label, url) in listOf(
            "PayPal" to "https://www.paypal.me/heyypramod",
            "Ko-fi" to "https://ko-fi.com/heypramod",
            "Website" to "https://heypramod.social",
            "Instagram" to "https://www.instagram.com/heypramod.of/",
            "GitHub" to "https://github.com/Heyypramod",
        )) button(body, label, quiet = true) { openPage(url) }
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
            animate = options.getBoolean("animation", true) && !options.getBoolean("reducedMotion", false))
        val rendered = views.apply(this, preview)
        val pet = rendered.findViewById<View>(R.id.mascot)
        var startX = 0f
        var startY = 0f
        var stroked = false
        pet.contentDescription = "Pet your companion"
        pet.setOnClickListener {
            sendBroadcast(Intent(this, UsageWidget::class.java).setAction("com.klaude.PET"))
            pet.announceForAccessibility("Petted")
        }
        pet.setOnTouchListener { view, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    startX = event.x; startY = event.y; stroked = false
                    view.parent.requestDisallowInterceptTouchEvent(true)
                }
                MotionEvent.ACTION_MOVE -> if (!stroked && kotlin.math.hypot(event.x-startX, event.y-startY) > dp(18)) {
                    stroked = true
                    view.performClick()
                    view.animate().scaleX(1.08f).scaleY(0.94f).setDuration(100).withEndAction {
                        view.animate().scaleX(1f).scaleY(1f).setDuration(160).start()
                    }.start()
                }
                MotionEvent.ACTION_UP -> { if (!stroked) view.performClick(); view.parent.requestDisallowInterceptTouchEvent(false) }
                MotionEvent.ACTION_CANCEL -> view.parent.requestDisallowInterceptTouchEvent(false)
            }
            true
        }
        preview.addView(rendered, FrameLayout.LayoutParams(-1, -1))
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
