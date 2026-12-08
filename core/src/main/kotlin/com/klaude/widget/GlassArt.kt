package com.klaude.widget

import com.klaude.clawd.Clawd3D
import com.mochi.art.Affine
import com.mochi.art.Fill
import com.mochi.art.Ink
import com.mochi.art.PathData
import com.mochi.art.Recorder

/**
 * The widget's art in an iOS/macOS style: a lit 3D platform that doubles as the session meter, Clawd in
 * 2.5D standing on it, glass capsule meters and glossy hearts. Pure drawing into the shared display list,
 * so the widget, the app preview and the JVM preview all render the same pixels.
 */
object GlassArt {
    /** Colours for one appearance. Text colours follow Apple's label and secondary label. */
    class Palette(
        val dark: Boolean,
        val card0: Int, val card1: Int,
        val label: Int, val secondary: Int, val accent: Int,
        val stage0: Int, val stage1: Int, val glow: Int,
        val slabTop0: Int, val slabTop1: Int, val slabFront0: Int, val slabFront1: Int, val slabEdge: Int,
        val fill0: Int, val fill1: Int, val fillFront: Int, val warn0: Int, val warn1: Int, val warnFront: Int,
        val track0: Int, val track1: Int,
        val heartEmpty: Int, val shadow: Int, val shadowAlpha: Float,
    )

    val LIGHT = Palette(
        dark = false,
        card0 = 0xFFFFFFFF.toInt(), card1 = 0xFFF7F3EF.toInt(),
        label = 0xFF1C1C1E.toInt(), secondary = 0xFF86868B.toInt(), accent = 0xFFB85535.toInt(),
        stage0 = 0xFFF7F2EE.toInt(), stage1 = 0xFFFCFAF8.toInt(), glow = 0xFFFFE3D2.toInt(),
        slabTop0 = 0xFFF4EEE9.toInt(), slabTop1 = 0xFFE4DBD3.toInt(), slabFront0 = 0xFFD8CEC6.toInt(), slabFront1 = 0xFFC2B6AC.toInt(),
        slabEdge = 0xFFFFFFFF.toInt(),
        fill0 = 0xFFF0A07A.toInt(), fill1 = 0xFFDA7758.toInt(), fillFront = 0xFFB65A3D.toInt(),
        warn0 = 0xFFF2876F.toInt(), warn1 = 0xFFE0533F.toInt(), warnFront = 0xFFB03A2B.toInt(),
        track0 = 0xFFE3DDD8.toInt(), track1 = 0xFFF1EDEA.toInt(),
        heartEmpty = 0xFFE8DEDA.toInt(), shadow = 0xFF5A4030.toInt(), shadowAlpha = 0.22f,
    )

    val DARK = Palette(
        dark = true,
        card0 = 0xFF2A2A2D.toInt(), card1 = 0xFF1C1C1E.toInt(),
        label = 0xFFFFFFFF.toInt(), secondary = 0xFF98989F.toInt(), accent = 0xFFF0906C.toInt(),
        stage0 = 0xFF2C2A2F.toInt(), stage1 = 0xFF1F1E22.toInt(), glow = 0xFF4A3530.toInt(),
        slabTop0 = 0xFF4A474F.toInt(), slabTop1 = 0xFF38363C.toInt(), slabFront0 = 0xFF2E2C32.toInt(), slabFront1 = 0xFF222125.toInt(),
        slabEdge = 0xFF77737E.toInt(),
        fill0 = 0xFFF5A684.toInt(), fill1 = 0xFFDA7758.toInt(), fillFront = 0xFFA4502F.toInt(),
        warn0 = 0xFFF6907A.toInt(), warn1 = 0xFFE25B47.toInt(), warnFront = 0xFFA33A2C.toInt(),
        track0 = 0xFF1B1B1D.toInt(), track1 = 0xFF3A3A3D.toInt(),
        heartEmpty = 0xFF48464C.toInt(), shadow = 0xFF000000.toInt(), shadowAlpha = 0.45f,
    )

    /** Where the stage put things. */
    class StageLayout(val left: Float, val right: Float, val topY: Float, val groundY: Float, val frontBottom: Float,
                      val clawdX: Float, val clawdSize: Float, val radius: Float)

    fun stageLayout(w: Float, h: Float, position: Float, look: Clawd3D.Look? = null): StageLayout {
        val pad = (h * 0.07f).coerceAtLeast(3f)
        val topH = (h * 0.12f).coerceIn(5f, 30f)
        val frontH = topH * 0.62f
        val frontBottom = h - pad - topH * 0.25f
        val frontTop = frontBottom - frontH
        val topY = frontTop - topH
        val left = pad * 1.4f; val right = w - pad * 1.4f
        val groundY = topY + topH * 0.58f
        // Clawd fills the room above the platform; a hop or a prop above his head still fits.
        val room = groundY - pad * 0.3f
        val size = minOf(room * 13f / (look?.let { Clawd3D.heightCells(it) } ?: 12f), room * 1.2f, w * 0.42f)
        val half = size * 0.36f
        val x = (left + topH + (right - left - 2 * topH) * position.coerceIn(0f, 1f)).coerceIn(left + half, right - half)
        return StageLayout(left, right, topY, groundY, frontBottom, x, size, (h * 0.16f).coerceIn(8f, 40f))
    }

