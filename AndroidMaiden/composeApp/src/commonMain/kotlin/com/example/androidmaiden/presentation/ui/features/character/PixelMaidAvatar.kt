package com.example.androidmaiden.presentation.ui.features.character

import androidmaiden.composeapp.generated.resources.Res
import androidmaiden.composeapp.generated.resources.am_bit
import androidmaiden.composeapp.generated.resources.am_bit_blink
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.example.androidmaiden.domain.model.AvatarChatState
import com.example.androidmaiden.domain.model.AvatarPhase
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.isActive
import org.jetbrains.compose.resources.imageResource

@Composable
internal fun PixelMaidAvatar(state: AvatarChatState, modifier: Modifier = Modifier) {
    val openEyes = imageResource(Res.drawable.am_bit)
    val closedEyes = imageResource(Res.drawable.am_bit_blink)
    val currentState by rememberUpdatedState(state)
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var pose by remember { mutableStateOf(PixelMaidPose()) }

    LaunchedEffect(lifecycle) {
        val motion = PixelMaidMotion(currentState.replyId)
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            var lastFrame: Long? = null
            while (isActive) {
                withFrameNanos { frame ->
                    val delta = lastFrame?.let { (frame - it) / 1_000_000_000.0 } ?: 0.0
                    lastFrame = frame
                    pose = motion.step(currentState, delta)
                }
            }
        }
    }

    Canvas(modifier.semantics { contentDescription = "Pixel Maid" }) {
        if (size.width < 1f || size.height < 1f) return@Canvas

        val source = if (pose.closedEyes) closedEyes else openEyes
        val fit = minOf(size.width / source.width, size.height / source.height)
        val spriteSize = IntSize(
            (source.width * fit).roundToInt().coerceAtLeast(1),
            (source.height * fit).roundToInt().coerceAtLeast(1)
        )
        val topLeft = IntOffset(
            ((size.width - spriteSize.width) / 2f).roundToInt(),
            ((size.height - spriteSize.height) / 2f).roundToInt()
        )
        // Both frames register to the same foot position in the original portrait.
        val feet = Offset(
            topLeft.x + spriteSize.width * (455f / 1024f),
            topLeft.y + spriteSize.height * (1450f / 1536f)
        )
        withTransform({
            rotate(pose.tilt, pivot = feet)
            scale(1f, pose.heightScale, pivot = feet)
        }) {
            drawImage(source, dstOffset = topLeft, dstSize = spriteSize, filterQuality = FilterQuality.None)
        }
    }
}

private data class PixelMaidPose(
    val closedEyes: Boolean = false,
    val tilt: Float = 0f,
    val heightScale: Float = 1f
)

private class PixelMaidMotion(initialReplyId: Long?) {
    private var replyId = initialReplyId
    private var elapsed = 0.0
    private var nodElapsed = NOD_SECONDS
    private var tilt = 0f

    fun step(state: AvatarChatState, deltaSeconds: Double): PixelMaidPose {
        elapsed += deltaSeconds
        if (replyId != state.replyId) {
            replyId = state.replyId
            nodElapsed = if (replyId == null) NOD_SECONDS else 0.0
        } else {
            nodElapsed += deltaSeconds
        }

        val thinkingTilt = if (state.phase == AvatarPhase.Thinking) -2.5f else 0f
        tilt += (thinkingTilt - tilt) * (deltaSeconds * 8).coerceAtMost(1.0).toFloat()
        val blink = elapsed % 4.2 >= 4.06
        val breath = 0.012f * (0.5f - 0.5f * sin(elapsed * 2 * PI / 3.6).toFloat())
        val nod = if (nodElapsed < NOD_SECONDS) {
            0.028f * sin(PI * nodElapsed / NOD_SECONDS).toFloat()
        } else {
            0f
        }
        return PixelMaidPose(blink, tilt, 1f + breath - nod)
    }

    private companion object {
        const val NOD_SECONDS = 0.32
    }
}
