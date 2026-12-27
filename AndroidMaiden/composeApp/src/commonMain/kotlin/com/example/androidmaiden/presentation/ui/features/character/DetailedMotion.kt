package com.example.androidmaiden.presentation.ui.features.character

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.drawscope.DrawTransform
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.example.androidmaiden.domain.character.LayeredMotion
import com.example.androidmaiden.domain.character.LayeredPose
import com.example.androidmaiden.domain.character.smoothStep
import kotlin.math.PI
import kotlin.math.atan2

/** Each source rectangle in the packed 512² texture maps back to its registered 512 × 1024 stage. */
internal enum class MotionTile(x: Int, y: Int, left: Int, top: Int, width: Int, height: Int) {
    GRIP_BACK(0, 0, 186, 250, 168, 104),
    PORCELAIN(170, 0, 186, 250, 168, 104),
    GRIP_FRONT(340, 0, 186, 250, 168, 104),
    SMILE(0, 108, 208, 112, 128, 96),
    CURIOUS(128, 108, 208, 112, 128, 96),
    SLEEPY(256, 108, 208, 112, 128, 96),
    POUT(0, 204, 208, 112, 128, 96),
    SPARKLE(128, 204, 208, 112, 128, 96),
    SURPRISE(256, 204, 208, 112, 128, 96),
    RIBBON_BACK(384, 108, 236, 228, 80, 80),
    RIBBON(384, 204, 236, 228, 80, 80),
    NECK(392, 310, 248, 184, 56, 48),
    SHOULDER_R(392, 362, 174, 228, 48, 48),
    SHOULDER_L(450, 362, 326, 228, 48, 48),
    LID_SKIN(392, 420, 212, 132, 112, 48),
    WRIST(468, 108, 240, 224, 32, 32),
    RIGHT_REST(0, 304, 208, 222, 96, 176),
    LEFT_REST(96, 304, 208, 222, 96, 176),
    RIGHT_UP(192, 304, 208, 222, 96, 176),
    LEFT_UP(288, 304, 208, 222, 96, 176);

    val src = IntOffset(x, y)
    val dst = IntOffset(left, top)
    val size = IntSize(width, height)
}

internal val LayeredPose.faceTile: MotionTile?
    get() = when (this) {
        LayeredPose.SMILE -> MotionTile.SMILE
        LayeredPose.CURIOUS -> MotionTile.CURIOUS
        LayeredPose.SLEEPY -> MotionTile.SLEEPY
        LayeredPose.POUT -> MotionTile.POUT
        LayeredPose.SPARKLE -> MotionTile.SPARKLE
        LayeredPose.SURPRISE -> MotionTile.SURPRISE
        else -> null
    }

internal fun DrawScope.drawTile(image: ImageBitmap, tile: MotionTile, alpha: Float = 1f) {
    if (alpha <= 0f) return
    drawImage(
        image, srcOffset = tile.src, srcSize = tile.size, dstOffset = tile.dst, dstSize = tile.size,
        alpha = alpha, filterQuality = FilterQuality.Medium
    )
}

/** Both hands are registered in the cup's local space. Only the elbow angles and sleeve folds adapt. */
internal class TeaPose(motion: LayeredMotion) {
    private val reach = smoothStep(motion.cupGrip / 0.65f)
    val contact = smoothStep((motion.cupGrip - 0.56f) / 0.26f)
    val holding = contact >= 0.95f
    private val turn = smoothStep((motion.cupGrip - 0.25f) / 0.56f)
    val offset = Offset(0f, 74f * (1f - motion.cupLift) - 4f * motion.cupSettle)
    private val spread = 23f * reach + 5f * smoothStep(motion.cupLift * 1.7f)

    fun armPose(arm: WaveArm): WaveArmPose {
        val angle = -arm.side * spread
        val elbow = arm.rotatedElbow(angle)
        val socket = Offset(270f + arm.side * 58f, 334f) + offset
        val wrist = arm.wrist + (socket - arm.wrist) * reach
        val delta = wrist - elbow
        return WaveArmPose(
            shoulderAngle = angle, elbow = elbow,
            forearmAngle = (atan2(delta.x, -delta.y) * (180 / PI)).toFloat(),
            forearmLength = delta.getDistance(), wristAngle = arm.side * 74f * turn, lift = 0f
        )
    }
}

internal fun DrawTransform.placeForearm(pose: WaveArmPose) {
    translate(pose.elbow.x - waveArtElbow.x, pose.elbow.y - waveArtElbow.y)
    rotate(pose.forearmAngle, pivot = waveArtElbow)
}

/** The rigid cuff slides over the painted folds. Only the dark lower sleeve absorbs reach changes. */
internal fun DrawScope.drawSleeve(
    image: ImageBitmap,
    arm: WaveArm,
    pose: WaveArmPose,
    tea: TeaPose?,
    seamOverlap: Float
) {
    // Swap at the oblique turn. Blending two silhouettes would expose hair through the opaque cuff.
    val raised = if (tea != null) tea.holding else pose.lift >= 0.45f
    val rest = if (arm == WaveArm.LEFT) MotionTile.LEFT_REST else MotionTile.RIGHT_REST
    val up = if (arm == WaveArm.LEFT) MotionTile.LEFT_UP else MotionTile.RIGHT_UP
    val shift = WaveArtForearmLength - pose.forearmLength
    fun DrawScope.sleeve() {
        drawTile(image, if (raised) up else rest)
    }
    // Back the rotating cuff with at least two source pixels of fabric. Keep all three buttons rigid.
    clipRect(0f, 296f + shift - maxOf(2f, seamOverlap), 512f, 1024f) {
        withTransform({ scale(1f, (pose.forearmLength / WaveArtForearmLength).coerceIn(0.88f, 1.2f), waveArtElbow) }) {
            sleeve()
        }
    }
    withTransform({ translate(0f, shift) }) {
        clipRect(0f, 0f, 512f, 296f) { sleeve() }
    }
}

/** A continuous two-segment shear. The skirt meets the apron at y=550 and reaches zero at the hem. */
internal fun bodyTransform(lower: Boolean, chest: Float, hem: Float, rise: Float): Matrix = Matrix().apply {
    val slope = if (lower) -hem / 208f else (hem - chest) / 335f
    this[1, 0] = slope
    this[3, 0] = hem - slope * 550f
    if (!lower) {
        this[1, 1] = 1f + rise / 335f
        this[3, 1] = -550f * rise / 335f
    }
}
