package com.klaude.clawd

import com.mochi.art.Fill
import com.mochi.art.Ink
import com.mochi.art.PathData
import com.mochi.art.Recorder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Clawd in 2.5D: ClawdMoji's 12×8 pixel grid (afspies/ClawdMoji, MIT) built as lit voxel blocks
 * (a body, two arms and eight legs) and drawn with a small orthographic camera. Everything is a
 * continuous function of time, so it animates smoothly at any frame rate, and it draws into the shared
 * vector display list, so the app view, the widget and the JVM preview all render the same thing.
 *
 * Model space is in grid cells: x right (centred), y up (feet on y = 0), z toward the viewer.
 */
object Clawd3D {
    enum class Pose { IDLE, WALK, SLEEP, HOP, LOOK, HAPPY, WAVE, DANCE }
    enum class Prop { NONE, HEART, SHADES, NOTES, RAIN, FIRE, CONFETTI, SWEAT, SPARKLES, COFFEE, ZZZ, MAGNIFIER, SNOW }

    data class Look(val pose: Pose, val prop: Prop = Prop.NONE, val prop2: Prop = Prop.NONE)

    /** ClawdMoji's colours: body #DA7758, eyes black. */
    const val BODY = 0xFFDA7758.toInt()
    private const val EYE = 0xFF141011.toInt()

    // ---- tiny 3D ---------------------------------------------------------------------------------

    private class V(val x: Float, val y: Float, val z: Float) {
        operator fun plus(o: V) = V(x + o.x, y + o.y, z + o.z)
        operator fun minus(o: V) = V(x - o.x, y - o.y, z - o.z)
        operator fun times(k: Float) = V(x * k, y * k, z * k)
        fun dot(o: V) = x * o.x + y * o.y + z * o.z
        fun cross(o: V) = V(y * o.z - z * o.y, z * o.x - x * o.z, x * o.y - y * o.x)
        fun norm(): V { val l = sqrt(dot(this)).coerceAtLeast(1e-6f); return V(x / l, y / l, z / l) }
    }

    /** A box with its own pivot rotation (about z, for waving arms) and offset (lifted legs). */
    private class Box(val x0: Float, val y0: Float, val z0: Float, val x1: Float, val y1: Float, val z1: Float,
                      val roll: Float = 0f, val px: Float = 0f, val py: Float = 0f, val dy: Float = 0f,
                      val shade: Float = 1f)

    private class Camera(val yaw: Float, val pitch: Float, val unit: Float, val ox: Float, val oy: Float,
                         val squashX: Float, val squashY: Float, val lift: Float, val roll: Float) {
        private val cy = cos(yaw); private val sy = sin(yaw)
        private val cp = cos(pitch); private val sp = sin(pitch)
        private val cr = cos(roll); private val sr = sin(roll)

        /** Body deformation (squash about the feet, roll about the feet), then the camera. */
        fun world(v: V): V {
            var x = v.x * squashX; var y = v.y * squashY + lift; val z = v.z * squashX
            val rx = x * cr - y * sr; val ry = x * sr + y * cr
            x = rx; y = ry
            val x2 = x * cy + z * sy; val z2 = -x * sy + z * cy
            val y3 = y * cp - z2 * sp; val z3 = y * sp + z2 * cp
            return V(x2, y3, z3)
        }

        fun screen(w: V) = floatArrayOf(ox + w.x * unit, oy - w.y * unit)
    }

    private val LIGHT = V(-0.35f, 0.62f, 0.72f).norm()
    private val FILL = V(0.9f, 0.1f, 0.35f).norm()

    private fun shadeColor(base: Int, n: V, extra: Float): Int {
        val lambert = max(0f, n.dot(LIGHT))
        val fill = max(0f, n.dot(FILL)) * 0.16f
        val k = (0.66f + 0.46f * lambert + fill) * extra
        return lit(base, k)
    }

    /** Light or darken with a warm bias: highlights go peachy, shadows go deep terracotta, never grey. */
    private fun lit(base: Int, k: Float): Int {
        val r = base shr 16 and 0xFF; val g = base shr 8 and 0xFF; val b = base and 0xFF
        fun ch(c: Int, warm: Float) = if (k >= 1f) (c + (255 - c) * (k - 1f) * warm).toInt()
            else (c * (k + (1 - k) * 0.18f * (1 - warm))).toInt()
        return (0xFF shl 24) or (ch(r, 0.9f).coerceIn(0, 255) shl 16) or (ch(g, 0.75f).coerceIn(0, 255) shl 8) or ch(b, 0.6f).coerceIn(0, 255)
    }

