package com.example.androidmaiden.presentation.ui.features.character

import androidmaiden.composeapp.generated.resources.Res
import androidmaiden.composeapp.generated.resources.am_detailed_back_hair
import androidmaiden.composeapp.generated.resources.am_detailed_motion_v1
import androidmaiden.composeapp.generated.resources.am_detailed_blink
import androidmaiden.composeapp.generated.resources.am_detailed_body
import androidmaiden.composeapp.generated.resources.am_detailed_fringe
import androidmaiden.composeapp.generated.resources.am_detailed_head
import androidmaiden.composeapp.generated.resources.am_detailed_irises
import androidmaiden.composeapp.generated.resources.am_detailed_wave_v2_base
import androidmaiden.composeapp.generated.resources.am_detailed_wave_v2_right_upper
import androidmaiden.composeapp.generated.resources.am_detailed_wave_v2_right_hand_rest
import androidmaiden.composeapp.generated.resources.am_detailed_wave_v2_right_hand_turn
import androidmaiden.composeapp.generated.resources.am_detailed_wave_v2_right_hand_open
import androidmaiden.composeapp.generated.resources.am_detailed_wave_v2_left_upper
import androidmaiden.composeapp.generated.resources.am_detailed_wave_v2_left_hand_rest
import androidmaiden.composeapp.generated.resources.am_detailed_wave_v2_left_hand_turn
import androidmaiden.composeapp.generated.resources.am_detailed_wave_v2_left_hand_open
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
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
import com.example.androidmaiden.domain.character.sampleLayeredMotion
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
private val ribbonKnot = Offset(274f, 243f)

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
            IllustrationLayer.WAVE_RIGHT_HAND_REST to rigBitmap(Res.drawable.am_detailed_wave_v2_right_hand_rest),
            IllustrationLayer.WAVE_RIGHT_HAND_TURN to rigBitmap(Res.drawable.am_detailed_wave_v2_right_hand_turn),
            IllustrationLayer.WAVE_RIGHT_HAND_OPEN to rigBitmap(Res.drawable.am_detailed_wave_v2_right_hand_open),
            IllustrationLayer.WAVE_LEFT_UPPER to rigBitmap(Res.drawable.am_detailed_wave_v2_left_upper),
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
    val shoulderTrim = remember {
        Path().apply {
            moveTo(330f, 225f)
            lineTo(360f, 226f)
            quadraticTo(359f, 266f, 350f, 280f)
            lineTo(331f, 262f)
            close()
        }
    }
    val puffSleeves = remember { WaveArm.entries.associateWith { it.sleeveContour() } }
    val atlas = imageResource(Res.drawable.am_detailed_motion_v1)
    Canvas(modifier) {
        if (size.width < 1f || size.height < 1f) return@Canvas
        val camera = avatarCamera(AvatarArtStyle.DETAILED_25D, size, zoom, AvatarCameraMargin.toPx(), backdrop)
        val view = camera.viewport
        // Fractional clips on adjoining bands can both be translucent. Keep one device pixel of backing.
        val seamOverlap = 1.1f / camera.scale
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
        val motion = action.sampleLayeredMotion(frame.body)
        val remaining = 1f - motion.gazeWeight
        val look = AvatarGaze(
            ((frame.face.gaze.x * (1f - 0.18f * warm) - shy * 0.42f) * remaining +
                motion.gaze.x * motion.gazeWeight).coerceIn(-1f, 1f),
            ((frame.face.gaze.y + shy * 0.33f) * remaining + motion.gaze.y * motion.gazeWeight).coerceIn(-1f, 1f)
        )
        val base = frame.base
        val rise = base.breathing * 2.72f
        val chest = -base.microSway * 2.98f + motion.lean * 4.5f
        val hem = base.skirtSwing * 1.25f + motion.lean * 0.9f
        val nod = frame.body.replyNod * ReplyNodScale * 165f + motion.nod * 5f
        val wave = sampleLayeredWave(action, frame.body)?.takeIf { it.lift > 0f }
        val tea = if (motion.cupGrip > 0f) TeaPose(motion) else null
        val arms = if (wave != null || tea != null) {
            WaveArm.entries.associateWith { side -> tea?.armPose(side) ?: checkNotNull(wave).armPose(side) }
        } else emptyMap()
        val upperTransform = bodyTransform(false, chest, hem, rise)
        val tilt = (look.x * 1.5f + frame.body.headRollDegrees - shy * 2.4f + warm * 0.75f +
            motion.rollDegrees).coerceIn(-5f, 5f)

        clipRect(view.left, view.top, view.right, view.bottom) {
            withTransform({
                translate(camera.origin.x, camera.origin.y)
                scale(camera.scale, camera.scale, pivot = Offset.Zero)
            }) {
                withTransform({
                    translate(chest + look.x * 2.2f, look.y * 1.3f - rise * 0.4f)
                    rotate(look.x * 0.9f + base.hairSwing * 0.82f + tilt * 0.16f, pivot = neck)
                }) { drawRigLayer(backHair) }

                // Retain the original lower body for every action. The stockings never enter the moving bands.
                clipRect(0f, 758f - seamOverlap, 512f, 1024f) { drawRigLayer(torso) }
                withTransform({ transform(bodyTransform(true, chest, hem, rise)) }) {
                    clipRect(0f, 550f - seamOverlap, 512f, 758f) { drawRigLayer(torso) }
                }
                withTransform({ transform(upperTransform) }) {
                    drawTile(atlas, MotionTile.NECK)
                    if (arms.isNotEmpty()) {
                        drawTile(atlas, MotionTile.SHOULDER_R)
                        drawTile(atlas, MotionTile.SHOULDER_L)
                    }
                    clipRect(0f, 0f, 512f, 550f) {
                        drawRigLayer(if (wave == null && tea == null) torso else layers.getValue(IllustrationLayer.WAVE_BASE))
                    }
                    drawTile(atlas, MotionTile.RIBBON_BACK)
                    withTransform({ rotate(base.ribbonSwing * 1.9f + motion.lean * 0.85f, ribbonKnot) }) {
                        drawTile(atlas, MotionTile.RIBBON)
                    }
                    for ((side, pose) in arms) {
                        withTransform({ rotate(pose.shoulderAngle, pivot = side.shoulder) }) {
                            clipPath(puffSleeves.getValue(side)) {
                                drawRigLayer(layers.getValue(waveArt.getValue(side).upper))
                            }
                        }
                    }
                    if (arms.isNotEmpty()) {
                        // Restore the fixed frill and front lock over the rotated shoulder seam.
                        clipPath(shoulderTrim) { drawRigLayer(torso) }
                    }
                }
                withTransform({
                    translate(chest + look.x * 4.6f, (look.y * 2.7f - rise + nod + shy * 3.2f).coerceIn(-5f, 7f))
                    rotate(tilt, pivot = neck)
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
                        val closure = if (motion.expression == null) maxOf(frame.face.blink, motion.closeEyes)
                            else frame.face.blink
                        drawMovingLids(atlas, closure, sleepy = false) { drawRigLayer(blink) }
                    }
                    val face = motion.expression?.faceTile
                    if (face != null) {
                        drawTile(atlas, face, motion.expressionWeight)
                        if (motion.glint > 0f) {
                            clipPath(eyeOpenings) {
                                for (center in listOf(Offset(243f, 154f), Offset(293f, 149f))) {
                                    drawCircle(Color.White, 1.6f, center, alpha = motion.glint * 0.95f)
                                }
                            }
                        }
                    }
                    if (face == MotionTile.SLEEPY) {
                        drawMovingLids(atlas, motion.closeEyes, sleepy = true) { drawRigLayer(blink) }
                    }
                    withTransform({ translate(look.x * 2f, look.y * 0.7f) }) {
                        drawRigLayer(fringe)
                    }
                }

                // Foreground palms pass in front of the side locks. They never go behind the face mid-sweep.
                if (arms.isNotEmpty()) withTransform({ transform(upperTransform) }) {
                    for (pose in arms.values) {
                        withTransform({
                            placeForearm(pose)
                            translate(0f, WaveArtForearmLength - pose.forearmLength)
                        }) { drawTile(atlas, MotionTile.WRIST) }
                    }
                    if (tea != null) {
                        withTransform({ translate(tea.offset.x, tea.offset.y) }) {
                            if (tea.holding) drawTile(atlas, MotionTile.GRIP_BACK)
                            drawTile(atlas, MotionTile.PORCELAIN, tea.contact)
                            if (tea.holding) drawTile(atlas, MotionTile.GRIP_FRONT)
                        }
                    }
                    for ((side, pose) in arms) {
                        val art = waveArt.getValue(side)
                        withTransform({ placeForearm(pose) }) {
                            if (tea?.holding != true) {
                                withTransform({
                                    translate(0f, WaveArtForearmLength - pose.forearmLength)
                                    rotate(pose.wristAngle, pivot = waveArtWrist)
                                }) {
                                    val hand = when {
                                        pose.lift < 0.23f -> art.handRest
                                        pose.lift < 0.74f -> art.handTurn
                                        else -> art.handOpen
                                    }
                                    drawRigLayer(layers.getValue(hand))
                                }
                            }
                            drawSleeve(atlas, side, pose, tea, seamOverlap)
                        }
                    }
                }
            }
        }
    }
}

