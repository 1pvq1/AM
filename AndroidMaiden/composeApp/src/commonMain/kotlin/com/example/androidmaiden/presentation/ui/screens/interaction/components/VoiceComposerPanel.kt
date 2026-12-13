package com.example.androidmaiden.presentation.ui.screens.interaction.components

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.androidmaiden.domain.service.*
import com.example.androidmaiden.platform.limitVoiceMotion
import com.example.androidmaiden.platform.stringResource
import com.example.androidmaiden.presentation.ui.components.AdaptiveActionButton
import com.example.androidmaiden.presentation.ui.theme.core.ChatSpacing
import com.example.androidmaiden.presentation.ui.theme.core.withTabularFigures
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.sample

@OptIn(FlowPreview::class)
@Composable
internal fun VoiceComposerPanel(
    state: VoiceState,
    frames: Flow<WaveformFrame>,
    visualization: String,
    recording: Boolean,
    retry: () -> Unit,
    finish: () -> Unit,
    discard: () -> Unit,
    keyboard: () -> Unit
) {
    var style by rememberSaveable(visualization) { mutableStateOf(if (visualization == "wave") VoiceWaveformStyle.RIBBON else VoiceWaveformStyle.BARS) }
    if (!state.isCapturing && state !is VoiceState.Error && state !is VoiceState.Interrupted) return
    val waveform = frames.collectAsState(WaveformFrame(0f))
    val seconds by remember(frames) { frames.map { it.elapsedMillis / 1_000 }.distinctUntilChanged() }.collectAsState(0L)
    val level by remember(frames) { frames.sample(250).map { (it.level * 20).toInt() * 5 }.distinctUntilChanged() }.collectAsState(0)
    val limited = limitVoiceMotion()
    VoiceComposerContent(state, waveform, seconds, level, limited, style, retry, finish, discard, keyboard, showMeter = visualization != "off", recording = recording) {
        style = if (style == VoiceWaveformStyle.BARS) VoiceWaveformStyle.RIBBON else VoiceWaveformStyle.BARS
    }
}

@Composable
internal fun VoiceComposerContent(
    state: VoiceState,
    frames: State<WaveformFrame>,
    elapsedSeconds: Long,
    levelPercent: Int,
    limited: Boolean,
    style: VoiceWaveformStyle,
    retry: () -> Unit,
    finish: () -> Unit,
    discard: () -> Unit,
    keyboard: () -> Unit,
    showMeter: Boolean = true,
    recording: Boolean = false,
    toggleStyle: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val listening = state is VoiceState.Listening
    val error = state as? VoiceState.Error
    val partial = when (state) {
        is VoiceState.Listening -> state.partial
        is VoiceState.Transcribing -> state.partial
        else -> null
    }
    val title = when (state) {
        is VoiceState.Initializing -> "chat_voice_preparing"
        is VoiceState.Listening -> if (recording) "media_recording" else "chat_voice_listening"
        is VoiceState.Transcribing -> "chat_voice_transcribing"
        is VoiceState.Interrupted -> "chat_voice_interrupted"
        is VoiceState.Error -> when (state.problem) {
            SttProblem.UNAVAILABLE -> "chat_voice_unavailable"
            SttProblem.PERMISSION -> "chat_voice_permission"
            SttProblem.NO_SPEECH -> "chat_voice_no_speech"
            SttProblem.TIMEOUT -> "chat_voice_timeout"
            SttProblem.INPUT, SttProblem.RECOGNITION -> "chat_voice_failed"
        }
        else -> return
    }

    Surface(
        modifier = Modifier.fillMaxWidth().padding(
            start = ChatSpacing.small, end = ChatSpacing.small, top = ChatSpacing.small
        ),
        color = colors.surfaceContainerHigh,
        shape = MaterialTheme.shapes.medium
    ) {
        Column(
            Modifier.padding(start = ChatSpacing.medium, end = ChatSpacing.small, top = ChatSpacing.small),
            verticalArrangement = Arrangement.spacedBy(ChatSpacing.tiny)
        ) {
            FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(ChatSpacing.tiny),
                itemVerticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    Modifier.padding(end = ChatSpacing.small),
                    horizontalArrangement = Arrangement.spacedBy(ChatSpacing.small),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        if (error == null) Icons.Default.Mic else Icons.Default.ErrorOutline,
                        contentDescription = null,
                        tint = if (error == null) colors.primary else colors.error,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(stringResource(title), style = MaterialTheme.typography.labelLarge)
                }
                if (listening) {
                    val duration = "${elapsedSeconds / 60}:${(elapsedSeconds % 60).toString().padStart(2, '0')}"
                    val confidence = partial?.confidence?.let {
                        stringResource("chat_voice_confidence", (it * 100).toInt())
                    }
                    Text(
                        listOfNotNull(duration, stringResource("chat_voice_level", levelPercent), confidence)
                            .joinToString("  ·  "),
                        style = MaterialTheme.typography.labelSmall.withTabularFigures(),
                        color = colors.onSurfaceVariant
                    )
                }
            }
            if (state.isCapturing && showMeter) {
                AudioVisualizer(
                    frames, style, limited || !listening,
                    Modifier.fillMaxWidth().height(if (style == VoiceWaveformStyle.BARS) 28.dp else 40.dp)
                        .padding(end = ChatSpacing.small)
                )
            }
            val saved = error?.draftPreserved == true || (state as? VoiceState.Interrupted)?.draftPreserved == true
            val detail = partial?.text ?: if (saved) stringResource("chat_voice_draft_kept") else null
            if (detail != null) {
                Text(detail, style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                FlowRow(horizontalArrangement = Arrangement.End, itemVerticalAlignment = Alignment.CenterVertically) {
                    if (listening && !limited && showMeter) {
                        val switchLabel = if (style == VoiceWaveformStyle.BARS) "chat_voice_ribbon" else "chat_voice_bars"
                        AdaptiveActionButton(
                            if (style == VoiceWaveformStyle.BARS) Icons.Default.Waves else Icons.Default.GraphicEq,
                            stringResource(switchLabel), onClick = toggleStyle
                        )
                    }
                    if (listening && !recording) {
                        AdaptiveActionButton(Icons.Default.Keyboard, stringResource("chat_voice_keyboard"), onClick = keyboard)
                    }
                    AdaptiveActionButton(
                        Icons.Default.Close, stringResource(if (state.isCapturing) "chat_voice_discard" else "chat_voice_dismiss"),
                        onClick = discard
                    )
                    if (listening) {
                        AdaptiveActionButton(
                            Icons.Default.Check, stringResource(if (recording) "media_keep" else "chat_voice_commit"), onClick = finish,
                            tooltip = stringResource(if (recording) "media_keep" else "chat_voice_commit_tooltip"), prominent = true
                        )
                    } else if (error?.recoverable == true) {
                        AdaptiveActionButton(
                            Icons.Default.Refresh, stringResource("chat_voice_retry"), onClick = retry, prominent = true
                        )
                    }
                }
            }
        }
    }
}
