package com.example.androidmaiden.presentation.ui.features.character

import androidmaiden.composeapp.generated.resources.Res
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.example.androidmaiden.domain.character.CharacterRenderState
import com.example.androidmaiden.domain.character.RendererBinding
import com.example.androidmaiden.domain.model.AvatarArtStyle
import com.example.androidmaiden.platform.stringResource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.ExperimentalResourceApi
import org.jetbrains.compose.resources.decodeToImageBitmap
import kotlin.math.roundToInt

internal const val NeutralIllustrationFrame = "files/illustration-motion-v001/idle-breathe-neutral/0.png"
internal const val IllustrationWidth = 1024
internal const val IllustrationHeight = 1536

internal data class IllustrationImages(
    val neutral: ImageBitmap?,
    val frames: List<ImageBitmap>?,
    val loading: Boolean,
    val failed: Boolean
)

@OptIn(ExperimentalResourceApi::class)
@Composable
internal fun rememberIllustrationImages(binding: RendererBinding.IllustrationFrames?): IllustrationImages {
    val neutral by produceState<Result<ImageBitmap>?>(null) {
        value = loadIllustration { Res.readBytes(NeutralIllustrationFrame).decodeToImageBitmap() }
    }
    val still = neutral?.getOrNull()
    // Only the active clip is decoded. A new selection clears the previous clip immediately.
    val frames = if (binding != null && still != null) {
        key(binding) {
            produceState<Result<List<ImageBitmap>>?>(null) {
                value = loadIllustration {
                    List(binding.timeline.frameCount) { index ->
                        val path = binding.framePath(index)
                        if (path == NeutralIllustrationFrame) still else Res.readBytes(path).decodeToImageBitmap()
                    }
                }
            }.value
        }
    } else null
    val failed = neutral?.isFailure == true || frames?.isFailure == true
    return IllustrationImages(still, frames?.getOrNull(), !failed && (still == null || binding != null && frames == null), failed)
}

private suspend fun <T> loadIllustration(read: suspend () -> T): Result<T> = withContext(Dispatchers.Default) {
    try {
        Result.success(read())
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        Result.failure(error)
    }
}

@Composable
internal fun IllustrationAvatar(
    images: IllustrationImages,
    binding: RendererBinding.IllustrationFrames?,
    readFrame: () -> CharacterRenderState,
    zoom: Float,
    modifier: Modifier
) {
    val neutral = images.neutral
    if (neutral == null) {
        Box(modifier, contentAlignment = Alignment.Center) {
            if (images.failed) Text(stringResource(id = "avatar_illustration_error"))
        }
        return
    }
    val blendLayer = remember { Paint() }
    Canvas(modifier) {
        if (size.width < 1f || size.height < 1f) return@Canvas
        val camera = avatarCamera(AvatarArtStyle.ILLUSTRATION, size, zoom, margin = 0f)
        val fit = IntSize(
            (IllustrationWidth * camera.scale).roundToInt().coerceAtLeast(1),
            (IllustrationHeight * camera.scale).roundToInt().coerceAtLeast(1)
        )
        val origin = IntOffset(camera.origin.x.roundToInt(), camera.origin.y.roundToInt())
        val body = readFrame().body
        val frame = binding?.let { images.frames?.get(it.timeline.frameIndexAt(body.positionMs)) } ?: neutral

        fun drawFrame(image: ImageBitmap, alpha: Float, mode: BlendMode = BlendMode.SrcOver) {
            drawImage(image, dstOffset = origin, dstSize = fit, alpha = alpha, blendMode = mode, filterQuality = FilterQuality.Medium)
        }

        val weight = body.poseWeight
        val view = camera.viewport
        clipRect(view.left, view.top, view.right, view.bottom) {
            when {
                frame == neutral || weight >= 1f -> drawFrame(frame, 1f)
                weight <= 0f -> drawFrame(neutral, 1f)
                else -> drawIntoCanvas { canvas ->
                    canvas.saveLayer(view, blendLayer)
                    drawFrame(neutral, 1f - weight)
                    drawFrame(frame, weight, BlendMode.Plus)
                    canvas.restore()
                }
            }
        }
    }
    if (images.failed) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Text(stringResource(id = "avatar_illustration_error"))
    }
}
