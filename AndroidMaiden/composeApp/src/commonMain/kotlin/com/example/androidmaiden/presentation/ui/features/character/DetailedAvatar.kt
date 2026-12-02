package com.example.androidmaiden.presentation.ui.features.character

import androidmaiden.composeapp.generated.resources.Res
import androidmaiden.composeapp.generated.resources.am_detailed_back_hair
import androidmaiden.composeapp.generated.resources.am_detailed_blink
import androidmaiden.composeapp.generated.resources.am_detailed_body
import androidmaiden.composeapp.generated.resources.am_detailed_fringe
import androidmaiden.composeapp.generated.resources.am_detailed_head
import androidmaiden.composeapp.generated.resources.am_detailed_irises
import androidmaiden.composeapp.generated.resources.am_detailed_wave_body
import androidmaiden.composeapp.generated.resources.am_detailed_wave_hand
import androidmaiden.composeapp.generated.resources.am_detailed_wave_sleeve
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.vector.VectorPainter
import com.example.androidmaiden.domain.character.BodyTrack
import com.example.androidmaiden.domain.character.BoundAction
import com.example.androidmaiden.domain.character.CharacterRenderState
import com.example.androidmaiden.domain.character.EmotionTag
import com.example.androidmaiden.domain.character.LayeredPose
import com.example.androidmaiden.domain.character.MotionStage
import com.example.androidmaiden.domain.character.RendererBinding
import com.example.androidmaiden.domain.character.smoothStep
import com.example.androidmaiden.domain.model.AvatarGaze
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.sin
import org.jetbrains.compose.resources.imageResource
import org.jetbrains.compose.resources.DrawableResource

internal const val RigWidth = 512
internal const val RigHeight = 1024
private val rigSize = Size(RigWidth.toFloat(), RigHeight.toFloat())
private val rigBounds = Rect(0f, 0f, rigSize.width.toFloat(), rigSize.height.toFloat())
private val neck = Offset(275f, 215f)
private val feet = Offset(263f, 993f)
private val elbow = Offset(357f, 342f)
private val wrist = Offset(383f, 238f)

internal enum class IllustrationLayer(val svgId: String) {
    BACK_HAIR("back-hair"), BODY("body"), HEAD("head"), FRINGE("fringe"), IRISES("irises"),
    BLINK("blink"), WAVE_BODY("wave-body"), WAVE_SLEEVE("wave-sleeve"), WAVE_HAND("wave-hand")
}

@Composable
internal fun DetailedAvatar(
    action: BoundAction?,
    readFrame: () -> CharacterRenderState,
    zoom: Float,
    modifier: Modifier = Modifier
) {
    IllustratedAvatarCanvas(
        action, readFrame, zoom, modifier, mapOf(
            IllustrationLayer.BACK_HAIR to rigBitmap(Res.drawable.am_detailed_back_hair),
            IllustrationLayer.BODY to rigBitmap(Res.drawable.am_detailed_body),
            IllustrationLayer.HEAD to rigBitmap(Res.drawable.am_detailed_head),
            IllustrationLayer.FRINGE to rigBitmap(Res.drawable.am_detailed_fringe),
            IllustrationLayer.IRISES to rigBitmap(Res.drawable.am_detailed_irises),
            IllustrationLayer.BLINK to rigBitmap(Res.drawable.am_detailed_blink),
            IllustrationLayer.WAVE_BODY to rigBitmap(Res.drawable.am_detailed_wave_body),
            IllustrationLayer.WAVE_SLEEVE to rigBitmap(Res.drawable.am_detailed_wave_sleeve),
            IllustrationLayer.WAVE_HAND to rigBitmap(Res.drawable.am_detailed_wave_hand)
        )
    )
}

@Composable
private fun rigBitmap(resource: DrawableResource): Painter {
    val bitmap = imageResource(resource)
    return remember(bitmap) { BitmapPainter(bitmap, filterQuality = FilterQuality.Medium) }
}

