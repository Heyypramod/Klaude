package com.klaude

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import com.klaude.usage.QuotaPeriod
import com.klaude.widget.UsageWidget
import java.time.Instant

class MainActivity : Activity() {
    private enum class Screen { WELCOME, CONNECT, OVERVIEW, PREVIEW }

    private lateinit var sample: SampleUsage
    private lateinit var content: LinearLayout
    private var screen = Screen.WELCOME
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
        val savedScreen = savedInstanceState?.getString("screen")?.let(Screen::valueOf)
        val hasStarted = getPreferences(MODE_PRIVATE).getBoolean("started", false)
        show(savedScreen ?: if (hasStarted || intent.getBooleanExtra("overview", false)) Screen.OVERVIEW else Screen.WELCOME)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.getBooleanExtra("overview", false)) show(Screen.OVERVIEW)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("screen", screen.name)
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
        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(56), dp(24), dp(32))
            setBackgroundColor(Color.rgb(20, 18, 21))
        }
        setContentView(ScrollView(this).apply {
            isFillViewport = true
            addView(content)
        })
        when (next) {
            Screen.WELCOME -> {
                text(getString(R.string.app_name), 30)
                text("See your Claude usage and when each quota resets.", 16)
                action("Get started") { show(Screen.CONNECT) }
            }
            Screen.CONNECT -> {
                text("Claude usage", 28)
                text("Try the app with sample usage and reset times.", 16)
                action("Continue with sample data") {
                    getPreferences(MODE_PRIVATE).edit().putBoolean("started", true).apply()
                    show(Screen.OVERVIEW)
                }
            }
            Screen.OVERVIEW -> {
                text("Claude usage", 28)
                text("Sample data", 14)
                quotas()
                action("Set up home-screen widget") { show(Screen.PREVIEW) }
                action("Restart sample data") {
                    sample.restart()
                    UsageWidget.refresh(this)
                    show(Screen.OVERVIEW)
                }
            }
            Screen.PREVIEW -> {
                text("5 × 2 home-screen widget", 26)
                text("Sample data", 14)
                quotas()
                action("Add to home screen", ::pinWidget)
                action("Back to usage") { show(Screen.OVERVIEW) }
            }
        }
    }

    private fun quotas() {
        val windows = sample.snapshot().windows
        for ((period, title) in listOf(QuotaPeriod.SESSION to "Session", QuotaPeriod.WEEKLY to "Weekly")) {
            val quota = windows.getValue(period)
            text("${quota.label} ${title.lowercase()} · ${quota.usedPercent}% used", 20)
            content.addView(ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
                max = 100
                progress = quota.usedPercent
                progressTintList = ColorStateList.valueOf(Color.rgb(222, 153, 118))
            })
            val reset = text(quota.resetLabel(Instant.now()), 14)
            countdowns.add { reset.text = quota.resetLabel(Instant.now()) }
        }
    }

    private fun pinWidget() {
        val provider = ComponentName(this, UsageWidget::class.java)
        val manager = AppWidgetManager.getInstance(this)
        if (!manager.isRequestPinAppWidgetSupported || !manager.requestPinAppWidget(provider, null, null)) {
            text("Open your launcher’s widget picker and add Klaude.", 14)
        }
    }

    private fun text(value: String, size: Int): TextView = TextView(this).apply {
        text = value
        textSize = size.toFloat()
        setTextColor(Color.rgb(246, 242, 237))
        setPadding(0, dp(10), 0, dp(6))
        content.addView(this)
    }

    private fun action(label: String, run: () -> Unit) {
        content.addView(Button(this).apply {
            text = label
            isAllCaps = false
            setOnClickListener { run() }
        })
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density + 0.5f).toInt()
}
