package com.mochi.art

import com.mochi.engine.Mood
import kotlin.math.max
import kotlin.math.min

/**
 * The approved character artwork, imported layer by layer from the Figma master file
 * (`assets/mochi/source/mochi-figma-symbols.json`): 16 emotions and 36 activity poses.
 *
 * Nothing is flattened. Every vector keeps its own path, fill, stroke and transform, and gets a
 * [Role] so the animation system can move the body, face, eyes, limbs, props and effects independently.
 */
object FigmaSymbols {
    const val RESOURCE = "/mochi-figma-symbols.json"

    /** How a layer participates in animation (spec §06 layer architecture). */
    enum class Role { SHADOW, BODY, SHADING, EYES, MOUTH, BROWS, LIMB, HAND, PROP, EFFECT }

    sealed interface Paint {
        val alpha: Float
        data class Solid(val color: Int, override val alpha: Float = 1f) : Paint
        /** A Figma gradient: stops as ARGB + position, and its 2×3 gradientTransform. */
        class Gradient(val radial: Boolean, val colors: IntArray, val positions: FloatArray, val tf: FloatArray,
                       override val alpha: Float = 1f) : Paint
    }

    class Layer(
        val name: String,
        val group: String?,
        /** Layer → artboard transform. */
        val matrix: Affine,
        /** Path in layer space. */
        val path: PathData,
        /** Tight layer-space bounds: l, t, r, b (Figma's node box). */
        val box: FloatArray,
        val fills: List<Paint>,
        val stroke: Paint?,
        val strokeWidth: Float,
        val opacity: Float,
    ) {
        lateinit var role: Role
            internal set
        /** For limbs: the root (shoulder) point in artboard space; the limb rotates about it. */
        var pivotX = 0f; internal set
        var pivotY = 0f; internal set
        /** Left or right side of the body (−1 / +1), for limbs and hands. */
        var side = 0; internal set
        /** Centre in artboard space. */
        val cx: Float get() = matrix.x((box[0] + box[2]) / 2, (box[1] + box[3]) / 2)
        val cy: Float get() = matrix.y((box[0] + box[2]) / 2, (box[1] + box[3]) / 2)
    }

    class Symbol(val name: String, val width: Float, val height: Float, val layers: List<Layer>) {
        val body: Layer = layers.first { it.role == Role.BODY }
        /** The body palette this pose was drawn in, and the mood it corresponds to. */
        val nativeStops: IntArray = (body.fills.first() as Paint.Gradient).colors
        val nativeMood: Mood = Mood.ofStops(nativeStops) ?: Mood.NEUTRAL
        /** Body bounds in artboard space: l, t, r, b. */
        val bodyBounds: FloatArray = transformedBounds(body)
        /** Ground contact: the centre of the body's base. */
        val groundX: Float get() = (bodyBounds[0] + bodyBounds[2]) / 2
        val groundY: Float get() = bodyBounds[3]
        val isMood: Boolean get() = name.startsWith("Mood=")
    }

    private val library: Map<String, Symbol> by lazy { load() }

    val names: Set<String> get() = library.keys

    operator fun get(name: String): Symbol = library[name] ?: error("No Figma symbol '$name'")

    fun mood(m: Mood): Symbol = get("Mood=" + m.name.lowercase().replaceFirstChar { it.uppercase() })

    // ---- loading --------------------------------------------------------------------------

    private fun load(): Map<String, Symbol> {
        val stream = FigmaSymbols::class.java.getResourceAsStream(RESOURCE)
            ?: error("Missing $RESOURCE on the classpath")
        val root = Json.parse(stream.bufferedReader().use { it.readText() }) as Map<*, *>
        val board = root["artboard"] as Map<*, *>
        val moodBoard = (board["mood"] as List<*>).map { (it as Double).toFloat() }
        val actionBoard = (board["action"] as List<*>).map { (it as Double).toFloat() }
        val syms = root["symbols"] as Map<*, *>
        return syms.entries.associate { (k, v) ->
            val name = k as String
            val (w, h) = if (name.startsWith("Mood=")) moodBoard else actionBoard
            name to build(name, w, h, (v as List<*>).map { layer(it as Map<*, *>) })
        }
    }

