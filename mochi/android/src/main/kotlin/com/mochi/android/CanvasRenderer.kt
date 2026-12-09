package com.mochi.android

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import com.mochi.art.Detail
import com.mochi.art.DisplayList
import com.mochi.art.Fill
import com.mochi.art.MochiArt
import com.mochi.art.PathData
import com.mochi.engine.RenderPlan

/** Draws Mochi's display list on an Android Canvas. Mirrors the Java2D preview backend. */
object CanvasRenderer {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG).apply {
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val path = Path()
    private val matrix = Matrix()

    private fun build(p: PathData): Path {
        path.rewind()
        for (op in p.ops) when (op) {
            is PathData.Move -> path.moveTo(op.x, op.y)
            is PathData.Line -> path.lineTo(op.x, op.y)
            is PathData.Quad -> path.quadTo(op.x1, op.y1, op.x, op.y)
            is PathData.Cubic -> path.cubicTo(op.x1, op.y1, op.x2, op.y2, op.x, op.y)
            PathData.Close -> path.close()
        }
        return path
    }

    /** Must be called on one thread at a time (the UI thread, or a widget's worker). */
    @Synchronized
    fun draw(canvas: Canvas, list: DisplayList) {
        for (d in list.draws) {
            paint.shader = null
            paint.alpha = 255
            when (val f = d.ink.fill) {
                is Fill.Solid -> paint.color = f.color
                is Fill.Radial -> {
                    paint.color = 0xFF000000.toInt()
                    paint.shader = RadialGradient(f.cx, f.cy, f.r.coerceAtLeast(0.01f), f.colors, f.stops, Shader.TileMode.CLAMP).apply {
                        if (f.sy != 1f) setLocalMatrix(matrix.apply { reset(); setScale(1f, f.sy, f.cx, f.cy) })
                    }
                }
                is Fill.Linear -> {
                    paint.color = 0xFF000000.toInt()
                    paint.shader = LinearGradient(f.x0, f.y0, f.x1, f.y1, f.colors, f.stops, Shader.TileMode.CLAMP)
                }
            }
            paint.alpha = (paint.alpha * d.ink.alpha).toInt().coerceIn(0, 255)
            if (d.ink.stroke > 0f) {
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = d.ink.stroke
            } else paint.style = Paint.Style.FILL
            canvas.drawPath(build(d.path), paint)
        }
    }
}

/** Static portraits for launcher widgets and notifications: one bitmap, no frame churn (§10). */
object MochiSnapshot {
    /**
     * Render a still at `widthPx × heightPx`. Pass `density` so the small-size simplification
     * (below ~56 dp) is chosen on dp, not raw pixels.
     */
    fun bitmap(plan: RenderPlan, widthPx: Int, heightPx: Int = widthPx, density: Float = 1f): Bitmap {
        require(widthPx in 1..1024 && heightPx in 1..1024) { "Keep widget bitmaps small" }
        val detail = if (minOf(widthPx, heightPx) / density < 56f) Detail.SMALL else Detail.FULL
        val bmp = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
        CanvasRenderer.draw(Canvas(bmp), MochiArt.still(plan, widthPx.toFloat(), detail, heightPx.toFloat()))
        return bmp
    }
}
