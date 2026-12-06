package com.klaude.widget

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import kotlin.math.cos

internal class MascotClip(frames: List<Bitmap>, val intervalMs: Int = 90) {
    private val frames: List<Bitmap>

    init {
        require(frames.isNotEmpty() && intervalMs in 60..150)
        val unique = mutableListOf<Bitmap>()
        this.frames = frames.take(if (frames.size > MAX_FRAMES) 1 else MAX_FRAMES).map { frame ->
            val scale = minOf(1f, 160f / frame.width, 200f / frame.height)
            val sized = if (scale == 1f) frame else Bitmap.createScaledBitmap(
                frame, (frame.width * scale).toInt().coerceAtLeast(1),
                (frame.height * scale).toInt().coerceAtLeast(1), true,
            )
            unique.firstOrNull { it.sameAs(sized) } ?: sized.also(unique::add)
        }
    }

    fun playback(animate: Boolean): List<Bitmap> {
        if (!animate) return frames.take(1)
        var bytes = 0L
        val unique = java.util.Collections.newSetFromMap(java.util.IdentityHashMap<Bitmap, Boolean>())
        for (frame in frames) {
            if (unique.add(frame)) bytes += frame.allocationByteCount
            if (bytes > MAX_BYTES) return frames.take(1)
        }
        return frames
    }

    companion object {
        private const val MAX_FRAMES = 24
        private const val MAX_BYTES = 1_000_000L

        fun testMarker(color: Int): MascotClip {
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
            return MascotClip(List(16) { frame ->
                Bitmap.createBitmap(80, 100, Bitmap.Config.ARGB_8888).apply {
                    val x = 40f + 22f * cos(frame * Math.PI / 8).toFloat()
                    Canvas(this).drawCircle(x, 50f, 5f, paint)
                }
            })
        }
    }
}
