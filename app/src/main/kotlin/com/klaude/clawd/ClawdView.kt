package com.klaude.clawd

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.os.SystemClock
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.View
import com.mochi.engine.Activity
import com.mochi.engine.DayPart
import com.mochi.engine.Mood
import com.mochi.engine.PetEvent
import com.mochi.engine.RenderPlan
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sign

/**
 * Clawd in the app: pixel-art sprites drawn with nearest-neighbour scaling (no smoothing) at an integer
 * scale, walking to where the engine sends him. Same touch vocabulary as before: tap, double tap, stroke,
 * long press.
 */
class ClawdView(context: Context) : View(context) {
    var onPetEvent: ((PetEvent) -> Unit)? = null

    var plan: RenderPlan = RenderPlan(Mood.NEUTRAL, Activity.IDLE, "idle_breathe", false, DayPart.DAY, false)
        set(value) {
            if (ClawdSprites.nameFor(value) != ClawdSprites.nameFor(field) || value.clipStartedAt != field.clipStartedAt)
                clipStart = SystemClock.uptimeMillis()
            field = value
            invalidate()
        }

    private var clipStart = SystemClock.uptimeMillis()
    private var shownX = Float.NaN
    private var facing = 1f
    private var lastFrame = 0L
    private val pixel = Paint().apply { isFilterBitmap = false; isAntiAlias = false; isDither = false }
    private val src = Rect()
    private val dst = RectF()
    private val density = resources.displayMetrics.density

    private fun motionAllowed() = !plan.reduceMotion && ValueAnimator.areAnimatorsEnabled()

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val now = SystemClock.uptimeMillis()
        val animate = motionAllowed()
        val w = width.toFloat() - paddingLeft - paddingRight
        val h = height.toFloat() - paddingTop - paddingBottom
        if (w <= 0 || h <= 0) return
        val walking = moveToward(plan.x.coerceIn(0f, 1f), now, animate)
        val sprite = ClawdSprites.sprite(context, if (walking) "walk" else ClawdSprites.nameFor(plan))
        val frame = if (animate) sprite.frameAt(now - clipStart) else ClawdSprites.stillFrame(sprite)
        // The largest whole-pixel scale that fits: pixel art stays crisp.
        val scale = maxOf(1, (h / sprite.size).toInt())
        val size = sprite.size * scale.toFloat()
        val left = paddingLeft + (w - size) * shownX
        // Every sprite's ground line meets the bottom of the view.
        val top = paddingTop + h - sprite.ground * scale.toFloat()
        src.set(frame * sprite.size, 0, (frame + 1) * sprite.size, sprite.size)
        dst.set(left, top, left + size, top + size)
        canvas.save()
        if (walking && facing < 0) canvas.scale(-1f, 1f, dst.centerX(), dst.centerY())
        canvas.drawBitmap(ClawdSprites.strip(context, sprite), src, dst, pixel)
        canvas.restore()
        lastFrame = now
        if (animate && isShown) postInvalidateDelayed(sprite.ms[frame].toLong().coerceIn(16L, 250L))
    }

    private fun moveToward(target: Float, now: Long, animate: Boolean): Boolean {
        if (shownX.isNaN() || !animate) { shownX = target; return false }
        val dt = ((now - lastFrame).coerceIn(0, 100)) / 1000f
        val step = WALK_SPEED * dt
        val d = target - shownX
        if (d != 0f) facing = sign(d)
        shownX = if (abs(d) <= step) target else shownX + step * sign(d)
        return shownX != target
    }

    // ---- touch ------------------------------------------------------------------------------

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
        if (event.pointerCount > 1) { stroked = false; return true }
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                lastX = event.x; lastY = event.y; downAt = event.eventTime; travelled = 0f; stroked = false
                parent?.requestDisallowInterceptTouchEvent(true)
            }
            MotionEvent.ACTION_MOVE -> {
                travelled += hypot(event.x - lastX, event.y - lastY)
                lastX = event.x; lastY = event.y
                if (!stroked && travelled >= 24 * density && event.eventTime - downAt in 180..1200) {
                    stroked = true
                    emit(PetEvent.Stroke)
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> parent?.requestDisallowInterceptTouchEvent(false)
        }
        if (stroked) {
            val cancel = MotionEvent.obtain(event)
            cancel.action = MotionEvent.ACTION_CANCEL
            gestures.onTouchEvent(cancel)
            cancel.recycle()
            return true
        }
        return gestures.onTouchEvent(event)
    }

    private companion object {
        const val WALK_SPEED = 0.16f
    }
}
