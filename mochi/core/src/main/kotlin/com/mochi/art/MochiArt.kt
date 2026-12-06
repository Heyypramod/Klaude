package com.mochi.art

import com.mochi.art.FigmaSymbols.Layer
import com.mochi.art.FigmaSymbols.Paint
import com.mochi.art.FigmaSymbols.Role
import com.mochi.engine.Clips
import com.mochi.engine.Mood
import com.mochi.engine.Oklab
import com.mochi.engine.Palette
import com.mochi.engine.RenderPlan
import kotlin.math.PI
import kotlin.math.sin

/** FULL for the app and large widgets; SMALL below ~56 dp drops effects and fine shading (§02). */
enum class Detail { FULL, SMALL }

/**
 * Renders Mochi from the approved Figma artwork ([FigmaSymbols]) with the clip's [Motion] applied
 * layer by layer: body, shading, 2.5D light, eyes, brows, mouth, limbs, hands, props, effects.
 *
 * Every pose is drawn at one consistent size: all Figma bodies are 141 units wide, so a symbol is
 * placed by its ground contact and scaled by a single unit-to-pixel factor.
 */
object MochiArt {
    /** Reference view in artboard units: wide enough for every pose and its props and effects. */
    const val VIEW_W = 220f
    const val VIEW_H = 186f
    /** Distance from the bottom of the view to the ground line, in artboard units. */
    const val GROUND_MARGIN = 16f
    /** Identity limits (model sheet): squash 0.85×, stretch 1.15×. */
    const val MAX_DEFORM = 0.15f

    private const val WHITE = 0xFFFFFFFF.toInt()
    private const val COOL_BOUNCE = 0xFFDCE6FF.toInt()

    /** Normalised clip time for a plan at `elapsedMs` since the clip started (loops wrap). */
    fun clipTime(plan: RenderPlan, elapsedMs: Long): Float {
        val spec = Clips.spec(plan.clip)
        return (elapsedMs.toFloat() / spec.ms).let { if (spec.loop) it % 1f else it.coerceIn(0f, 1f) }
    }

    /** A single frame that reads on its own: the clip's key moment. */
    fun still(plan: RenderPlan, sizePx: Float, detail: Detail = detailFor(sizePx), heightPx: Float = sizePx): DisplayList =
        frame(plan, ClipLibrary.art(plan.clip).keyMoment, sizePx, heightPx, detail)

    fun detailFor(sizePx: Float, density: Float = 1f) = if (sizePx / density < 56f) Detail.SMALL else Detail.FULL

    fun symbolOf(plan: RenderPlan): FigmaSymbols.Symbol = FigmaSymbols[Clips.symbolFor(plan.clip, plan.mood)]

    /** Pixels per artboard unit when fitting the reference view into `width × height`. */
    fun unitFor(width: Float, height: Float): Float = minOf(width / VIEW_W, height / VIEW_H)

    /**
     * Draw Mochi fitted into a `width × height` box, ground near the bottom, centred.
     * `t` is normalised clip time; `blink` (0…1) multiplies eye openness for app-side blinking.
     */
    fun frame(plan: RenderPlan, t: Float, width: Float, height: Float, detail: Detail, blink: Float = 1f,
              palette: Palette = plan.mood.palette): DisplayList {
        val rec = Recorder(width, height)
        val unit = unitFor(width, height)
        drawAt(rec, plan, t, width / 2, height - GROUND_MARGIN * unit, unit, detail, blink, palette)
        return rec.build()
    }

    /**
     * Draw Mochi into `rec` with the ground contact at (`groundX`, `groundY`) in the recorder's current
     * space and `unit` pixels per artboard unit. Widgets use this to stand Mochi exactly on a bar.
     */
    fun drawAt(rec: Recorder, plan: RenderPlan, t: Float, groundX: Float, groundY: Float, unit: Float,
               detail: Detail, blink: Float = 1f, palette: Palette = plan.mood.palette) {
        if (!plan.visible) return
        val sym = symbolOf(plan)
        val place = Affine.translate(groundX, groundY) * Affine.scale(unit, unit) *
            Affine.translate(-sym.groundX, -anchorY(sym))
        rec.layer(place) { draw(rec, plan, t, detail, blink, palette) }
    }

