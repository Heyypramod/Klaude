package com.klaude.ui

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import com.klaude.widget.GlassArt
import com.mochi.android.CanvasRenderer
import com.mochi.art.Recorder

/** The widget's glass capsule meter as a view, rendered once per size and value. */
class MeterView(context: Context, private val fraction: Float?, private val stale: Boolean) : View(context) {
    private var cache: Bitmap? = null

    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }

    override fun onDraw(canvas: Canvas) {
        if (width <= 0 || height <= 0) return
        val bmp = cache?.takeIf { it.width == width && it.height == height } ?: run {
            cache?.recycle()
            val dark = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
            Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also {
                val rec = Recorder(width.toFloat(), height.toFloat())
                GlassArt.meter(rec, width.toFloat(), height.toFloat(), if (dark) GlassArt.DARK else GlassArt.LIGHT, fraction, stale)
                CanvasRenderer.draw(Canvas(it), rec.build())
                cache = it
            }
        }
        canvas.drawBitmap(bmp, 0f, 0f, null)
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        cache?.recycle(); cache = null
    }
}
