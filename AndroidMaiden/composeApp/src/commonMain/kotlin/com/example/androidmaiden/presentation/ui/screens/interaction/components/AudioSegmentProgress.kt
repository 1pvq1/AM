package com.example.androidmaiden.presentation.ui.screens.interaction.components

import com.example.androidmaiden.presentation.privacy.LocalDeveloperDisplay
import com.example.androidmaiden.presentation.privacy.LocalPrivacy
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import com.example.androidmaiden.domain.model.ChatMessage
import com.example.androidmaiden.domain.service.*
import com.example.androidmaiden.platform.limitVoiceMotion
import com.example.androidmaiden.platform.stringResource
import com.example.androidmaiden.presentation.ui.components.AdaptiveActionButton
import com.example.androidmaiden.presentation.ui.screens.interaction.*
import com.example.androidmaiden.presentation.ui.theme.core.*
import kotlinx.coroutines.delay

private val timingAnnotation = Regex("""(?im)^\s*(?:\[(?:song|(?:window:)?\d{1,4}:[0-5]\d(?:[.:]\d{1,3})?)]|```(?:lyrics|lrc)?)[ \t]*""")

internal fun segmentTime(millis: Long): String {
    val seconds = millis / 1000
    return "${(seconds / 60).toString().padStart(2, '0')}:${(seconds % 60).toString().padStart(2, '0')}"
}

@Composable
internal fun TurnIndicator(turn: ChatTurnProgress, limited: Boolean = limitVoiceMotion()) {
    val display = LocalDeveloperDisplay.current
    val audio = turn.audio
    val colors = MaterialTheme.colorScheme
    if (turn.phase == TurnPhase.STREAMING || turn.phase == TurnPhase.COMPLETED) return
    val label = when (turn.phase) {
        TurnPhase.DISPATCHING -> stringResource("turn_dispatch")
        TurnPhase.PREPARING -> stringResource("turn_prepare")
        TurnPhase.LOADING -> stringResource("turn_load", turn.model?.takeIf { display.model && !LocalPrivacy.current.active } ?: stringResource("audio_model"))
        TurnPhase.SEGMENTS -> stringResource(when (audio?.intent) {
            AudioIntent.TRANSLATE -> "turn_translate"
            AudioIntent.TRANSCRIBE, AudioIntent.LYRICS, AudioIntent.SPEECH -> "turn_transcribe"
            else -> "turn_audio"
        })
        TurnPhase.THINKING -> stringResource("thinking_mode") + "…"
        TurnPhase.ASSEMBLING -> stringResource("turn_assemble")
        else -> stringResource("turn_process")
    }
    Surface(Modifier.widthIn(max = ChatLayout.bubbleWidth).fillMaxWidth(),
        color = colors.chatIncoming, shape = MaterialTheme.shapes.large) {
        Column(Modifier.padding(ChatSpacing.medium), verticalArrangement = Arrangement.spacedBy(ChatSpacing.small)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(ChatSpacing.small)) {
                if (limited) Icon(Icons.Default.HourglassTop, null, Modifier.size(ChatLayout.iconSize), tint = colors.primary)
                else CircularProgressIndicator(Modifier.size(ChatLayout.iconSize), strokeWidth = ChatSpacing.ringStroke)
                Text(label, Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
                    style = MaterialTheme.typography.titleSmall)
                if (audio?.total != null) Text("${audio.segments.size} / ${audio.total}",
                    style = MaterialTheme.typography.labelMedium.withTabularFigures())
                if (display.developer && display.timing) Elapsed(turn)
            }
            if (audio != null && turn.phase != TurnPhase.ASSEMBLING) AudioSegmentProgress(audio, limited)
        }
    }
}