    private fun mix(a: Int, b: Int, t: Float): Int {
        fun c(s: Int) = ((a shr s and 0xFF) * (1 - t) + (b shr s and 0xFF) * t).toInt()
        return (0xFF shl 24) or (c(16) shl 16) or (c(8) shl 8) or c(0)
    }

    // ---- the model -------------------------------------------------------------------------------

    private fun model(pose: Pose, t: Float, walkPhase: Float): List<Box> {
        val boxes = ArrayList<Box>()
        val sitting = pose == Pose.SLEEP
        val base = if (sitting) -1.6f else 0f
        boxes += Box(-4f, 2f + base, -1.8f, 4f, 8f + base, 1.8f)                       // body (rows 0-5)
        val wave = if (pose == Pose.WAVE) (0.9f + 0.45f * sin(t * 2 * PI.toFloat() * 1.6f)) else 0f
        val dance = if (pose == Pose.DANCE) 0.5f * sin(t * 2 * PI.toFloat() * 2f) else 0f
        boxes += Box(-6f, 4f + base, -1f, -4f, 6f + base, 1f, roll = -dance, px = -4f, py = 5f + base)          // left arm
        boxes += Box(4f, 4f + base, -1f, 6f, 6f + base, 1f, roll = wave + dance, px = 4f, py = 5f + base)       // right arm
        if (!sitting) {
            val xs = floatArrayOf(-4f, -2f, 1f, 3f)
            for (row in 0..1) {
                val z0 = if (row == 0) 0.45f else -1.55f
                for ((i, x) in xs.withIndex()) {
                    val pair = (i + row) % 2
                    val lift = if (pose == Pose.WALK) max(0f, sin(walkPhase * 2 * PI.toFloat() + pair * PI.toFloat())) * 0.7f else 0f
                    boxes += Box(x, 0f, z0, x + 1f, 2.05f, z0 + 1.1f, dy = lift, shade = if (row == 0) 1f else 0.82f)
                }
            }
        }
        return boxes
    }

    private class Face(val pts: List<FloatArray>, val n: V, val depth: Float, val color: Int, val top: Boolean, val front: Boolean)

    private fun faces(b: Box, cam: Camera): List<Face> {
        fun tr(x: Float, y: Float, z: Float): V {
            var px = x; var py = y + b.dy
            if (b.roll != 0f) {
                val c = cos(b.roll); val s = sin(b.roll)
                val dx = px - b.px; val dy = py - b.py
                px = b.px + dx * c - dy * s; py = b.py + dx * s + dy * c
            }
            return cam.world(V(px, py, z))
        }
        val c = arrayOf(
            tr(b.x0, b.y0, b.z0), tr(b.x1, b.y0, b.z0), tr(b.x1, b.y1, b.z0), tr(b.x0, b.y1, b.z0),
            tr(b.x0, b.y0, b.z1), tr(b.x1, b.y0, b.z1), tr(b.x1, b.y1, b.z1), tr(b.x0, b.y1, b.z1),
        )
        val quads = listOf(
            intArrayOf(4, 5, 6, 7) to "front", intArrayOf(1, 0, 3, 2) to "back", intArrayOf(7, 6, 2, 3) to "top",
            intArrayOf(0, 1, 5, 4) to "bottom", intArrayOf(5, 1, 2, 6) to "right", intArrayOf(0, 4, 7, 3) to "left",
        )
        val out = ArrayList<Face>()
        for ((q, name) in quads) {
            val p = q.map { c[it] }
            val n = (p[1] - p[0]).cross(p[3] - p[0]).norm()
            if (n.z <= 0.02f) continue
            val depth = p.sumOf { it.z.toDouble() }.toFloat() / 4
            out += Face(p.map { cam.screen(it) }, n, depth, shadeColor(BODY, n, b.shade), name == "top", name == "front")
        }
        return out
    }

    private fun poly(pts: List<FloatArray>): PathData {
        val p = PathData().moveTo(pts[0][0], pts[0][1])
        for (i in 1 until pts.size) p.lineTo(pts[i][0], pts[i][1])
        return p.close()
    }

    // ---- drawing ---------------------------------------------------------------------------------

