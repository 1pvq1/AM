package com.example.androidmaiden.presentation.ui.screens.interaction.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.PersonOutline
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.example.androidmaiden.domain.model.ChatMessage
import com.example.androidmaiden.domain.model.Sender
import com.example.androidmaiden.platform.stringResource
import com.example.androidmaiden.presentation.ui.markdown.MarkdownRenderer
import com.example.androidmaiden.presentation.ui.markdown.SpokenSentence
import com.example.androidmaiden.presentation.ui.theme.core.*
import org.jetbrains.compose.ui.tooling.preview.Preview

@Composable
fun ChatMessageBubble(
    chatMessage: ChatMessage,
    isStreaming: Boolean = false,
    richMarkdown: Boolean = false,
    spokenSentence: SpokenSentence? = null,
    followSpeech: Boolean = false,
    compact: Boolean = false
) {
    val outgoing = chatMessage.sender == Sender.USER
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(ChatSpacing.small, if (outgoing) Alignment.End else Alignment.Start),
        verticalAlignment = Alignment.Top
    ) {
        if (!compact && !outgoing) ChatAvatarBadge(companion = true)
        Column(
            modifier = Modifier.widthIn(max = if (outgoing) ChatLayout.promptBubbleWidth else ChatLayout.bubbleWidth)
                .weight(1f, fill = false),
            horizontalAlignment = if (outgoing) Alignment.End else Alignment.Start
        ) {
            if (!compact) ChatAuthorLabel(companion = !outgoing)
            Surface(
                shape = MaterialTheme.shapes.large,
                color = if (outgoing) colors.chatOutgoing else colors.chatIncoming,
                contentColor = colors.onSurface,
                border = BorderStroke(ChatSpacing.hairline, colors.chatOutline)
            ) {
                Column(
                    Modifier.padding(horizontal = ChatSpacing.large, vertical = ChatSpacing.medium),
                    verticalArrangement = Arrangement.spacedBy(ChatSpacing.small)
                ) {
                    if (outgoing && chatMessage.audioIntent != null) SentAudio(chatMessage.id)
                    else if (chatMessage.hasImage) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(ChatSpacing.small),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.AttachFile, contentDescription = null, modifier = Modifier.size(ChatLayout.iconSize),
                                tint = colors.onSurfaceVariant)
                            Text(stringResource(if (chatMessage.audioIntent == null) "media_attached" else "audio_file"), style = MaterialTheme.typography.labelMedium)
                        }
                    }
                    if (chatMessage.message.isNotBlank()) {
                        val prose: @Composable () -> Unit = { MarkdownRenderer(
                            chatMessage.message, isStreaming && !outgoing, richMarkdown = richMarkdown,
                            spokenSentence = spokenSentence, followSpeech = followSpeech
                        ) }
                        if (outgoing || isStreaming) prose() else AudioReply(chatMessage, prose)
                    }
                }
            }
        }
        if (!compact && outgoing) ChatAvatarBadge(companion = false)
    }
}

@Composable
internal fun ChatAuthorLabel(companion: Boolean) {
    Text(
        stringResource(if (companion) "character_avatar_name" else "user_avatar_name"),
        modifier = Modifier.padding(start = ChatSpacing.tiny, end = ChatSpacing.tiny, bottom = ChatSpacing.tiny),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

@Composable
internal fun ChatAvatarBadge(companion: Boolean) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.size(ChatLayout.avatarSize),
        shape = CircleShape,
        color = if (companion) colors.chatPanel else colors.chatOutgoing,
        contentColor = colors.onSurfaceVariant
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                if (companion) Icons.Default.SmartToy else Icons.Default.PersonOutline,
                contentDescription = null,
                modifier = Modifier.size(ChatLayout.iconSize)
            )
        }
    }
}

@Preview
@Composable
private fun ChatMessageBubblePreview() {
    ChatMessageBubble(ChatMessage("Hello! How can I help you today?", Sender.CHARACTER))
}
