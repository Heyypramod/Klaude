package com.klaude.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import com.klaude.R

internal object WidgetArt {
    private var atlas: Bitmap? = null

    fun mascot(context: Context, pose: Int): Bitmap {
        val source = atlas ?: BitmapFactory.decodeResource(context.resources, R.drawable.mascot_atlas)
            .also { atlas = it }
        val width = source.width / 4
        val height = source.height / 4
        return Bitmap.createBitmap(source, pose % 4 * width, pose / 4 * height, width, height)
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