    /**
     * Draws Clawd standing on (cx, groundY) inside [rec], [size] wide (the body is about 0.6 of that).
     * @param t seconds since the pose started (loops are periodic); @param facing -1 left, 1 right, 0 front.
     */
    fun draw(rec: Recorder, cx: Float, groundY: Float, size: Float, look: Look, t: Float, facing: Float = 0f,
             reduceMotion: Boolean = false, shadowAlpha: Float = 1f) {
        val time = if (reduceMotion) 0.35f else t
        val pose = look.pose
        val unit = size / 13f
        val tau = 2 * PI.toFloat()

        // Motion: breathing, squash and stretch, hop arc, walk bob and sway.
        var squashY = 1f; var lift = 0f; var roll = 0f
        var yaw = -0.42f + facing * 0.55f; val pitch = 0.32f
        var walkPhase = 0f
        when (pose) {
            Pose.IDLE, Pose.LOOK, Pose.WAVE -> squashY = 1f + 0.018f * sin(time * tau / 2.6f)
            Pose.SLEEP -> squashY = 1f + 0.035f * sin(time * tau / 3.4f)
            Pose.WALK -> {
                walkPhase = time * 1.9f
                lift = abs(sin(walkPhase * tau)) * 0.35f
                roll = 0.05f * sin(walkPhase * tau)
            }
            Pose.HAPPY -> {
                val b = abs(sin(time * tau / 0.7f))
                lift = b * 1.1f; squashY = 1f + 0.05f * (b - 0.5f)
            }
            Pose.DANCE -> {
                val b = abs(sin(time * tau))
                lift = b * 0.8f; roll = 0.09f * sin(time * tau / 2f); squashY = 1f + 0.05f * (b - 0.4f)
            }
            Pose.HOP -> {
                val p = (time % 1.1f) / 1.1f
                when {
                    p < 0.18f -> squashY = 1f - 0.16f * sin(p / 0.18f * PI.toFloat())                 // anticipation
                    p < 0.78f -> { val q = (p - 0.18f) / 0.6f; lift = 4.2f * sin(q * PI.toFloat()); squashY = 1f + 0.12f * cos(q * PI.toFloat()) * (1 - q) + 0.04f }
                    else -> squashY = 1f - 0.13f * sin((p - 0.78f) / 0.22f * PI.toFloat())          // landing
                }
            }
        }
        if (pose == Pose.LOOK) yaw += 0.35f * sin(time * tau / 4.2f)
        val squashX = 1f / sqrt(squashY.coerceAtLeast(0.6f))

        // Contact shadow, shrinking as Clawd rises.
        val h = (lift / 4.5f).coerceIn(0f, 1f)
        val shW = size * 0.42f * (1f - 0.35f * h)
        rec.draw(PathData.oval(cx, groundY, shW, shW * 0.18f),
            Ink(Fill.Radial(cx, groundY, shW, intArrayOf(0x55301810, 0x22301810, 0x00301810), floatArrayOf(0f, 0.6f, 1f), sy = 0.18f),
                alpha = shadowAlpha * (1f - 0.55f * h)))

        val cam = Camera(yaw, pitch, unit, cx, groundY, squashX, squashY, lift, roll)
        if (look.prop == Prop.FIRE || look.prop2 == Prop.FIRE) fire(rec, cx, groundY - unit * 0.4f, unit, time)
        val boxes = model(pose, time, walkPhase)
        val all = boxes.flatMap { faces(it, cam) }.sortedBy { it.depth }
        for (f in all) {
            val path = poly(f.pts)
            // A soft vertical gradient per face: lit at the top, warmer and darker toward the base.
            val ys = f.pts.map { it[1] }; val top = ys.min(); val bot = ys.max()
            val c0 = lit(f.color, if (f.top) 1.1f else 1.07f)
            val c1 = lit(f.color, if (f.top) 0.99f else 0.9f)
            rec.draw(path, Ink(Fill.Linear(0f, top, 0f, bot.coerceAtLeast(top + 0.1f), intArrayOf(c0, c1), floatArrayOf(0f, 1f))))
        }
        // Bevel light along the body's top front edge and a glossy highlight on its face.
        val body = boxes[0]
        val tl = cam.screen(cam.world(V(body.x0 + 0.15f, body.y1, body.z1)))
        val trp = cam.screen(cam.world(V(body.x1 - 0.15f, body.y1, body.z1)))
        rec.draw(PathData().moveTo(tl[0], tl[1]).lineTo(trp[0], trp[1]), Ink.line(0xFFFFFFFF.toInt(), unit * 0.16f, 0.5f))
        val tb = cam.screen(cam.world(V(body.x1, body.y1, body.z0 + 0.15f)))
        val tf = cam.screen(cam.world(V(body.x1, body.y1, body.z1 - 0.1f)))
        rec.draw(PathData().moveTo(tf[0], tf[1]).lineTo(tb[0], tb[1]), Ink.line(0xFFFFFFFF.toInt(), unit * 0.12f, 0.3f))
        val cTop = cam.screen(cam.world(V(body.x1, body.y1 - 0.1f, body.z1)))
        val cBot = cam.screen(cam.world(V(body.x1, body.y0 + 0.1f, body.z1)))
        rec.draw(PathData().moveTo(cTop[0], cTop[1]).lineTo(cBot[0], cBot[1]), Ink.line(0xFFFFE2D2.toInt(), unit * 0.1f, 0.35f))
        val gl = cam.screen(cam.world(V(body.x0 + 1.6f, body.y1 - 1.1f, body.z1)))
        rec.draw(PathData.oval(gl[0], gl[1], unit * 1.5f, unit * 0.7f),
            Ink(Fill.Radial(gl[0], gl[1], unit * 1.5f, intArrayOf(0x66FFFFFF, 0x00FFFFFF), floatArrayOf(0f, 1f), sy = 0.47f)))

        eyes(rec, cam, body, pose, time, look)
        props(rec, cam, body, look, time, unit)
    }