    /** The ground line of a symbol: its contact shadow (which stays put when the pose is airborne). */
    fun anchorY(sym: FigmaSymbols.Symbol): Float {
        val shadow = sym.layers.firstOrNull { it.role == Role.SHADOW } ?: return sym.groundY
        return shadow.cy.coerceAtLeast(sym.groundY - 2f)
    }

    /** The sampled, clamped pose for a plan. Reduced motion keeps meaning but drops bounce and lean. */
    fun pose(plan: RenderPlan, t: Float): Pose {
        val art = ClipLibrary.art(plan.clip)
        if (!plan.reduceMotion) return art.motion.sample(t)
        val p = art.motion.sample(art.keyMoment)
        return Pose(FloatArray(Ch.entries.size) { i ->
            when (val c = Ch.entries[i]) {
                Ch.SX, Ch.SY, Ch.DX, Ch.DY, Ch.ROT, Ch.FACE_DX, Ch.FACE_DY -> c.rest
                else -> p[c]
            }
        })
    }

    /** Draw into a recorder whose matrix maps the plan's symbol artboard. */
    fun draw(rec: Recorder, plan: RenderPlan, t: Float, detail: Detail, blink: Float = 1f,
             palette: Palette = plan.mood.palette) {
        val sym = symbolOf(plan)
        val art = ClipLibrary.art(plan.clip)
        val p = pose(plan, t)
        val small = detail == Detail.SMALL
        val recolour = Recolour(sym.nativeStops, palette)

        val sx = p[Ch.SX].coerceIn(1 - MAX_DEFORM, 1 + MAX_DEFORM)
        val sy = p[Ch.SY].coerceIn(1 - MAX_DEFORM, 1 + MAX_DEFORM)
        val rot = p[Ch.ROT].coerceIn(-12f, 12f)
        val dx = p[Ch.DX]; val dy = p[Ch.DY]
        val gx = sym.groundX; val gy = sym.groundY

        fun bodyMatrix(sx: Float, sy: Float, rot: Float, dx: Float, dy: Float, squash: Float = 1f) =
            Affine.translate(dx, dy) * Affine.rotate(rot, gx, gy) *
                Affine.scale(1 + (sx - 1) * squash, 1 + (sy - 1) * squash, gx, gy)

        val body = bodyMatrix(sx, sy, rot, dx, dy)
        // The face rides the body but takes only part of the squash, so it stays readable.
        val face = Affine.translate(p[Ch.FACE_DX], p[Ch.FACE_DY]) * bodyMatrix(sx, sy, rot, dx, dy, 0.6f)

        // Props lag the body slightly (follow-through) and do not squash much.
        val lagT = if (art.motion.loop) (t - 0.05f + 1f) % 1f else (t - 0.05f).coerceAtLeast(0f)
        val lp = if (plan.reduceMotion) p else art.motion.sample(lagT)
        val propBase = if (art.propsAttached)
            bodyMatrix(lp[Ch.SX].coerceIn(0.85f, 1.15f), lp[Ch.SY].coerceIn(0.85f, 1.15f),
                lp[Ch.ROT].coerceIn(-12f, 12f), lp[Ch.DX], lp[Ch.DY], 0.4f)
        else Affine.IDENTITY
        val propBox = boundsOf(sym.layers.filter { it.role == Role.PROP && !faceProp(sym, it) })
        val pcx = (propBox[0] + propBox[2]) / 2; val pcy = (propBox[1] + propBox[3]) / 2
        // Props turn about their centre but grow from their base (an umbrella opens upward, a lid lifts).
        val propM = propBase * Affine.translate(p[Ch.PROP_DX], p[Ch.PROP_DY]) *
            Affine.rotate(p[Ch.PROP_ROT], pcx, pcy) *
            Affine.scale(p[Ch.PROP_SCALE], p[Ch.PROP_SCALE], pcx, propBox[3])

        val eyeOpen = (p[Ch.EYE] * blink).coerceIn(0.06f, 1.25f)
        val mouthLayers = sym.layers.filter { it.role == Role.MOUTH }
        val mouthCentre = centreOf(mouthLayers)
        val limbs = sym.layers.filter { it.role == Role.LIMB }
        val lift = (-dy).coerceAtLeast(0f)

        fun limbAngle(side: Int) = if (side < 0) p[Ch.ARM_L] else p[Ch.ARM_R]
        fun limbRot(l: Layer) = Affine.rotate(limbAngle(l.side), l.pivotX, l.pivotY)

        var shaded = false
        val hasShading = sym.layers.any { it.role == Role.SHADING }
        for ((i, l) in sym.layers.withIndex()) {
            val m: Affine
            var alpha = 1f
            when (l.role) {
                Role.SHADOW -> {
                    val k = (1f - lift / 60f).coerceIn(0.55f, 1f)
                    m = Affine.translate(dx, 0f) * Affine.scale(k * sx, k, l.cx, l.cy)
                    alpha = k
                }
                Role.BODY, Role.SHADING -> m = body
                Role.EYES -> {
                    val strokeOnly = l.fills.isEmpty()
                    val open = if (strokeOnly) p[Ch.EYE].coerceIn(0.3f, 1.2f) else eyeOpen
                    m = face * Affine.translate(p[Ch.LOOK], 0f) * Affine.scale(1f, open, l.cx, l.cy)
                }
                Role.MOUTH -> m = face * Affine.scale(1f, p[Ch.MOUTH].coerceIn(0.3f, 1.4f), mouthCentre[0], mouthCentre[1])
                Role.BROWS -> m = face
                Role.LIMB -> m = body * limbRot(l)
                Role.HAND -> {
                    val limb = limbs.filter { it.side == l.side }.minByOrNull { endDistance(it, l) }
                        ?.takeIf { endDistance(it, l) < 16f }
                    val handDy = if (l.side < 0) p[Ch.HAND_L] else p[Ch.HAND_R]
                    val base = if (art.propsAttached || limb != null) body else Affine.IDENTITY
                    m = base * (limb?.let { limbRot(it) } ?: Affine.IDENTITY) * Affine.translate(0f, handDy)
                }
                Role.PROP -> m = if (faceProp(sym, l)) face else propM
                Role.EFFECT -> {
                    if (small) continue
                    val bob = if (plan.reduceMotion || !art.motion.loop) 0f
                    else sin(2 * PI * (t + i * 0.17f)).toFloat() * 1.2f
                    m = Affine.translate(dx * 0.6f, dy * 0.5f + p[Ch.FX_RISE] + bob)
                    alpha = p[Ch.FX].coerceIn(0f, 1f)
                }
            }
            if (alpha <= 0.01f) continue
            rec.layer(m * l.matrix) { paintLayer(rec, l, recolour, alpha) }
            // 2.5D light sits on the body after Figma's own shading.
            val lastBodyPass = (l.role == Role.SHADING) || (l.role == Role.BODY && !hasShading)
            if (lastBodyPass && !shaded && !small) {
                shaded = true
                rec.layer(body * sym.body.matrix) { volume(rec, sym.body, palette, plan.mood.cool, hasShading) }
            }
        }
    }

