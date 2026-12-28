package com.example.androidmaiden.presentation.ui.screens.interaction.components

import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SwapHoriz
import com.example.androidmaiden.presentation.ui.components.LocalNavigation
import com.example.androidmaiden.presentation.privacy.LocalPrivacy
import com.example.androidmaiden.domain.model.Screen
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.KeyboardDoubleArrowDown
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import com.example.androidmaiden.domain.model.ChatMessage
import com.example.androidmaiden.domain.model.ChatDisplaySettings
import com.example.androidmaiden.domain.model.ReplyStatus
import com.example.androidmaiden.domain.model.Sender
import com.example.androidmaiden.platform.stringResource
import com.example.androidmaiden.presentation.ui.components.AdaptiveActionButton
import com.example.androidmaiden.presentation.ui.markdown.MarkdownRenderer
import com.example.androidmaiden.presentation.ui.markdown.SpokenSentence
import com.example.androidmaiden.presentation.ui.markdown.components.LocalSpokenTextViewport
import com.example.androidmaiden.presentation.ui.markdown.components.SpokenTextViewport
import com.example.androidmaiden.presentation.ui.screens.interaction.CharacterInteractionViewModel
import com.example.androidmaiden.presentation.ui.screens.interaction.LocalChatWorkspace
import com.example.androidmaiden.presentation.ui.theme.core.*
import kotlinx.coroutines.launch

@Composable
internal fun ChatTranscript(previewMessages: List<ChatMessage>, display: ChatDisplaySettings, modifier: Modifier = Modifier) {
    val workspace = LocalChatWorkspace.current
    val messages = workspace?.timeline?.collectAsState()?.value ?: previewMessages
    val sessionId = workspace?.currentSessionId.orEmpty()
    val cutoff = workspace?.metrics?.collectAsState()?.value?.firstIncludedMessageId
    if (messages.isEmpty()) {
        EmptyChatTranscript(modifier.fillMaxWidth())
        return
    }
    key(sessionId) {
        val list = rememberLazyListState()
        val scope = rememberCoroutineScope()
        val viewportTop = remember { mutableFloatStateOf(0f) }
        val speechViewport = remember(list) { SpokenTextViewport { distance -> list.scrollBy(-distance) } }
        val followDistance = with(LocalDensity.current) { ChatSpacing.large.roundToPx() }
        val atEnd by remember(followDistance) {
            derivedStateOf { list.firstVisibleItemIndex == 0 && list.firstVisibleItemScrollOffset <= followDistance }
        }
        val followLatest = atEnd
        LaunchedEffect(messages.lastOrNull()?.id) {
            if (followLatest && messages.isNotEmpty()) list.requestScrollToItem(0)
        }

        Column(modifier) {
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth().readAloudScroll(workspace?.readAloud)
                    .onGloballyPositioned {
                        viewportTop.floatValue = it.positionInRoot().y
                        speechViewport.positioned(viewportTop.floatValue, it.size.height)
                    },
                state = list,
                reverseLayout = true,
                contentPadding = PaddingValues(vertical = ChatSpacing.large),
                verticalArrangement = Arrangement.spacedBy(ChatSpacing.medium, Alignment.Bottom)
            ) {
                itemsIndexed(
                    messages.asReversed(), key = { index, message -> message.id.takeIf { it != 0L } ?: -index - 1L },
                    contentType = { _, message -> message.sender }
                ) { index, message ->
                    Column {
                        ModelChangeNotice(messages, messages.lastIndex - index)
                        if (cutoff == message.id) ContextDivider(stringResource("chat_context_cutoff"))
                        CompositionLocalProvider(LocalSpokenTextViewport provides speechViewport) {
                            TranscriptMessage(message, workspace, messages.lastOrNull()?.id, display, viewportTop)
                        }
                    }
                }
                if (workspace != null && messages.isNotEmpty()) {
                    item(key = "load-older") {
                        LaunchedEffect(messages.firstOrNull()?.id) { workspace.loadOlderMessages() }
                    }
                }
            }
            if (!atEnd) {
                AdaptiveActionButton(
                    icon = Icons.Default.KeyboardDoubleArrowDown,
                    label = stringResource(id = "chat_action_jump"),
                    tooltip = stringResource(id = "chat_jump_to_latest"),
                    onClick = { scope.launch { list.scrollToItem(0) } },
                    modifier = Modifier.align(Alignment.End).padding(bottom = ChatSpacing.tiny),
                    prominent = true
                )
            }
        }
    }
}

