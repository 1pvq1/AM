package com.example.androidmaiden.domain.character

import com.example.androidmaiden.domain.model.AvatarGaze
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Additive controls sampled in clip time. A native adapter can consume these without reading any art files. */
data class LayeredMotion(
    val rollDegrees: Float = 0f,
    val nod: Float = 0f,
    val lean: Float = 0f,
    val gaze: AvatarGaze = AvatarGaze.Center,
    val gazeWeight: Float = 0f,
    val closeEyes: Float = 0f,
    val expression: LayeredPose? = null,
    val expressionWeight: Float = 0f,
    val glint: Float = 0f,
    val cupGrip: Float = 0f,
    val cupLift: Float = 0f,
    val cupSettle: Float = 0f
) {
    companion object {
        val Neutral = LayeredMotion()
    }
}

/** Position is frozen during interruption. Re-evaluate the original phase and reduce its travel to zero. */
fun BoundAction?.sampleLayeredMotion(frame: BodyTrack): LayeredMotion {
    val binding = this?.binding as? RendererBinding.Layered ?: return LayeredMotion.Neutral
    if (id != frame.action) return LayeredMotion.Neutral
    val pose = binding.pose
    if (pose == LayeredPose.NEUTRAL || pose.isWave || pose == LayeredPose.SHY) return LayeredMotion.Neutral
    val timing = binding.timing
    val phase = timing.stageAt(frame.positionMs)
    val p = timing.stageProgress(frame.positionMs, phase)
    val envelope = when (phase) {
        MotionStage.ENTER -> smoothStep(p)
        MotionStage.LOOP -> 1f
        MotionStage.EXIT -> 1f - smoothStep(p)
    }
    val strength = (frame.poseWeight * frame.intensity).coerceIn(0f, 1f)
    val w = envelope * strength
    if (w <= 0f) return LayeredMotion.Neutral
    val hold = if (phase == MotionStage.LOOP) p else 0f
    val pulse = ((1.0 - cos(2 * PI * hold)) * 0.5).toFloat()
    val closure = smoothStep((hold - 0.16f) / 0.25f) * (1f - smoothStep((hold - 0.56f) / 0.32f))
    fun face(roll: Float, nod: Float, close: Float = 0f, glint: Float = 0f) = LayeredMotion(
        rollDegrees = roll * w, nod = nod * w, closeEyes = close * w,
        expression = pose, expressionWeight = w, glint = glint * w
    )
    return when (pose) {
        LayeredPose.SMILE -> face(1.25f + pulse * 0.35f, 0.12f * pulse)
        LayeredPose.CURIOUS -> face(-4f * smoothStep(w), -0.17f - pulse * 0.18f)
        LayeredPose.SLEEPY -> face(1.7f, 0.4f + 0.6f * pulse, close = closure)
        LayeredPose.POUT -> face(-1.8f, 0.42f + 0.16f * pulse)
        LayeredPose.SPARKLE -> face(1f, -0.2f, glint = sin(2f * PI * hold).let { (it * it).toFloat() })
        LayeredPose.SURPRISE -> face(-0.8f, -0.4f + pulse * 0.16f)
        LayeredPose.DAYDREAM -> LayeredMotion(
            rollDegrees = (2.2f + pulse * 0.5f) * w, nod = -0.32f * w, lean = 0.64f * w,
            gaze = AvatarGaze(0.84f - pulse * 0.22f, -0.34f - pulse * 0.23f),
            gazeWeight = smoothStep((envelope * 1.5f).coerceAtMost(1f)) * strength
        )
        LayeredPose.HEAD_PAT -> LayeredMotion(
            rollDegrees = (-3.3f - pulse * 0.7f) * w, nod = (0.54f - 0.46f * pulse) * w,
            lean = -0.95f * w, closeEyes = smoothStep((envelope - 0.18f) / 0.72f) * strength
        )
        LayeredPose.INSPECT_TEA -> {
            // The two cuffs stay on the handle and bowl until the vessel is down at the apron.
            val travel = when (phase) {
                MotionStage.ENTER -> p
                MotionStage.LOOP -> 1f
                MotionStage.EXIT -> 1f - p
            } * strength
            val lift = smoothStep((travel - 0.4f) / 0.6f)
            LayeredMotion(
                rollDegrees = (1.4f + 0.7f * pulse) * lift, nod = (0.65f + 0.3f * pulse) * lift,
                lean = -0.35f * lift, gaze = AvatarGaze(-0.06f, 0.91f), gazeWeight = lift,
                cupGrip = (travel / 0.4f).coerceAtMost(1f), cupLift = lift, cupSettle = pulse * lift
            )
        }
        else -> LayeredMotion.Neutral
    }
}