    // ---- layer painting ---------------------------------------------------------------------

    /** Maps the symbol's own body palette onto the shown palette (for mood transitions and recolours). */
    private class Recolour(native: IntArray, target: Palette) {
        private val from = native.map { it and 0xFFFFFF }
        private val to = target.stops
        val identity = from.indices.all { from[it] == (to[it] and 0xFFFFFF) }
        fun map(c: Int): Int {
            if (identity) return c
            val i = from.indexOf(c and 0xFFFFFF)
            return if (i < 0) c else (c and 0xFF000000.toInt()) or (to[i] and 0xFFFFFF)
        }
        fun map(cs: IntArray) = if (identity) cs else IntArray(cs.size) { map(cs[it]) }
    }

    private fun paintLayer(rec: Recorder, l: Layer, rc: Recolour, alpha: Float) {
        val a = l.opacity * alpha
        for (f in l.fills) rec.draw(l.path, ink(f, l.box, rc, 0f, a))
        l.stroke?.let { if (l.strokeWidth > 0f) rec.draw(l.path, ink(it, l.box, rc, l.strokeWidth, a)) }
    }

    private fun ink(p: Paint, box: FloatArray, rc: Recolour, stroke: Float, alpha: Float): Ink = when (p) {
        is Paint.Solid -> Ink(Fill.Solid(rc.map(p.color)), stroke, p.alpha * alpha)
        is Paint.Gradient -> Ink(FigmaSymbols.fill(p, box, rc.map(p.colors)), stroke, alpha)
    }