@Composable
internal fun IllustratedAvatarCanvas(
    action: BoundAction?,
    readFrame: () -> CharacterRenderState,
    zoom: Float,
    modifier: Modifier,
    layers: Map<IllustrationLayer, Painter>
) {
    val backHair = layers.getValue(IllustrationLayer.BACK_HAIR)
    val torso = layers.getValue(IllustrationLayer.BODY)
    val head = layers.getValue(IllustrationLayer.HEAD)
    val fringe = layers.getValue(IllustrationLayer.FRINGE)
    val irises = layers.getValue(IllustrationLayer.IRISES)
    val blink = layers.getValue(IllustrationLayer.BLINK)
    val waveTorso = layers.getValue(IllustrationLayer.WAVE_BODY)
    val waveSleeve = layers.getValue(IllustrationLayer.WAVE_SLEEVE)
    val waveHand = layers.getValue(IllustrationLayer.WAVE_HAND)
    val eyeOpenings = remember { eyeOpenings() }
    val blendPaint = remember { Paint() }
    val addPaint = remember { Paint().apply { blendMode = BlendMode.Plus } }
    Canvas(modifier) {
        if (size.width < 1f || size.height < 1f) return@Canvas
        val camera = detailedAvatarCamera(size, zoom, DetailedAvatarMargin.toPx())
        val view = camera.viewport
        // Cache SVG layers in quarter-scale steps so zoom can resolve more vector detail.
        val layerScale = if (torso is VectorPainter) (ceil(camera.scale * 4f) / 4f).coerceIn(0.25f, 2f) else 1f
        fun DrawScope.drawRigLayer(painter: Painter, alpha: Float = 1f) {
            if (alpha <= 0f) return
            scale(1f / layerScale, pivot = Offset.Zero) {
                with(painter) { draw(rigSize * layerScale, alpha = alpha) }
            }
        }
        val frame = readFrame()
        val shy = if (frame.face.expression == EmotionTag.SHY) frame.face.expressionWeight else 0f
        val warm = if (frame.face.expression == EmotionTag.WARM) frame.face.expressionWeight else 0f
        val look = AvatarGaze(
            (frame.face.gaze.x * (1f - 0.18f * warm) - shy * 0.42f).coerceIn(-1f, 1f),
            (frame.face.gaze.y + shy * 0.33f).coerceIn(-1f, 1f)
        )
        val breath = frame.base.breathing
        val bodyStretch = 1f + breath * 0.0035f
        val headLift = (neck.y - feet.y) * (bodyStretch - 1f)
        val nod = frame.body.replyNod * ReplyNodScale * 165f
        val pose = sampleLayeredPose(action, frame.body)
        val arm = pose.wave

        clipRect(view.left, view.top, view.right, view.bottom) {
            withTransform({
                translate(camera.origin.x, camera.origin.y)
                scale(camera.scale, camera.scale, pivot = Offset.Zero)
                rotate(pose.rollDegrees + frame.base.microSway * 0.22f, pivot = feet)
                scale(1f, pose.verticalScale, pivot = feet)
            }) {
                withTransform({
                    translate(look.x * 2.2f, look.y * 1.3f + headLift * 0.4f)
                    rotate(look.x * 0.9f + breath * 0.25f, pivot = neck)
                }) {
                    drawRigLayer(backHair)
                }
                withTransform({ scale(1f, bodyStretch, pivot = feet) }) {
                    when (val mix = arm?.blend ?: 0f) {
                        0f -> drawRigLayer(torso)
                        1f -> drawRigLayer(waveTorso)
                        else -> drawIntoCanvas { canvas ->
                            // Blend the poses in isolation so their shared silhouette stays opaque.
                            canvas.saveLayer(rigBounds, blendPaint)
                            drawRigLayer(torso, 1f - mix)
                            addPaint.alpha = mix
                            canvas.saveLayer(rigBounds, addPaint)
                            drawRigLayer(waveTorso)
                            canvas.restore()
                            canvas.restore()
                        }
                    }
                }
                withTransform({
                    translate(look.x * 4.6f, look.y * 2.7f + headLift + nod + shy * 3.2f)
                    rotate(look.x * 1.5f + frame.body.headRollDegrees - shy * 2.4f + warm * 0.75f, pivot = neck)
                    scale(1f - abs(look.x) * 0.018f, 1f - abs(look.y) * 0.012f, pivot = neck)
                }) {
                    drawRigLayer(head)
                    clipPath(eyeOpenings) {
                        withTransform({ translate(look.x * 2.35f, look.y * 1.2f) }) {
                            drawRigLayer(irises)
                        }
                    }
                    drawRigLayer(blink, frame.face.blink)
                    withTransform({ translate(look.x * 2f, look.y * 0.7f) }) {
                        drawRigLayer(fringe)
                    }
                }
                if (arm != null && arm.blend > 0f) {
                    withTransform({ rotate(arm.elbowAngle, pivot = elbow) }) {
                        withTransform({ scale(1f, arm.forearmLength, pivot = elbow) }) {
                            drawRigLayer(waveSleeve, arm.blend)
                        }
                        withTransform({
                            translate(0f, (elbow.y - wrist.y) * (1f - arm.forearmLength))
                            rotate(arm.wristAngle, pivot = wrist)
                        }) {
                            drawRigLayer(waveHand, arm.blend)
                        }
                    }
                }
            }
        }
    }
}

