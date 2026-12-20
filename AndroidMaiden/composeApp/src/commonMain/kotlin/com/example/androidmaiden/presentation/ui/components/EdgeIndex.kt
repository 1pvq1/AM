package com.example.androidmaiden.presentation.ui.components

import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import com.example.androidmaiden.presentation.ui.theme.core.AppSpacing
import com.example.androidmaiden.presentation.ui.theme.core.withTabularFigures
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

data class IndexAnchor<T>(val id: String, val shortLabel: String, val fullLabel: String, val target: T)

/** The host owns scrolling. Observing a change in active never triggers another jump. */
@Composable
fun <T> BoxScope.EdgeIndex(
    anchors: List<IndexAnchor<T>>,
    active: Int,
    scrolling: Boolean,
    description: String,
    onJump: (T) -> Unit
) {
    if (anchors.size < 2) return
    var drag by remember(anchors) { mutableStateOf<Int?>(null) }
    var focused by remember { mutableStateOf(false) }
    var visible by remember { mutableStateOf(false) }
    val jump by rememberUpdatedState(onJump)
    val selected = (drag ?: active).coerceIn(anchors.indices)
    val anchor = anchors[selected]
    val currentAnchor = rememberUpdatedState(anchor)
    LaunchedEffect(active, scrolling, drag) {
        visible = true
        if (!scrolling && drag == null) {
            delay(1100)
            visible = false
        }
    }
    val expanded = visible || focused || drag != null
    val colors = MaterialTheme.colorScheme
    fun move(index: Int) = jump(anchors[index.coerceIn(anchors.indices)].target)
    BoxWithConstraints(Modifier.align(Alignment.CenterEnd).fillMaxHeight(.84f)) {
        val track = (maxHeight - 48.dp).coerceAtLeast(0.dp)
        val fraction = selected.toFloat() / anchors.lastIndex
        val y = track * fraction
        if (drag != null) {
            Surface(
                Modifier.align(Alignment.TopEnd).offset(y = y).padding(end = 52.dp),
                shape = MaterialTheme.shapes.large, color = colors.primaryContainer
            ) {
                Text(anchor.fullLabel, Modifier.padding(AppSpacing.medium),
                    style = MaterialTheme.typography.titleSmall.withTabularFigures())
            }
        }
        Box(
            Modifier.align(Alignment.TopEnd).offset(y = y).size(48.dp)
                .semantics {
                    contentDescription = description
                    stateDescription = anchor.fullLabel
                    progressBarRangeInfo = ProgressBarRangeInfo(selected.toFloat(), 0f..anchors.lastIndex.toFloat(), anchors.size - 2)
                    setProgress { move(it.roundToInt()); true }
                }
                .onFocusChanged { focused = it.isFocused }
                .onPreviewKeyEvent {
                    if (it.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    when (it.key) {
                        Key.DirectionUp -> move(selected - 1)
                        Key.DirectionDown -> move(selected + 1)
                        Key.MoveHome -> move(0)
                        Key.MoveEnd -> move(anchors.lastIndex)
                        else -> return@onPreviewKeyEvent false
                    }
                    true
                }.focusable()
                .pointerInput(anchors, track) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        down.consume()
                        val start = anchors.indexOfFirst { it.id == currentAnchor.value.id }.coerceAtLeast(0)
                        var distance = 0f
                        drag = start
                        val step = track.toPx().coerceAtLeast(1f) / anchors.lastIndex
                        try {
                            while (true) {
                                val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) break
                                distance += change.position.y - change.previousPosition.y
                                val next = (start + (distance / step).roundToInt()).coerceIn(anchors.indices)
                                if (next != drag) {
                                    drag = next
                                    move(next)
                                }
                                change.consume()
                            }
                        } finally {
                            drag = null
                        }
                    }
                }, contentAlignment = Alignment.CenterEnd
        ) {
            Surface(shape = CircleShape, color = if (expanded) colors.primary else colors.outlineVariant) {
                if (expanded) Text(anchor.shortLabel, Modifier.padding(AppSpacing.small),
                    style = MaterialTheme.typography.labelMedium.withTabularFigures())
                else Spacer(Modifier.size(AppSpacing.small, AppSpacing.section))
            }
        }
    }
}