@Composable
private fun Elapsed(turn: ChatTurnProgress) {
    val elapsed by produceState(0L, turn.generation) {
        while (true) {
            value = turn.started.elapsedNow().inWholeMilliseconds
            delay(1000)
        }
    }
    Text(segmentTime(elapsed), style = MaterialTheme.typography.labelMedium.withTabularFigures(),
        color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
internal fun AudioSegmentProgress(
    state: AudioProcessingState, limited: Boolean, initiallyFollowing: Boolean = true
) {
    val list = rememberLazyListState()
    val diagnostics = LocalDeveloperDisplay.current.developer
    var follow by remember { mutableStateOf(initiallyFollowing) }
    val active = state.active?.index
    val manual = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput && available.y != 0f) follow = false
                return Offset.Zero
            }
        }
    }
    LaunchedEffect(active, follow) {
        if (active != null && follow) {
            // Keep a little preceding context even if the previous segment spans several screens.
            val offset = -list.layoutInfo.viewportSize.height / 4
            if (limited) list.scrollToItem(active, offset) else list.animateScrollToItem(active, offset)
        }
    }
    val total = state.total
    if (total != null && total > 0 && state.active != null) {
        LinearProgressIndicator(progress = { state.completed.toFloat() / total }, modifier = Modifier.fillMaxWidth())
    } else if (!limited && total == null) LinearProgressIndicator(Modifier.fillMaxWidth())
    val colors = MaterialTheme.colorScheme
    LazyColumn(Modifier.fillMaxWidth().heightIn(max = ChatLayout.segmentHeight).nestedScroll(manual),
        state = list, verticalArrangement = Arrangement.spacedBy(ChatSpacing.small)) {
        items(total ?: (state.segments.size + 1), key = { it }) { index ->
            val row = state.segments.getOrNull(index)
            val status = row?.status ?: SegmentStatus.PENDING
            val target = when (status) {
                SegmentStatus.ACTIVE -> colors.primary
                SegmentStatus.INTERRUPTED -> colors.error
                SegmentStatus.PENDING -> colors.outline
                SegmentStatus.DONE -> colors.onSurfaceVariant
            }
            val color by animateColorAsState(target, tween(if (limited) 0 else ChatMotion.emphasisMillis))
            val start = row?.startMillis ?: if (total != null) index * 19_000L else null
            Row(Modifier.fillMaxWidth().padding(vertical = ChatSpacing.tiny),
                horizontalArrangement = Arrangement.spacedBy(ChatSpacing.small)) {
                Text(start?.let(::segmentTime) ?: "—", Modifier.width(ChatLayout.segmentTime), color = color,
                    style = MaterialTheme.typography.labelMedium.withTabularFigures())
                val words = remember(row?.text, diagnostics, state.intent) {
                    if (diagnostics || state.intent == AudioIntent.ASK) row?.text
                    else row?.text?.replace(timingAnnotation, "")?.trim()
                }
                Text(words?.takeIf { it.isNotBlank() } ?: stringResource(when (status) {
                    SegmentStatus.DONE -> "turn_silence"
                    SegmentStatus.ACTIVE -> "turn_process"
                    SegmentStatus.INTERRUPTED -> "turn_partial"
                    SegmentStatus.PENDING -> "turn_wait"
                }), Modifier.weight(1f), color = color, style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (status == SegmentStatus.ACTIVE) FontWeight.SemiBold else FontWeight.Normal)
            }
        }
    }
    if (!follow && active != null) AdaptiveActionButton(Icons.Default.KeyboardDoubleArrowDown,
        stringResource("turn_follow"), onClick = { follow = true })
}

@Composable
internal fun SavedSegments(workspace: CharacterInteractionViewModel, message: ChatMessage) {
    val intent = message.audioIntent?.let { AudioIntent.valueOf(it) } ?: return
    val rows by produceState(emptyList<AudioSegment>(), message.id, message.status) {
        value = workspace.savedSegments(message.id)
    }
    if (rows.isEmpty()) return
    var open by remember(message.id) { mutableStateOf(false) }
    AdaptiveActionButton(Icons.Default.ViewList, stringResource("turn_view"), onClick = { open = true })
    if (open) AlertDialog(onDismissRequest = { open = false },
        title = { Text(stringResource("turn_view")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(ChatSpacing.medium)) {
                AudioSegmentProgress(AudioProcessingState(intent, rows, rows.size, rows.last().endMillis),
                    limited = true, initiallyFollowing = false)
            }
        },
        confirmButton = {
            AdaptiveActionButton(Icons.Default.Close, stringResource("turn_hide"), onClick = { open = false })
        })
}