    /**
     * Matte volumetric light on the body (§05): broad soft highlight from the upper left, a gentle
     * terminator on the right, ambient occlusion at the base and light bounced up from the ground.
     */
    private fun volume(rec: Recorder, body: Layer, pal: Palette, cool: Boolean, hasShading: Boolean) {
        val b = body.box
        val w = b[2] - b[0]; val h = b[3] - b[1]
        val path = body.path
        rec.draw(path, Ink(Fill.Radial(b[0] + w * 0.33f, b[1] + h * 0.22f, w * 0.34f,
            intArrayOf(Argb.withAlpha(WHITE, 0.30f), Argb.withAlpha(WHITE, 0f)), floatArrayOf(0f, 1f), sy = 0.85f)))
        rec.draw(path, Ink(Fill.Linear(b[0] + w * 0.55f, 0f, b[2], 0f,
            intArrayOf(Argb.withAlpha(pal.shade, 0f), Argb.withAlpha(pal.shade, 0.16f)), floatArrayOf(0f, 1f))))
        rec.draw(path, Ink(Fill.Linear(0f, b[3] - h * 0.22f, 0f, b[3],
            intArrayOf(Argb.withAlpha(pal.shade, 0f), Argb.withAlpha(pal.shade, if (hasShading) 0.10f else 0.22f)),
            floatArrayOf(0f, 1f))))
        val bounce = if (cool) Oklab.mix(pal.light, COOL_BOUNCE, 0.4f) else pal.light
        rec.draw(path, Ink(Fill.Radial(b[0] + w * 0.5f, b[3] + h * 0.04f, w * 0.48f,
            intArrayOf(Argb.withAlpha(bounce, 0.34f), Argb.withAlpha(bounce, 0f)), floatArrayOf(0f, 1f), sy = 0.32f)))
    }

    // ---- helpers ----------------------------------------------------------------------------

    /** Cheeks, tears and sweat drawn on a mood face move with the face, not as hand-held props. */
    private fun faceProp(sym: FigmaSymbols.Symbol, l: Layer): Boolean {
        if (!sym.isMood) return false
        val b = sym.bodyBounds
        return l.cx in b[0]..b[2] && l.cy in b[1]..b[3]
    }

    private fun centreOf(layers: List<Layer>): FloatArray =
        boundsOf(layers).let { floatArrayOf((it[0] + it[2]) / 2, (it[1] + it[3]) / 2) }

    private fun boundsOf(layers: List<Layer>): FloatArray {
        if (layers.isEmpty()) return floatArrayOf(0f, 0f, 0f, 0f)
        var l = Float.MAX_VALUE; var t = Float.MAX_VALUE; var r = -Float.MAX_VALUE; var b = -Float.MAX_VALUE
        for (x in layers) {
            val bb = FigmaSymbols.transformedBounds(x)
            l = minOf(l, bb[0]); t = minOf(t, bb[1]); r = maxOf(r, bb[2]); b = maxOf(b, bb[3])
        }
        return floatArrayOf(l, t, r, b)
    }

    /** Distance from a limb's free end to a hand's centre. */
    private fun endDistance(limb: Layer, hand: Layer): Float {
        val a = SvgPath.firstPoint(limb.path); val z = SvgPath.lastPoint(limb.path)
        fun d(pt: FloatArray): Float {
            val x = limb.matrix.x(pt[0], pt[1]) - hand.cx
            val y = limb.matrix.y(pt[0], pt[1]) - hand.cy
            return kotlin.math.sqrt(x * x + y * y)
        }
        // The free end is the one that is not the pivot.
        val aIsPivot = limb.matrix.x(a[0], a[1]) == limb.pivotX && limb.matrix.y(a[0], a[1]) == limb.pivotY
        return if (aIsPivot) d(z) else d(a)
    }

    /** Mood colours fade smoothly between palettes; renderers call this per frame during transitions. */
    fun blend(from: Mood, to: Mood, k: Float): Palette = from.palette.mix(to.palette, k)
}
