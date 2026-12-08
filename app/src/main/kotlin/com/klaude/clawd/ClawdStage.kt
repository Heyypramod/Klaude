package com.klaude.clawd

import android.graphics.Canvas
import com.klaude.widget.GlassArt
import com.mochi.android.CanvasRenderer
import com.mochi.art.Ink
import com.mochi.art.PathData
import com.mochi.art.Recorder
import com.mochi.engine.RenderPlan
import com.mochi.env.SkyArt
import com.mochi.env.SkyState
import com.mochi.env.Theme

/**
 * The widget's stage: the quiet sky (or a soft studio backdrop), the lit 3D platform that is also the
 * session meter, and the 2.5D Clawd standing on it at the engine's position, one still per update.
 */
internal object ClawdStage {
    fun palette(theme: Theme) = if (theme == Theme.DARK) GlassArt.DARK else GlassArt.LIGHT

    fun draw(canvas: Canvas, w: Float, h: Float, plan: RenderPlan, sky: SkyState?, fraction: Float?,
             theme: Theme, stale: Boolean, time: Float, rich: Boolean) {
        val p = palette(theme)
        val look = Clawd3D.lookFor(plan.clip, plan.clipStartedAt?.epochSecond ?: 0L)
        val rec = Recorder(w, h)
        val backdrop: ((Recorder, Float, Float) -> Unit)? = sky?.let { s ->
            { r, horizon, radius ->
                r.draw(PathData.roundRect(0f, 0f, w, h, radius), Ink.solid(p.stage1))
                val sub = Recorder(w, h)
                SkyArt.draw(sub, w, h, s, horizon = horizon, radius = radius, dim = theme.skyDim, time = time, rich = rich)
                for (d in sub.build().draws) r.draw(d.path, d.ink.copy(alpha = d.ink.alpha * theme.skyAlpha))
            }
        }
        GlassArt.stage(rec, w, h, p, look, Clawd3D.stillTime(look), plan.x, fraction, stale, backdrop)
        CanvasRenderer.draw(canvas, rec.build())
    }
}
