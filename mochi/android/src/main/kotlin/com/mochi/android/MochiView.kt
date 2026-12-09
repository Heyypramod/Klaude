package com.mochi.android

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.SystemClock
import android.util.AttributeSet
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.View
import com.mochi.art.Detail
import com.mochi.art.MochiArt
import com.mochi.engine.Activity
import com.mochi.engine.Clips
import com.mochi.engine.DayPart
import com.mochi.engine.Mood
import com.mochi.engine.Palette
import com.mochi.engine.PetEvent
import com.mochi.engine.RenderPlan
import kotlin.math.hypot
import kotlin.random.Random

/**
 * The full-fidelity companion: animates only while visible, blinks on a random 3–7 s schedule,
 * eases palettes in OKLab, walks to wherever the engine sends Mochi ([RenderPlan.x]), and turns touch
 * into engine events (tap, double tap, long press, stroke). Uses monotonic time for animation (§09).
 *
 * Frames are drawn in software into one reused bitmap at [FPS] frames per second: the character is
 * small, so this costs little, and it keeps per-frame gradient shaders off the GPU pipeline (which
 * some software-rendered emulators could not sustain) and saves battery compared with 60 fps.
 */
class MochiView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {

    /** Receives gestures as engine events. Leave null for a display-only view. */
    var onPetEvent: ((PetEvent) -> Unit)? = null

    var plan: RenderPlan = RenderPlan(Mood.NEUTRAL, Activity.IDLE, "idle_breathe", false, DayPart.DAY, false)
        set(value) {
            val old = field
            field = value
            if (old.clip != value.clip || old.clipStartedAt != value.clipStartedAt) clipStart = SystemClock.uptimeMillis()
            if (old.mood != value.mood) startPaletteBlend(old.mood, value.mood)
            invalidate()
        }

    private var clipStart = SystemClock.uptimeMillis()
    private var fromPalette: Palette = plan.mood.palette
    private var blendStart = 0L
    private var blendMs = 0L
    private var nextBlink = SystemClock.uptimeMillis() + 3000
    private var blinkStart = -1L
    private val density = resources.displayMetrics.density
    private var frameBitmap: Bitmap? = null
    private var frameCanvas: Canvas? = null
    /** Where Mochi is drawn now, 0–1 along the stage; NaN until the first frame. */
    private var shownX = Float.NaN
    private var lastFrame = 0L

    private fun startPaletteBlend(from: Mood, to: Mood) {
        fromPalette = currentPalette(SystemClock.uptimeMillis(), from)
        blendStart = SystemClock.uptimeMillis()
        blendMs = when {
            to == Mood.SURPRISED -> 160L
            to == Mood.ASLEEP || from == Mood.ASLEEP -> 800L
            else -> 350L
        }
    }

    private fun currentPalette(now: Long, mood: Mood = plan.mood): Palette {
        val target = mood.palette
        if (blendMs <= 0 || !motionAllowed()) return target
        val k = ((now - blendStart).toFloat() / blendMs).coerceIn(0f, 1f)
        return if (k >= 1f) target else fromPalette.mix(target, k)
    }

