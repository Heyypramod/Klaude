package com.mochi.art

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** 2D affine transform: x' = a·x + c·y + e, y' = b·x + d·y + f. */
data class Affine(
    val a: Float = 1f, val b: Float = 0f, val c: Float = 0f,
    val d: Float = 1f, val e: Float = 0f, val f: Float = 0f,
) {
    /** this ∘ other: apply `other` first, then this. */
    operator fun times(o: Affine) = Affine(
        a * o.a + c * o.b, b * o.a + d * o.b,
        a * o.c + c * o.d, b * o.c + d * o.d,
        a * o.e + c * o.f + e, b * o.e + d * o.f + f,
    )

    fun x(px: Float, py: Float) = a * px + c * py + e
    fun y(px: Float, py: Float) = b * px + d * py + f

    /** Average linear scale, used for radii and stroke widths. */
    val scale: Float get() = sqrt(abs(a * d - b * c))

    companion object {
        val IDENTITY = Affine()
        fun translate(x: Float, y: Float) = Affine(e = x, f = y)
        fun scale(sx: Float, sy: Float, px: Float = 0f, py: Float = 0f) =
            Affine(a = sx, d = sy, e = px - sx * px, f = py - sy * py)
        fun rotate(deg: Float, px: Float = 0f, py: Float = 0f): Affine {
            val r = Math.toRadians(deg.toDouble())
            val cs = cos(r).toFloat()
            val sn = sin(r).toFloat()
            return Affine(cs, sn, -sn, cs, px - cs * px + sn * py, py - sn * px - cs * py)
        }
    }
}

/** A path made only of lines and Béziers, so any affine transform is exact. */
class PathData {
    sealed interface Op
    data class Move(val x: Float, val y: Float) : Op
    data class Line(val x: Float, val y: Float) : Op
    data class Quad(val x1: Float, val y1: Float, val x: Float, val y: Float) : Op
    data class Cubic(val x1: Float, val y1: Float, val x2: Float, val y2: Float, val x: Float, val y: Float) : Op
    data object Close : Op

    val ops = mutableListOf<Op>()

    fun moveTo(x: Float, y: Float) = apply { ops += Move(x, y) }
    fun lineTo(x: Float, y: Float) = apply { ops += Line(x, y) }
    fun quadTo(x1: Float, y1: Float, x: Float, y: Float) = apply { ops += Quad(x1, y1, x, y) }
    fun cubicTo(x1: Float, y1: Float, x2: Float, y2: Float, x: Float, y: Float) =
        apply { ops += Cubic(x1, y1, x2, y2, x, y) }
    fun close() = apply { ops += Close }

    fun transformed(m: Affine): PathData {
        if (m == Affine.IDENTITY) return this
        val out = PathData()
        for (op in ops) out.ops += when (op) {
            is Move -> Move(m.x(op.x, op.y), m.y(op.x, op.y))
            is Line -> Line(m.x(op.x, op.y), m.y(op.x, op.y))
            is Quad -> Quad(m.x(op.x1, op.y1), m.y(op.x1, op.y1), m.x(op.x, op.y), m.y(op.x, op.y))
            is Cubic -> Cubic(m.x(op.x1, op.y1), m.y(op.x1, op.y1), m.x(op.x2, op.y2), m.y(op.x2, op.y2),
                m.x(op.x, op.y), m.y(op.x, op.y))
            Close -> Close
        }
        return out
    }

    /** Control-point bounds (a superset of the curve's true bounds). */
    fun bounds(): FloatArray {
        var l = Float.MAX_VALUE; var t = Float.MAX_VALUE; var r = -Float.MAX_VALUE; var bt = -Float.MAX_VALUE
        fun add(x: Float, y: Float) { l = minOf(l, x); t = minOf(t, y); r = maxOf(r, x); bt = maxOf(bt, y) }
        for (op in ops) when (op) {
            is Move -> add(op.x, op.y)
            is Line -> add(op.x, op.y)
            is Quad -> { add(op.x1, op.y1); add(op.x, op.y) }
            is Cubic -> { add(op.x1, op.y1); add(op.x2, op.y2); add(op.x, op.y) }
            Close -> Unit
        }
        return floatArrayOf(l, t, r, bt)
    }

