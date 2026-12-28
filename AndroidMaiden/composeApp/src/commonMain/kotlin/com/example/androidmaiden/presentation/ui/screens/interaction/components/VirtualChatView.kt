package com.example.androidmaiden.presentation.ui.screens.interaction.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.androidmaiden.data.network.LlmProvider
import com.example.androidmaiden.data.network.LlmProviderType
import com.example.androidmaiden.domain.character.*
import com.example.androidmaiden.domain.model.*
import com.example.androidmaiden.domain.model.Sender
import com.example.androidmaiden.platform.stringResource
import com.example.androidmaiden.presentation.ui.components.AdaptiveActionButton
import com.example.androidmaiden.presentation.ui.theme.core.*
import com.example.androidmaiden.presentation.ui.markdown.MarkdownRenderer
import com.example.androidmaiden.presentation.ui.markdown.components.LocalSpokenTextViewport
import com.example.androidmaiden.presentation.ui.markdown.components.SpokenTextViewport
import com.example.androidmaiden.presentation.ui.screens.interaction.LocalChatWorkspace
import com.example.androidmaiden.presentation.ui.screens.interaction.surfaceColor
import com.example.androidmaiden.presentation.ui.features.character.layeredWaveLabel
import com.example.androidmaiden.presentation.ui.features.character.CharacterCanvas
import com.example.androidmaiden.presentation.ui.features.character.AvatarZoomControl
import com.example.androidmaiden.presentation.ui.features.character.AvatarFramingState
import com.example.androidmaiden.presentation.ui.features.character.labelId
import org.jetbrains.compose.ui.tooling.preview.Preview
import kotlinx.coroutines.launch

data class ModelDrivenAvatarActions(val enabled: Boolean, val onToggle: (Boolean) -> Unit)

/**
 * Composable for a virtual interaction view where the character is prominent.
 */