    private fun motionAllowed() = !plan.reduceMotion && ValueAnimator.areAnimatorsEnabled()

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val now = SystemClock.uptimeMillis()
        val animate = motionAllowed()
        val t = if (animate) MochiArt.clipTime(plan, now - clipStart) else com.mochi.art.ClipLibrary.art(plan.clip).keyMoment
        val blink = if (animate && plan.mood !in NO_BLINK) blink(now) else 1f
        val w = width.toFloat() - paddingLeft - paddingRight
        val h = height.toFloat() - paddingTop - paddingBottom
        if (w <= 0 || h <= 0) return
        // Mochi lives in a box about as wide as it is tall, which travels along the stage.
        val boxW = minOf(w, h * BOX_RATIO)
        val walking = moveToward(plan.x.coerceIn(0f, 1f), now, animate)
        val detail = if (minOf(boxW, h) / density < 56f) Detail.SMALL else Detail.FULL
        val bmp = bitmapFor(boxW.toInt().coerceAtLeast(1), h.toInt().coerceAtLeast(1))
        bmp.eraseColor(Color.TRANSPARENT)
        CanvasRenderer.draw(frameCanvas!!, MochiArt.frame(plan, t, boxW, h, detail, blink, currentPalette(now)))
        canvas.drawBitmap(bmp, paddingLeft + (w - boxW) * shownX, paddingTop.toFloat(), null)
        lastFrame = now
        val loop = Clips.spec(plan.clip).loop
        val settling = !loop && now - clipStart <= Clips.ms(plan.clip)
        if (animate && isShown && (loop || settling || walking || now - blendStart < blendMs || blinkStart >= 0))
            postInvalidateDelayed(1000L / FPS)
        else if (animate && isShown) postInvalidateDelayed((nextBlink - now).coerceIn(1000L / FPS, 7000))
    }

    /** Eases the drawn position toward the target at walking speed. Returns true while still moving. */
    private fun moveToward(target: Float, now: Long, animate: Boolean): Boolean {
        if (shownX.isNaN() || !animate) { shownX = target; return false }
        val dt = ((now - lastFrame).coerceIn(0, 100)) / 1000f
        val step = WALK_SPEED * dt
        val d = target - shownX
        shownX = if (kotlin.math.abs(d) <= step) target else shownX + step * kotlin.math.sign(d)
        return shownX != target
    }

    private fun bitmapFor(w: Int, h: Int): Bitmap {
        val current = frameBitmap
        if (current != null && current.width == w && current.height == h) return current
        current?.recycle()
        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { frameBitmap = it; frameCanvas = Canvas(it) }
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        frameBitmap?.recycle(); frameBitmap = null; frameCanvas = null
    }

    private fun blink(now: Long): Float {
        if (blinkStart < 0 && now >= nextBlink) blinkStart = now
        if (blinkStart < 0) return 1f
        val k = (now - blinkStart) / 175f
        if (k >= 1f) {
            blinkStart = -1
            nextBlink = now + 3000 + Random.nextLong(4000)
            return 1f
        }
        return 1f - 0.95f * (1f - kotlin.math.abs(2 * k - 1))
    }

    // ---- touch ------------------------------------------------------------------------------

    private var downX = 0f
    private var downY = 0f
    private var downAt = 0L
    private var travelled = 0f
    private var lastX = 0f
    private var lastY = 0f
    private var stroked = false

    private val gestures = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent) = true
        override fun onSingleTapConfirmed(e: MotionEvent): Boolean { emit(PetEvent.Tap); return true }
        override fun onDoubleTap(e: MotionEvent): Boolean { emit(PetEvent.DoubleTap); return true }
        override fun onLongPress(e: MotionEvent) { if (!stroked) emit(PetEvent.LongPress) }
    })

    private fun emit(e: PetEvent) {
        onPetEvent?.invoke(e)
        performClick()
    }

    override fun performClick(): Boolean = super.performClick()

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (onPetEvent == null) return super.onTouchEvent(event)
        if (event.pointerCount > 1) { stroked = false; return true } // multi-touch cancels a stroke
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x; downY = event.y; lastX = downX; lastY = downY
                downAt = event.eventTime; travelled = 0f; stroked = false
                parent?.requestDisallowInterceptTouchEvent(true)
            }
            MotionEvent.ACTION_MOVE -> {
                travelled += hypot(event.x - lastX, event.y - lastY)
                lastX = event.x; lastY = event.y
                val elapsed = event.eventTime - downAt
                // A stroke is a deliberate path of ≥24 dp over 180–1200 ms.
                if (!stroked && travelled >= 24 * density && elapsed in 180..1200) {
                    stroked = true
                    emit(PetEvent.Stroke)
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> parent?.requestDisallowInterceptTouchEvent(false)
        }
        if (stroked) {
            // Swallow the tap/long-press that would follow a stroke.
            val cancel = MotionEvent.obtain(event)
            cancel.action = MotionEvent.ACTION_CANCEL
            gestures.onTouchEvent(cancel)
            cancel.recycle()
            return true
        }
        return gestures.onTouchEvent(event)
    }

    private companion object {
        val NO_BLINK = setOf(Mood.ASLEEP, Mood.HAPPY, Mood.LOVED, Mood.CELEBRATE)
        const val FPS = 24L
        /** Mochi's box is a little narrower than the stage is tall, leaving room to walk. */
        const val BOX_RATIO = 0.85f
        /** Fraction of the stage per second: a calm stroll. */
        const val WALK_SPEED = 0.16f
    }
}