    /**
     * The stage: a soft studio backdrop (or the sky, drawn by [backdrop]), the platform with the session
     * [fraction] lit along its top, and Clawd at [position] striking [look] at time [t].
     */
    fun stage(rec: Recorder, w: Float, h: Float, p: Palette, look: Clawd3D.Look?, t: Float, position: Float,
              fraction: Float?, stale: Boolean, backdrop: ((Recorder, Float, Float) -> Unit)? = null) {
        val l = stageLayout(w, h, position, look)
        if (backdrop != null) backdrop(rec, l.topY + (l.groundY - l.topY) * 0.5f, l.radius)
        else {
            rec.draw(PathData.roundRect(0f, 0f, w, h, l.radius), Ink(Fill.Linear(0f, 0f, 0f, h, intArrayOf(p.stage0, p.stage1), floatArrayOf(0f, 1f))))
            rec.draw(PathData.roundRect(0f, 0f, w, h, l.radius),
                Ink(Fill.Radial(l.clawdX, l.groundY - l.clawdSize * 0.35f, l.clawdSize * 1.1f,
                    intArrayOf(p.glow, p.glow and 0x00FFFFFF), floatArrayOf(0f, 1f), sy = 0.8f), alpha = if (p.dark) 0.7f else 0.55f))
        }
        platform(rec, l, p, fraction, stale)
        if (look != null) Clawd3D.draw(rec, l.clawdX, l.groundY, l.clawdSize, look, t, shadowAlpha = if (p.dark) 1.2f else 1f)
    }

    private fun platform(rec: Recorder, l: StageLayout, p: Palette, fraction: Float?, stale: Boolean) {
        val topH = l.groundY - l.topY
        val tH = topH / 0.58f
        val frontTop = l.topY + tH
        val r = tH * 0.5f
        val left = l.left; val right = l.right
        // Soft shadow on the ground under the slab.
        val cx = (left + right) / 2
        rec.draw(PathData.oval(cx, l.frontBottom + tH * 0.15f, (right - left) * 0.52f, tH * 0.55f),
            Ink(Fill.Radial(cx, l.frontBottom + tH * 0.15f, (right - left) * 0.52f, intArrayOf(p.shadow, p.shadow and 0x00FFFFFF),
                floatArrayOf(0f, 1f), sy = tH * 0.55f / ((right - left) * 0.52f)), alpha = p.shadowAlpha))
        // Front face, then the top face over it: a thick rounded slab seen from slightly above.
        val f = fraction?.coerceIn(0f, 1f)?.takeIf { it > 0f }
        val warn = f != null && f >= 0.9f
        val a = if (stale) 0.45f else 1f
        val frontPath = PathData.roundRect(left, l.topY + r * 0.6f, right, l.frontBottom, r)
        rec.draw(frontPath, Ink(Fill.Linear(0f, frontTop, 0f, l.frontBottom, intArrayOf(p.slabFront0, p.slabFront1), floatArrayOf(0f, 1f))))
        val fillRight = f?.let { (left + (right - left) * it).coerceAtLeast(left + tH * 1.4f) }
        if (fillRight != null) {
            // The meter's colour wraps over the slab's front edge, so the platform reads as one lit block.
            val cf = if (warn) p.warnFront else p.fillFront
            rec.draw(PathData.roundRect(left, l.topY + r * 0.6f, fillRight, l.frontBottom, r),
                Ink(Fill.Linear(0f, frontTop, 0f, l.frontBottom, intArrayOf(cf, com.mochi.art.Argb.withAlpha(cf, 0.85f)), floatArrayOf(0f, 1f)), alpha = a))
        }
        val top = PathData.roundRect(left, l.topY, right, frontTop, r)
        rec.draw(top, Ink(Fill.Linear(0f, l.topY, 0f, frontTop, intArrayOf(p.slabTop0, p.slabTop1), floatArrayOf(0f, 1f))))

        // The session meter, lit into the top face.
        if (f != null && fillRight != null) {
            val inset = tH * 0.14f
            val x1 = fillRight
            val c0 = if (warn) p.warn0 else p.fill0; val c1 = if (warn) p.warn1 else p.fill1
            val ri = r - inset
            rec.draw(PathData.roundRect(left, l.topY, x1, frontTop, r),
                Ink(Fill.Linear(left, 0f, x1, 0f, intArrayOf(c0, c1), floatArrayOf(0f, 1f)), alpha = a))
            rec.draw(PathData.roundRect(left + inset, l.topY + inset, x1 - inset * 0.5f, frontTop - inset * 0.6f, ri),
                Ink(Fill.Linear(0f, l.topY, 0f, frontTop, intArrayOf(0x30FFFFFF, 0x00FFFFFF), floatArrayOf(0f, 1f)), alpha = a))
            // Glass highlight on the lit strip, and a soft glow where it ends.
            rec.draw(PathData.roundRect(left + inset + ri * 0.5f, l.topY + inset * 1.3f, x1 - ri * 0.5f, l.topY + inset + (tH - 2 * inset) * 0.42f, ri * 0.5f),
                Ink.solid(0xFFFFFFFF.toInt(), 0.32f * a))
            rec.draw(PathData.circle(x1 - ri, l.topY + tH * 0.5f, tH * 0.9f),
                Ink(Fill.Radial(x1 - ri, l.topY + tH * 0.5f, tH * 0.9f, intArrayOf(c0, c0 and 0x00FFFFFF), floatArrayOf(0f, 1f)), alpha = 0.45f * a))
        } else {
            // An empty groove so the meter still reads as one.
            val inset = tH * 0.16f
            rec.draw(PathData.roundRect(left + inset, l.topY + inset, right - inset, frontTop - inset * 0.6f, r - inset),
                Ink(Fill.Linear(0f, l.topY, 0f, frontTop, intArrayOf(p.track0, p.track1), floatArrayOf(0f, 1f)), alpha = 0.7f))
        }
        // Specular rim along the top edge.
        rec.draw(PathData().moveTo(left + r, l.topY + tH * 0.06f).lineTo(right - r, l.topY + tH * 0.06f),
            Ink.line(p.slabEdge, tH * 0.07f, if (p.dark) 0.45f else 0.9f))
    }

