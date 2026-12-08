package com.klaude.widget

import com.mochi.art.Affine
import com.mochi.art.Fill
import com.mochi.art.Ink
import com.mochi.art.PathData
import com.mochi.art.Recorder
import com.mochi.env.SkyState
import kotlin.math.sin

/**
 * Flat widget art in an iOS style: capsule meters, the vertical accent bars beside each limit (they fill
 * with usage), glossy hearts, and the ground under Clawd in his day-long sky. Pure drawing into the shared
 * display list, so the widget, the app and the JVM preview render the same pixels.
 */
object GlassArt {
    /** Colours for one appearance. Text colours follow Apple's label and secondary label. */
    class Palette(
        val dark: Boolean,
        val label: Int, val secondary: Int, val accent: Int,
        val session: Int, val weekly: Int, val warn: Int,
        val track0: Int, val track1: Int, val heartEmpty: Int,
        /** The widget card's colour, which the picture tile's corners are cut from. */
        val card: Int,
    )

    val LIGHT = Palette(
        dark = false,
        label = 0xFF1C1C1E.toInt(), secondary = 0xFF6E6E73.toInt(), accent = 0xFFB85535.toInt(),
        session = 0xFFD97757.toInt(), weekly = 0xFF8E44EC.toInt(), warn = 0xFFE5392B.toInt(),
        track0 = 0xFFE3DDD8.toInt(), track1 = 0xFFF1EDEA.toInt(), heartEmpty = 0xFFE8DEDA.toInt(),
        card = 0xFFFFFFFF.toInt(),
    )

    val DARK = Palette(
        dark = true,
        label = 0xFFFFFFFF.toInt(), secondary = 0xFF98989F.toInt(), accent = 0xFFF0906C.toInt(),
        session = 0xFFE8875F.toInt(), weekly = 0xFFA45CFF.toInt(), warn = 0xFFFF5A4E.toInt(),
        track0 = 0xFF2C2C2E.toInt(), track1 = 0xFF3A3A3C.toInt(), heartEmpty = 0x66FFFFFF,
        card = 0xFF1C1C1E.toInt(),
    )

    /**
     * A vertical accent bar [w] × [h], like a calendar event's colour bar, that fills from the bottom with
     * [fraction] of the limit used: [color] normally, the warning colour from 90%.
     */
    fun bar(rec: Recorder, w: Float, h: Float, p: Palette, color: Int, fraction: Float?, stale: Boolean) {
        val r = w / 2
        rec.draw(PathData.roundRect(0f, 0f, w, h, r), Ink.solid(color, if (p.dark) 0.28f else 0.22f))
        val f = fraction?.coerceIn(0f, 1f) ?: return
        if (f <= 0f) return
        val top = (h - h * f).coerceAtMost(h - w)
        val c = if (f >= 0.9f) p.warn else color
        rec.draw(PathData.roundRect(0f, top, w, h, r), Ink.solid(c, if (stale) 0.5f else 1f))
    }

    /** A capsule meter [w] × [h]. */
    fun meter(rec: Recorder, w: Float, h: Float, p: Palette, fraction: Float?, stale: Boolean) {
        val r = h / 2
        rec.draw(PathData.roundRect(0f, 0f, w, h, r), Ink(Fill.Linear(0f, 0f, 0f, h, intArrayOf(p.track0, p.track1), floatArrayOf(0f, 1f))))
        val f = fraction?.coerceIn(0f, 1f) ?: return
        if (f <= 0f) return
        val x = (w * f).coerceAtLeast(h)
        val c = if (f >= 0.9f) p.warn else p.session
        rec.draw(PathData.roundRect(0f, 0f, x, h, r), Ink.solid(c, if (stale) 0.5f else 1f))
    }

    private fun heartPath(cx: Float, cy: Float, s: Float) = PathData().moveTo(cx, cy + s * 0.9f)
        .cubicTo(cx - s * 1.25f, cy + s * 0.05f, cx - s * 0.95f, cy - s * 1.0f, cx, cy - s * 0.38f)
        .cubicTo(cx + s * 0.95f, cy - s * 1.0f, cx + s * 1.25f, cy + s * 0.05f, cx, cy + s * 0.9f).close()

