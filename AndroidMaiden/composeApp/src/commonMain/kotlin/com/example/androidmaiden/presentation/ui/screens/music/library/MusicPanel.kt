package com.example.androidmaiden.presentation.ui.screens.music.library

import com.example.androidmaiden.presentation.ui.screens.music.musicResizeCursor
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.interaction.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import com.example.androidmaiden.domain.model.MusicPanelLayoutMode
import com.example.androidmaiden.domain.model.MusicPanelPreferences
import com.example.androidmaiden.platform.stringResource
import com.example.androidmaiden.presentation.ui.adaptive.WindowSizeCategory
import com.example.androidmaiden.presentation.ui.adaptive.WindowSizeClass
import com.example.androidmaiden.presentation.ui.theme.core.AppSpacing
import com.example.androidmaiden.presentation.ui.theme.core.MusicTokens as Tokens
import kotlin.math.abs

internal enum class PanelTier { Peek, Half, Expanded }

internal fun panelTier(width: Dp) = when {
    width >= Tokens.expandedThreshold -> PanelTier.Expanded
    width >= Tokens.standardThreshold -> PanelTier.Half
    else -> PanelTier.Peek
}

internal val LocalPanelTier = staticCompositionLocalOf { PanelTier.Half }

internal class PanelBounds(val viewport: Dp, preferred: MusicPanelLayoutMode) {
    val split = preferred == MusicPanelLayoutMode.RESIZABLE_SPLIT &&
        WindowSizeClass.calculate(viewport, viewport).widthCategory == WindowSizeCategory.Expanded
    val mode = if (split) MusicPanelLayoutMode.RESIZABLE_SPLIT else MusicPanelLayoutMode.OVERLAY_DRAWER
    val min = if (split) maxOf(Tokens.peekWidth, viewport * Tokens.minSplit) else minOf(Tokens.peekWidth, viewport)
    val max = if (split) minOf(viewport - Tokens.peekWidth, viewport * Tokens.maxSplit)
        else minOf(viewport, Tokens.expandedWidth)
    val stops = listOf(min, Tokens.standardWidth.coerceIn(min, max), max).distinct()
    fun snap(width: Dp) = if (split) width.coerceIn(min, max) else stops.minBy { abs((it - width).value) }
    fun initial(prefs: MusicPanelPreferences): Dp = if (split) snap(viewport * prefs.splitFraction)
        else snap(prefs.drawerWidthDp?.dp ?: Tokens.standardWidth)
    fun stored(width: Dp) = if (split) width / viewport else width.value
}

@Composable
internal fun MusicPanelFrame(
    open: Boolean,
    prefs: MusicPanelPreferences,
    resize: (MusicPanelLayoutMode, Float) -> Unit,
    dismiss: () -> Unit,
    player: @Composable () -> Unit,
    content: @Composable () -> Unit
) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val bounds = remember(maxWidth, prefs.mode) { PanelBounds(maxWidth, prefs.mode) }
        var target by remember(bounds, prefs) { mutableStateOf(bounds.initial(prefs)) }
        var drag by remember(bounds, open) { mutableStateOf<Dp?>(null) }
        val settled by animateDpAsState(drag ?: target,
            if (drag == null) tween(Tokens.viewFadeMs) else snap(), label = "Panel snap")
        val width = (drag ?: settled).coerceIn(bounds.min, bounds.max)
        val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
        val density = LocalDensity.current
        fun commit(next: Dp) {
            target = bounds.snap(next)
            drag = null
            resize(bounds.mode, bounds.stored(target))
        }
        val splitWidth = if (open && bounds.split) width else 0.dp
        Box(Modifier.fillMaxSize().padding(end = splitWidth)) { player() }
        if (open && !bounds.split) {
            Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.scrim.copy(
                alpha = Tokens.scrimAlpha * (width / bounds.viewport)))
                .clickable(remember { MutableInteractionSource() }, indication = null,
                    onClickLabel = stringResource("catalog_close"), onClick = dismiss))
        }
        AnimatedVisibility(
            visible = open, modifier = Modifier.align(Alignment.CenterEnd),
            enter = slideInHorizontally(tween(Tokens.viewFadeMs)) { if (rtl) -it else it },
            exit = slideOutHorizontally(tween(Tokens.viewFadeMs)) { if (rtl) -it else it }
        ) {
            Surface(Modifier.width(width).fillMaxHeight()) {
                Row {
                    if (bounds.stops.size > 1) {
                        val draggable = rememberDraggableState { delta ->
                            val change = with(density) { delta.toDp() }
                            drag = ((drag ?: width) + if (rtl) change else -change).coerceIn(bounds.min, bounds.max)
                        }
                        PanelGrip(bounds, width, drag != null,
                            Modifier.draggable(draggable, Orientation.Horizontal,
                                onDragStopped = { drag?.let { commit(it) } }), ::commit)
                    }
                    Box(Modifier.weight(1f).fillMaxHeight()) {
                        CompositionLocalProvider(LocalPanelTier provides panelTier(width)) { content() }
                    }
                }
            }
        }
    }
}

@Composable
private fun PanelGrip(bounds: PanelBounds, width: Dp, dragging: Boolean, drag: Modifier, commit: (Dp) -> Unit) {
    val source = remember { MutableInteractionSource() }
    val hover by source.collectIsHoveredAsState()
    val focus by source.collectIsFocusedAsState()
    val active = hover || dragging || focus
    val colors = MaterialTheme.colorScheme
    val description = stringResource("music_resize")
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    fun step(grow: Boolean) {
        val stop = if (grow) bounds.stops.firstOrNull { it > width } else bounds.stops.lastOrNull { it < width }
        commit(stop ?: if (grow) bounds.max else bounds.min)
    }
    Box(Modifier.width(Tokens.panelHandle).fillMaxHeight().musicResizeCursor().hoverable(source)
        .onPreviewKeyEvent {
            if (it.type != KeyEventType.KeyDown) false else when (it.key) {
                Key.DirectionLeft -> { step(!rtl); true }
                Key.DirectionRight -> { step(rtl); true }
                else -> false
            }
        }.focusable(interactionSource = source).semantics {
            contentDescription = description
            progressBarRangeInfo = ProgressBarRangeInfo(width.value, bounds.min.value..bounds.max.value)
            setProgress { commit(it.dp); true }
        }.then(drag), contentAlignment = Alignment.Center) {
        Box(Modifier.fillMaxHeight().width(AppSpacing.hairline)
            .background(if (active) colors.primary else colors.outlineVariant))
        if (active || !bounds.split) {
            Box(Modifier.width(AppSpacing.tiny).height(Tokens.panelGrip)
                .background(if (active) colors.primary else colors.outline, MaterialTheme.shapes.extraLarge))
        }
    }
}