@Composable
fun VirtualChatView(
    modifier: Modifier = Modifier,
    chatHistory: List<ChatMessage>,
    isSending: Boolean = false,
    text: String,
    onTextChange: (String) -> Unit,
    onSendMessage: () -> Unit,
    selectedProvider: LlmProvider?,
    onProviderClick: () -> Unit,
    showProviderPicker: Boolean,
    availableProviders: List<LlmProvider>,
    onProviderSelect: (LlmProvider) -> Unit,
    onDismissPicker: () -> Unit,
    selectedModel: String?,
    availableModels: List<String>,
    onModelSelect: (String) -> Unit,
    showModelPicker: Boolean,
    onModelClick: () -> Unit,
    onDismissModelPicker: () -> Unit,
    onStopMessage: () -> Unit = {},
    generationError: String? = null,
    modelLabels: Map<String, String> = emptyMap(),
    composerPresets: List<PromptPreset> = emptyList(),
    animation: AnimationDirector? = null,
    modelDrivenActions: ModelDrivenAvatarActions? = null,
    sessionId: String? = null,
    defaultAvatarArtStyle: AvatarArtStyle = AvatarArtStyle.PIXEL_ART,
    avatarArtStyleOverride: AvatarArtStyle? = null,
    onAvatarArtStyleChange: (AvatarArtStyle?) -> Unit = {},
    toolbarActions: @Composable RowScope.() -> Unit = {},
    appContentPadding: PaddingValues = PaddingValues(0.dp)
) {
    val artStyle = avatarArtStyleOverride ?: defaultAvatarArtStyle
    val scope = rememberCoroutineScope()
    val registry = animation?.registry?.collectAsState()?.value
    val actions = remember(registry, artStyle) {
        registry?.actions(artStyle.characterBackend).orEmpty().filter { it.id != ActionId.Idle }
    }
    val renderState = animation?.state?.collectAsState()
    val displayedAction by remember(renderState) {
        derivedStateOf(structuralEqualityPolicy()) { renderState?.value?.body?.action ?: ActionId.Idle }
    }
    val framing = remember(sessionId) { AvatarFramingState() }
    val zoom = framing.cameraZoom()
    val colors = MaterialTheme.colorScheme
    val workspace = LocalChatWorkspace.current
    val display = workspace?.displaySettings?.collectAsState()?.value ?: ChatDisplaySettings()
    val portraitBackdrop = artStyle.usesIllustrationRig
    val overlayAlpha = ChatOpacity.overlay
    val renderAvatar: @Composable (Modifier) -> Unit = { bounds ->
        val tapLabel = stringResource(id = "avatar_interact")
        val companionName = stringResource(id = "character_avatar_name")
        val actionLabel = actions.firstOrNull { it.id == displayedAction }?.let { layeredWaveLabel(it) ?: it.variant.label }
        CharacterCanvas(
            director = animation,
            artStyle = artStyle,
            zoom = zoom,
            backdrop = portraitBackdrop,
            modifier = bounds.clipToBounds()
                .clickable(enabled = actions.isNotEmpty(), role = Role.Button, onClickLabel = tapLabel) {
                    scope.launch { animation?.submit(CharacterInput.Tap) }
                }
                .semantics {
                    contentDescription = companionName
                    stateDescription = actionLabel ?: "Idle"
                }
        )
    }

    val currentRenderer by rememberUpdatedState(renderAvatar)
    val avatar = remember { movableContentOf<Modifier> { currentRenderer(it) } }
    val fittedAvatar = @Composable { avatar(Modifier.fillMaxSize()) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(display.background.surfaceColor(), colors.chatPanel)))
    ) {
        // Keep the illustration camera independent of all layout and IME insets for the controls.
        if (portraitBackdrop) avatar(Modifier.matchParentSize())
        val overlayInsets = if (portraitBackdrop) Modifier.padding(appContentPadding) else Modifier
        VirtualChatStage(
            modifier = Modifier.matchParentSize().then(overlayInsets)
                .consumeWindowInsets(appContentPadding).imePadding(),
            avatar = if (portraitBackdrop) null else fittedAvatar,
            toolbar = {
                VirtualChatToolbar(overlayAlpha) {
                    toolbarActions()
                    key(sessionId) {
                        ChatAvatarArtStyleMenu(artStyle, avatarArtStyleOverride, onAvatarArtStyleChange)
                        ChatAvatarActions(actions, displayedAction != ActionId.Idle, modelDrivenActions) { action ->
                            scope.launch {
                                animation?.submit(action?.let { CharacterInput.Select(it) } ?: CharacterInput.StopAction)
                            }
                        }
                        AvatarZoomControl(framing)
                    }
                }
            },
            reply = {
                val live = workspace?.liveReply?.collectAsState()?.value
                val timeline = workspace?.timeline?.collectAsState()?.value ?: chatHistory
                val saved = timeline.lastOrNull {
                    it.sender == Sender.CHARACTER && it.status != ReplyStatus.GENERATING &&
                        (it.message.isNotBlank() || it.status == ReplyStatus.INTERRUPTED)
                }
                val progress = workspace?.progress?.collectAsState()?.value
                val latestReply = live?.text ?: saved?.message
                val interrupted = saved?.takeIf { live == null && it.status == ReplyStatus.INTERRUPTED }
                if (progress != null && live?.id != progress.replyId && progress.replyId != null) {
                    TurnIndicator(progress)
                } else if (!latestReply.isNullOrBlank() || interrupted != null) key(sessionId, live?.id ?: saved?.id) {
                    val speech = if (live == null && saved != null) readingReply(workspace, saved.id) else null
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        color = colors.chatPanel.copy(alpha = overlayAlpha),
                        contentColor = colors.onSurface,
                        shape = MaterialTheme.shapes.large,
                        border = BorderStroke(ChatSpacing.hairline, colors.chatOutline)
                    ) {
                        Column {
                            if (live == null && saved != null) ModelChangeNotice(timeline, timeline.indexOf(saved))
                            if (!latestReply.isNullOrBlank()) {
                                val replyScroll = rememberScrollState()
                                val speechViewport = remember(replyScroll) { SpokenTextViewport { replyScroll.scrollBy(it) } }
                                Box(
                                    Modifier.weight(1f, fill = false).readAloudScroll(workspace?.readAloud)
                                        .onGloballyPositioned { speechViewport.positioned(it.positionInRoot().y, it.size.height) }
                                        .verticalScroll(replyScroll)
                                        .padding(horizontal = ChatSpacing.large, vertical = ChatSpacing.medium)
                                ) {
                                    CompositionLocalProvider(LocalSpokenTextViewport provides speechViewport) {
                                        val prose: @Composable () -> Unit = { MarkdownRenderer(
                                            latestReply, isStreaming = live != null, richMarkdown = display.richMarkdown,
                                            spokenSentence = speech?.sentence, followSpeech = speech?.follow == true
                                        ) }
                                        if (saved != null && live == null && saved.audioIntent != null) {
                                            Column {
                                                saved.parentId?.let { SentAudio(it) }
                                                AudioReply(saved, prose)
                                            }
                                        } else prose()
                                    }
                                }
                            }
                            if (live == null && saved != null && (workspace != null || interrupted != null)) {
                                FlowRow(
                                    Modifier.padding(horizontal = ChatSpacing.large),
                                    itemVerticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(ChatSpacing.small)
                                ) {
                                    if (interrupted != null) InterruptedStatus()
                                    if (workspace != null) {
                                        if (saved.parentId != null) ReplyRecoveryAction(workspace, saved)
                                        ReadAloudAction(workspace, saved)
                                        SavedSegments(workspace, saved)
                                    }
                                }
                            }
                        }
                    }
                }
            },
            composer = {
                ChatInput(
                    text = text,
                    onTextChange = onTextChange,
                    onSendMessage = onSendMessage,
                    useTransparentStyle = true,
                    selectedProvider = selectedProvider,
                    onProviderClick = onProviderClick,
                    showProviderPicker = showProviderPicker,
                    availableProviders = availableProviders,
                    onProviderSelect = onProviderSelect,
                    onDismissPicker = onDismissPicker,
                    selectedModel = selectedModel,
                    availableModels = availableModels,
                    onModelSelect = onModelSelect,
                    showModelPicker = showModelPicker,
                    onModelClick = onModelClick,
                    onDismissModelPicker = onDismissModelPicker,
                    isSending = isSending,
                    onStopMessage = onStopMessage,
                    generationError = generationError,
                    modelLabels = modelLabels,
                    composerPresets = composerPresets
                )
            }
        )
    }
}