    companion object {
        private const val K = 0.5522848f

        fun oval(cx: Float, cy: Float, rx: Float, ry: Float) = PathData()
            .moveTo(cx + rx, cy)
            .cubicTo(cx + rx, cy + ry * K, cx + rx * K, cy + ry, cx, cy + ry)
            .cubicTo(cx - rx * K, cy + ry, cx - rx, cy + ry * K, cx - rx, cy)
            .cubicTo(cx - rx, cy - ry * K, cx - rx * K, cy - ry, cx, cy - ry)
            .cubicTo(cx + rx * K, cy - ry, cx + rx, cy - ry * K, cx + rx, cy)
            .close()

        fun circle(cx: Float, cy: Float, r: Float) = oval(cx, cy, r, r)

        fun rect(l: Float, t: Float, r: Float, b: Float) =
            PathData().moveTo(l, t).lineTo(r, t).lineTo(r, b).lineTo(l, b).close()

        fun roundRect(l: Float, t: Float, r: Float, b: Float, radius: Float): PathData {
            val rr = minOf(radius, (r - l) / 2, (b - t) / 2)
            val k = rr * (1 - K)
            return PathData().moveTo(l + rr, t).lineTo(r - rr, t)
                .cubicTo(r - k, t, r, t + k, r, t + rr).lineTo(r, b - rr)
                .cubicTo(r, b - k, r - k, b, r - rr, b).lineTo(l + rr, b)
                .cubicTo(l + k, b, l, b - k, l, b - rr).lineTo(l, t + rr)
                .cubicTo(l, t + k, l + k, t, l + rr, t).close()
        }
    }
}

sealed interface Fill {
    data class Solid(val color: Int) : Fill
    /** Radial gradient; `sy` squashes it vertically (for elliptical shadows). */
    data class Radial(val cx: Float, val cy: Float, val r: Float, val colors: IntArray, val stops: FloatArray,
                      val sy: Float = 1f) : Fill
    data class Linear(val x0: Float, val y0: Float, val x1: Float, val y1: Float, val colors: IntArray,
                      val stops: FloatArray) : Fill
}

/** How to paint a path: fill, or a round-capped stroke when `stroke` > 0. */
data class Ink(val fill: Fill, val stroke: Float = 0f, val alpha: Float = 1f) {
    companion object {
        fun solid(color: Int, alpha: Float = 1f) = Ink(Fill.Solid(color), alpha = alpha)
        fun line(color: Int, width: Float, alpha: Float = 1f) = Ink(Fill.Solid(color), width, alpha)
    }
}

data class Draw(val path: PathData, val ink: Ink)

/** The output of the art layer: ordered draws in final pixel coordinates. */
class DisplayList(val width: Float, val height: Float, val draws: List<Draw>)

/** Records draws, baking the current transform into every coordinate. */
class Recorder(val width: Float, val height: Float, base: Affine = Affine.IDENTITY) {
    private val draws = mutableListOf<Draw>()
    private val stack = ArrayDeque<Affine>()
    var matrix: Affine = base
        private set

    fun save() { stack.addLast(matrix) }
    fun restore() { matrix = stack.removeLast() }
    fun concat(m: Affine) { matrix = matrix * m }
    inline fun <T> layer(m: Affine, block: () -> T): T { save(); concat(m); try { return block() } finally { restore() } }

    fun draw(path: PathData, ink: Ink) {
        val m = matrix
        val s = m.scale
        val fill = when (val f = ink.fill) {
            is Fill.Solid -> f
            is Fill.Radial -> f.copy(cx = m.x(f.cx, f.cy), cy = m.y(f.cx, f.cy), r = f.r * s)
            is Fill.Linear -> f.copy(x0 = m.x(f.x0, f.y0), y0 = m.y(f.x0, f.y0), x1 = m.x(f.x1, f.y1), y1 = m.y(f.x1, f.y1))
        }
        draws += Draw(path.transformed(m), ink.copy(fill = fill, stroke = ink.stroke * s))
    }

    fun build() = DisplayList(width, height, draws.toList())
}

/** Colour helpers (ARGB ints). */
object Argb {
    fun withAlpha(color: Int, alpha: Float): Int =
        ((alpha.coerceIn(0f, 1f) * 255).toInt() shl 24) or (color and 0xFFFFFF)
    fun of(hex: Long): Int = hex.toInt()
}