    /** A glass capsule meter [w] × [h]. */
    fun meter(rec: Recorder, w: Float, h: Float, p: Palette, fraction: Float?, stale: Boolean) {
        val r = h / 2
        rec.draw(PathData.roundRect(0f, 0f, w, h, r), Ink(Fill.Linear(0f, 0f, 0f, h, intArrayOf(p.track0, p.track1), floatArrayOf(0f, 1f))))
        val f = fraction?.coerceIn(0f, 1f) ?: return
        if (f <= 0f) return
        val x = (w * f).coerceAtLeast(h)
        val warn = f >= 0.9f
        val c0 = if (warn) p.warn0 else p.fill0; val c1 = if (warn) p.warn1 else p.fill1
        val a = if (stale) 0.45f else 1f
        rec.draw(PathData.roundRect(0f, 0f, x, h, r), Ink(Fill.Linear(0f, 0f, x, 0f, intArrayOf(c0, c1), floatArrayOf(0f, 1f)), alpha = a))
        rec.draw(PathData.roundRect(0f, 0f, x, h, r), Ink(Fill.Linear(0f, 0f, 0f, h,
            intArrayOf(0x66FFFFFF, 0x00FFFFFF, 0x00000000, 0x26000000), floatArrayOf(0f, 0.5f, 0.6f, 1f)), alpha = a))
        rec.draw(PathData().moveTo(r, h * 0.3f).lineTo((x - r).coerceAtLeast(r), h * 0.3f), Ink.line(0xFFFFFFFF.toInt(), h * 0.16f, 0.45f * a))
    }

    private fun heartPath(cx: Float, cy: Float, s: Float) = PathData().moveTo(cx, cy + s * 0.9f)
        .cubicTo(cx - s * 1.25f, cy + s * 0.05f, cx - s * 0.95f, cy - s * 1.0f, cx, cy - s * 0.38f)
        .cubicTo(cx + s * 0.95f, cy - s * 1.0f, cx + s * 1.25f, cy + s * 0.05f, cx, cy + s * 0.9f).close()

    /** Three glossy hearts with fractional fill, in a row ending at the right edge. */
    fun hearts(rec: Recorder, w: Float, h: Float, p: Palette, hearts: Float) {
        val s = minOf(h * 0.4f, w / 7.4f)
        val gap = s * 2.5f
        for (i in 0 until 3) {
            val cx = w - s * 1.25f - (2 - i) * gap
            val cy = h / 2
            val f = (hearts - i).coerceIn(0f, 1f)
            val path = heartPath(cx, cy, s)
            rec.draw(path.transformed(Affine.translate(0f, s * 0.12f)), Ink.solid(if (f > 0f) 0x40A0303A else 0x18000000))
            val full0 = 0xFFFF8A95.toInt(); val full1 = 0xFFE03A50.toInt()
            when {
                f >= 1f -> rec.draw(path, Ink(Fill.Radial(cx - s * 0.35f, cy - s * 0.45f, s * 1.7f, intArrayOf(full0, full1), floatArrayOf(0f, 1f))))
                f <= 0f -> rec.draw(path, Ink.solid(p.heartEmpty))
                else -> {
                    val k = f.coerceIn(0.02f, 0.97f)
                    rec.draw(path, Ink(Fill.Linear(cx - s * 1.2f, 0f, cx + s * 1.2f, 0f,
                        intArrayOf(0xFFF2687A.toInt(), full1, p.heartEmpty, p.heartEmpty), floatArrayOf(0f, k, k + 0.01f, 1f))))
                }
            }
            if (f > 0f) rec.draw(PathData.oval(cx - s * 0.45f, cy - s * 0.42f, s * 0.24f, s * 0.14f), Ink.solid(0xFFFFFFFF.toInt(), 0.75f))
        }
    }
}