@Composable
private fun VirtualChatToolbar(overlayAlpha: Float, actions: @Composable RowScope.() -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = MaterialTheme.shapes.large,
        color = colors.chatPanel.copy(alpha = overlayAlpha),
        contentColor = colors.onSurface,
        border = BorderStroke(ChatSpacing.hairline, colors.chatOutline)
    ) {
        BoxWithConstraints {
            val showTitle = maxWidth >= ChatLayout.detailGridWidth && LocalButtonDisplayStyle.current == ButtonDisplayStyle.ICON_ONLY
            Row(
                modifier = if (showTitle) Modifier.fillMaxWidth().padding(start = ChatSpacing.large)
                else Modifier.horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (showTitle) {
                    Text(
                        stringResource(id = "character_interaction"),
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                actions()
            }
        }
    }
}

@Composable
private fun ChatAvatarActions(
    actions: List<BoundAction>,
    actionActive: Boolean,
    modelDrivenActions: ModelDrivenAvatarActions?,
    onAction: (ActionId?) -> Unit
) {
    var menuOpen by remember { mutableStateOf(false) }
    Box {
        AdaptiveActionButton(
            Icons.Default.MoreHoriz, stringResource(id = "chat_action_avatar"),
            tooltip = stringResource(id = "chat_avatar_actions"), onClick = { menuOpen = true }
        )
        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
            actions.forEach { action ->
                DropdownMenuItem(
                    text = {
                        Text(layeredWaveLabel(action)
                            ?: action.variant.labelResource?.let { stringResource(id = it) }
                            ?: action.variant.label)
                    },
                    onClick = {
                        onAction(action.id)
                        menuOpen = false
                    }
                )
            }
            DropdownMenuItem(
                text = { Text(stringResource(id = "avatar_stop_action")) },
                enabled = actionActive,
                onClick = {
                    onAction(null)
                    menuOpen = false
                }
            )
            if (modelDrivenActions != null) {
                HorizontalDivider()
                DropdownMenuItem(
                    text = { Text(stringResource(id = "avatar_model_driven_actions")) },
                    trailingIcon = { Checkbox(checked = modelDrivenActions.enabled, onCheckedChange = null) },
                    modifier = Modifier.semantics { selected = modelDrivenActions.enabled },
                    onClick = { modelDrivenActions.onToggle(!modelDrivenActions.enabled) }
                )
            }
        }
    }
}

@Composable
private fun ChatAvatarArtStyleMenu(
    style: AvatarArtStyle,
    selectedOverride: AvatarArtStyle?,
    onStyleChange: (AvatarArtStyle?) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val styleLabel = stringResource(id = style.labelId)
    Box {
        AdaptiveActionButton(
            Icons.Default.Palette, stringResource(id = "chat_action_appearance"),
            tooltip = stringResource(id = "chat_avatar_appearance"), onClick = { expanded = true },
            modifier = Modifier.semantics { stateDescription = styleLabel }
        )
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            (listOf(null) + AvatarArtStyle.entries).forEach { choice ->
                val isSelected = choice == selectedOverride
                DropdownMenuItem(
                    text = { Text(stringResource(id = choice?.labelId ?: "avatar_style_default")) },
                    modifier = Modifier.semantics { selected = isSelected },
                    trailingIcon = if (isSelected) {
                        { Icon(Icons.Default.Check, contentDescription = null) }
                    } else {
                        null
                    },
                    onClick = {
                        onStyleChange(choice)
                        expanded = false
                    }
                )
            }
        }
    }
}

/**
 * Preview for the virtual interaction chat view.
 */
@Preview
@Composable
fun VirtualChatViewPreview() {
    MaterialTheme {
        VirtualChatView(
            chatHistory = listOf(
                ChatMessage(stringResource(id = "chat_greeting_3"), Sender.CHARACTER),
                ChatMessage(stringResource(id = "chat_greeting_5"), Sender.USER)
            ),
            isSending = false,
            text = stringResource(id = "chat_preview_2"),
            onTextChange = {},
            onSendMessage = {},
            selectedProvider = LlmProvider("gemini", "Gemini", LlmProviderType.GEMINI),
            onProviderClick = {},
            showProviderPicker = false,
            availableProviders = emptyList(),
            onProviderSelect = {},
            onDismissPicker = {},
            selectedModel = "gemini-1.5-pro",
            availableModels = listOf("gemini-1.5-pro"),
            onModelSelect = {},
            showModelPicker = false,
            onModelClick = {},
            onDismissModelPicker = {}
        )
    }
}
