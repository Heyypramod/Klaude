package com.mochi.env

import com.mochi.art.Detail
import com.mochi.art.Fill
import com.mochi.art.Ink
import com.mochi.art.MochiArt
import com.mochi.art.PathData
import com.mochi.art.Recorder
import com.mochi.engine.RenderPlan

/** Widget themes. They come from a setting (System resolves on the device), never from the time of day. */
enum class Theme(
    val card: Int, val track: Int, val fill: Int, val fillEnd: Int, val warn: Int,
    val heart: Int, val heartEmpty: Int, val text: Int, val subtext: Int, val skyDim: Float, val skyAlpha: Float,
) {
    LIGHT(0xFFFBF7F2.toInt(), 0xFFEDE3D8.toInt(), 0xFFF6A05C.toInt(), 0xFFF08A47.toInt(), 0xFFE0735F.toInt(),
        0xFFEF6F7E.toInt(), 0xFFE9D9D2.toInt(), 0xFF30231F.toInt(), 0xFF7A6A61.toInt(), 0f, 0.7f),
    DARK(0xFF1D1A20.toInt(), 0xFF35303A.toInt(), 0xFFF6A05C.toInt(), 0xFFF08A47.toInt(), 0xFFEA8573.toInt(),
        0xFFF07D8A.toInt(), 0xFF4A4250.toInt(), 0xFFF4ECE6.toInt(), 0xFFB3A8A2.toInt(), 0.6f, 0.5f),
}

/**
 * The widget's stage (spec §13): a subtle environment panel with the session bar as Mochi's platform
 * and Mochi standing on it, drawn as one bitmap so his feet meet the bar exactly. Text stays in real
 * TextViews around it.
 */
object StageArt {
    /** Where things land, for callers that overlay or hit-test. */
    data class Layout(val barLeft: Float, val barTop: Float, val barRight: Float, val barBottom: Float,
                      val mochiX: Float, val unit: Float)

    /** @param position where Mochi stands along the platform, 0 (left) to 1 (right): [RenderPlan.x]. */
    fun layout(w: Float, h: Float, position: Float): Layout {
        val barH = (h * 0.075f).coerceIn(6f, 22f)
        val pad = (h * 0.06f).coerceAtLeast(4f)
        val barBottom = h - pad
        val barTop = barBottom - barH
        val left = pad; val right = w - pad
        // Mochi needs about VIEW_H − GROUND_MARGIN units of headroom above the bar.
        // On tall stages he is capped by width, so he never outgrows the numbers (spec §13.4).
        val unit = minOf((barTop - pad * 0.5f) / (MochiArt.VIEW_H - MochiArt.GROUND_MARGIN), w / 560f)
        val half = 85f * unit
        // Mochi goes where the behaviour engine sends him (roaming while you work, resting where the
        // walk ended), independent of the usage fill, and never hangs off the platform.
        val x = (left + (right - left) * position.coerceIn(0f, 1f)).coerceIn(left + half, right - half)
        return Layout(left, barTop, right, barBottom, x, unit)
    }

    /**
     * @param fraction session usage 0…1, or null when there is no data (no fill is drawn, Mochi still stands).
     * @param stale draws the fill muted, so old numbers never look live.
     */
    fun draw(rec: Recorder, w: Float, h: Float, plan: RenderPlan, t: Float, sky: SkyState?, fraction: Float?,
             theme: Theme, stale: Boolean = false, time: Float = 0f, detail: Detail = Detail.FULL) {
        val lay = layout(w, h, plan.x)
        val radius = h * 0.12f
        if (sky != null) {
            // The environment stays quiet behind the numbers: a translucent panel over the card colour.
            rec.draw(PathData.roundRect(0f, 0f, w, h, radius), Ink.solid(theme.card))
            val sub = Recorder(w, h)
            SkyArt.draw(sub, w, h, sky, horizon = lay.barTop, radius = radius, dim = theme.skyDim, time = time,
                rich = detail == Detail.FULL)
            for (d in sub.build().draws) rec.draw(d.path, d.ink.copy(alpha = d.ink.alpha * theme.skyAlpha))
        }
        val barH = lay.barBottom - lay.barTop
        rec.draw(PathData.roundRect(lay.barLeft, lay.barTop, lay.barRight, lay.barBottom, barH / 2), Ink.solid(theme.track))
        if (fraction != null && fraction > 0f) {
            val r = lay.barLeft + (lay.barRight - lay.barLeft) * fraction.coerceIn(0f, 1f)
            val end = if (fraction >= 0.9f) theme.warn else theme.fillEnd
            rec.draw(PathData.roundRect(lay.barLeft, lay.barTop, r.coerceAtLeast(lay.barLeft + barH), lay.barBottom, barH / 2),
                Ink(Fill.Linear(lay.barLeft, 0f, r, 0f, intArrayOf(theme.fill, end), floatArrayOf(0f, 1f)), alpha = if (stale) 0.45f else 1f))
            // A soft top highlight so the bar reads as a little platform.
            rec.draw(PathData.roundRect(lay.barLeft + barH * 0.3f, lay.barTop + barH * 0.18f, r - barH * 0.3f, lay.barTop + barH * 0.42f, barH * 0.12f),
                Ink.solid(0xFFFFFFFF.toInt(), if (stale) 0.12f else 0.28f))
        }
        MochiArt.drawAt(rec, plan, t, lay.mochiX, lay.barTop + 1f, lay.unit, detail)
    }
}

/** Three hearts with fractional fill (spec §08), drawn in a row ending at the right edge. */
object HeartsArt {
    fun heart(cx: Float, cy: Float, s: Float): PathData = PathData()
        .moveTo(cx, cy + s * 0.9f)
        .cubicTo(cx - s * 1.25f, cy + s * 0.05f, cx - s * 0.95f, cy - s * 1.0f, cx, cy - s * 0.38f)
        .cubicTo(cx + s * 0.95f, cy - s * 1.0f, cx + s * 1.25f, cy + s * 0.05f, cx, cy + s * 0.9f)
        .close()

    fun draw(rec: Recorder, w: Float, h: Float, hearts: Float, theme: Theme) {
        val s = minOf(h * 0.42f, w / 7.4f)
        val gap = s * 2.5f
        for (i in 0 until 3) {
            val cx = w - s * 1.25f - (2 - i) * gap
            val cy = h / 2
            val f = (hearts - i).coerceIn(0f, 1f)
            val path = heart(cx, cy, s)
            when {
                f >= 1f -> rec.draw(path, Ink.solid(theme.heart))
                f <= 0f -> rec.draw(path, Ink.solid(theme.heartEmpty))
                else -> {
                    // A hard edge at the fill fraction (stops must strictly increase on every backend).
                    val k = f.coerceIn(0.02f, 0.97f)
                    rec.draw(path, Ink(Fill.Linear(cx - s * 1.2f, 0f, cx + s * 1.2f, 0f,
                        intArrayOf(theme.heart, theme.heart, theme.heartEmpty, theme.heartEmpty),
                        floatArrayOf(0f, k, k + 0.01f, 1f))))
                }
            }
        }
    }

    /** Accessible description, e.g. "2.5 of 3 hearts". */
    fun describe(hearts: Float): String {
        val q = Math.round(hearts.coerceIn(0f, 3f) * 4) / 4f
        val n = if (q == q.toInt().toFloat()) q.toInt().toString() else q.toString()
        return "$n of 3 hearts"
    }
}
