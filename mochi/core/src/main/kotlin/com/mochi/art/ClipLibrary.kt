package com.mochi.art

import com.mochi.engine.Clips

/**
 * Motion for every clip in the behaviour library, built from the animation principles in spec §10:
 * anticipation → primary → secondary → follow-through → overshoot → settle, with organic easing.
 * Body, face, eyes, limbs, props and effects move on separate channels; nothing shakes the whole
 * character to suggest a small action.
 *
 * Breathing, music and sleep timings follow the Figma timelines (nodes 10:735, 10:1240, 10:1374).
 */
object ClipLibrary {
    /**
     * @param propsAttached props ride on the body (with follow-through lag). False keeps them still
     *        in the world, e.g. the laptop while typing (§10.6) or a puddle on the ground.
     */
    class ClipArt(val id: String, val motion: Motion, val propsAttached: Boolean = true) {
        val keyMoment: Float get() = motion.keyMoment
    }

    private fun clip(id: String, attached: Boolean = true, block: MotionBuilder.() -> Unit): ClipArt {
        val loop = Clips.spec(id).loop
        return ClipArt(id, motion(loop, block), attached)
    }

    /** Gentle breathing, ground fixed (Figma idle: 2.4 s, sx 1.015, sy 1.035). */
    private fun MotionBuilder.breathe(sx: Float = 1.015f, sy: Float = 1.035f, faceLag: Float = -0.6f) {
        ch(Ch.SX, 0f to 1f, 0.5f to sx, 1f to 1f)
        ch(Ch.SY, 0f to 1f, 0.5f to sy, 1f to 1f)
        // Secondary: the face settles a beat after the body.
        ch(Ch.FACE_DY, 0f to 0f, 0.6f to faceLag, 1f to 0f)
    }

    /** Effects (notes, Z's, sparkles) drift upward and fade in and out once per loop. */
    private fun MotionBuilder.drift(rise: Float = -6f) {
        ch(Ch.FX_RISE, 0f to 0f, 0.5f to rise, 1f to 0f)
        ch(Ch.FX, 0f to 0.75f, 0.5f to 1f, 1f to 0.75f)
    }

    private fun alt(n: Int, t0: Float, step: Float, a: Float, b: Float): Array<Pair<Float, Float>> =
        Array(n) { i -> (t0 + i * step) to if (i % 2 == 0) a else b }