    private fun eyes(rec: Recorder, cam: Camera, body: Box, pose: Pose, t: Float, look: Look) {
        val z = body.z1 + 0.01f
        val shift = when (pose) { Pose.LOOK -> 0.28f * sin(t * 2 * PI.toFloat() / 4.2f); else -> 0f }
        val blink = pose != Pose.SLEEP && (t % 4.1f) in 3.9f..4.04f
        for (ex in floatArrayOf(-3f, 2f)) {
            val x0 = ex + shift; val y0 = body.y1 - 2f; val y1 = body.y1 - 1f
            fun p(x: Float, y: Float) = cam.screen(cam.world(V(x, y, z)))
            when {
                pose == Pose.SLEEP || blink -> lid(rec, ::p, x0, y0 + 0.45f, false)
                pose == Pose.HAPPY || pose == Pose.WAVE || pose == Pose.DANCE || look.prop == Prop.HEART -> lid(rec, ::p, x0, y0 + 0.3f, true)
                look.prop == Prop.SHADES -> Unit
                else -> {
                    val quad = listOf(p(x0, y0), p(x0 + 1f, y0), p(x0 + 1f, y1), p(x0, y1))
                    rec.draw(poly(quad), Ink(Fill.Linear(0f, quad[2][1], 0f, quad[0][1], intArrayOf(0xFF2A2224.toInt(), EYE), floatArrayOf(0f, 1f))))
                    val s = p(x0 + 0.3f, y1 - 0.28f)
                    val r = abs(quad[1][0] - quad[0][0]) * 0.17f
                    rec.draw(PathData.circle(s[0], s[1], r), Ink.solid(0xFFFFFFFF.toInt(), 0.9f))
                }
            }
        }
    }

    /** A closed eye: a soft arc across the eye cell, sleepy (‿) or happy (^). */
    private fun lid(rec: Recorder, p: (Float, Float) -> FloatArray, x0: Float, y: Float, happy: Boolean) {
        val a = p(x0, y); val m = p(x0 + 0.5f, if (happy) y + 0.42f else y - 0.36f); val b = p(x0 + 1f, y)
        val w = abs(b[0] - a[0])
        rec.draw(PathData().moveTo(a[0], a[1]).quadTo(m[0], m[1], b[0], b[1]), Ink.line(EYE, w * 0.24f))
    }

    // ---- props -----------------------------------------------------------------------------------

