package com.example.androidmaiden.presentation.ui.features.character

import androidmaiden.composeapp.generated.resources.Res
import androidmaiden.composeapp.generated.resources.am_detailed_back_hair
import androidmaiden.composeapp.generated.resources.am_detailed_blink
import androidmaiden.composeapp.generated.resources.am_detailed_body
import androidmaiden.composeapp.generated.resources.am_detailed_fringe
import androidmaiden.composeapp.generated.resources.am_detailed_head
import androidmaiden.composeapp.generated.resources.am_detailed_irises
import androidmaiden.composeapp.generated.resources.am_detailed_wave_v2_base
import androidmaiden.composeapp.generated.resources.am_detailed_wave_v2_right_upper
import androidmaiden.composeapp.generated.resources.am_detailed_wave_v2_right_forearm_rest
import androidmaiden.composeapp.generated.resources.am_detailed_wave_v2_right_forearm_raised
import androidmaiden.composeapp.generated.resources.am_detailed_wave_v2_right_hand_rest
import androidmaiden.composeapp.generated.resources.am_detailed_wave_v2_right_hand_turn
import androidmaiden.composeapp.generated.resources.am_detailed_wave_v2_right_hand_open
import androidmaiden.composeapp.generated.resources.am_detailed_wave_v2_left_upper
import androidmaiden.composeapp.generated.resources.am_detailed_wave_v2_left_forearm_rest
import androidmaiden.composeapp.generated.resources.am_detailed_wave_v2_left_forearm_raised
import androidmaiden.composeapp.generated.resources.am_detailed_wave_v2_left_hand_rest
import androidmaiden.composeapp.generated.resources.am_detailed_wave_v2_left_hand_turn
import androidmaiden.composeapp.generated.resources.am_detailed_wave_v2_left_hand_open
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.vector.VectorPainter
import com.example.androidmaiden.domain.character.BoundAction
import com.example.androidmaiden.domain.character.CharacterRenderState
import com.example.androidmaiden.domain.character.EmotionTag
import com.example.androidmaiden.domain.model.AvatarGaze
import com.example.androidmaiden.domain.model.AvatarArtStyle
import kotlin.math.abs
import kotlin.math.ceil
import org.jetbrains.compose.resources.imageResource
import org.jetbrains.compose.resources.DrawableResource

internal const val RigWidth = 512
internal const val RigHeight = 1024
private val rigSize = Size(RigWidth.toFloat(), RigHeight.toFloat())
private val neck = Offset(275f, 215f)
private val feet = Offset(263f, 993f)

internal enum class IllustrationLayer(val svgId: String) {
    BACK_HAIR("back-hair"), BODY("body"), HEAD("head"), FRINGE("fringe"), IRISES("irises"),
    BLINK("blink"),
    WAVE_BASE("wave-v2-base"),
    WAVE_RIGHT_UPPER("wave-v2-right-upper"),
    WAVE_RIGHT_FOREARM_REST("wave-v2-right-forearm-rest"),
    WAVE_RIGHT_FOREARM_RAISED("wave-v2-right-forearm-raised"),
    WAVE_RIGHT_HAND_REST("wave-v2-right-hand-rest"),
    WAVE_RIGHT_HAND_TURN("wave-v2-right-hand-turn"),
    WAVE_RIGHT_HAND_OPEN("wave-v2-right-hand-open"),
    WAVE_LEFT_UPPER("wave-v2-left-upper"),
    WAVE_LEFT_FOREARM_REST("wave-v2-left-forearm-rest"),
    WAVE_LEFT_FOREARM_RAISED("wave-v2-left-forearm-raised"),
    WAVE_LEFT_HAND_REST("wave-v2-left-hand-rest"),
    WAVE_LEFT_HAND_TURN("wave-v2-left-hand-turn"),
    WAVE_LEFT_HAND_OPEN("wave-v2-left-hand-open")
}

