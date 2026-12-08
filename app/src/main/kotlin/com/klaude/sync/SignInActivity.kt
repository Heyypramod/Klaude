package com.klaude.sync

import android.annotation.SuppressLint
import android.app.Activity
import android.content.res.Configuration
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import com.klaude.R

/**
 * Sign in to claude.ai inside Klaude. The page is claude.ai's own; Klaude never sees the password.
 * Once claude.ai sets its session cookie, Klaude checks it can read your usage, keeps the cookies in
 * the encrypted vault and removes them from the WebView.
 */
class SignInActivity : Activity() {
    private lateinit var status: TextView
    private lateinit var bar: ProgressBar
    private var web: WebView? = null
    private var checking = false
    private var lastTried: String? = null
    private val inter by lazy { resources.getFont(R.font.inter) }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val light = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_NO
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = if (light) View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR else 0
        window.statusBarColor = getColor(R.color.klaude_background)
        window.navigationBarColor = getColor(R.color.klaude_background)

        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(getColor(R.color.klaude_background))
            setOnApplyWindowInsetsListener { v, insets ->
                @Suppress("DEPRECATION")
                v.setPadding(insets.systemWindowInsetLeft, insets.systemWindowInsetTop, insets.systemWindowInsetRight, insets.systemWindowInsetBottom)
                insets
            }
        }
        val back = label("Back", 12, R.color.klaude_muted).apply {
            minimumHeight = dp(44); gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(24), 0, dp(24), 0)
            setOnClickListener { finish() }
        }
        page.addView(back)
        page.addView(label("Sign in to Claude", 26, R.color.klaude_text, bold = true).apply { setPadding(dp(24), dp(4), dp(24), 0) })
        status = label("Log in as usual. Klaude reads only your usage limits, and keeps the sign-in encrypted on this phone. " +
            "Google sign-in may not work here; use your email and the code Claude sends you.", 13, R.color.klaude_muted).apply {
            setPadding(dp(24), dp(8), dp(24), dp(8))
        }
        page.addView(status)
        bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            isIndeterminate = true
            indeterminateTintList = android.content.res.ColorStateList.valueOf(getColor(R.color.klaude_accent))
        }
        page.addView(bar, LinearLayout.LayoutParams(-1, dp(4)))

        ClaudeAccount.clearWebData() // start from a clean page, not someone's old session
        val wv = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.userAgentString = ClaudeSync.userAgent(this@SignInActivity)
            CookieManager.getInstance().setAcceptCookie(true)
            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
            webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView, url: String) { if (!checking) bar.visibility = View.INVISIBLE; check() }
                override fun doUpdateVisitedHistory(view: WebView, url: String, isReload: Boolean) = check()
            }
        }
        web = wv
        page.addView(wv, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(page)
        // Let CookieManager settle the clearing before the page loads.
        wv.post { wv.loadUrl("https://claude.ai/login") }
    }

    private fun check() {
        val cookies = CookieManager.getInstance().getCookie("https://claude.ai") ?: return
        val key = cookies.split(';').map { it.trim() }.firstOrNull { it.startsWith("sessionKey=") } ?: return
        if (checking || key == lastTried) return
        checking = true
        lastTried = key
        bar.visibility = View.VISIBLE
        status.text = "Checking that Klaude can read your usage…"
        val app = applicationContext
        Thread {
            val outcome = ClaudeSync.verifyAndSave(app, ClaudeAccount.Credential(ClaudeAccount.Mode.WEB, cookies, null))
            runOnUiThread {
                if (isDestroyed) return@runOnUiThread
                checking = false
                bar.visibility = View.INVISIBLE
                if (outcome == ClaudeSync.Outcome.OK) {
                    ClaudeAccount.clearWebData()
                    setResult(RESULT_OK)
                    finish()
                } else {
                    status.text = outcome.message + " You can try again, or go back and use a token instead."
                    lastTried = null
                    web?.loadUrl("https://claude.ai/login")
                }
            }
        }.start()
    }

    override fun onDestroy() {
        web?.destroy()
        web = null
        super.onDestroy()
    }

    private fun label(value: String, size: Int, color: Int, bold: Boolean = false) = TextView(this).apply {
        text = value
        textSize = size.toFloat()
        setTextColor(getColor(color))
        typeface = if (bold) (if (Build.VERSION.SDK_INT >= 28) Typeface.create(inter, 600, false) else Typeface.create(inter, Typeface.BOLD)) else inter
        setLineSpacing(dp(3).toFloat(), 1f)
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density + 0.5f).toInt()
}