    private fun props(rec: Recorder, cam: Camera, body: Box, look: Look, t: Float, u: Float) {
        for (prop in listOf(look.prop, look.prop2)) {
            if (prop == Prop.NONE) continue
            val head = cam.screen(cam.world(V(0f, body.y1, 0f)))
            val face = cam.screen(cam.world(V(-0.5f, body.y1 - 1.5f, body.z1)))
            val right = cam.screen(cam.world(V(body.x1, body.y1, 0f)))
            when (prop) {
                Prop.HEART -> {
                    val k = (t % 1.6f) / 1.6f
                    val s = u * (2.2f + 0.5f * sin(t * 9f).let { if (k < 0.3f) it else 0f })
                    heart(rec, head[0], head[1] - u * 2.5f - k * u * 3f, s, 1f - max(0f, k - 0.7f) / 0.3f)
                }
                Prop.SHADES -> shades(rec, cam, body)
                Prop.NOTES -> for (i in 0..1) {
                    val k = ((t / 1.8f) + i * 0.5f) % 1f
                    note(rec, right[0] + u * (1f + i * 1.5f) + sin(k * 6f) * u * 0.6f, right[1] - k * u * 6f, u * 1.4f, 1f - k)
                }
                Prop.ZZZ -> for (i in 0..2) {
                    val k = ((t / 3.2f) + i / 3f) % 1f
                    zee(rec, right[0] + u * (0.5f + k * 2.5f), right[1] - u * (1f + k * 6f), u * (0.9f + k * 1.2f), min(1f, 3 * (1 - k)) * min(1f, k * 6))
                }
                Prop.SWEAT -> {
                    val k = (t % 1.2f) / 1.2f
                    drop(rec, right[0] - u * 0.6f, right[1] + u * (0.6f + k * 1.2f), u * 0.9f, 0xFF7CC4F5.toInt(), 1f - k * 0.6f)
                }
                Prop.SPARKLES -> for (i in 0..3) {
                    val a = i * 1.7f + 0.4f
                    val k = (sin(t * 4f + a * 2) + 1) / 2
                    sparkle(rec, head[0] + cos(a) * u * 7f, head[1] + sin(a) * u * 3.5f - u * 1.5f, u * (0.5f + 0.7f * k), k)
                }
                Prop.CONFETTI -> confetti(rec, head[0], head[1] - u * 3f, u, t)
                Prop.RAIN -> rain(rec, head[0], head[1] - u * 4.2f, u, t)
                Prop.SNOW -> snow(rec, head[0], head[1] - u * 4.2f, u, t)
                Prop.FIRE -> Unit // drawn behind the body
                Prop.COFFEE -> mug(rec, right[0] + u * 1.8f, right[1] + u * 3.5f, u, t)
                Prop.MAGNIFIER -> magnifier(rec, face[0] + u * 4.5f, face[1] + u * 0.8f, u, t)
                Prop.NONE -> Unit
            }
        }
    }

    private fun glossy(rec: Recorder, path: PathData, cx: Float, cy: Float, r: Float, light: Int, dark: Int, alpha: Float = 1f) {
        rec.draw(path, Ink(Fill.Radial(cx - r * 0.35f, cy - r * 0.4f, r * 1.6f, intArrayOf(light, dark), floatArrayOf(0f, 1f)), alpha = alpha))
    }

    fun heart(rec: Recorder, cx: Float, cy: Float, s: Float, alpha: Float = 1f) {
        val p = PathData().moveTo(cx, cy + s * 0.55f)
            .cubicTo(cx - s * 1.1f, cy - s * 0.1f, cx - s * 0.55f, cy - s * 0.95f, cx, cy - s * 0.38f)
            .cubicTo(cx + s * 0.55f, cy - s * 0.95f, cx + s * 1.1f, cy - s * 0.1f, cx, cy + s * 0.55f).close()
        rec.draw(p.transformed(com.mochi.art.Affine.translate(s * 0.06f, s * 0.08f)), Ink.solid(0x55A0303A, alpha))
        glossy(rec, p, cx, cy, s, 0xFFFF8A95.toInt(), 0xFFD9364A.toInt(), alpha)
        rec.draw(PathData.oval(cx - s * 0.38f, cy - s * 0.42f, s * 0.2f, s * 0.12f), Ink.solid(0xFFFFFFFF.toInt(), 0.7f * alpha))
    }

