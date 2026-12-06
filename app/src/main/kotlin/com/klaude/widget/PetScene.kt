package com.klaude.widget

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import kotlin.math.*

/** An original ember-shaped companion, drawn in a fixed coordinate space. */
internal object PetScene {
    fun clip(hour: Int, health: Int, quota: Int?, reaction: Int, sky: Boolean, motion: Boolean, weekend: Boolean = false, music: Boolean = false, weather: Int = -1, night: Boolean = hour >= 21 || hour < 5): MascotClip {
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
                if (night) {
                    val cycles = (System.currentTimeMillis()/86400000.0 - 10962.7597) / 29.53058885
                    val angle = (cycles-floor(cycles))*2*PI
                    val moon = 0xFFE7DCC4.toInt()
                    for (y in -5..5) for (x in -5..5) {
                        val z = 25 - x*x - y*y
                        if (z >= 0 && x*sin(angle) - sqrt(z.toDouble())*cos(angle) > 0) {
                            p.color = moon
                            c.drawRect(60f+x,9f+y,61f+x,10f+y,p)
                        }
                    }
                    for (i in 0..5) {
                        p.color = android.graphics.Color.argb((150+85*sin(phase+i)).toInt(), 249, 226, 192)
                        c.drawCircle((i*23%76+2).toFloat(), (i*13%27+2).toFloat(), 0.9f, p)
                    }
                } else {
                    oval(11+4*wave, 12f, 25f, 4f, 0x44F9DFBE)
                    oval(19+4*wave, 10f, 11f, 5f, 0x44F9DFBE)
                }
            }
            if (sky && weather >= 2) {
                oval(37f+wave, 18f, 28f, 6f, 0x889BA2AC.toInt())
                if (weather >= 51) for (i in 0..5) {
                    val y = 25f + (index+i*3)%15
                    p.color = 0x997C9CAB.toInt()
                    c.drawLine(42f+i*4,y,41f+i*4,y+3,p)
                }
            }
            oval(17f, 85f, 44f, 6f, 0x40221A1A)
            c.save()
            val bounce = if (reaction == 1) 18f else if (sleepy || coffee) 1.4f else 4f
            c.translate(0f, -bounce*lift)
            c.rotate(wave * (if (sleepy) 1f else 3f), 39f, 82f)
            if (music) c.rotate(7f*wave, 40f, 83f)
            if (hour in 5..6) c.scale(1f-0.07f*lift, 1f+0.12f*lift, 40f, 83f)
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
            if (weekend) {
                oval(24f,48f,32f,5f,0xFF648679.toInt())
                oval(28f,42f,20f,9f,0xFF789E8D.toInt())
            }
            if (music) {
                p.color = 0xFF38323A.toInt()
                c.drawRoundRect(51f,64f,70f,79f,3f,3f,p)
                oval(55f,67f,9f,9f,0xFFBB8163.toInt())
                oval(57f,69f,5f,5f,0xFF403638.toInt())
                p.color = 0xFFDAA479.toInt()
                c.drawLine(68f,56f-lift*3,68f,50f-lift*3,p)
                oval(64f,55f-lift*3,5f,3f,0xFFDAA479.toInt())
            }
            if (coffee && !music) {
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