    /** Three hearts with fractional fill, in a row starting at the left edge. */
    fun hearts(rec: Recorder, w: Float, h: Float, p: Palette, hearts: Float) {
        val s = minOf(h * 0.4f, w / 7.4f)
        val gap = s * 2.5f
        val full = 0xFFFF5C72.toInt()
        for (i in 0 until 3) {
            val cx = s * 1.25f + i * gap
            val cy = h / 2
            val f = (hearts - i).coerceIn(0f, 1f)
            val path = heartPath(cx, cy, s)
            rec.draw(path.transformed(Affine.translate(0f, s * 0.12f)), Ink.solid(0x30000000))
            when {
                f >= 1f -> rec.draw(path, Ink.solid(full))
                f <= 0f -> rec.draw(path, Ink.solid(p.heartEmpty))
                else -> {
                    val k = f.coerceIn(0.02f, 0.97f)
                    rec.draw(path, Ink(Fill.Linear(cx - s * 1.2f, 0f, cx + s * 1.2f, 0f,
                        intArrayOf(full, full, p.heartEmpty, p.heartEmpty), floatArrayOf(0f, k, k + 0.01f, 1f))))
                }
            }
        }
    }

    private fun mix(a: Int, b: Int, t: Float): Int {
        val k = t.coerceIn(0f, 1f)
        fun ch(s: Int) = (((a shr s) and 0xFF) + (((b shr s) and 0xFF) - ((a shr s) and 0xFF)) * k).toInt() shl s
        return (0xFF shl 24) or ch(16) or ch(8) or ch(0)
    }

    /**
     * Rolling hills from [groundY] down, lit for the time of day: fresh green by day, warm at sunrise and
     * sunset, blue-black at night.
     */
    fun ground(rec: Recorder, w: Float, h: Float, groundY: Float, sky: SkyState) {
        val e = sky.sunElevation.toFloat()
        val day = ((e + 4f) / 16f).coerceIn(0f, 1f)          // 0 at night, 1 in daylight
        val golden = (1f - kotlin.math.abs(e - 2f) / 10f).coerceIn(0f, 1f) // near the horizon
        fun tone(dayC: Int, nightC: Int, warmC: Int) = mix(mix(nightC, dayC, day), warmC, golden * 0.45f)
        val back = tone(0xFF9CCB8F.toInt(), 0xFF27333A.toInt(), 0xFFF0B27A.toInt())
        val front0 = tone(0xFF7DB874.toInt(), 0xFF1D282E.toInt(), 0xFFE39A62.toInt())
        val front1 = tone(0xFF5E9A5C.toInt(), 0xFF141C21.toInt(), 0xFFB9774A.toInt())
        val hill = h - groundY
        val back0 = groundY - hill * 0.35f
        rec.draw(PathData().moveTo(0f, back0 + hill * 0.2f)
            .cubicTo(w * 0.25f, back0 - hill * 0.15f, w * 0.45f, back0 + hill * 0.05f, w * 0.62f, back0 + hill * 0.08f)
            .cubicTo(w * 0.8f, back0 + hill * 0.1f, w * 0.9f, back0 - hill * 0.12f, w, back0)
            .lineTo(w, h).lineTo(0f, h).close(), Ink.solid(back))
        rec.draw(PathData().moveTo(0f, groundY + hill * 0.06f)
            .cubicTo(w * 0.3f, groundY - hill * 0.06f, w * 0.7f, groundY - hill * 0.06f, w, groundY + hill * 0.08f)
            .lineTo(w, h).lineTo(0f, h).close(),
            Ink(Fill.Linear(0f, groundY, 0f, h, intArrayOf(front0, front1), floatArrayOf(0f, 1f))))
        // A few tufts of grass catch the light by day.
        if (day > 0.3f) for (i in 0 until 7) {
            val x = w * (0.08f + i * 0.14f) + sin(i * 2.3f) * w * 0.03f
            val y = groundY + hill * (0.3f + 0.25f * ((i * 37) % 10) / 10f)
            rec.draw(PathData.oval(x, y, hill * 0.09f, hill * 0.04f), Ink.solid(0xFFFFFFFF.toInt(), 0.12f * day))
        }
    }
}