    private fun shades(rec: Recorder, cam: Camera, body: Box) {
        val z = body.z1 + 0.05f
        fun p(x: Float, y: Float) = cam.screen(cam.world(V(x, y, z)))
        val y0 = body.y1 - 2.15f; val y1 = body.y1 - 0.85f
        for (x in floatArrayOf(-3.4f, 1.6f)) {
            val q = listOf(p(x, y0), p(x + 1.8f, y0), p(x + 1.8f, y1), p(x, y1))
            rec.draw(poly(q), Ink(Fill.Linear(0f, q[2][1], 0f, q[0][1], intArrayOf(0xFF3B3F4A.toInt(), 0xFF0E0F13.toInt()), floatArrayOf(0f, 1f))))
            val a = p(x + 0.3f, y1 - 0.25f); val b = p(x + 0.9f, y1 - 0.25f)
            rec.draw(PathData().moveTo(a[0], a[1]).lineTo(b[0], b[1]), Ink.line(0xFFFFFFFF.toInt(), abs(b[0] - a[0]) * 0.25f, 0.55f))
        }
        val a = p(-1.6f, y1 - 0.35f); val b = p(1.6f, y1 - 0.35f)
        rec.draw(PathData().moveTo(a[0], a[1]).lineTo(b[0], b[1]), Ink.line(0xFF0E0F13.toInt(), abs(b[0] - a[0]) * 0.08f))
    }

    private fun note(rec: Recorder, x: Float, y: Float, s: Float, alpha: Float) {
        val c = 0xFF6B5BD6.toInt()
        rec.draw(PathData().moveTo(x + s * 0.32f, y).lineTo(x + s * 0.32f, y - s * 1.1f).lineTo(x + s * 0.85f, y - s * 0.85f), Ink.line(c, s * 0.16f, alpha))
        glossy(rec, PathData.oval(x, y, s * 0.4f, s * 0.3f), x, y, s * 0.4f, 0xFF9C8FF0.toInt(), c, alpha)
    }

    private fun zee(rec: Recorder, x: Float, y: Float, s: Float, alpha: Float) {
        if (alpha <= 0f) return
        val p = PathData().moveTo(x, y).lineTo(x + s, y).lineTo(x, y + s).lineTo(x + s, y + s)
        rec.draw(p.transformed(com.mochi.art.Affine.translate(s * 0.08f, s * 0.1f)), Ink.line(0xFF4E5A86.toInt(), s * 0.26f, alpha * 0.35f))
        rec.draw(p, Ink(Fill.Linear(x, y, x, y + s, intArrayOf(0xFFB9C6F4.toInt(), 0xFF7D8CC9.toInt()), floatArrayOf(0f, 1f)), stroke = s * 0.24f, alpha = alpha))
    }

    private fun drop(rec: Recorder, x: Float, y: Float, s: Float, color: Int, alpha: Float) {
        val p = PathData().moveTo(x, y - s).cubicTo(x + s * 0.2f, y - s * 0.4f, x + s * 0.55f, y, x, y + s * 0.4f)
            .cubicTo(x - s * 0.55f, y, x - s * 0.2f, y - s * 0.4f, x, y - s).close()
        glossy(rec, p, x, y, s * 0.6f, 0xFFE6F6FF.toInt(), color, alpha)
    }

    private fun sparkle(rec: Recorder, x: Float, y: Float, s: Float, alpha: Float) {
        val p = PathData().moveTo(x, y - s).quadTo(x, y, x + s, y).quadTo(x, y, x, y + s).quadTo(x, y, x - s, y).quadTo(x, y, x, y - s).close()
        rec.draw(p, Ink(Fill.Radial(x, y, s, intArrayOf(0xFFFFFFFF.toInt(), 0xFFFFD36B.toInt()), floatArrayOf(0f, 1f)), alpha = 0.4f + 0.6f * alpha))
    }

    private fun confetti(rec: Recorder, cx: Float, cy: Float, u: Float, t: Float) {
        val colors = intArrayOf(0xFFFF6B8A.toInt(), 0xFFFFC94D.toInt(), 0xFF5BC8F5.toInt(), 0xFF7BD88F.toInt(), 0xFFB18CFF.toInt())
        for (i in 0 until 14) {
            val seed = i * 37.3f
            val k = ((t * 0.55f) + i / 14f) % 1f
            val x = cx + sin(seed) * u * 5.5f + sin(t * 3 + seed) * u * 0.6f
            val y = cy - u * 3f + k * u * 9f
            val a = t * 4 + seed
            val w = u * 0.55f; val h = u * 0.3f * abs(cos(a))
            rec.draw(PathData.rect(x - w, y - h, x + w, y + h + 0.5f).transformed(com.mochi.art.Affine.rotate(seed * 20, x, y)),
                Ink.solid(colors[i % colors.size], min(1f, 4 * (1 - k))))
        }
    }

