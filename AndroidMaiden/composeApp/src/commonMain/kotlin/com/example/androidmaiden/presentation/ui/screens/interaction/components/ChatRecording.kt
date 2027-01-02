package com.example.androidmaiden.presentation.ui.screens.interaction.components

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.example.androidmaiden.data.repository.*
import com.example.androidmaiden.domain.model.ChatMessage
import com.example.androidmaiden.domain.model.Screen
import com.example.androidmaiden.platform.stringResource
import com.example.androidmaiden.presentation.privacy.*
import com.example.androidmaiden.presentation.ui.components.*
import com.example.androidmaiden.presentation.ui.screens.fileSystem.*
import com.example.androidmaiden.presentation.ui.screens.interaction.LocalChatWorkspace
import com.example.androidmaiden.presentation.ui.screens.music.*
import com.example.androidmaiden.presentation.ui.screens.music.lyrics.LyricReader
import com.example.androidmaiden.presentation.ui.screens.music.lyrics.MusicLyrics
import com.example.androidmaiden.presentation.ui.screens.music.lyrics.looksLikeRefrain
import com.example.androidmaiden.presentation.ui.screens.music.player.MusicTrack
import com.example.androidmaiden.presentation.ui.theme.core.*
import kotlinx.coroutines.CancellationException

@Composable
private fun RecordingSource(prompt: Long, content: @Composable (MusicTrack?) -> Unit) {
    val workspace = LocalChatWorkspace.current
    if (LocalPrivacy.current.active || workspace == null) {
        content(null)
        return
    }
    val session = workspace.currentSessionId
    var retry by remember(prompt) { mutableIntStateOf(0) }
    val loaded by produceState<Result<MusicTrack?>?>(null, prompt, session, retry) {
        value = null
        value = try {
            Result.success(workspace.recording(session, prompt))
        } catch (failure: Exception) {
            if (failure is CancellationException) throw failure
            Result.failure(failure)
        }
    }
    if (loaded?.isFailure == true) {
        AdaptiveActionButton(Icons.Default.Refresh, stringResource("music_failed"), onClick = { retry++ })
    }
    content(loaded?.getOrNull())
}

@Composable
internal fun SentAudio(prompt: Long) {
    if (LocalPrivacy.current.active) {
        ProtectionHint()
        return
    }
    RecordingSource(prompt) { track ->
        val music = LocalMusic.current
        val nav = LocalNavigation.current
        if (track != null && music != null) {
            val state by music.uiState.collectAsState()
            RecordingCard(track, state, { music.playNow(track) }, music::pause, music::seek) {
                nav?.openLinked(Screen.MusicAnnouncer)
            }
        } else Text(stringResource("audio_file"), style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
internal fun AudioReply(message: ChatMessage, prose: @Composable () -> Unit) {
    val text = message.message.trim()
    val marked = text.startsWith("```lyrics") || text.startsWith("```lrc") || text.startsWith("[song]")
    if (message.audioIntent !in setOf("TRANSCRIBE", "TRANSLATE", "LYRICS", "SPEECH") ||
        message.parentId == null || LocalPrivacy.current.active) {
        prose()
        return
    }
    var lyrics by remember(message.id, marked) {
        mutableStateOf(marked || message.audioIntent == "LYRICS" ||
            (message.audioIntent != "SPEECH" && looksLikeRefrain(text)))
    }
    Column(verticalArrangement = Arrangement.spacedBy(ChatSpacing.small)) {
        if (!lyrics) prose()
        if (!marked) AdaptiveActionButton(if (lyrics) Icons.Default.Subject else Icons.Default.MusicNote,
            stringResource(if (lyrics) "lyrics_speech" else "lyrics_song"), onClick = { lyrics = !lyrics })
        if (lyrics) RecordingSource(requireNotNull(message.parentId)) { track ->
            val music = LocalMusic.current
            val state = music?.uiState?.collectAsState()?.value?.takeIf { track != null && it.current?.identity == track.identity }
            val original = remember(text) { text.removePrefix("[song]").removePrefix("```lyrics")
                .removePrefix("```lrc").removeSuffix("```").trim() }
            val parsed = remember(original) { MusicLyrics(original, null) }
            LyricReader(
                parsed,
                state?.positionMs,
                if (state != null && music != null) music::seek else null,
                duration = state?.durationMs ?: 0
            )
            if (track != null && music != null && parsed.lines.isNotEmpty()) {
                val key = remember(track.identity) { trackKey(track.identity) }
                val id = "reply-${message.id}"
                val revision = music.documents?.revision?.collectAsState()?.value
                val selected by produceState(false, key, revision) {
                    value = runCatching { music.documents?.lyrics(key)?.choice == id }.getOrDefault(false)
                }
                FlowRow(itemVerticalAlignment = Alignment.CenterVertically) {
                    AdaptiveActionButton(if (state?.isPlaying == true) Icons.Default.Pause else Icons.Default.PlayArrow,
                        stringResource(if (state?.isPlaying == true) "theme_action_pause" else "theme_action_play"),
                        onClick = { if (state?.isPlaying == true) music.pause() else music.playNow(track) })
                    AdaptiveActionButton(if (selected) Icons.Default.Check else Icons.Default.LibraryAdd,
                        stringResource("lyrics_load"), enabled = !selected,
                        onClick = { music.selectLyrics(key, LyricEdition("Chat #${message.id}", original, id = id)) })
                }
                music.error.collectAsState().value?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
            }
        }
    }
}

@Composable
internal fun RecordingCard(track: MusicTrack, state: MusicUiState, play: () -> Unit, pause: () -> Unit,
                           seek: (Long) -> Unit, expand: () -> Unit) {
    val active = state.current?.identity == track.identity
    val playing = active && state.isPlaying
    Column(Modifier.fillMaxWidth()) {
        Text(track.name, style = MaterialTheme.typography.titleSmall)
        track.sizeBytes?.let { size ->
            Text(formatWorkspaceSize(size), style = MaterialTheme.typography.labelMedium.withTabularFigures(),
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        FlowRow(itemVerticalAlignment = Alignment.CenterVertically) {
            AdaptiveActionButton(if (playing) Icons.Default.Pause else Icons.Default.PlayArrow,
                stringResource(if (playing) "theme_action_pause" else "theme_action_play"),
                onClick = { if (playing) pause() else play() })
            AdaptiveActionButton(Icons.Default.LibraryMusic, stringResource("music_title"), onClick = {
                if (!active) play()
                expand()
            })
        }
        if (active) when (state.audio.phase) {
            Playback.Loading -> LinearProgressIndicator(Modifier.fillMaxWidth())
            Playback.Failed -> Text(stringResource("music_failed"), color = MaterialTheme.colorScheme.error)
            else -> if (state.durationMs > 0) AudioProgress(state.audio, seek)
        }
    }
}