// Leave the lace and front locks on the torso when the puff sleeves rotate outwards.
private fun WaveArm.sleeveContour(): Path = Path().apply {
    if (this@sleeveContour == WaveArm.RIGHT) {
        moveTo(193f, 236f)
        cubicTo(172f, 237f, 169f, 277f, 146f, 303f)
        cubicTo(130f, 327f, 163f, 343f, 171f, 358f)
        quadraticTo(187f, 373f, 211f, 342f)
        cubicTo(199f, 320f, 184f, 305f, 198f, 277f)
        quadraticTo(186f, 255f, 193f, 236f)
    } else {
        moveTo(361f, 238f)
        cubicTo(380f, 242f, 384f, 280f, 404f, 310f)
        cubicTo(415f, 337f, 383f, 341f, 379f, 357f)
        quadraticTo(355f, 371f, 331f, 342f)
        cubicTo(341f, 324f, 364f, 319f, 351f, 282f)
        quadraticTo(361f, 254f, 361f, 238f)
    }
    close()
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
    val handRest: IllustrationLayer,
    val handTurn: IllustrationLayer,
    val handOpen: IllustrationLayer
)

private val waveArt = mapOf(
    WaveArm.RIGHT to WaveArmArt(
        IllustrationLayer.WAVE_RIGHT_UPPER, IllustrationLayer.WAVE_RIGHT_HAND_REST,
        IllustrationLayer.WAVE_RIGHT_HAND_TURN, IllustrationLayer.WAVE_RIGHT_HAND_OPEN
    ),
    WaveArm.LEFT to WaveArmArt(
        IllustrationLayer.WAVE_LEFT_UPPER, IllustrationLayer.WAVE_LEFT_HAND_REST,
        IllustrationLayer.WAVE_LEFT_HAND_TURN, IllustrationLayer.WAVE_LEFT_HAND_OPEN
    )
)