    private fun cloud(rec: Recorder, cx: Float, cy: Float, u: Float, dark: Boolean) {
        val p = PathData()
        val light = if (dark) 0xFFB8C1D6.toInt() else 0xFFFFFFFF.toInt()
        val shade = if (dark) 0xFF7E8AA6.toInt() else 0xFFD8E0EE.toInt()
        for ((dx, dy, r) in listOf(Triple(-3.2f, 0.6f, 2f), Triple(-0.8f, -0.6f, 2.8f), Triple(2.2f, 0.2f, 2.2f), Triple(0.5f, 1.2f, 2f))) {
            glossy(rec, PathData.circle(cx + dx * u, cy + dy * u, r * u), cx + dx * u, cy + dy * u, r * u, light, shade)
        }
        p.moveTo(0f, 0f)
    }

    private fun rain(rec: Recorder, cx: Float, cy: Float, u: Float, t: Float) {
        for (i in 0 until 7) {
            val k = ((t * 1.6f) + i * 0.37f) % 1f
            drop(rec, cx + (i - 3) * u * 0.9f, cy + u * 1.4f + k * u * 5.5f, u * 0.6f, 0xFF6FB3EC.toInt(), 1f - k * k)
        }
        cloud(rec, cx, cy, u * 0.7f, true)
    }

    private fun snow(rec: Recorder, cx: Float, cy: Float, u: Float, t: Float) {
        for (i in 0 until 8) {
            val k = ((t * 0.45f) + i * 0.29f) % 1f
            val x = cx + (i - 3.5f) * u * 1.4f + sin(t * 2 + i) * u * 0.5f
            rec.draw(PathData.circle(x, cy + u * 1.4f + k * u * 6f, u * 0.32f), Ink.solid(0xFFFFFFFF.toInt(), 1f - k * k))
        }
        cloud(rec, cx, cy, u * 0.7f, false)
    }

    private fun fire(rec: Recorder, cx: Float, cy: Float, u: Float, t: Float) {
        for (i in -3..3) {
            val f = 0.75f + 0.25f * sin(t * 9f + i * 1.3f)
            val h = u * (11f - abs(i) * 1.6f) * f
            val x = cx + i * u * 1.7f
            val p = PathData().moveTo(x - u * 1.3f, cy).quadTo(x - u * 1.4f, cy - h * 0.55f, x + sin(t * 6 + i) * u * 0.5f, cy - h)
                .quadTo(x + u * 1.4f, cy - h * 0.55f, x + u * 1.3f, cy).close()
            rec.draw(p, Ink(Fill.Linear(x, cy - h, x, cy, intArrayOf(0xFFFFE07A.toInt(), 0xFFFF8A2B.toInt(), 0xFFE5482A.toInt()), floatArrayOf(0f, 0.5f, 1f)), alpha = 0.95f))
        }
    }

    private fun mug(rec: Recorder, x: Float, y: Float, u: Float, t: Float) {
        val w = u * 1.6f; val h = u * 1.9f
        rec.draw(PathData().moveTo(x + w * 0.5f, y - h * 0.65f).cubicTo(x + w * 1.05f, y - h * 0.65f, x + w * 1.05f, y - h * 0.15f, x + w * 0.5f, y - h * 0.15f),
            Ink.line(0xFFE9E3DC.toInt(), u * 0.35f))
        glossy(rec, PathData.roundRect(x - w * 0.5f, y - h, x + w * 0.5f, y, u * 0.35f), x, y - h / 2, w, 0xFFFFFFFF.toInt(), 0xFFD5CCC3.toInt())
        rec.draw(PathData.oval(x, y - h, w * 0.5f, u * 0.25f), Ink.solid(0xFF7A4A2E.toInt()))
        for (i in 0..1) {
            val k = ((t * 0.6f) + i * 0.5f) % 1f
            val sx = x + (i - 0.5f) * u * 0.6f
            rec.draw(PathData().moveTo(sx, y - h - u * 0.3f - k * u * 2f).quadTo(sx + u * 0.5f, y - h - u * 0.8f - k * u * 2f, sx, y - h - u * 1.4f - k * u * 2f),
                Ink.line(0xFFFFFFFF.toInt(), u * 0.18f, 0.6f * (1 - k)))
        }
    }

