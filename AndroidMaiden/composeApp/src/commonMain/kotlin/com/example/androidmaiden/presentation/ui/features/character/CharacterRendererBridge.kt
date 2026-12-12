package com.example.androidmaiden.presentation.ui.features.character

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.structuralEqualityPolicy
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.example.androidmaiden.domain.character.ActionId
import com.example.androidmaiden.domain.character.ActionRegistry
import com.example.androidmaiden.domain.character.AnimationDirector
import com.example.androidmaiden.domain.character.CharacterBackend
import com.example.androidmaiden.domain.character.CharacterInput
import com.example.androidmaiden.domain.character.CharacterPointer
import com.example.androidmaiden.domain.character.CharacterRenderState
import com.example.androidmaiden.domain.character.RendererBinding
import com.example.androidmaiden.domain.character.characterBackend
import com.example.androidmaiden.domain.model.AvatarArtStyle
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

internal const val ReplyNodScale = 0.028f

internal interface NativeCharacterRenderer {
    @Composable
    fun Render(
        readFrame: () -> CharacterRenderState,
        bindingFor: (ActionId) -> RendererBinding?,
        zoom: Float,
        modifier: Modifier
    )
}

internal fun interface NativeCharacterRendererFactory {
    fun renderer(backend: CharacterBackend): NativeCharacterRenderer?
}

internal expect fun platformCharacterRenderers(): NativeCharacterRendererFactory

internal data class CharacterRenderTarget(
    val backend: CharacterBackend,
    val native: NativeCharacterRenderer? = null
)

internal fun resolveCharacterRenderer(
    fallback: CharacterBackend,
    requested: CharacterBackend,
    catalog: ActionRegistry?,
    factory: NativeCharacterRendererFactory
): CharacterRenderTarget {
    if ((requested == CharacterBackend.RIVE || requested == CharacterBackend.CUBISM) &&
        catalog?.get(requested, ActionId.Idle) != null) {
        factory.renderer(requested)?.let { return CharacterRenderTarget(requested, it) }
    }
    return CharacterRenderTarget(fallback)
}

/** Lifecycle and viewport adapter. The director owns playback and stays mounted across style/layout changes. */
@Composable
internal fun CharacterCanvas(
    director: AnimationDirector?,
    artStyle: AvatarArtStyle,
    modifier: Modifier = Modifier,
    zoom: Float = 0f,
    playing: Boolean = true,
    staticPose: Boolean = false,
    requestedBackend: CharacterBackend = artStyle.characterBackend,
    expressionPreview: ExpressionPreviewLayers? = null,
    backdrop: Boolean = false,
    renderOverride: (@Composable (readFrame: () -> CharacterRenderState, modifier: Modifier) -> Unit)? = null
) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val catalog = director?.registry?.collectAsState()?.value
    val frame = if (staticPose) null else director?.state?.collectAsState()
    val neutral = remember { CharacterRenderState() }
    val readFrame = remember(frame) { { frame?.value ?: neutral } }
    val currentZoom by rememberUpdatedState(zoom)
    val factory = remember { platformCharacterRenderers() }
    val target = remember(artStyle, requestedBackend, catalog) {
        resolveCharacterRenderer(artStyle.characterBackend, requestedBackend, catalog, factory)
    }
    val action by remember(readFrame) { derivedStateOf(structuralEqualityPolicy()) { readFrame().body.action } }
    val bound = catalog?.get(target.backend, action)
    val illustrationBinding = (bound?.binding as? RendererBinding.IllustrationFrames).takeUnless { staticPose }
    val illustration = if (target.backend == CharacterBackend.ILLUSTRATION_FRAMES && renderOverride == null) {
        rememberIllustrationImages(illustrationBinding)
    } else null
    val currentPlaying by rememberUpdatedState(playing && !staticPose && illustration?.loading != true)

    LaunchedEffect(director, artStyle, target.backend) {
        director?.submit(CharacterInput.UseBackend(target.backend))
    }
    LaunchedEffect(director, lifecycle) {
        if (director == null) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            director.submit(CharacterInput.Visibility(true))
            try {
                snapshotFlow { currentPlaying }.collectLatest { enabled ->
                    director.submit(CharacterInput.Playing(enabled))
                    if (enabled) {
                        while (isActive) director.frame(withFrameNanos { it })
                    }
                }
            } finally {
                withContext(NonCancellable) { director.submit(CharacterInput.Visibility(false)) }
            }
        }
    }

    val diagnostics = renderOverride != null
    val illustrated = target.backend == CharacterBackend.LAYERED && !diagnostics
    val surface = modifier.pointerInput(director, illustrated, diagnostics, target.backend, staticPose, backdrop) {
        val flatArtwork = target.backend == CharacterBackend.PIXEL_ATLAS || target.backend == CharacterBackend.ILLUSTRATION_FRAMES
        if (staticPose || director == null || (flatArtwork && !diagnostics)) {
            return@pointerInput
        }
        try {
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent()
                    val pointer = event.changes.firstOrNull() ?: continue
                    val touch = pointer.type == PointerType.Touch
                    if (event.type == PointerEventType.Exit || (touch && event.type == PointerEventType.Release)) {
                        director.updatePointer(null)
                    } else if (size.width > 0 && size.height > 0 &&
                        (event.type == PointerEventType.Enter || event.type == PointerEventType.Move ||
                            (touch && event.type == PointerEventType.Press))) {
                        director.updatePointer(if (illustrated) {
                            val stage = Size(size.width.toFloat(), size.height.toFloat())
                            val camera = avatarCamera(artStyle, stage, currentZoom, AvatarCameraMargin.toPx(), backdrop)
                            detailedAvatarPointer(pointer.position, camera)
                        } else {
                            CharacterPointer(pointer.position.x, pointer.position.y, size.width.toFloat(), size.height.toFloat())
                        })
                    }
                }
            }
        } finally {
            director.updatePointer(null)
        }
    }

    when {
        renderOverride != null -> renderOverride(readFrame, surface)
        target.native != null -> target.native.Render(readFrame, { catalog?.get(target.backend, it)?.binding }, zoom, surface)
        artStyle == AvatarArtStyle.DETAILED_SVG -> SvgAvatar(bound, readFrame, zoom, surface, expressionPreview, backdrop)
        artStyle == AvatarArtStyle.DETAILED_25D -> DetailedAvatar(bound, readFrame, zoom, surface, expressionPreview, backdrop)
        illustration != null -> IllustrationAvatar(illustration, illustrationBinding, readFrame, zoom, surface)
        else -> CharacterSprite(bound, readFrame, zoom, surface)
    }
}