    private fun color(hex: String): Int = (0xFF000000L or hex.removePrefix("#").toLong(16)).toInt()

    private fun paint(v: Any?): Paint = when (v) {
        is String -> {
            val parts = v.split('@')
            Paint.Solid(color(parts[0]), parts.getOrNull(1)?.toFloat() ?: 1f)
        }
        is Map<*, *> -> {
            val radial = v.containsKey("r")
            val stops = (v[if (radial) "r" else "l"] as List<*>).map { it as List<*> }
            val colors = IntArray(stops.size) {
                val c = color(stops[it][0] as String)
                val a = (stops[it][1] as Double).toFloat()
                Argb.withAlpha(c, a)
            }
            val pos = FloatArray(stops.size) { (stops[it][2] as Double).toFloat() }
            val tf = (v["tf"] as List<*>).flatMap { row -> (row as List<*>).map { (it as Double).toFloat() } }.toFloatArray()
            Paint.Gradient(radial, colors, pos, tf)
        }
        else -> error("Bad paint $v")
    }

    private fun layer(o: Map<*, *>): Layer {
        val path = SvgPath.parse(o["d"] as String)
        val m = (o["m"] as List<*>?)?.map { (it as Double).toFloat() }
        val matrix = if (m != null) Affine(m[0], m[1], m[2], m[3], m[4], m[5])
        else Affine.translate(((o["x"] as Double?) ?: 0.0).toFloat(), ((o["y"] as Double?) ?: 0.0).toFloat())
        val fills = (o["f"] as List<*>?)?.map { paint(it) } ?: emptyList()
        return Layer(
            name = o["n"] as String,
            group = o["g"] as String?,
            matrix = matrix,
            path = path,
            box = SvgPath.tightBounds(path),
            fills = fills,
            stroke = o["s"]?.let { paint(it) },
            strokeWidth = ((o["sw"] as Double?) ?: 0.0).toFloat(),
            opacity = ((o["o"] as Double?) ?: 1.0).toFloat(),
        )
    }

    /** Effect colours from the Figma file: notes, Z's, ticks, hearts, sparkles, drops, steam, lines. */
    private val EFFECT_COLOURS = setOf(
        "c489c8", "9a8ec4", "a597d1", "f4944c", "ed8393", "ec7385", "86bbd2", "81b4d0", "82bfd4", "e9dcd2",
        "f6c178", "9d6b39", "e8d19f", "dcc58f", "f7cb75", "efbf69", "b9c6c8", "d67d76", "c9a1cd", "c6a4ca",
        "c8b9b5", "e18c6e", "e7a26c", "91bccf", "e6a96e", "8cb8a5", "f4a15d", "e89caf", "b5a1d5", "f1ae6d",
        "d599ba", "a6beb5",
    ).map { color(it) }.toSet()

    private fun Paint.solidColor(): Int? = (this as? Paint.Solid)?.color

