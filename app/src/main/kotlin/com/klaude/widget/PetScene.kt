package com.klaude.widget

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import kotlin.math.*

/** An original ember-shaped companion, drawn in a fixed coordinate space. */
internal object PetScene {
    fun clip(hour: Int, health: Int, quota: Int?, reaction: Int, sky: Boolean, motion: Boolean): MascotClip {
        val sleepy = hour in 12..16 || hour >= 21 || health < 35 || (quota ?: 0) >= 80
        val coffee = hour < 5 || hour in 17..20
        val frames = List(if (motion) 20 else 1) { index ->
            val phase = 2 * PI * index / 20
            val wave = sin(phase).toFloat()
            val lift = ((1 - cos(phase)) / 2).toFloat()
            val bitmap = Bitmap.createBitmap(80, 100, Bitmap.Config.ARGB_8888)
            val c = Canvas(bitmap)
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            fun oval(x: Float, y: Float, w: Float, h: Float, color: Int) {
                p.color = color
                c.drawOval(x, y, x+w, y+h, p)
            }
            fun shape(color: Int, path: Path.() -> Unit) {
                p.color = color
                c.drawPath(Path().apply(path), p)
            }
            if (sky) {
                if (hour >= 21 || hour < 5) {
                    for (i in 0..5) {
                        p.color = android.graphics.Color.argb((150+85*sin(phase+i)).toInt(), 249, 226, 192)
                        c.drawCircle((i*23%76+2).toFloat(), (i*13%27+2).toFloat(), 0.9f, p)
                    }
                } else {
                    oval(11+4*wave, 12f, 25f, 4f, 0x44F9DFBE)
                    oval(19+4*wave, 10f, 11f, 5f, 0x44F9DFBE)
                }
            }
            oval(17f, 85f, 44f, 6f, 0x40221A1A)
            c.save()
            val bounce = if (reaction == 1) 18f else if (sleepy || coffee) 1.4f else 4f
            c.translate(0f, -bounce*lift)
            c.rotate(wave * (if (sleepy) 1f else 3f), 39f, 82f)
            val shell = if (health < 35) 0xFFB7846B.toInt() else 0xFFDE8058.toInt()
            oval(23f, 78f, 14f, 9f, 0xFF8E4F3B.toInt())
            oval(44f, 78f, 14f, 9f, 0xFF8E4F3B.toInt())
            shape(shell) {
                moveTo(19f,65f); cubicTo(16f,49f,34f,44f,33f,29f)
                quadTo(46f,34f,46f,46f); quadTo(54f,44f,54f,37f)
                cubicTo(70f,55f,66f,79f,47f,82f); cubicTo(32f,86f,19f,80f,19f,65f); close()
            }
            oval(23f, 54f, 34f, 23f, 0xFFF6B58A.toInt())
            val eye = if (index == 15 || sleepy) 1.6f else 5f
            for (x in listOf(31f,45f)) oval(x,60f,3.5f,eye,0xFF3D2927.toInt())
            oval(38f,68f,4f,if (reaction == 2) 4f else 2f,0xFF78423B.toInt())
            if (coffee) {
                val y = 69f-4*lift
                oval(55f,y+1,11f,8f,0xFFC89068.toInt())
                p.color=0xFFEEDDC1.toInt()
                c.drawRoundRect(48f,y,61f,y+12,3f,3f,p)
                oval(49f,y,11f,3f,0xFF704332.toInt())
                oval(53+wave,y-6,2f,4f,0x77F4E3CD)
            }
            if (reaction == 2) {
                c.translate(6*lift,-7*lift)
                shape(0xFFF09D97.toInt()) {
                    moveTo(59f,50f); cubicTo(47f,42f,56f,37f,59f,43f)
                    cubicTo(64f,36f,71f,43f,59f,50f); close()
                }
            }
            c.restore()
            bitmap
        }
        return MascotClip(frames, if (sleepy && reaction == 0) 140 else 90)
    }
}