@Composable
private fun EmptyChatTranscript(modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    Box(modifier, contentAlignment = Alignment.Center) {
        Column(
            Modifier.padding(ChatSpacing.section), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(ChatSpacing.small)
        ) {
            Surface(shape = CircleShape, color = colors.chatPanel, contentColor = colors.onSurfaceVariant) {
                Icon(Icons.Default.Forum, contentDescription = null, modifier = Modifier.padding(ChatSpacing.large))
            }
            Text(stringResource("chat_empty_title"), style = MaterialTheme.typography.titleLarge)
            Text(stringResource("chat_empty_hint"), style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
        }
    }
}

@Composable
private fun TranscriptMessage(
    message: ChatMessage,
    workspace: CharacterInteractionViewModel?,
    leaf: Long?,
    display: ChatDisplaySettings,
    viewportTop: State<Float>
) {
    if (message.sender == Sender.CONTEXT_BOUNDARY) {
        ContextDivider(stringResource("chat_context_marker"))
        return
    }
    val streaming = message.status == ReplyStatus.GENERATING
    val text = if (streaming) {
        val live = workspace?.liveReply?.collectAsState()?.value
        val progress = workspace?.progress?.collectAsState()?.value
        if (live?.id != message.id) {
            if (progress?.replyId == message.id) TurnIndicator(progress)
            return
        }
        live.text
    } else message.message

    val speech = if (!streaming && message.sender == Sender.CHARACTER) readingReply(workspace, message.id) else null
    if (text.isNotBlank() || message.hasImage) {
        if (display.anchoredParagraphs && message.sender == Sender.CHARACTER) {
            AnchoredReply(message, text, streaming, display.richMarkdown, viewportTop, speech?.sentence, speech?.follow == true)
        } else {
            ChatMessageBubble(
                message.copy(message = text), isStreaming = streaming, richMarkdown = display.richMarkdown,
                spokenSentence = speech?.sentence, followSpeech = speech?.follow == true
            )
        }
    }
    if (!streaming && workspace != null && message.id > 0) {
        MessageActions(workspace, message, leaf)
    }
}

@Composable
private fun AnchoredReply(
    message: ChatMessage,
    text: String, streaming: Boolean, richMarkdown: Boolean, viewportTop: State<Float>,
    sentence: SpokenSentence?, follow: Boolean
) {
    val top = remember { mutableFloatStateOf(0f) }
    val height = remember { mutableIntStateOf(0) }
    val avatarHeight = remember { mutableIntStateOf(0) }
    Box(Modifier.fillMaxWidth().heightIn(min = ChatLayout.avatarSize).padding(vertical = ChatSpacing.tiny).onGloballyPositioned {
        top.floatValue = it.positionInRoot().y
        height.intValue = it.size.height
    }) {
        Column(Modifier.padding(start = ChatLayout.messageIndent, end = ChatSpacing.small)) {
            ChatAuthorLabel(companion = true)
            AudioReply(message) { MarkdownRenderer(text, isStreaming = streaming, richMarkdown = richMarkdown, spokenSentence = sentence, followSpeech = follow) }
        }
        Box(Modifier.graphicsLayer {
            translationY = (viewportTop.value - top.floatValue)
                .coerceIn(0f, (height.intValue - avatarHeight.intValue).coerceAtLeast(0).toFloat())
        }.onGloballyPositioned { avatarHeight.intValue = it.size.height }) {
            ChatAvatarBadge(companion = true)
        }
    }
}

internal fun modelChange(messages: List<ChatMessage>, index: Int): Pair<String, String>? {
    val model = messages.getOrNull(index)?.runtimeModel ?: return null
    for (previous in index - 1 downTo 0) {
        val row = messages[previous]
        if (row.sender != Sender.CHARACTER) continue
        val before = row.runtimeModel ?: return null
        return if (before == model) null else before to model
    }
    return null
}

@Composable
internal fun ModelChangeNotice(messages: List<ChatMessage>, index: Int) {
    val (from, to) = modelChange(messages, index) ?: return
    ContextDivider(LocalPrivacy.current.detail(stringResource("chat_model_changed", from, to)))
}

@Composable
private fun ContextDivider(label: String) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().padding(vertical = ChatSpacing.medium),
        horizontalArrangement = Arrangement.spacedBy(ChatSpacing.small, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically
    ) {
        HorizontalDivider(Modifier.weight(1f), color = colors.chatOutline)
        Icon(Icons.Default.Layers, contentDescription = null, tint = colors.onSurfaceVariant, modifier = Modifier.size(ChatLayout.iconSize))
        Text(label, style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant, modifier = Modifier.weight(4f, fill = false))
        HorizontalDivider(Modifier.weight(1f), color = colors.chatOutline)
    }
}