    private fun build(name: String, w: Float, h: Float, layers: List<Layer>): Symbol {
        val bodyLayer = layers.first { it.name == "Body-volume" }
        val bodyStops = (bodyLayer.fills.first() as Paint.Gradient).colors
        val bb = transformedBounds(bodyLayer)
        val bodyCx = (bb[0] + bb[2]) / 2
        fun isBodyGradient(p: Paint?) = p is Paint.Gradient && p.colors.contentEquals(bodyStops)
        for (l in layers) {
            val stroke = l.stroke?.solidColor()
            val fill = l.fills.firstOrNull()?.solidColor()
            l.role = when {
                l.name == "Contact-shadow" || l.name == "Ground-shadow" -> Role.SHADOW
                l.name == "Body-volume" -> Role.BODY
                l.name == "Lower-reflected-shading" -> Role.SHADING
                l.group == "Eyes" -> Role.EYES
                l.group == "Mouth" && (fill == INK_FIGMA || stroke == INK_FIGMA) &&
                    (l.cy > bb[1] + (bb[3] - bb[1]) * 0.5f || l.box[3] - l.box[1] > 6f) -> Role.MOUTH
                l.group == "Mouth" -> if (stroke == INK_FIGMA && l.cy < bb[1] + (bb[3] - bb[1]) * 0.5f) Role.BROWS else Role.MOUTH
                stroke == INK_FIGMA -> Role.BROWS
                isBodyGradient(l.stroke) || (stroke != null && l.strokeWidth >= 8f && isWarmSkin(stroke)) -> Role.LIMB
                isBodyGradient(l.fills.firstOrNull()) -> Role.HAND
                (stroke ?: fill) in EFFECT_COLOURS -> Role.EFFECT
                else -> Role.PROP
            }
            if (l.role == Role.LIMB) {
                // The root is the path end nearer the body centre.
                val first = SvgPath.firstPoint(l.path)
                val last = SvgPath.lastPoint(l.path)
                val (fx, fy) = l.matrix.x(first[0], first[1]) to l.matrix.y(first[0], first[1])
                val (lx, ly) = l.matrix.x(last[0], last[1]) to l.matrix.y(last[0], last[1])
                val bodyCy = (bb[1] + bb[3]) / 2
                val df = (fx - bodyCx) * (fx - bodyCx) + (fy - bodyCy) * (fy - bodyCy)
                val dl = (lx - bodyCx) * (lx - bodyCx) + (ly - bodyCy) * (ly - bodyCy)
                if (df <= dl) { l.pivotX = fx; l.pivotY = fy } else { l.pivotX = lx; l.pivotY = ly }
            }
            if (l.role == Role.LIMB || l.role == Role.HAND) l.side = if (l.cx < bodyCx) -1 else 1
        }
        return Symbol(name, w, h, layers)
    }

    private fun isWarmSkin(c: Int): Boolean {
        val r = c shr 16 and 0xFF; val g = c shr 8 and 0xFF; val b = c and 0xFF
        return r > 0xE0 && g in 0x80..0xC8 && b < 0x80
    }

    const val INK_FIGMA = 0xFF382A29.toInt()

    fun transformedBounds(l: Layer): FloatArray {
        val b = l.box
        val xs = floatArrayOf(l.matrix.x(b[0], b[1]), l.matrix.x(b[2], b[1]), l.matrix.x(b[0], b[3]), l.matrix.x(b[2], b[3]))
        val ys = floatArrayOf(l.matrix.y(b[0], b[1]), l.matrix.y(b[2], b[1]), l.matrix.y(b[0], b[3]), l.matrix.y(b[2], b[3]))
        return floatArrayOf(xs.min(), ys.min(), xs.max(), ys.max())
    }

    /**
     * Convert a Figma gradient into a display-list fill in layer space.
     * Figma's gradientTransform maps the node's unit box to gradient space, so we invert it.
     */
    fun fill(p: Paint.Gradient, box: FloatArray, colors: IntArray = p.colors): Fill {
        val w = max(box[2] - box[0], 0.01f)
        val h = max(box[3] - box[1], 0.01f)
        val t = p.tf
        val a = t[0]; val c = t[1]; val e = t[2]; val b = t[3]; val d = t[4]; val f = t[5]
        val det = a * d - b * c
        fun inv(u: Float, v: Float): Pair<Float, Float> {
            val x = (d * (u - e) - c * (v - f)) / det
            val y = (-b * (u - e) + a * (v - f)) / det
            return (box[0] + x * w) to (box[1] + y * h)
        }
        return if (p.radial) {
            val (cx, cy) = inv(0.5f, 0.5f)
            val (rx1, ry1) = inv(1f, 0.5f)
            val (rx2, ry2) = inv(0.5f, 1f)
            val rx = kotlin.math.hypot(rx1 - cx, ry1 - cy)
            val ry = kotlin.math.hypot(rx2 - cx, ry2 - cy)
            Fill.Radial(cx, cy, rx, colors, p.positions, sy = if (rx > 0f) ry / rx else 1f)
        } else {
            val (x0, y0) = inv(0f, 0.5f)
            val (x1, y1) = inv(1f, 0.5f)
            Fill.Linear(x0, y0, x1, y1, colors, p.positions)
        }
    }
}