    private fun magnifier(rec: Recorder, x: Float, y: Float, u: Float, t: Float) {
        val dx = sin(t * 2.2f) * u * 0.8f
        val cx = x + dx; val cy = y
        rec.draw(PathData().moveTo(cx + u * 1.1f, cy + u * 1.1f).lineTo(cx + u * 2.6f, cy + u * 2.6f), Ink.line(0xFF5B3A25.toInt(), u * 0.55f))
        rec.draw(PathData.circle(cx, cy, u * 1.6f), Ink(Fill.Radial(cx - u * 0.5f, cy - u * 0.5f, u * 2f, intArrayOf(0x88FFFFFF.toInt(), 0x33A9D8FF), floatArrayOf(0f, 1f))))
        rec.draw(PathData.circle(cx, cy, u * 1.6f), Ink.line(0xFF3C3F48.toInt(), u * 0.35f))
    }

    // ---- behaviour engine -> look ----------------------------------------------------------------

    private val TAPS = listOf(Look(Pose.HAPPY, Prop.SHADES), Look(Pose.HAPPY, Prop.HEART), Look(Pose.HOP, Prop.SPARKLES),
        Look(Pose.WAVE), Look(Pose.DANCE, Prop.NOTES))

    /** What Clawd does for one of the engine's clips. [variant] picks among tap reactions. */
    fun lookFor(clip: String, variant: Long = 0L): Look = when (clip) {
        "walk", "explore" -> Look(Pose.WALK)
        "hop", "happy_jump" -> Look(Pose.HOP)
        "surprised" -> Look(Pose.HOP, Prop.SPARKLES)
        "curious_look", "thinking", "typing", "open_laptop", "close_laptop", "peekaboo", "missing_glance" -> Look(Pose.LOOK)
        "reading_docs", "debugging" -> Look(Pose.LOOK, Prop.MAGNIFIER)
        "task_error", "playful_annoyance" -> Look(Pose.IDLE, Prop.SWEAT)
        "limit_warning" -> Look(Pose.IDLE, Prop.FIRE, Prop.SWEAT)
        "sad_to_happy", "happy_bounce", "wake_up", "stretch", "yawn", "brush_teeth" -> Look(Pose.HAPPY)
        "wave", "welcome_back" -> Look(Pose.WAVE)
        "hug", "tickled" -> Look(Pose.HAPPY, Prop.HEART)
        "tap_react" -> TAPS[(abs(variant) % TAPS.size).toInt()]
        "milestone", "quota_reset", "confetti", "coke_sip", "coke_raise" -> Look(Pose.HOP, Prop.CONFETTI)
        "coffee_sip", "late_coffee", "breakfast" -> Look(Pose.IDLE, Prop.COFFEE)
        "water_plants" -> Look(Pose.IDLE, Prop.SPARKLES)
        "headphones_on", "groove", "head_bob", "air_guitar", "singing", "dance_spin", "headphones_off" -> Look(Pose.DANCE, Prop.NOTES)
        "chill_beats", "sunbathing" -> Look(Pose.IDLE, Prop.SHADES, Prop.NOTES)
        "umbrella_open", "umbrella_walk" -> Look(Pose.IDLE, Prop.RAIN)
        "puddle_jump" -> Look(Pose.HOP, Prop.RAIN)
        "windy_scarf", "wind_react" -> Look(Pose.LOOK)
        "night_sleep", "power_nap", "breathe_slow", "stargazing", "relax" -> Look(Pose.SLEEP, Prop.ZZZ)
        "blanket_nap" -> Look(Pose.SLEEP, Prop.SNOW, Prop.ZZZ)
        else -> Look(Pose.IDLE)
    }

    private val ABOVE_HEAD = setOf(Prop.HEART, Prop.ZZZ, Prop.RAIN, Prop.SNOW, Prop.NOTES, Prop.CONFETTI, Prop.SPARKLES)

    /** How tall the still of [look] stands, in grid cells above the ground (body, lift and props over the head). */
    fun heightCells(look: Look): Float {
        var h = 8.6f
        h += when (look.pose) { Pose.HOP -> 2.8f; Pose.HAPPY, Pose.DANCE -> 1.1f; else -> 0f }
        if (look.prop in ABOVE_HEAD || look.prop2 in ABOVE_HEAD) h += 3.6f
        return h
    }

    /** A moment of the pose that reads well as a still (the widget shows one frame per update). */
    fun stillTime(look: Look): Float = when (look.pose) {
        Pose.HOP -> 0.3f
        Pose.WALK -> 0.13f
        Pose.WAVE -> 0.16f
        Pose.HAPPY, Pose.DANCE -> 0.25f
        Pose.LOOK -> 1.05f
        else -> 0.6f
    }
}