private fun eyeOpenings(): Path = Path().apply {
    moveTo(228f, 155f)
    quadraticTo(241f, 143.5f, 254f, 149f)
    quadraticTo(259f, 154f, 256f, 163f)
    quadraticTo(242f, 174f, 230f, 161f)
    close()
    moveTo(281f, 148.5f)
    quadraticTo(294f, 138f, 307f, 145f)
    quadraticTo(312f, 150f, 306f, 157f)
    quadraticTo(295f, 168f, 282f, 157f)
    close()
}

internal data class DetailedWavePose(
    val blend: Float,
    val elbowAngle: Float,
    val forearmLength: Float,
    val wristAngle: Float
)

internal fun detailedWavePose(progress: Float): DetailedWavePose {
    val rise = smoothStep(minOf(progress, 1f - progress) / 0.26f)
    val sweep = sin((progress - 0.26f) * 8f * PI).toFloat() * rise
    return DetailedWavePose(
        blend = smoothStep(rise / 0.48f),
        elbowAngle = -22f * (1f - rise) + 5f * sweep,
        forearmLength = 0.35f + 0.65f * rise,
        wristAngle = 13f * sweep
    )
}

internal data class LayeredPoseSample(
    val rollDegrees: Float = 0f,
    val verticalScale: Float = 1f,
    val wave: DetailedWavePose? = null
)

internal fun sampleLayeredPose(action: BoundAction?, frame: BodyTrack): LayeredPoseSample {
    val binding = action?.binding as? RendererBinding.Layered ?: return LayeredPoseSample()
    if (action.id != frame.action) return LayeredPoseSample()
    val timing = binding.timing
    val stage = timing.stageAt(frame.positionMs)
    val progress = timing.stageProgress(frame.positionMs, stage)
    val envelope = when (stage) {
        MotionStage.ENTER -> smoothStep(progress)
        MotionStage.LOOP -> 1f
        MotionStage.EXIT -> 1f - smoothStep(progress)
    }
    val mix = frame.poseWeight * frame.intensity
    val weight = envelope * mix
    return when (binding.pose) {
        LayeredPose.NEUTRAL -> LayeredPoseSample()
        LayeredPose.WAVE -> LayeredPoseSample(wave = detailedWavePose(frame.progress).let { pose ->
            pose.copy(blend = pose.blend * mix, wristAngle = pose.wristAngle * frame.intensity)
        })
        LayeredPose.SHIFT_LEFT -> LayeredPoseSample(rollDegrees = -1.6f * weight)
        LayeredPose.SHIFT_RIGHT -> LayeredPoseSample(rollDegrees = 1.6f * weight)
        LayeredPose.HALF_BOW -> LayeredPoseSample(verticalScale = 1f - 0.0341f * weight)
        LayeredPose.SHY -> LayeredPoseSample(rollDegrees = -0.55f * weight)
    }
}
