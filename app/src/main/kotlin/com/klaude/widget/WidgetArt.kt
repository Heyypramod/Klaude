package com.klaude.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import com.klaude.R
import kotlin.math.sin

internal object WidgetArt {
    private var atlas: Bitmap? = null
    private val poses = mutableMapOf<Int, Bitmap>()

    fun mascot(context: Context, pose: Int): Bitmap = poses.getOrPut(pose) {
        val source = atlas ?: BitmapFactory.decodeResource(context.resources, R.drawable.mascot_atlas)
            .also { atlas = it }
        val width = source.width / 4
        val height = source.height / 4
        Bitmap.createBitmap(source, pose % 4 * width, pose / 4 * height, width, height)
    }

    fun greetingFrame(context: Context, idle: Int, night: Boolean, progress: Float): Bitmap {
        val (from, to, mix) = when {
            night -> Triple(idle, 15, envelope(progress, 0.22f, 0.62f))
            progress < 0.18f -> Triple(idle, 1, ease(progress / 0.18f))
            progress < 0.30f -> Triple(1, 2, envelope((progress - 0.18f) / 0.12f, 0.4f, 0.56f))
            progress < 0.48f -> Triple(1, 3, ease((progress - 0.30f) / 0.18f))
            else -> Triple(idle, 3, envelope(progress, 0.48f, 0.67f))
        }
        val frame = Bitmap.createBitmap(160, 200, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(frame)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val rect = RectF(3f, 4f, 157f, 197f)
        val swing = sin(progress * 4f * Math.PI).toFloat()
        canvas.rotate(swing * mix * if (night) 2f else 3.5f, 80f, 185f)
        canvas.translate(0f, -mix * if (night) 2f else 4f)
        if (mix < 1f) {
            paint.alpha = ((1f - mix) * 255).toInt()
            canvas.drawBitmap(mascot(context, from), null, rect, paint)
        }
        if (mix > 0f) {
            paint.alpha = (mix * 255).toInt()
            canvas.drawBitmap(mascot(context, to), null, rect, paint)
        }
        return frame
    }

    private fun envelope(progress: Float, rise: Float, hold: Float): Float =
        if (progress <= rise) ease(progress / rise) else 1f - ease((progress - hold) / (1f - hold))

    private fun ease(value: Float): Float {
        val t = value.coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    fun meter(context: Context, percent: Int, width: Int, height: Int): Bitmap {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val track = context.getColor(R.color.klaude_meter_track)
        val fill = context.getColor(R.color.klaude_meter_fill)
        val gap = width / 120f
        val segmentWidth = (width - 19 * gap) / 20
        val radius = height / 4f
        for (index in 0 until 20) {
            val left = index * (segmentWidth + gap)
            val segment = RectF(left, 0f, left + segmentWidth, height.toFloat())
            paint.color = track
            canvas.drawRoundRect(segment, radius, radius, paint)
            val fraction = (percent / 5f - index).coerceIn(0f, 1f)
            if (fraction > 0f) {
                paint.color = fill
                segment.right = left + segmentWidth * fraction
                canvas.drawRoundRect(segment, radius, radius, paint)
            }
        }
        return bitmap
    }
}
