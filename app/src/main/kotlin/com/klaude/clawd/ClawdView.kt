package com.klaude.clawd

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.SystemClock
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.View
import com.klaude.env.EnvStore
import com.mochi.engine.Activity
import com.mochi.engine.DayPart
import com.mochi.engine.Mood
import com.mochi.engine.PetEvent
import com.mochi.engine.RenderPlan
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sign

/**
 * Clawd in the app: ClawdMoji's pixel-art sprites, crisp at whole-pixel scales, walking to where the engine
 * sends him in front of the sky for this moment of the day. The sky and hills are drawn once a minute into
 * a cached bitmap; each frame only blits it and one sprite frame. Same touch vocabulary as before: tap,
 * double tap, stroke, long press.
 */
class ClawdView(context: Context) : View(context) {
    var onPetEvent: ((PetEvent) -> Unit)? = null

    var plan: RenderPlan = RenderPlan(Mood.NEUTRAL, Activity.IDLE, "idle_breathe", false, DayPart.DAY, false)
        set(value) {
            if (featured == null && (ClawdSprites.nameFor(value) != ClawdSprites.nameFor(field) || value.clipStartedAt != field.clipStartedAt))
                clipStart = SystemClock.uptimeMillis()
            field = value
            invalidate()
        }

    private var clipStart = SystemClock.uptimeMillis()
    private var featured: String? = null
    private var featuredUntil = 0L

    /**
     * Plays one of ClawdMoji's animations from its first frame, looping whole cycles for about
     * [FEATURE_MS], then hands Clawd back to the behaviour engine. It's only a show: no hearts or state change.
     */
    fun play(name: String) {
        val sprite = ClawdSprites.sprite(context, name)
        val now = SystemClock.uptimeMillis()
        featured = sprite.name
        clipStart = now
        featuredUntil = now + (FEATURE_MS + sprite.cycle - 1) / sprite.cycle * sprite.cycle
        invalidate()
    }
    private var shownX = Float.NaN
    private var facing = 1f
    private var lastFrame = 0L
    private var scene: Bitmap? = null
    private var sceneAt = 0L
    private val density = resources.displayMetrics.density

    private fun motionAllowed() = !plan.reduceMotion && ValueAnimator.areAnimatorsEnabled()

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val now = SystemClock.uptimeMillis()
        val animate = motionAllowed()
        val w = width - paddingLeft - paddingRight
        val h = height - paddingTop - paddingBottom
        if (w <= 0 || h <= 0) return
        canvas.translate(paddingLeft.toFloat(), paddingTop.toFloat())

        // The day's sky changes slowly: redraw it once a minute (clouds drift with the clock).
        val cached = scene
        if (cached == null || cached.width != w || cached.height != h || now - sceneAt > 60_000L) {
            cached?.recycle()
            scene = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also {
                val drift = (System.currentTimeMillis() / 1000 % 3600) / 60f
                ClawdStage.background(Canvas(it), w.toFloat(), h.toFloat(), EnvStore.sky(context), drift, rich = true)
            }
            sceneAt = now
        }
        canvas.drawBitmap(scene!!, 0f, 0f, null)

        val showing = featured?.takeIf { now < featuredUntil }
        if (showing == null && featured != null) { featured = null; clipStart = now }
        val walking = showing == null && moveToward(plan.x.coerceIn(0f, 1f), now, animate)
        val sprite = ClawdSprites.sprite(context, showing ?: if (walking) "walk" else ClawdSprites.nameFor(plan))
        val frame = if (animate) sprite.frameAt(now - clipStart) else ClawdSprites.stillFrame(sprite)
        val scale = ClawdStage.scale(sprite, h.toFloat())
        val half = sprite.size * scale * 0.32f
        val cx = half + (w - 2 * half) * shownX
        ClawdStage.sprite(context, canvas, sprite, frame, cx, ClawdStage.feetY(h.toFloat()), scale, mirror = walking && facing < 0)
        lastFrame = now
        if (animate && isShown) postInvalidateDelayed(if (walking) 16L else sprite.ms[frame].toLong().coerceIn(16L, 250L))
        else if (showing != null) postInvalidateDelayed(featuredUntil - now + 16L) // reduced motion: one still, then back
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

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        scene?.recycle(); scene = null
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
        const val FEATURE_MS = 3600
    }
}
