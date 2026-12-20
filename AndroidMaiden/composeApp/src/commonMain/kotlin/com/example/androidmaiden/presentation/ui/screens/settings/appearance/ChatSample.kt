package com.example.androidmaiden.presentation.ui.screens.settings.appearance

import androidx.compose.foundation.BorderStroke
import com.example.androidmaiden.domain.service.WaveformFrame
import com.example.androidmaiden.presentation.ui.screens.interaction.components.AudioVisualizer
import com.example.androidmaiden.presentation.ui.screens.interaction.components.VoiceWaveformStyle
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.androidmaiden.domain.model.ChatDisplaySettings
import com.example.androidmaiden.domain.model.ChatViewMode
import com.example.androidmaiden.platform.stringResource
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import com.example.androidmaiden.presentation.ui.screens.interaction.components.ChatAvatarBadge
import com.example.androidmaiden.presentation.ui.screens.interaction.surfaceColor
import com.example.androidmaiden.presentation.ui.theme.core.*
import kotlinx.coroutines.CancellationException

internal enum class Playback { IDLE, PLAYING, FAILED }

/** Localized examples only. No chat session, message IDs or draft state are involved. */
@Composable
internal fun ChatSample(
    settings: ChatDisplaySettings,
    engineId: String,
    voiceStyle: String? = null,
    sharedPlayback: MutableState<Playback>? = null,
    onConversation: (() -> Unit)? = null,
    playSample: (suspend (String, String) -> Unit)?
) {
    val colors = MaterialTheme.colorScheme
    val virtual = settings.viewMode == ChatViewMode.VIRTUAL
    val prompt = stringResource("settings_sample_question")
    val heading = stringResource("settings_sample_heading")
    val reply = stringResource("settings_sample_reply")
    val spoken = "$heading $reply"
    val speechAvailable = playSample != null
    val fallback = remember(engineId, spoken, speechAvailable) { mutableStateOf(Playback.IDLE) }
    var playback by (sharedPlayback ?: fallback)
    if (playback == Playback.PLAYING && playSample != null) {
        LaunchedEffect(engineId, spoken) {
            try {
                playSample(engineId, spoken)
                playback = Playback.IDLE
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                playback = Playback.FAILED
            }
        }
    }
    Surface(
        Modifier.fillMaxWidth().padding(horizontal = AppSpacing.large, vertical = AppSpacing.small),
        color = settings.background.surfaceColor(), contentColor = colors.onSurface,
        border = BorderStroke(AppSpacing.hairline, colors.chatOutline), shape = MaterialTheme.shapes.large
    ) {
        Column(Modifier.padding(horizontal = AppSpacing.medium, vertical = AppSpacing.small),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.small)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource("settings_preview"), Modifier.weight(1f),
                    style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant)
                if (voiceStyle != null && onConversation != null) {
                    IconButton(onConversation) {
                        Icon(Icons.Default.Forum, stringResource("chat_preview_conversation"))
                    }
                }
                if (speechAvailable) {
                    val playing = playback == Playback.PLAYING
                    IconButton(onClick = { playback = if (playing) Playback.IDLE else Playback.PLAYING }) {
                        Icon(if (playing) Icons.Default.Stop else Icons.Default.PlayArrow,
                            stringResource(if (playing) "settings_sample_stop" else "settings_sample_play"))
                    }
                }
            }
            if (playback == Playback.FAILED) {
                Text(stringResource("settings_sample_failed"), color = colors.error, style = MaterialTheme.typography.bodySmall)
            }
            if (voiceStyle != null || playback == Playback.PLAYING) {
                val frames = remember { mutableStateOf(WaveformFrame(0.4f)) }
                if (voiceStyle != "off") {
                    LaunchedEffect(playback, voiceStyle) {
                        val start = withFrameMillis { it }
                        do {
                            val elapsed = withFrameMillis { it } - start
                            frames.value = WaveformFrame(if (playback == Playback.PLAYING) 0.85f else 0.35f, elapsedMillis = elapsed)
                        } while (playback == Playback.PLAYING || elapsed < 900)
                    }
                    AudioVisualizer(frames, if (voiceStyle == "wave") VoiceWaveformStyle.RIBBON else VoiceWaveformStyle.BARS,
                        false, Modifier.fillMaxWidth().height(AppSpacing.section * 2))
                }
                Text(spoken, style = MaterialTheme.typography.bodyMedium)
                return@Column
            }
            if (virtual) {
                Surface(Modifier.align(Alignment.CenterHorizontally), shape = CircleShape,
                    color = colors.primaryContainer, contentColor = colors.onPrimaryContainer) {
                    Icon(Icons.Default.SmartToy, null, Modifier.padding(AppSpacing.small).size(AppSpacing.section + AppSpacing.medium))
                }
            } else {
                Surface(Modifier.align(Alignment.End), shape = MaterialTheme.shapes.large,
                    color = colors.chatOutgoing, contentColor = colors.onSurface) {
                    Text(prompt, Modifier.padding(horizontal = AppSpacing.medium, vertical = AppSpacing.small),
                        style = MaterialTheme.typography.bodyMedium)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(AppSpacing.small)) {
                if (!virtual) ChatAvatarBadge(companion = true)
                val text = @Composable {
                    // This fixed example only needs bold emphasis. Avoid parsing a live transcript.
                    val example = buildAnnotatedString {
                        if (settings.richMarkdown) {
                            withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(heading) }
                        } else {
                            append(heading)
                        }
                        append("\n")
                        append(reply)
                    }
                    Text(example, style = MaterialTheme.typography.bodyMedium)
                }
                if (settings.anchoredParagraphs) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(AppSpacing.tiny)) {
                        Text(stringResource("character_avatar_name"), style = MaterialTheme.typography.labelLarge,
                            color = colors.primary)
                        text()
                    }
                } else {
                    Surface(Modifier.weight(1f, fill = virtual), shape = MaterialTheme.shapes.large,
                        color = if (virtual) colors.chatPanel else colors.chatIncoming,
                        contentColor = colors.onSurface, border = BorderStroke(AppSpacing.hairline, colors.chatOutline)) {
                        Column(Modifier.padding(horizontal = AppSpacing.medium, vertical = AppSpacing.small)) { text() }
                    }
                }
            }
        }
    }
}
