package com.example.androidmaiden.presentation.ui.features.character

import androidmaiden.composeapp.generated.resources.Res
import androidmaiden.composeapp.generated.resources.am_action_idle
import androidmaiden.composeapp.generated.resources.am_action_jump
import androidmaiden.composeapp.generated.resources.am_action_run
import androidmaiden.composeapp.generated.resources.am_action_sleep
import androidmaiden.composeapp.generated.resources.am_action_walk
import androidmaiden.composeapp.generated.resources.am_action_wave
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.example.androidmaiden.domain.character.ActionId
import com.example.androidmaiden.domain.character.BoundAction
import com.example.androidmaiden.domain.character.CharacterRenderState
import com.example.androidmaiden.domain.character.RendererBinding
import com.example.androidmaiden.domain.character.smoothStep
import com.example.androidmaiden.domain.model.CharacterAction
import com.example.androidmaiden.domain.model.AvatarArtStyle
import com.example.androidmaiden.domain.model.PixelArtClips
import kotlin.math.roundToInt
import org.jetbrains.compose.resources.imageResource

internal const val SPRITE_WIDTH = 320
internal const val SPRITE_HEIGHT = 448
private const val SHEET_COLUMNS = 4
private const val FOOT_X = 146
private const val FOOT_Y = 419

@Composable
internal fun CharacterSprite(
    action: BoundAction?,
    readFrame: () -> CharacterRenderState,
    zoom: Float,
    modifier: Modifier = Modifier
) {
    val binding = action?.binding as? RendererBinding.PixelAtlas
    val atlas = binding?.atlas ?: CharacterAction.IDLE
    val image = imageResource(
        when (atlas) {
            CharacterAction.IDLE -> Res.drawable.am_action_idle
            CharacterAction.WALKING -> Res.drawable.am_action_walk
            CharacterAction.RUNNING -> Res.drawable.am_action_run
            CharacterAction.WAVING -> Res.drawable.am_action_wave
            CharacterAction.JUMPING -> Res.drawable.am_action_jump
            CharacterAction.SLEEPING -> Res.drawable.am_action_sleep
        }
    )
    val clip = PixelArtClips[atlas]
    val neutral = imageResource(Res.drawable.am_action_idle)
    val blendLayer = remember { Paint() }
    Canvas(modifier) {
        if (size.width < 1f || size.height < 1f) return@Canvas
        val camera = avatarCamera(AvatarArtStyle.PIXEL_ART, size, zoom, margin = 0f)
        val frameSize = IntSize(
            (SPRITE_WIDTH * camera.scale).roundToInt().coerceAtLeast(1),
            (SPRITE_HEIGHT * camera.scale).roundToInt().coerceAtLeast(1)
        )
        val topLeft = IntOffset(
            camera.origin.x.roundToInt(),
            camera.origin.y.roundToInt()
        )
        val frame = readFrame().body
        val position = if (action?.id == frame.action) frame.positionMs else 0.0
        val index = clip.frameIndexAt(position)
        val timing = binding?.timing
        val mix = if (timing == null || action?.id == ActionId.Idle) 1f else {
            // Crossfade only at the ends, without changing any cell's authored display time.
            val distance = minOf(position, timing.durationMs - position)
            val fadeMs = minOf(timing.enterMs, timing.exitMs, 90).coerceAtLeast(1)
            smoothStep((distance / fadeMs).toFloat()) * frame.poseWeight
        }

        fun sprite(bitmap: ImageBitmap, cell: Int, alpha: Float, blendMode: BlendMode = BlendMode.SrcOver) {
            drawImage(
                image = bitmap,
                srcOffset = IntOffset(cell % SHEET_COLUMNS * SPRITE_WIDTH, cell / SHEET_COLUMNS * SPRITE_HEIGHT),
                srcSize = IntSize(SPRITE_WIDTH, SPRITE_HEIGHT),
                dstOffset = topLeft,
                dstSize = frameSize,
                alpha = alpha,
                filterQuality = FilterQuality.None,
                blendMode = blendMode
            )
        }

        // Clip the viewport before applying the sprite's existing reply reaction.
        val view = camera.viewport
        clipRect(view.left, view.top, view.right, view.bottom) {
            withTransform({
                val feet = Offset(
                    topLeft.x + frameSize.width * (FOOT_X.toFloat() / SPRITE_WIDTH),
                    topLeft.y + frameSize.height * (FOOT_Y.toFloat() / SPRITE_HEIGHT)
                )
                rotate(frame.headRollDegrees, pivot = feet)
                scale(1f, 1f - ReplyNodScale * frame.replyNod, pivot = feet)
            }) {
                when (mix) {
                    0f -> sprite(neutral, 0, 1f)
                    1f -> sprite(image, index, 1f)
                    else -> drawIntoCanvas { canvas ->
                        canvas.saveLayer(view, blendLayer)
                        sprite(neutral, 0, 1f - mix)
                        sprite(image, index, mix, BlendMode.Plus)
                        canvas.restore()
                    }
                }
            }
        }
    }
}
