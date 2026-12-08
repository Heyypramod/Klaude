package com.klaude.clawd

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import com.mochi.android.CanvasRenderer
import com.mochi.art.Fill
import com.mochi.art.Ink
import com.mochi.art.PathData
import com.mochi.art.Recorder
import com.mochi.engine.RenderPlan
import com.mochi.env.SkyArt
import com.mochi.env.SkyState
import com.mochi.env.Theme

/**
 * The widget's stage: the quiet sky panel, the session bar as Clawd's platform, and Clawd standing on it at
 * the engine's position, one still pose per update.
 */
internal object ClawdStage {
    private val pixel = Paint().apply { isFilterBitmap = false; isAntiAlias = false }
    private val smooth = Paint().apply { isFilterBitmap = true }

    fun draw(context: Context, canvas: Canvas, w: Float, h: Float, plan: RenderPlan, sky: SkyState?, fraction: Float?,
             theme: Theme, stale: Boolean, time: Float, rich: Boolean) {
        val barH = (h * 0.075f).coerceIn(6f, 22f)
        val pad = (h * 0.06f).coerceAtLeast(4f)
        val barBottom = h - pad
        val barTop = barBottom - barH
        val left = pad; val right = w - pad
        val radius = h * 0.12f
        val rec = Recorder(w, h)
        if (sky != null) {
            rec.draw(PathData.roundRect(0f, 0f, w, h, radius), Ink.solid(theme.card))
            val sub = Recorder(w, h)
            SkyArt.draw(sub, w, h, sky, horizon = barTop, radius = radius, dim = theme.skyDim, time = time, rich = rich)
            for (d in sub.build().draws) rec.draw(d.path, d.ink.copy(alpha = d.ink.alpha * theme.skyAlpha))
        }
        rec.draw(PathData.roundRect(left, barTop, right, barBottom, barH / 2), Ink.solid(theme.track))
        if (fraction != null && fraction > 0f) {
            val r = left + (right - left) * fraction.coerceIn(0f, 1f)
            val end = if (fraction >= 0.9f) theme.warn else theme.fillEnd
            rec.draw(PathData.roundRect(left, barTop, r.coerceAtLeast(left + barH), barBottom, barH / 2),
                Ink(Fill.Linear(left, 0f, r, 0f, intArrayOf(theme.fill, end), floatArrayOf(0f, 1f)), alpha = if (stale) 0.45f else 1f))
        }
        CanvasRenderer.draw(canvas, rec.build())

        // Clawd: the largest scale whose sprite fits above the bar, whole pixels when it can.
        val sprite = ClawdSprites.sprite(context, ClawdSprites.nameFor(plan))
        val frame = ClawdSprites.stillFrame(sprite)
        val room = barTop - pad * 0.3f
        var scale = room / sprite.ground
        if (scale >= 1f) scale = scale.toInt().toFloat()
        val size = sprite.size * scale
        val x = (left + (right - left) * plan.x.coerceIn(0f, 1f) - size / 2).coerceIn(left, right - size)
        val top = barTop + 1f - sprite.ground * scale
        canvas.drawBitmap(ClawdSprites.strip(context, sprite),
            Rect(frame * sprite.size, 0, (frame + 1) * sprite.size, sprite.size), RectF(x, top, x + size, top + size), if (scale >= 1f) pixel else smooth)
    }
}