@Composable
private fun MessageActions(workspace: CharacterInteractionViewModel, message: ChatMessage, leaf: Long?) {
    val sessionId = workspace.currentSessionId
    val versions by produceState(emptyList<ChatMessage>(), sessionId, message.id, leaf) {
        value = workspace.versions(sessionId, message)
    }
    val index = versions.indexOfFirst { it.id == message.id }
    val outgoing = message.sender == Sender.USER
    FlowRow(
        modifier = Modifier.fillMaxWidth().padding(
            start = if (outgoing) ChatSpacing.small else ChatLayout.messageIndent,
            end = if (outgoing) ChatLayout.messageIndent else ChatSpacing.small
        ),
        horizontalArrangement = if (outgoing) Arrangement.spacedBy(ChatSpacing.tiny, Alignment.End) else Arrangement.spacedBy(ChatSpacing.tiny),
        itemVerticalAlignment = Alignment.CenterVertically
    ) {
        if (message.status == ReplyStatus.INTERRUPTED) {
            InterruptedStatus()
        }
        if (outgoing) {
            AdaptiveActionButton(
                Icons.Default.Edit, stringResource(id = "chat_action_edit"),
                onClick = { workspace.beginEdit(message) }, enabled = !workspace.isSending
            )
        } else {
            if (message.parentId != null) ReplyRecoveryAction(workspace, message)
            ReadAloudAction(workspace, message)
            SavedSegments(workspace, message)
        }
        if (index >= 0 && versions.size > 1) {
            AdaptiveActionButton(
                Icons.AutoMirrored.Filled.KeyboardArrowLeft, stringResource(id = "chat_action_previous"),
                onClick = { workspace.chooseVersion(versions[index - 1].id) },
                tooltip = stringResource(id = "chat_previous_version"), enabled = index > 0 && !workspace.isSending
            )
            Text("${index + 1} / ${versions.size}", style = MaterialTheme.typography.labelMedium.withTabularFigures())
            AdaptiveActionButton(
                Icons.AutoMirrored.Filled.KeyboardArrowRight, stringResource(id = "chat_action_next"),
                onClick = { workspace.chooseVersion(versions[index + 1].id) },
                tooltip = stringResource(id = "chat_next_version"),
                enabled = index + 1 < versions.size && !workspace.isSending
            )
        }
    }
}

@Composable
internal fun InterruptedStatus() {
    val colors = MaterialTheme.colorScheme
    Surface(shape = CircleShape, color = colors.errorContainer, contentColor = colors.onErrorContainer) {
        Text(
            stringResource("chat_reply_interrupted"),
            modifier = Modifier.padding(horizontal = ChatSpacing.small, vertical = ChatSpacing.tiny),
            style = MaterialTheme.typography.labelMedium
        )
    }
}

@Composable
internal fun ReplyRecoveryAction(workspace: CharacterInteractionViewModel, message: ChatMessage) {
    if (message.loopStopped) {
        Text(stringResource("chat_loop_stopped"), color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodySmall)
        LocalNavigation.current?.let { nav ->
            AdaptiveActionButton(Icons.Default.Settings, stringResource("chat_adjust_settings"),
                onClick = { nav.openLinked(Screen.AdvancedLlmSettings) })
        }
        AdaptiveActionButton(Icons.Default.SwapHoriz, stringResource("media_switch"),
            onClick = workspace::toggleModelPicker)
    }
    val retry = message.status == ReplyStatus.INTERRUPTED && (message.loopStopped || message.message.isBlank())
    AdaptiveActionButton(
        Icons.Default.Refresh, stringResource(id = if (retry) "chat_action_retry" else "chat_action_regenerate"),
        onClick = { workspace.regenerate(message) },
        enabled = !workspace.isSending && workspace.providerIssue == null
    )
}
