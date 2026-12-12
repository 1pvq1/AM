package com.example.androidmaiden.presentation.ui.screens.interaction.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import com.example.androidmaiden.domain.model.ChatMessage
import com.example.androidmaiden.platform.stringResource
import com.example.androidmaiden.presentation.ui.components.AdaptiveActionButton
import com.example.androidmaiden.presentation.ui.screens.interaction.*
import kotlinx.coroutines.flow.map

internal class ReadAloudButtons {
    val visible = mutableStateMapOf<SpokenReply, Boolean>()
}

internal val LocalReadAloudButtons = staticCompositionLocalOf<ReadAloudButtons?> { null }

@Composable
internal fun readingReply(workspace: CharacterInteractionViewModel?, messageId: Long): ReadingReply? {
    if (workspace == null) return null
    val key = SpokenReply(workspace.currentSessionId, messageId)
    val matching = remember(workspace, key) {
        workspace.readAloud.state.map { it?.takeIf { reading -> reading.reply == key } }
    }
    return matching.collectAsState(initial = null).value
}

@Composable
internal fun ReadAloudAction(workspace: CharacterInteractionViewModel, message: ChatMessage) {
    if (message.message.isBlank()) return
    val target = SpokenReply(workspace.currentSessionId, message.id)
    val reading = readingReply(workspace, message.id)
    val buttons = LocalReadAloudButtons.current
    DisposableEffect(buttons, target) {
        onDispose { buttons?.visible?.remove(target) }
    }
    ReadAloudButton(
        phase = reading?.phase,
        onClick = { workspace.readReply(message) },
        enabled = !workspace.isSending,
        modifier = Modifier.onGloballyPositioned { coordinates ->
            val clipped = coordinates.boundsInWindow()
            buttons?.visible?.set(target, clipped.width > 0f && clipped.height >= coordinates.size.height / 2f)
        }
    )
}

@Composable
internal fun ReadAloudDock(workspace: CharacterInteractionViewModel?) {
    if (workspace == null) return
    val buttons = LocalReadAloudButtons.current ?: return
    val reading by workspace.readAloud.state.collectAsState()
    val playing = reading ?: return
    if (buttons.visible[playing.reply] != true) {
        ReadAloudDock(playing.phase, workspace.readAloud::toggleCurrent)
    }
}

@Composable
internal fun ReadAloudDock(phase: SpeechPhase, toggle: () -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        ReadAloudButton(phase, toggle, prominent = true)
    }
}

@Composable
internal fun ReadAloudButton(
    phase: SpeechPhase?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    prominent: Boolean = false
) {
    val icon = when (phase) {
        SpeechPhase.PLAYING -> Icons.Default.Pause
        SpeechPhase.PAUSED -> Icons.Default.PlayArrow
        null -> Icons.AutoMirrored.Filled.VolumeUp
    }
    val label = when (phase) {
        SpeechPhase.PLAYING -> "chat_speech_pause"
        SpeechPhase.PAUSED -> "chat_speech_resume"
        null -> "chat_read_aloud"
    }
    val tooltip = when (phase) {
        SpeechPhase.PLAYING -> "chat_speech_pause_reading"
        SpeechPhase.PAUSED -> "chat_speech_resume_reading"
        null -> label
    }
    AdaptiveActionButton(icon, stringResource(label), onClick, modifier, stringResource(tooltip), enabled, prominent)
}

@Composable
internal fun Modifier.readAloudScroll(player: ReplyReadAloud?): Modifier {
    if (player == null) return this
    val connection = remember(player) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput && available.y != 0f) player.stopFollowing()
                return Offset.Zero
            }
        }
    }
    return nestedScroll(connection)
}

@Composable
internal fun ReadAloudError(player: ReplyReadAloud) {
    val problem by player.error.collectAsState()
    val text = when (problem) {
        SpeechError.UNAVAILABLE -> "chat_speech_unavailable"
        SpeechError.EMPTY_REPLY -> "chat_speech_empty"
        SpeechError.PLAYBACK -> "chat_speech_failed"
        null -> return
    }
    AlertDialog(
        onDismissRequest = player::dismissError,
        title = { Text(stringResource("chat_read_aloud")) },
        text = { Text(stringResource(text)) },
        confirmButton = {
            AdaptiveActionButton(Icons.Default.Check, stringResource("chat_action_done"), player::dismissError)
        }
    )
}