@Composable
internal fun DetailedAvatar(
    action: BoundAction?,
    readFrame: () -> CharacterRenderState,
    zoom: Float,
    modifier: Modifier = Modifier,
    expressionPreview: ExpressionPreviewLayers? = null,
    backdrop: Boolean = false
) {
    IllustratedAvatarCanvas(
        action, readFrame, zoom, modifier, mapOf(
            IllustrationLayer.BACK_HAIR to rigBitmap(Res.drawable.am_detailed_back_hair),
            IllustrationLayer.BODY to rigBitmap(Res.drawable.am_detailed_body),
            IllustrationLayer.HEAD to rigBitmap(Res.drawable.am_detailed_head),
            IllustrationLayer.FRINGE to rigBitmap(Res.drawable.am_detailed_fringe),
            IllustrationLayer.IRISES to rigBitmap(Res.drawable.am_detailed_irises),
            IllustrationLayer.BLINK to rigBitmap(Res.drawable.am_detailed_blink),
            IllustrationLayer.WAVE_BASE to rigBitmap(Res.drawable.am_detailed_wave_v2_base),
            IllustrationLayer.WAVE_RIGHT_UPPER to rigBitmap(Res.drawable.am_detailed_wave_v2_right_upper),
            IllustrationLayer.WAVE_RIGHT_FOREARM_REST to rigBitmap(Res.drawable.am_detailed_wave_v2_right_forearm_rest),
            IllustrationLayer.WAVE_RIGHT_FOREARM_RAISED to rigBitmap(Res.drawable.am_detailed_wave_v2_right_forearm_raised),
            IllustrationLayer.WAVE_RIGHT_HAND_REST to rigBitmap(Res.drawable.am_detailed_wave_v2_right_hand_rest),
            IllustrationLayer.WAVE_RIGHT_HAND_TURN to rigBitmap(Res.drawable.am_detailed_wave_v2_right_hand_turn),
            IllustrationLayer.WAVE_RIGHT_HAND_OPEN to rigBitmap(Res.drawable.am_detailed_wave_v2_right_hand_open),
            IllustrationLayer.WAVE_LEFT_UPPER to rigBitmap(Res.drawable.am_detailed_wave_v2_left_upper),
            IllustrationLayer.WAVE_LEFT_FOREARM_REST to rigBitmap(Res.drawable.am_detailed_wave_v2_left_forearm_rest),
            IllustrationLayer.WAVE_LEFT_FOREARM_RAISED to rigBitmap(Res.drawable.am_detailed_wave_v2_left_forearm_raised),
            IllustrationLayer.WAVE_LEFT_HAND_REST to rigBitmap(Res.drawable.am_detailed_wave_v2_left_hand_rest),
            IllustrationLayer.WAVE_LEFT_HAND_TURN to rigBitmap(Res.drawable.am_detailed_wave_v2_left_hand_turn),
            IllustrationLayer.WAVE_LEFT_HAND_OPEN to rigBitmap(Res.drawable.am_detailed_wave_v2_left_hand_open)
        ), expressionPreview, backdrop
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
    layers: Map<IllustrationLayer, Painter>,
    expressionPreview: ExpressionPreviewLayers? = null,
    backdrop: Boolean = false
) {
    val backHair = layers.getValue(IllustrationLayer.BACK_HAIR)
    val torso = layers.getValue(IllustrationLayer.BODY)
    val head = layers.getValue(IllustrationLayer.HEAD)
    val fringe = layers.getValue(IllustrationLayer.FRINGE)
    val irises = layers.getValue(IllustrationLayer.IRISES)
    val blink = layers.getValue(IllustrationLayer.BLINK)
    val eyeOpenings = remember { eyeOpenings() }
    Canvas(modifier) {
        if (size.width < 1f || size.height < 1f) return@Canvas
        val camera = avatarCamera(AvatarArtStyle.DETAILED_25D, size, zoom, AvatarCameraMargin.toPx(), backdrop)
        val view = camera.viewport
        // Cache SVG layers in quarter-scale steps so zoom can resolve more vector detail.
        val vectorScale = (ceil(camera.scale * 4f) / 4f).coerceIn(0.25f, 2f)
        fun DrawScope.drawRigLayer(painter: Painter, alpha: Float = 1f) {
            if (alpha <= 0f) return
            val layerScale = if (painter is VectorPainter) vectorScale else 1f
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
        val wave = sampleLayeredWave(action, frame.body)?.takeIf { it.lift > 0f }

        clipRect(view.left, view.top, view.right, view.bottom) {
            withTransform({
                translate(camera.origin.x, camera.origin.y)
                scale(camera.scale, camera.scale, pivot = Offset.Zero)
                rotate(frame.base.microSway * 0.22f, pivot = feet)
            }) {
                withTransform({
                    translate(look.x * 2.2f, look.y * 1.3f + headLift * 0.4f)
                    rotate(look.x * 0.9f + breath * 0.25f, pivot = neck)
                }) {
                    drawRigLayer(backHair)
                }
                withTransform({ scale(1f, bodyStretch, pivot = feet) }) {
                    if (wave == null) {
                        drawRigLayer(torso)
                    } else {
                        drawRigLayer(layers.getValue(IllustrationLayer.WAVE_BASE))
                        for (side in WaveArm.entries) {
                            val art = waveArt.getValue(side)
                            val pose = wave.armPose(side)
                            withTransform({ rotate(pose.shoulderAngle, pivot = side.shoulder) }) {
                                drawRigLayer(layers.getValue(art.upper))
                            }
                        }
                        // A resting hand goes behind the other hand where they meet at the apron.
                        for (side in WaveArm.entries) {
                            val art = waveArt.getValue(side)
                            val pose = wave.armPose(side)
                            withTransform({
                                translate(pose.elbow.x - waveArtElbow.x, pose.elbow.y - waveArtElbow.y)
                                rotate(pose.forearmAngle, pivot = waveArtElbow)
                            }) {
                                withTransform({
                                    translate(0f, WaveArtForearmLength - pose.forearmLength)
                                    rotate(pose.wristAngle, pivot = waveArtWrist)
                                }) {
                                    val hand = when {
                                        pose.lift < 0.23f -> art.handRest
                                        pose.lift < 0.64f -> art.handTurn
                                        else -> art.handOpen
                                    }
                                    drawRigLayer(layers.getValue(hand))
                                }
                                withTransform({
                                    scale(1f, pose.forearmLength / WaveArtForearmLength, pivot = waveArtElbow)
                                }) {
                                    val sleeve = if (pose.lift < 0.48f) art.forearmRest else art.forearmRaised
                                    drawRigLayer(layers.getValue(sleeve))
                                }
                            }
                        }
                    }
                }
                withTransform({
                    translate(look.x * 4.6f, look.y * 2.7f + headLift + nod + shy * 3.2f)
                    rotate(look.x * 1.5f + frame.body.headRollDegrees - shy * 2.4f + warm * 0.75f, pivot = neck)
                    scale(1f - abs(look.x) * 0.018f, 1f - abs(look.y) * 0.012f, pivot = neck)
                }) {
                    drawRigLayer(head)
                    if (expressionPreview != null) {
                        drawRigLayer(expressionPreview.skin)
                        drawRigLayer(expressionPreview.features)
                    } else {
                        clipPath(eyeOpenings) {
                            withTransform({ translate(look.x * 2.35f, look.y * 1.2f) }) {
                                drawRigLayer(irises)
                            }
                        }
                        drawRigLayer(blink, frame.face.blink)
                    }
                    withTransform({ translate(look.x * 2f, look.y * 0.7f) }) {
                        drawRigLayer(fringe)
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


private data class WaveArmArt(
    val upper: IllustrationLayer,
    val forearmRest: IllustrationLayer,
    val forearmRaised: IllustrationLayer,
    val handRest: IllustrationLayer,
    val handTurn: IllustrationLayer,
    val handOpen: IllustrationLayer
)

private val waveArt = mapOf(
    WaveArm.RIGHT to WaveArmArt(
        IllustrationLayer.WAVE_RIGHT_UPPER, IllustrationLayer.WAVE_RIGHT_FOREARM_REST,
        IllustrationLayer.WAVE_RIGHT_FOREARM_RAISED, IllustrationLayer.WAVE_RIGHT_HAND_REST,
        IllustrationLayer.WAVE_RIGHT_HAND_TURN, IllustrationLayer.WAVE_RIGHT_HAND_OPEN
    ),
    WaveArm.LEFT to WaveArmArt(
        IllustrationLayer.WAVE_LEFT_UPPER, IllustrationLayer.WAVE_LEFT_FOREARM_REST,
        IllustrationLayer.WAVE_LEFT_FOREARM_RAISED, IllustrationLayer.WAVE_LEFT_HAND_REST,
        IllustrationLayer.WAVE_LEFT_HAND_TURN, IllustrationLayer.WAVE_LEFT_HAND_OPEN
    )
)
