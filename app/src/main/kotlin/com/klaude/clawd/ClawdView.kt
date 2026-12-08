package com.klaude.clawd

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.SystemClock
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.View
import com.mochi.android.CanvasRenderer
import com.mochi.art.Recorder
import com.mochi.engine.Activity
import com.mochi.engine.DayPart
import com.mochi.engine.Mood
import com.mochi.engine.PetEvent
import com.mochi.engine.RenderPlan
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sign

/**
 * Clawd in the app: the 2.5D voxel Clawd ([Clawd3D]) animated in continuous time, one frame per display
 * refresh while he is on screen, walking (and turning) toward where the engine sends him. Frames are drawn
 * into one reused bitmap, so nothing large is allocated per frame. Same touch vocabulary as before: tap,
 * double tap, stroke, long press.
 */
class ClawdView(context: Context) : View(context) {
    var onPetEvent: ((PetEvent) -> Unit)? = null

    var plan: RenderPlan = RenderPlan(Mood.NEUTRAL, Activity.IDLE, "idle_breathe", false, DayPart.DAY, false)
        set(value) {
            val changed = value.clip != field.clip || value.clipStartedAt != field.clipStartedAt
            field = value
            if (changed) {
                clipStart = SystemClock.uptimeMillis()
                look = Clawd3D.lookFor(value.clip, value.clipStartedAt?.epochSecond ?: 0L)
            }
            invalidate()
        }

    private var look = Clawd3D.lookFor(plan.clip)
    private var clipStart = SystemClock.uptimeMillis()
    private var walkStart = 0L
    private var shownX = Float.NaN
    private var facing = 0f
    private var shownFacing = 0f
    private var lastFrame = 0L
    private var frameBitmap: Bitmap? = null
    private var frameCanvas: Canvas? = null
    private val density = resources.displayMetrics.density

    private fun motionAllowed() = !plan.reduceMotion && ValueAnimator.areAnimatorsEnabled()

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val now = SystemClock.uptimeMillis()
        val animate = motionAllowed()
        val w = width - paddingLeft - paddingRight
        val h = height - paddingTop - paddingBottom
        if (w <= 0 || h <= 0) return
        val wasWalking = walking
        walking = moveToward(plan.x.coerceIn(0f, 1f), now, animate)
        if (walking && !wasWalking) walkStart = now
        // Turn smoothly: toward the walking direction, back to three-quarter front when he stops.
        val targetFacing = if (walking) facing else 0f
        val dt = ((now - lastFrame).coerceIn(0, 100)) / 1000f
        shownFacing = if (animate) shownFacing + (targetFacing - shownFacing) * min(1f, dt * 7f) else targetFacing
        lastFrame = now

        val boxW = min(w, (h * 1.2f).toInt())
        val bmp = bitmapFor(boxW, h)
        bmp.eraseColor(Color.TRANSPARENT)
        val rec = Recorder(boxW.toFloat(), h.toFloat())
        val shown = if (walking) Clawd3D.Look(Clawd3D.Pose.WALK) else look
        val t = when {
            !animate -> Clawd3D.stillTime(shown)
            walking -> (now - walkStart) / 1000f
            else -> (now - clipStart) / 1000f
        }
        Clawd3D.draw(rec, boxW / 2f, h * 0.95f, h * 0.78f, shown, t, shownFacing, reduceMotion = !animate)
        CanvasRenderer.draw(frameCanvas!!, rec.build())
        canvas.drawBitmap(bmp, paddingLeft + (w - boxW) * shownX, paddingTop.toFloat(), null)
        if (animate && isShown) postInvalidateOnAnimation()
    }

    private var walking = false

    private fun moveToward(target: Float, now: Long, animate: Boolean): Boolean {
        if (shownX.isNaN() || !animate) { shownX = target; return false }
        val dt = ((now - lastFrame).coerceIn(0, 100)) / 1000f
        val step = WALK_SPEED * dt
        val d = target - shownX
        if (d != 0f) facing = sign(d)
        shownX = if (abs(d) <= step) target else shownX + step * sign(d)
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

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        if (visibility == VISIBLE) { lastFrame = SystemClock.uptimeMillis(); invalidate() }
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
