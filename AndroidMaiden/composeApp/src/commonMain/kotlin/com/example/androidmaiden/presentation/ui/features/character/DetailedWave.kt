package com.example.androidmaiden.presentation.ui.features.character

import androidx.compose.ui.geometry.Offset
import com.example.androidmaiden.domain.character.BodyTrack
import com.example.androidmaiden.domain.character.BoundAction
import com.example.androidmaiden.domain.character.LayeredPose
import com.example.androidmaiden.domain.character.MotionStage
import com.example.androidmaiden.domain.character.RendererBinding
import com.example.androidmaiden.domain.character.smoothStep
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

internal val waveArtElbow = Offset(256f, 360f)
internal val waveArtWrist = Offset(256f, 240f)
internal const val WaveArtForearmLength = 120f

// Anatomical sides. The character faces the viewer.
internal enum class WaveArm(
    val side: Float,
    val shoulder: Offset,
    val elbow: Offset,
    val wrist: Offset
) {
    RIGHT(-1f, Offset(198f, 243f), Offset(181f, 350f), Offset(241f, 475f)),
    LEFT(1f, Offset(350f, 243f), Offset(360f, 350f), Offset(293f, 475f))
}

internal data class WaveMotion(val hands: LayeredPose, val lift: Float, val sweep: Float) {
    fun lifts(arm: WaveArm): Boolean = when (hands) {
        LayeredPose.WAVE -> arm == WaveArm.LEFT
        LayeredPose.WAVE_RIGHT -> arm == WaveArm.RIGHT
        LayeredPose.WAVE_BOTH -> true
        else -> false
    }
}

internal data class WaveArmPose(
    val shoulderAngle: Float,
    val elbow: Offset,
    val forearmAngle: Float,
    val forearmLength: Float,
    val wristAngle: Float,
    val lift: Float
)

internal fun sampleLayeredWave(action: BoundAction?, frame: BodyTrack): WaveMotion? {
    val binding = action?.binding as? RendererBinding.Layered ?: return null
    if (!binding.pose.isWave || action.id != frame.action) return null
    // Interrupts freeze positionMs and use poseWeight to lower the sampled arms.
    val stage = binding.timing.stageAt(frame.positionMs)
    val progress = binding.timing.stageProgress(frame.positionMs, stage)
    val lift = when (stage) {
        MotionStage.ENTER -> smoothStep(progress)
        MotionStage.LOOP -> 1f
        MotionStage.EXIT -> 1f - smoothStep(progress)
    }
    val weight = frame.intensity * frame.poseWeight
    val sweep = if (stage == MotionStage.LOOP) {
        val envelope = sin(PI * progress)
        (sin(4 * PI * progress) * envelope * envelope).toFloat() * weight
    } else 0f
    return WaveMotion(binding.pose, lift * weight, sweep)
}

internal fun WaveMotion.armPose(arm: WaveArm): WaveArmPose {
    val lift = if (lifts(arm)) lift else 0f
    val sweep = if (lifts(arm)) sweep else 0f
    val side = arm.side
    val shoulderAngle = side * (lift * 3.5f + sweep * 1.5f)
    val elbow = arm.rotatedElbow(shoulderAngle)
    val rest = arm.wrist - arm.elbow
    val restAngle = (atan2(rest.x, -rest.y) * (180 / PI)).toFloat()
    val forearmAngle = restAngle + (-side * 347f - restAngle) * lift + side * 5f * sweep
    val reach = if (lift < 0.55f) {
        lerp(rest.getDistance(), 87f, smoothStep(lift / 0.55f))
    } else {
        lerp(87f, 109f, smoothStep((lift - 0.55f) / 0.45f))
    }
    val turn = sin(PI * lift).toFloat()
    val sweepAngle = if (hands == LayeredPose.WAVE_BOTH) 12f else 15f
    val wristAngle = side * (sweepAngle * sweep - 51f * turn * turn)
    return WaveArmPose(shoulderAngle, elbow, forearmAngle, reach, wristAngle, lift)
}

internal fun WaveArm.rotatedElbow(shoulderAngle: Float): Offset {
    val radians = shoulderAngle * (PI / 180)
    val elbowOffset = elbow - shoulder
    return shoulder + Offset(
        (elbowOffset.x * cos(radians) - elbowOffset.y * sin(radians)).toFloat(),
        (elbowOffset.x * sin(radians) + elbowOffset.y * cos(radians)).toFloat()
    )
}

private fun lerp(start: Float, end: Float, fraction: Float): Float = start + (end - start) * fraction