/** Parses the absolute SVG path subset Figma exports (M, L, Q, C, Z). */
object SvgPath {
    fun parse(d: String): PathData {
        val out = PathData()
        val tok = Regex("[MLQCZ]|-?\\d*\\.?\\d+(?:e-?\\d+)?").findAll(d).map { it.value }.toList()
        var i = 0
        fun n() = tok[i++].toFloat()
        var cmd = 'M'
        while (i < tok.size) {
            val t = tok[i]
            if (t[0].isLetter()) { cmd = t[0]; i++; if (cmd == 'Z') { out.close(); continue } }
            when (cmd) {
                'M' -> { out.moveTo(n(), n()); cmd = 'L' }
                'L' -> out.lineTo(n(), n())
                'Q' -> out.quadTo(n(), n(), n(), n())
                'C' -> out.cubicTo(n(), n(), n(), n(), n(), n())
                else -> error("Unsupported path command $cmd")
            }
        }
        return out
    }

    fun firstPoint(p: PathData): FloatArray = when (val op = p.ops.first()) {
        is PathData.Move -> floatArrayOf(op.x, op.y)
        else -> floatArrayOf(0f, 0f)
    }

    fun lastPoint(p: PathData): FloatArray {
        for (op in p.ops.asReversed()) when (op) {
            is PathData.Move -> return floatArrayOf(op.x, op.y)
            is PathData.Line -> return floatArrayOf(op.x, op.y)
            is PathData.Quad -> return floatArrayOf(op.x, op.y)
            is PathData.Cubic -> return floatArrayOf(op.x, op.y)
            PathData.Close -> Unit
        }
        return floatArrayOf(0f, 0f)
    }

    /** Bounds of the curve itself (sampled), which is what Figma reports as a vector's box. */
    fun tightBounds(p: PathData): FloatArray {
        var l = Float.MAX_VALUE; var t = Float.MAX_VALUE; var r = -Float.MAX_VALUE; var b = -Float.MAX_VALUE
        fun add(x: Float, y: Float) { l = min(l, x); t = min(t, y); r = max(r, x); b = max(b, y) }
        var px = 0f; var py = 0f
        for (op in p.ops) when (op) {
            is PathData.Move -> { add(op.x, op.y); px = op.x; py = op.y }
            is PathData.Line -> { add(op.x, op.y); px = op.x; py = op.y }
            is PathData.Quad -> {
                for (k in 1..16) {
                    val s = k / 16f; val u = 1 - s
                    add(u * u * px + 2 * u * s * op.x1 + s * s * op.x, u * u * py + 2 * u * s * op.y1 + s * s * op.y)
                }
                px = op.x; py = op.y
            }
            is PathData.Cubic -> {
                for (k in 1..24) {
                    val s = k / 24f; val u = 1 - s
                    add(u * u * u * px + 3 * u * u * s * op.x1 + 3 * u * s * s * op.x2 + s * s * s * op.x,
                        u * u * u * py + 3 * u * u * s * op.y1 + 3 * u * s * s * op.y2 + s * s * s * op.y)
                }
                px = op.x; py = op.y
            }
            PathData.Close -> Unit
        }
        return floatArrayOf(l, t, r, b)
    }
}