    private val clips: Map<String, ClipArt> = listOf(
        // ---- idle ----------------------------------------------------------------------------
        clip("idle_breathe") { breathe(); drift(-3f) },
        clip("walk") {
            // Eight soft steps out along the platform and back, each a small lift and squash.
            ch(Ch.DX, 0f to 0f, 0.45f to -34f, 0.55f to -34f, 1f to 0f)
            at(Ch.DY, 0f, 0f); at(Ch.SY, 0f, 1f); at(Ch.ROT, 0f, 0f)
            for (i in 0 until 8) {
                val a = 0.02f + i * 0.12f
                if (a + 0.1f > 0.99f) break
                at(Ch.DY, a + 0.05f, -3f, Ease.OUT); at(Ch.DY, a + 0.1f, 0f, Ease.IN)
                at(Ch.SY, a + 0.05f, 1.03f, Ease.OUT); at(Ch.SY, a + 0.1f, 0.97f, Ease.IN)
                at(Ch.ROT, a + 0.05f, if (i % 2 == 0) -2.5f else 2.5f)
            }
            at(Ch.DY, 1f, 0f); at(Ch.SY, 1f, 1f); at(Ch.ROT, 1f, 0f)
            ch(Ch.LOOK, 0f to 0f, 0.1f to -2.5f, 0.45f to -2.5f, 0.55f to 2.5f, 0.9f to 2.5f, 1f to 0f)
            keyMoment = 0.3f
        },
        clip("hop") { jump(0.05f, 0.95f, 14f, 0.7f); keyMoment = 0.5f },
        clip("explore") {
            ch(Ch.DX, 0f to 0f, 0.3f to 22f, 0.7f to 22f, 1f to 0f)
            ch(Ch.LOOK, 0f to 0f, 0.35f to 3f, 0.5f to -3f, 0.65f to 3f, 1f to 0f)
            ch(Ch.ROT, 0f to 0f, 0.4f to 3f, 0.55f to -2f, 0.7f to 0f, 1f to 0f)
            ch(Ch.SY, 0f to 1f, 0.15f to 1.03f, 0.3f to 0.98f, 0.45f to 1f, 0.85f to 1.02f, 1f to 1f)
            keyMoment = 0.5f
        },
        clip("curious_look") {
            ch(Ch.ROT, 0f to 0f, 0.2f to -1f, 0.4f to 6f, 0.75f to 6f, 1f to 0f)
            ch(Ch.LOOK, 0f to 0f, 0.4f to 3f, 0.75f to 3f, 1f to 0f)
            ch(Ch.SY, 0f to 1f, 0.2f to 0.96f, 0.4f to 1.04f, 0.55f to 1f, 1f to 1f)
            keyMoment = 0.6f
        },
        clip("surprised") {
            keys(Ch.SY, K(0f, 1f), K(0.12f, 0.9f), K(0.3f, 1.12f, Ease.OUT), K(0.55f, 0.98f), K(1f, 1f))
            keys(Ch.SX, K(0f, 1f), K(0.12f, 1.08f), K(0.3f, 0.92f, Ease.OUT), K(0.55f, 1.01f), K(1f, 1f))
            ch(Ch.DY, 0f to 0f, 0.3f to -6f, 0.55f to 0f, 1f to 0f)
            ch(Ch.EYE, 0f to 1f, 0.3f to 1.2f, 0.8f to 1.1f, 1f to 1f)
            keyMoment = 0.4f
        },
        clip("playful_annoyance") {
            // A puff: inhale (widen), hold, then a little huff sideways.
            ch(Ch.SX, 0f to 1f, 0.3f to 1.1f, 0.6f to 1.1f, 0.75f to 0.97f, 1f to 1f)
            ch(Ch.SY, 0f to 1f, 0.3f to 0.93f, 0.6f to 0.93f, 0.75f to 1.03f, 1f to 1f)
            ch(Ch.ROT, 0f to 0f, 0.6f to 0f, 0.7f to -4f, 0.85f to 2f, 1f to 0f)
            keyMoment = 0.45f
        },
        clip("sad_to_happy") { jump(0.35f, 0.95f, 8f, 0.5f); ch(Ch.EYE, 0f to 0.9f, 0.3f to 1f, 1f to 1f); keyMoment = 0.6f },
        clip("relax") { breathe(1.02f, 1.025f, -0.4f); ch(Ch.ROT, 0f to 0f, 0.5f to 1.5f, 1f to 0f) },
        clip("breathe_slow") { breathe(1.025f, 1.045f, -0.3f) },
        clip("milestone") { jump(0.05f, 0.7f, 18f); drift(-8f); ch(Ch.ROT, 0f to 0f, 0.75f to 0f, 0.85f to 4f, 1f to 0f); keyMoment = 0.4f },
        clip("missing_glance") {
            ch(Ch.LOOK, 0f to 0f, 0.3f to -3f, 0.7f to -3f, 1f to 0f)
            ch(Ch.SY, 0f to 1f, 0.3f to 0.97f, 0.7f to 0.97f, 1f to 1f)
            keyMoment = 0.5f
        },

        // ---- morning -------------------------------------------------------------------------
        clip("wake_up") {
            // Sleep to wake: squashed and drowsy, then a long stretch with both arms, then settle.
            ch(Ch.SY, 0f to 0.88f, 0.25f to 0.86f, 0.55f to 1.13f, 0.75f to 0.97f, 1f to 1f)
            ch(Ch.SX, 0f to 1.1f, 0.25f to 1.12f, 0.55f to 0.9f, 0.75f to 1.02f, 1f to 1f)
            // The pose has the arms raised; start lowered (left arm counter-clockwise, right clockwise).
            ch(Ch.ARM_L, 0f to -40f, 0.3f to -35f, 0.55f to 6f, 0.75f to -4f, 1f to 0f)
            ch(Ch.ARM_R, 0f to 40f, 0.3f to 35f, 0.55f to -6f, 0.75f to 4f, 1f to 0f)
            ch(Ch.EYE, 0f to 0.2f, 0.45f to 0.6f, 0.6f to 1f, 1f to 1f)
            ch(Ch.FX, 0f to 0f, 0.55f to 0f, 0.65f to 1f, 1f to 1f)
            keyMoment = 0.6f
        },
        clip("stretch") {
            ch(Ch.SY, 0f to 1f, 0.15f to 0.93f, 0.45f to 1.12f, 0.7f to 0.98f, 1f to 1f)
            ch(Ch.SX, 0f to 1f, 0.15f to 1.06f, 0.45f to 0.91f, 0.7f to 1.01f, 1f to 1f)
            ch(Ch.ARM_L, 0f to -20f, 0.15f to -26f, 0.45f to 8f, 0.7f to -3f, 1f to 0f)
            ch(Ch.ARM_R, 0f to 20f, 0.15f to 26f, 0.45f to -8f, 0.7f to 3f, 1f to 0f)
            keyMoment = 0.45f
        },
        clip("coffee_sip") {
            // §10.2: hold, raise the cup to the mouth, close eyes, sip, steam rises, lower, satisfied.
            ch(Ch.PROP_DX, 0f to 0f, 0.12f to 0f, 0.34f to -36f, 0.66f to -36f, 0.82f to 0f, 1f to 0f)
            ch(Ch.PROP_DY, 0f to 0f, 0.12f to 2f, 0.34f to -9f, 0.66f to -9f, 0.82f to 0f, 1f to 0f)
            ch(Ch.PROP_ROT, 0f to 0f, 0.34f to -10f, 0.45f to -24f, 0.6f to -24f, 0.7f to -8f, 0.82f to 0f, 1f to 0f)
            ch(Ch.ARM_R, 0f to 0f, 0.12f to 4f, 0.34f to -32f, 0.66f to -32f, 0.82f to 3f, 1f to 0f)
            ch(Ch.EYE, 0f to 1f, 0.3f to 1f, 0.38f to 0.08f, 0.68f to 0.08f, 0.76f to 1f, 1f to 1f)
            ch(Ch.SY, 0f to 1f, 0.45f to 1.02f, 0.5f to 0.995f, 0.55f to 1.02f, 0.6f to 1f, 0.84f to 0.97f, 0.92f to 1.02f, 1f to 1f)
            ch(Ch.FX_RISE, 0f to 0f, 0.4f to -4f, 0.75f to -12f, 1f to 0f)
            ch(Ch.FX, 0f to 1f, 0.4f to 1f, 0.75f to 0.2f, 0.9f to 0.6f, 1f to 1f)
            ch(Ch.MOUTH, 0f to 1f, 0.82f to 1f, 0.9f to 1.25f, 1f to 1f)
            keyMoment = 0.5f
        },
        clip("yawn") {
            ch(Ch.SY, 0f to 1f, 0.2f to 0.96f, 0.5f to 1.1f, 0.75f to 1.1f, 0.9f to 0.98f, 1f to 1f)
            ch(Ch.SX, 0f to 1f, 0.2f to 1.03f, 0.5f to 0.94f, 0.75f to 0.94f, 0.9f to 1.01f, 1f to 1f)
            ch(Ch.MOUTH, 0f to 0.4f, 0.2f to 0.5f, 0.5f to 1.3f, 0.75f to 1.25f, 0.9f to 0.5f, 1f to 0.4f)
            ch(Ch.ARM_L, 0f to 0f, 0.45f to -18f, 0.8f to -14f, 1f to 0f)
            keyMoment = 0.6f
        },
        clip("brush_teeth") {
            ch(Ch.PROP_DX, 0f to 0f, 0.1f to 0f, *alt(10, 0.15f, 0.07f, -4f, 4f), 0.9f to 0f, 1f to 0f)
            ch(Ch.ARM_R, 0f to 0f, 0.1f to 0f, *alt(10, 0.15f, 0.07f, -6f, 4f), 0.9f to 0f, 1f to 0f)
            ch(Ch.SX, 0f to 1f, 0.5f to 1.01f, 1f to 1f)
            ch(Ch.LOOK, 0f to 0f, 0.3f to 1.5f, 0.8f to 1.5f, 1f to 0f)
            keyMoment = 0.4f
        },
        clip("breakfast", attached = false) {
            ch(Ch.ROT, 0f to 0f, 0.2f to 5f, 0.35f to 4f, 0.5f to 5f, 0.65f to 4f, 0.85f to 0f, 1f to 0f)
            ch(Ch.ARM_R, 0f to 0f, 0.2f to 8f, 0.35f to -12f, 0.5f to 8f, 0.65f to -12f, 0.85f to 0f, 1f to 0f)
            ch(Ch.SY, 0f to 1f, 0.3f to 0.98f, 0.4f to 1.02f, 0.55f to 0.98f, 0.7f to 1.02f, 1f to 1f)
            ch(Ch.MOUTH, 0f to 1f, 0.3f to 0.6f, 0.4f to 1.1f, 0.55f to 0.6f, 0.7f to 1.1f, 1f to 1f)
            keyMoment = 0.45f
        },
        clip("water_plants") {
            ch(Ch.PROP_ROT, 0f to 0f, 0.2f to 6f, 0.3f to -14f, 0.7f to -14f, 0.85f to 2f, 1f to 0f)
            ch(Ch.FX, 0f to 0f, 0.3f to 0f, 0.38f to 1f, 0.7f to 1f, 0.78f to 0f, 1f to 0f)
            ch(Ch.FX_RISE, 0f to 0f, 0.3f to 0f, 0.7f to 10f, 1f to 0f)
            ch(Ch.ROT, 0f to 0f, 0.3f to 2f, 0.7f to 2f, 1f to 0f)
            keyMoment = 0.5f
        },

        // ---- coding --------------------------------------------------------------------------
        clip("open_laptop", attached = false) {
            ch(Ch.PROP_SCALE, 0f to 0.2f, 0.6f to 1.04f, 0.8f to 0.98f, 1f to 1f)
            ch(Ch.PROP_DY, 0f to 12f, 0.6f to -1f, 1f to 0f)
            ch(Ch.HAND_L, 0f to 8f, 0.5f to 8f, 0.85f to -1f, 1f to 0f)
            ch(Ch.HAND_R, 0f to 8f, 0.55f to 8f, 0.9f to -1f, 1f to 0f)
            keyMoment = 0.9f
        },
        clip("typing", attached = false) {
            // §10.6: the laptop stays still; only the hands type, with tiny body breathing.
            ch(Ch.HAND_L, 0f to 0f, 0.125f to -3f, 0.25f to 0f, 0.5f to 0f, 0.625f to -3f, 0.75f to 0f, 1f to 0f)
            ch(Ch.HAND_R, 0f to 0f, 0.25f to 0f, 0.375f to -3f, 0.5f to 0f, 0.875f to -3f, 1f to 0f)
            ch(Ch.SY, 0f to 1f, 0.5f to 1.008f, 1f to 1f)
            ch(Ch.LOOK, 0f to 0f, 0.5f to 0.8f, 1f to 0f)
            keyMoment = 0.125f
        },
        clip("reading_docs") {
            breathe(1.01f, 1.02f, -0.5f)
            ch(Ch.LOOK, 0f to -2f, 0.45f to 2f, 0.5f to -2f, 0.95f to 2f, 1f to -2f)
            ch(Ch.PROP_ROT, 0f to 0f, 0.5f to 1.5f, 1f to 0f)
        },
        clip("thinking") {
            breathe(1.01f, 1.02f, -0.4f)
            ch(Ch.ROT, 0f to 0f, 0.5f to -2f, 1f to 0f)
            ch(Ch.LOOK, 0f to 1.5f, 0.5f to 2.5f, 1f to 1.5f)
            drift(-5f)
        },
        clip("debugging", attached = false) {
            ch(Ch.HAND_L, 0f to 0f, 0.1f to -3f, 0.2f to 0f, 0.6f to 0f, 0.7f to -3f, 0.8f to 0f, 1f to 0f)
            ch(Ch.HAND_R, 0f to 0f, 0.3f to 0f, 0.4f to -3f, 0.5f to 0f, 1f to 0f)
            ch(Ch.LOOK, 0f to 0f, 0.45f to -1.5f, 0.55f to 1.5f, 1f to 0f)
            ch(Ch.SY, 0f to 1f, 0.5f to 1.01f, 1f to 1f)
            drift(-2f)
        },
        clip("task_error", attached = false) {
            // A small flinch: compress, lean back, then recover.
            ch(Ch.SY, 0f to 1f, 0.15f to 0.92f, 0.3f to 1.05f, 0.5f to 1f, 1f to 1f)
            ch(Ch.SX, 0f to 1f, 0.15f to 1.06f, 0.3f to 0.97f, 0.5f to 1f, 1f to 1f)
            ch(Ch.ROT, 0f to 0f, 0.3f to -3f, 0.6f to -1f, 1f to 0f)
            ch(Ch.FX, 0f to 0f, 0.15f to 0f, 0.25f to 1f, 0.85f to 1f, 1f to 0f)
            keyMoment = 0.4f
        },
        clip("limit_warning") {
            ch(Ch.SY, 0f to 1f, 0.2f to 0.97f, 0.4f to 1.02f, 1f to 1f)
            ch(Ch.LOOK, 0f to 0f, 0.3f to 2f, 0.7f to 2f, 1f to 0f)
            ch(Ch.FX, 0f to 0f, 0.2f to 1f, 0.85f to 1f, 1f to 0.6f)
            ch(Ch.FX_RISE, 0f to 4f, 0.3f to -2f, 0.4f to 0f, 1f to 0f)
            keyMoment = 0.5f
        },
        clip("quota_reset") { jump(0.05f, 0.75f, 16f); drift(-8f); ch(Ch.EYE, 0f to 1f, 0.5f to 1.1f, 1f to 1f); keyMoment = 0.4f },
        clip("close_laptop", attached = false) {
            ch(Ch.PROP_SCALE, 0f to 1f, 0.2f to 1.02f, 1f to 0.2f)
            ch(Ch.PROP_DY, 0f to 0f, 1f to 12f)
            ch(Ch.HAND_L, 0f to 0f, 0.5f to 8f, 1f to 8f)
            ch(Ch.HAND_R, 0f to 0f, 0.4f to 8f, 1f to 8f)
            ch(Ch.SY, 0f to 1f, 0.6f to 0.97f, 1f to 1f)
            keyMoment = 0.1f
        },

        // ---- interaction ---------------------------------------------------------------------
        clip("tap_react") {
            keys(Ch.SX, K(0f, 1f), K(0.15f, 1.1f), K(0.4f, 0.95f, Ease.OUT), K(0.7f, 1.01f), K(1f, 1f))
            keys(Ch.SY, K(0f, 1f), K(0.15f, 0.9f), K(0.4f, 1.07f, Ease.OUT), K(0.7f, 0.99f), K(1f, 1f))
            ch(Ch.DY, 0f to 0f, 0.15f to 0f, 0.4f to -8f, 0.7f to 0f, 1f to 0f)
            ch(Ch.FX, 0f to 0f, 0.2f to 0f, 0.35f to 1f, 0.85f to 1f, 1f to 0f)
            ch(Ch.EYE, 0f to 1f, 0.15f to 0.6f, 0.4f to 1.15f, 1f to 1f)
            keyMoment = 0.4f
        },
        clip("happy_bounce") {
            jump(0.0f, 0.55f, 14f); jump(0.55f, 1f, 7f, 0.6f)
            drift(-6f)
            keyMoment = 0.27f
        },
        clip("wave") {
            // §10.7: the arm moves independently with anticipation and follow-through; the body barely sways.
            keys(Ch.ARM_R, K(0f, 0f), K(0.1f, 10f), K(0.25f, -18f, Ease.OUT), K(0.38f, 12f), K(0.51f, -18f),
                K(0.64f, 12f), K(0.77f, -14f), K(0.88f, 4f), K(1f, 0f))
            ch(Ch.ROT, 0f to 0f, 0.25f to -1.5f, 0.5f to 1.5f, 0.75f to -1.5f, 1f to 0f)
            ch(Ch.FX, 0f to 0f, 0.2f to 1f, 0.85f to 1f, 1f to 0f)
            ch(Ch.SY, 0f to 1f, 0.1f to 0.98f, 0.25f to 1.02f, 0.9f to 1f, 1f to 1f)
            keyMoment = 0.25f
        },
        clip("hug") {
            // Arms wrap in, Mochi squeezes, holds, then releases with a happy settle.
            keys(Ch.ARM_L, K(0f, 25f), K(0.25f, -4f, Ease.OUT), K(0.75f, -4f), K(0.9f, 6f), K(1f, 0f))
            keys(Ch.ARM_R, K(0f, -25f), K(0.25f, 4f, Ease.OUT), K(0.75f, 4f), K(0.9f, -6f), K(1f, 0f))
            ch(Ch.SX, 0f to 1f, 0.25f to 0.95f, 0.4f to 0.94f, 0.75f to 0.95f, 0.88f to 1.03f, 1f to 1f)
            ch(Ch.SY, 0f to 1f, 0.25f to 1.04f, 0.4f to 1.05f, 0.75f to 1.04f, 0.88f to 0.97f, 1f to 1f)
            ch(Ch.FX_RISE, 0f to 0f, 0.5f to -6f, 1f to -8f)
            ch(Ch.FX, 0f to 0f, 0.3f to 1f, 0.9f to 1f, 1f to 0.3f)
            keyMoment = 0.5f
        },
        clip("peekaboo") {
            // Hide behind the card, then peek out.
            ch(Ch.DX, 0f to 0f, 0.25f to 26f, 0.5f to 26f, 0.7f to 0f, 1f to 0f)
            ch(Ch.ROT, 0f to 0f, 0.25f to 4f, 0.5f to 4f, 0.65f to -8f, 0.85f to -6f, 1f to 0f)
            ch(Ch.EYE, 0f to 1f, 0.6f to 1f, 0.7f to 1.2f, 1f to 1f)
            keyMoment = 0.75f
        },
        clip("tickled") {
            ch(Ch.SX, 0f to 1f, *alt(8, 0.1f, 0.1f, 1.07f, 0.95f), 1f to 1f)
            ch(Ch.SY, 0f to 1f, *alt(8, 0.1f, 0.1f, 0.94f, 1.05f), 1f to 1f)
            ch(Ch.ROT, 0f to 0f, *alt(8, 0.1f, 0.1f, -3f, 3f), 1f to 0f)
            ch(Ch.ARM_L, 0f to 0f, 0.3f to -10f, 0.5f to 6f, 0.7f to -10f, 1f to 0f)
            ch(Ch.ARM_R, 0f to 0f, 0.3f to 10f, 0.5f to -6f, 0.7f to 10f, 1f to 0f)
            drift(-3f)
            keyMoment = 0.3f
        },
        clip("welcome_back") {
            jump(0f, 0.35f, 10f, 0.7f)
            keys(Ch.ARM_R, K(0f, 0f), K(0.35f, 8f), K(0.48f, -20f, Ease.OUT), K(0.6f, 12f), K(0.72f, -18f),
                K(0.84f, 10f), K(0.93f, -3f), K(1f, 0f))
            ch(Ch.FX, 0f to 0f, 0.4f to 1f, 0.9f to 1f, 1f to 0f)
            keyMoment = 0.48f
        },

        // ---- music ---------------------------------------------------------------------------
        clip("headphones_on") {
            ch(Ch.PROP_DY, 0f to -34f, 0.55f to 2f, 0.7f to -1f, 1f to 0f)
            ch(Ch.PROP_SCALE, 0f to 1.08f, 0.55f to 0.98f, 1f to 1f)
            ch(Ch.SY, 0f to 1f, 0.5f to 1f, 0.6f to 0.94f, 0.8f to 1.03f, 1f to 1f)
            ch(Ch.SX, 0f to 1f, 0.5f to 1f, 0.6f to 1.05f, 0.8f to 0.98f, 1f to 1f)
            ch(Ch.FX, 0f to 0f, 0.6f to 0f, 1f to 1f)
            keyMoment = 0.9f
        },
        clip("groove") {
            // Figma "Headphone groove" timeline (1.6 s): side-to-side sway with squash, never a spin.
            val ts = floatArrayOf(0f, 0.125f, 0.25f, 0.375f, 0.5f, 0.625f, 0.75f, 0.875f, 1f)
            fun set(c: Ch, vararg v: Float) = ch(c, *Array(ts.size) { ts[it] to v[it] })
            set(Ch.ROT, 0f, -7f, -4f, -1f, 0f, 7f, 4f, 1f, 0f)
            set(Ch.SX, 1f, 0.97f, 1.06f, 0.98f, 1f, 0.97f, 1.06f, 0.98f, 1f)
            set(Ch.SY, 1f, 1.04f, 0.94f, 1.04f, 1f, 1.04f, 0.94f, 1.04f, 1f)
            set(Ch.DX, 0f, -3f, -5f, -2f, 0f, 3f, 5f, 2f, 0f)
            set(Ch.DY, 0f, -6f, 0f, -5f, 0f, -6f, 0f, -5f, 0f)
            set(Ch.FACE_DX, 0f, -0.5f, -1f, -0.6f, 0f, 0.5f, 1f, 0.6f, 0f)
            drift(-5f)
            keyMoment = 0.125f
        },
        clip("head_bob") {
            ch(Ch.SY, 0f to 1f, 0.25f to 0.95f, 0.5f to 1.02f, 0.75f to 0.95f, 1f to 1f)
            ch(Ch.SX, 0f to 1f, 0.25f to 1.04f, 0.5f to 0.99f, 0.75f to 1.04f, 1f to 1f)
            ch(Ch.FACE_DY, 0f to 0f, 0.25f to 1.5f, 0.5f to 0f, 0.75f to 1.5f, 1f to 0f)
            drift(-4f)
            keyMoment = 0.25f
        },
        clip("air_guitar") {
            ch(Ch.ROT, 0f to 0f, 0.25f to -3f, 0.5f to 0f, 0.75f to 3f, 1f to 0f)
            ch(Ch.PROP_ROT, 0f to 0f, 0.25f to 4f, 0.5f to 0f, 0.75f to -4f, 1f to 0f)
            ch(Ch.HAND_R, 0f to 0f, *alt(7, 0.125f, 0.125f, -4f, 2f), 1f to 0f)
            ch(Ch.SY, 0f to 1f, 0.25f to 1.04f, 0.5f to 0.96f, 0.75f to 1.04f, 1f to 1f)
            ch(Ch.SX, 0f to 1f, 0.25f to 0.97f, 0.5f to 1.03f, 0.75f to 0.97f, 1f to 1f)
            keyMoment = 0.25f
        },
        clip("singing") {
            ch(Ch.MOUTH, 0f to 1f, 0.25f to 0.7f, 0.5f to 1.15f, 0.75f to 0.75f, 1f to 1f)
            ch(Ch.ROT, 0f to 0f, 0.5f to 3f, 1f to 0f)
            ch(Ch.SY, 0f to 1f, 0.25f to 1.03f, 0.5f to 0.98f, 0.75f to 1.03f, 1f to 1f)
            drift(-8f)
            keyMoment = 0.5f
        },
        clip("dance_spin") {
            // A turn shown as a squash through profile, not a mechanical rotation.
            ch(Ch.SX, 0f to 1f, 0.15f to 1.1f, 0.3f to 0.86f, 0.45f to 1.08f, 0.6f to 0.87f, 0.78f to 1.05f, 0.9f to 0.98f, 1f to 1f)
            ch(Ch.SY, 0f to 1f, 0.15f to 0.9f, 0.3f to 1.1f, 0.45f to 0.95f, 0.6f to 1.1f, 0.78f to 0.96f, 0.9f to 1.02f, 1f to 1f)
            ch(Ch.DY, 0f to 0f, 0.3f to -10f, 0.45f to 0f, 0.6f to -10f, 0.78f to 0f, 1f to 0f)
            ch(Ch.LOOK, 0f to 0f, 0.3f to -3f, 0.45f to 3f, 0.6f to -3f, 0.78f to 3f, 1f to 0f)
            ch(Ch.FACE_DX, 0f to 0f, 0.3f to -4f, 0.45f to 4f, 0.6f to -4f, 0.78f to 2f, 1f to 0f)
            drift(-6f)
            keyMoment = 0.45f
        },
        clip("chill_beats") {
            ch(Ch.ROT, 0f to 0f, 0.25f to -3f, 0.5f to 0f, 0.75f to 3f, 1f to 0f)
            ch(Ch.SY, 0f to 1f, 0.25f to 1.02f, 0.5f to 0.98f, 0.75f to 1.02f, 1f to 1f)
            ch(Ch.DX, 0f to 0f, 0.25f to -2f, 0.5f to 0f, 0.75f to 2f, 1f to 0f)
            drift(-5f)
            keyMoment = 0.25f
        },
        clip("headphones_off") {
            ch(Ch.PROP_DY, 0f to 0f, 0.2f to 2f, 0.7f to -34f, 1f to -34f)
            ch(Ch.PROP_SCALE, 0f to 1f, 0.7f to 1.08f, 1f to 1.08f)
            ch(Ch.FX, 0f to 1f, 0.3f to 0f, 1f to 0f)
            ch(Ch.SY, 0f to 1f, 0.6f to 1.03f, 0.8f to 0.98f, 1f to 1f)
            keyMoment = 0.1f
        },

        // ---- rest ----------------------------------------------------------------------------
        clip("night_sleep") {
            // Figma "Night sleep" timeline (3.2 s): slow breathing; the nightcap rides along; Z's drift up.
            ch(Ch.SX, 0f to 1f, 0.5f to 1.025f, 1f to 1f)
            ch(Ch.SY, 0f to 1f, 0.5f to 1.045f, 1f to 1f)
            ch(Ch.FACE_DY, 0f to 0f, 0.55f to -0.8f, 1f to 0f)
            drift(-9f)
        },
        clip("blanket_nap", attached = false) {
            ch(Ch.SX, 0f to 1f, 0.5f to 1.02f, 1f to 1f)
            ch(Ch.SY, 0f to 1f, 0.5f to 1.04f, 1f to 1f)
            drift(-8f)
        },
        clip("power_nap", attached = false) {
            ch(Ch.SX, 0f to 1f, 0.5f to 1.02f, 1f to 1f)
            ch(Ch.SY, 0f to 1f, 0.5f to 1.035f, 1f to 1f)
            ch(Ch.ROT, 0f to 0f, 0.5f to 1f, 1f to 0f)
            drift(-8f)
        },
        clip("late_coffee") {
            ch(Ch.PROP_DX, 0f to 0f, 0.2f to -24f, 0.6f to -24f, 0.8f to 0f, 1f to 0f)
            ch(Ch.PROP_DY, 0f to 0f, 0.2f to -8f, 0.6f to -8f, 0.8f to 0f, 1f to 0f)
            ch(Ch.PROP_ROT, 0f to 0f, 0.3f to -20f, 0.55f to -20f, 0.8f to 0f, 1f to 0f)
            ch(Ch.ARM_R, 0f to 0f, 0.2f to -25f, 0.6f to -25f, 0.8f to 0f, 1f to 0f)
            ch(Ch.SY, 0f to 1f, 0.7f to 1f, 0.85f to 1.04f, 1f to 1f)
            ch(Ch.FX_RISE, 0f to 0f, 0.5f to -10f, 1f to 0f)
            keyMoment = 0.4f
        },
        clip("stargazing") {
            breathe(1.015f, 1.03f, -0.4f)
            ch(Ch.LOOK, 0f to 1f, 0.5f to 2.5f, 1f to 1f)
            ch(Ch.FX, 0f to 0.6f, 0.25f to 1f, 0.5f to 0.7f, 0.75f to 1f, 1f to 0.6f)
        },
        clip("weekend_reading") {
            breathe(1.01f, 1.025f, -0.5f)
            ch(Ch.LOOK, 0f to -2f, 0.45f to 2f, 0.5f to -2f, 0.95f to 2f, 1f to -2f)
        },

        // ---- weather -------------------------------------------------------------------------
        clip("umbrella_open") {
            ch(Ch.PROP_SCALE, 0f to 0.35f, 0.5f to 1.08f, 0.75f to 0.97f, 1f to 1f)
            ch(Ch.SY, 0f to 1f, 0.15f to 0.95f, 0.5f to 1.03f, 1f to 1f)
            ch(Ch.FX, 0f to 0f, 0.5f to 0f, 1f to 1f)
            keyMoment = 0.8f
        },
        clip("umbrella_walk") {
            ch(Ch.DX, 0f to 0f, 0.25f to -6f, 0.5f to 0f, 0.75f to 6f, 1f to 0f)
            ch(Ch.DY, 0f to 0f, *alt(7, 0.125f, 0.125f, -2f, 0f), 1f to 0f)
            ch(Ch.ROT, 0f to 0f, 0.25f to -2f, 0.5f to 0f, 0.75f to 2f, 1f to 0f)
            ch(Ch.PROP_ROT, 0f to 0f, 0.25f to 3f, 0.5f to 0f, 0.75f to -3f, 1f to 0f)
            ch(Ch.FX_RISE, 0f to 0f, 0.5f to 6f, 1f to 0f)
        },
        clip("puddle_jump", attached = false) {
            jump(0.05f, 0.75f, 18f)
            ch(Ch.FX, 0f to 0f, 0.55f to 0f, 0.62f to 1f, 0.9f to 1f, 1f to 0f)
            ch(Ch.FX_RISE, 0f to 4f, 0.62f to 0f, 0.9f to -6f, 1f to -6f)
            keyMoment = 0.45f
        },
        clip("windy_scarf") {
            ch(Ch.PROP_ROT, 0f to 0f, 0.25f to 3f, 0.5f to -1f, 0.75f to 4f, 1f to 0f)
            ch(Ch.PROP_DX, 0f to 0f, 0.25f to 2f, 0.5f to 0f, 0.75f to 3f, 1f to 0f)
            ch(Ch.ROT, 0f to 0f, 0.5f to -1.5f, 1f to 0f)
            ch(Ch.SX, 0f to 1f, 0.5f to 0.99f, 1f to 1f)
            ch(Ch.FX_RISE, 0f to 0f, 0.5f to -4f, 1f to 0f)
        },
        clip("wind_react") {
            ch(Ch.ROT, 0f to 0f, 0.2f to 2f, 0.45f to -6f, 0.7f to -2f, 1f to 0f)
            ch(Ch.SX, 0f to 1f, 0.45f to 1.05f, 0.8f to 0.99f, 1f to 1f)
            ch(Ch.SY, 0f to 1f, 0.45f to 0.96f, 0.8f to 1.01f, 1f to 1f)
            ch(Ch.PROP_ROT, 0f to 0f, 0.45f to 8f, 0.7f to 2f, 1f to 0f)
            ch(Ch.EYE, 0f to 1f, 0.35f to 0.3f, 0.7f to 0.3f, 1f to 1f)
            keyMoment = 0.45f
        },
        clip("sunbathing") {
            breathe(1.015f, 1.025f, -0.3f)
            ch(Ch.FX, 0f to 0.85f, 0.5f to 1f, 1f to 0.85f)
        },

        // ---- celebration ---------------------------------------------------------------------
        clip("coke_sip") {
            ch(Ch.PROP_DX, 0f to 0f, 0.15f to 0f, 0.35f to -50f, 0.65f to -50f, 0.82f to 0f, 1f to 0f)
            ch(Ch.PROP_DY, 0f to 0f, 0.15f to 2f, 0.35f to 22f, 0.65f to 22f, 0.82f to 0f, 1f to 0f)
            ch(Ch.PROP_ROT, 0f to 0f, 0.35f to -30f, 0.65f to -30f, 0.82f to 0f, 1f to 0f)
            ch(Ch.ARM_R, 0f to 0f, 0.15f to 6f, 0.35f to -45f, 0.65f to -45f, 0.82f to 3f, 1f to 0f)
            ch(Ch.EYE, 0f to 1f, 0.33f to 1f, 0.4f to 0.08f, 0.62f to 0.08f, 0.7f to 1f, 1f to 1f)
            ch(Ch.FX, 0f to 1f, 0.3f to 0f, 0.82f to 0f, 0.9f to 1f, 1f to 1f)
            ch(Ch.SY, 0f to 1f, 0.82f to 1f, 0.88f to 0.95f, 0.95f to 1.04f, 1f to 1f)
            keyMoment = 0.9f
        },
        clip("coke_raise") {
            ch(Ch.ARM_R, 0f to 0f, 0.15f to 8f, 0.4f to -14f, 0.75f to -14f, 0.9f to 2f, 1f to 0f)
            ch(Ch.PROP_DY, 0f to 0f, 0.15f to 3f, 0.4f to -12f, 0.75f to -12f, 0.9f to 1f, 1f to 0f)
            ch(Ch.PROP_DX, 0f to 0f, 0.4f to 4f, 0.75f to 4f, 1f to 0f)
            ch(Ch.SY, 0f to 1f, 0.15f to 0.95f, 0.4f to 1.05f, 0.6f to 1f, 1f to 1f)
            drift(-6f)
            keyMoment = 0.5f
        },
        clip("happy_jump") { jump(0.05f, 0.95f, 20f); drift(-6f); keyMoment = 0.5f },
        clip("confetti") {
            jump(0f, 0.5f, 16f)
            ch(Ch.ARM_L, 0f to 0f, 0.15f to 10f, 0.4f to -12f, 0.6f to 4f, 1f to 0f)
            ch(Ch.ARM_R, 0f to 0f, 0.15f to -10f, 0.4f to 12f, 0.6f to -4f, 1f to 0f)
            ch(Ch.FX_RISE, 0f to 10f, 0.4f to -6f, 1f to 4f)
            ch(Ch.FX, 0f to 0f, 0.3f to 1f, 0.85f to 1f, 1f to 0.4f)
            keyMoment = 0.35f
        },
    ).associateBy { it.id }

    init {
        val missing = Clips.all.keys - clips.keys
        val extra = clips.keys - Clips.all.keys
        require(missing.isEmpty() && extra.isEmpty()) { "Clip art out of sync: missing=$missing extra=$extra" }
    }

    fun art(id: String): ClipArt = clips[id] ?: error("No clip art for '$id'")

    val ids: Set<String> get() = clips.keys
}
