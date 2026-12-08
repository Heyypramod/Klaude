package com.klaude.clawd

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import com.klaude.widget.GlassArt
import com.mochi.android.CanvasRenderer
import com.mochi.art.Recorder
import com.mochi.engine.RenderPlan
import com.mochi.env.SkyArt
import com.mochi.env.SkyState

/**
 * Clawd's tile: the sky for this moment of the day (dawn, day, sunset, night, with weather, sun and moon),
 * rolling hills, and ClawdMoji's pixel-art Clawd doing what the engine says, clipped to a rounded square
 * like an iOS widget's picture tile.
 */
internal object ClawdStage {
    private val pixel = Paint().apply { isFilterBitmap = false; isAntiAlias = false }
    private val smooth = Paint().apply { isFilterBitmap = true }

    fun palette(theme: com.mochi.env.Theme) = if (theme == com.mochi.env.Theme.DARK) GlassArt.DARK else GlassArt.LIGHT

    fun groundY(h: Float) = h * 0.8f
    /** Where Clawd's feet go: a little down the front hill. */
    fun feetY(h: Float) = h * 0.87f
    fun radius(w: Float, h: Float) = minOf(w, h) * 0.13f

    /** The sky and the hills, clipped to the tile. */
    fun background(canvas: Canvas, w: Float, h: Float, sky: SkyState, time: Float, rich: Boolean, radius: Float = radius(w, h)) {
        canvas.save()
        canvas.clipPath(Path().apply { addRoundRect(RectF(0f, 0f, w, h), radius, radius, Path.Direction.CW) })
        val rec = Recorder(w, h)
        SkyArt.draw(rec, w, h, sky, horizon = groundY(h), radius = 0f, dim = 0f, time = time, rich = rich)
        GlassArt.ground(rec, w, h, groundY(h), sky)
        CanvasRenderer.draw(canvas, rec.build())
        canvas.restore()
    }

    /** Sprite scale for a tile of height [h]: whole pixels when it can, so the pixel art stays crisp. */
    fun scale(sprite: ClawdSprites.Sprite, h: Float): Float {
        var s = feetY(h) * 0.82f / sprite.ground
        if (s >= 1f) s = s.toInt().toFloat()
        return s
    }

    /** Draws [frame] of [sprite] with its feet at [feetY], centred on [cx], mirrored when [mirror]. */
    fun sprite(context: Context, canvas: Canvas, sprite: ClawdSprites.Sprite, frame: Int, cx: Float, feetY: Float,
               scale: Float, mirror: Boolean = false) {
        val size = sprite.size * scale
        val left = cx - size / 2
        val top = feetY - sprite.ground * scale
        val dst = RectF(left, top, left + size, top + size)
        canvas.save()
        if (mirror) canvas.scale(-1f, 1f, dst.centerX(), dst.centerY())
        canvas.drawBitmap(ClawdSprites.strip(context, sprite), Rect(frame * sprite.size, 0, (frame + 1) * sprite.size, sprite.size),
            dst, if (scale >= 1f) pixel else smooth)
        canvas.restore()
    }

    /** The widget tile: one still per update. [rounded] is false where the widget's layout rounds the tile itself. */
    fun draw(context: Context, canvas: Canvas, w: Float, h: Float, plan: RenderPlan?, sky: SkyState, time: Float, rich: Boolean,
             rounded: Boolean = true) {
        val r = if (rounded) radius(w, h) else 0f
        background(canvas, w, h, sky, time, rich, r)
        if (plan == null) return
        val s = ClawdSprites.sprite(context, ClawdSprites.nameFor(plan))
        val scale = scale(s, h)
        val half = s.size * scale * 0.32f
        val cx = (half + (w - 2 * half) * plan.x.coerceIn(0f, 1f))
        canvas.save()
        canvas.clipPath(Path().apply { addRoundRect(RectF(0f, 0f, w, h), r, r, Path.Direction.CW) })
        sprite(context, canvas, s, ClawdSprites.stillFrame(s), cx, feetY(h), scale)
        canvas.restore()
    }
}
