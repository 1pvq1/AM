package com.example.androidmaiden.presentation.ui.screens.interaction

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.*
import com.example.androidmaiden.presentation.ui.components.AdaptiveActionButton
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.androidmaiden.data.local.ChatSession
import com.example.androidmaiden.data.network.LlmProvider
import com.example.androidmaiden.domain.character.AnimationDirector
import com.example.androidmaiden.domain.model.*
import com.example.androidmaiden.presentation.ui.screens.interaction.components.ModelDrivenAvatarActions
import com.example.androidmaiden.domain.model.ChatViewMode
import com.example.androidmaiden.platform.stringResource
import com.example.androidmaiden.presentation.ui.screens.interaction.components.RegularChatView
import com.example.androidmaiden.presentation.ui.screens.interaction.components.VirtualChatView
import com.example.androidmaiden.presentation.ui.theme.AppTheme
import com.example.androidmaiden.presentation.ui.theme.core.*
import kotlinx.coroutines.launch
import org.jetbrains.compose.ui.tooling.preview.Preview

/**
 * The Stateless UI for the Character Interaction screen.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CharacterInteractionContent(
    useDrawer: Boolean,
    isFullScreen: Boolean,
    onFullScreenToggle: () -> Unit,
    viewMode: ChatViewMode,
    onViewModeChange: (ChatViewMode) -> Unit,
    chatHistory: List<ChatMessage>,
    isSending: Boolean = false,
    allSessions: List<ChatSession> = emptyList(),
    selectedSessionId: String? = null,
    onSessionSelect: (ChatSession) -> Unit = {},
    onCreateNewSession: () -> Unit = {},
    onDeleteSession: (ChatSession) -> Unit = {},
    onRenameSession: (ChatSession) -> Unit = {},
    onPinSession: (ChatSession) -> Unit = {},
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
    modifier: Modifier = Modifier,
    animation: AnimationDirector? = null,
    modelDrivenActions: ModelDrivenAvatarActions? = null,
    defaultAvatarArtStyle: AvatarArtStyle = AvatarArtStyle.PIXEL_ART,
    avatarArtStyleOverride: AvatarArtStyle? = null,
    onAvatarArtStyleChange: (AvatarArtStyle?) -> Unit = {},
    appContentPadding: PaddingValues = PaddingValues(0.dp)
) {
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val scope = rememberCoroutineScope()

    val virtual = viewMode == ChatViewMode.VIRTUAL
    val portraitBackdrop = virtual && (avatarArtStyleOverride ?: defaultAvatarArtStyle).usesIllustrationRig
    val showHistoryDrawer = useDrawer || virtual
    val historyOpener = remember { FocusRequester() }
    val historyCloser = remember { FocusRequester() }
    val historyState = rememberSaveableStateHolder()
    val historyDrawerModifier = Modifier.width(ChatLayout.historyDrawerWidth)
    val showHistoryContent = drawerState.currentValue == DrawerValue.Open || drawerState.targetValue == DrawerValue.Open
    val closeHistory: () -> Unit = { scope.launch { drawerState.close() } }
    var restoreHistoryFocus by remember { mutableStateOf(false) }
    LaunchedEffect(showHistoryDrawer, drawerState.isOpen) {
        if (!showHistoryDrawer) {
            restoreHistoryFocus = false
            if (drawerState.isOpen) drawerState.close()
        } else if (drawerState.isOpen) {
            historyCloser.requestFocus()
            restoreHistoryFocus = true
        } else if (restoreHistoryFocus) {
            restoreHistoryFocus = false
            historyOpener.requestFocus()
        }
    }
    val toolbarActions = @Composable {
        LocalChatWorkspace.current?.let { ChatOptionsMenu(it, regular = !virtual) }
        if (showHistoryDrawer) {
            AdaptiveActionButton(
                Icons.Default.History, stringResource(id = "chat_action_history"),
                tooltip = stringResource(id = "chat_open_history"),
                modifier = Modifier.focusRequester(historyOpener),
                onClick = { scope.launch { drawerState.open() } }
            )
        }
        AdaptiveActionButton(
            if (isFullScreen) Icons.Default.FullscreenExit else Icons.Default.Fullscreen,
            stringResource(id = if (isFullScreen) "chat_action_exit" else "chat_show_full_screen"),
            tooltip = stringResource(id = if (isFullScreen) "chat_exit_full_screen" else "chat_show_full_screen"),
            onClick = onFullScreenToggle
        )
        AdaptiveActionButton(
            if (virtual) Icons.Default.Forum else Icons.Default.Person,
            stringResource(id = if (virtual) "chat_regular_view" else "chat_virtual_view"),
            tooltip = stringResource(id = if (virtual) "chat_switch_to_regular" else "chat_switch_to_virtual"),
            onClick = { onViewModeChange(if (virtual) ChatViewMode.REGULAR else ChatViewMode.VIRTUAL) }
        )
    }

    val content = @Composable {
        if (virtual) {
            VirtualChatView(
                modifier = modifier.fillMaxSize(),
                appContentPadding = appContentPadding,
                toolbarActions = { toolbarActions() },
                chatHistory = chatHistory,
                isSending = isSending,
                animation = animation,
                modelDrivenActions = modelDrivenActions,
                defaultAvatarArtStyle = defaultAvatarArtStyle,
                avatarArtStyleOverride = avatarArtStyleOverride,
                onAvatarArtStyleChange = onAvatarArtStyleChange,
                sessionId = selectedSessionId,
                text = text,
                onTextChange = onTextChange,
                onSendMessage = onSendMessage,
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
                onStopMessage = onStopMessage,
                generationError = generationError,
                modelLabels = modelLabels,
                composerPresets = composerPresets
            )
        } else {
            val title = allSessions.firstOrNull { it.id == selectedSessionId }?.title?.takeIf { it.isNotBlank() }
                ?: stringResource("chat_regular_title")
            Scaffold(
                modifier = modifier.consumeWindowInsets(appContentPadding),
                topBar = { ChatHeader(title) { toolbarActions() } }
            ) { paddingValues ->
                RegularChatView(
                    modifier = Modifier.fillMaxSize().padding(paddingValues).consumeWindowInsets(paddingValues).imePadding(),
                    chatHistory = chatHistory,
                    isSending = isSending,
                    text = text,
                    onTextChange = onTextChange,
                    onSendMessage = onSendMessage,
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
                    onStopMessage = onStopMessage,
                    generationError = generationError,
                    modelLabels = modelLabels,
                    composerPresets = composerPresets
                )
            }
        }
    }

    if (showHistoryDrawer) {
        ModalNavigationDrawer(
            drawerState = drawerState,
            modifier = Modifier.onPreviewKeyEvent { event ->
                val dismiss = showHistoryContent && event.type == KeyEventType.KeyDown && event.key == Key.Escape
                if (dismiss) closeHistory()
                dismiss
            },
            gesturesEnabled = !virtual || drawerState.isOpen,
            drawerContent = {
                ModalDrawerSheet(
                    // Keep the swipe anchors stable when the drawer content enters composition.
                    modifier = if (portraitBackdrop) historyDrawerModifier.padding(appContentPadding) else historyDrawerModifier,
                    windowInsets = if (portraitBackdrop) WindowInsets(0) else DrawerDefaults.windowInsets
                ) {
                    if (showHistoryContent) historyState.SaveableStateProvider("chat-history-drawer") {
                        ChatHistoryDrawerContent(
                            allSessions = allSessions,
                            selectedSessionId = selectedSessionId,
                            onSessionSelect = { onSessionSelect(it); closeHistory() },
                            onCreateNewSession = { onCreateNewSession(); closeHistory() },
                            onDeleteSession = onDeleteSession,
                            onRenameSession = onRenameSession,
                            onPinSession = onPinSession,
                            onClose = closeHistory,
                            closeButtonModifier = Modifier.focusRequester(historyCloser)
                        )
                    }
                }
            },
            content = content
        )
    } else {
        Row(modifier = Modifier.fillMaxSize()) {
            Surface(
                modifier = Modifier.width(ChatLayout.historyWidth).fillMaxHeight(),
                color = MaterialTheme.colorScheme.chatIncoming,
                contentColor = MaterialTheme.colorScheme.onSurface
            ) {
                ChatHistoryDrawerContent(
                    allSessions = allSessions,
                    selectedSessionId = selectedSessionId,
                    onSessionSelect = onSessionSelect,
                    onCreateNewSession = onCreateNewSession,
                    onDeleteSession = onDeleteSession,
                    onRenameSession = onRenameSession,
                    onPinSession = onPinSession
                )
            }
            VerticalDivider(color = MaterialTheme.colorScheme.chatOutline)
            Box(modifier = Modifier.weight(1f)) {
                content()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChatHeader(title: String, actions: @Composable RowScope.() -> Unit) {
    val colors = MaterialTheme.colorScheme
    val displayStyle = LocalButtonDisplayStyle.current
    Surface(color = colors.chatIncoming, contentColor = colors.onSurface) {
        BoxWithConstraints(Modifier.fillMaxWidth().windowInsetsPadding(TopAppBarDefaults.windowInsets)) {
            val stackActions = displayStyle != ButtonDisplayStyle.ICON_ONLY && maxWidth < ChatLayout.labelledDockWidth
            val titleLabel: @Composable (Modifier) -> Unit = { modifier ->
                Text(
                    title,
                    modifier = modifier,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Column {
                if (stackActions) {
                    titleLabel(Modifier.padding(start = ChatSpacing.large, end = ChatSpacing.large, top = ChatSpacing.medium))
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = ChatSpacing.small),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically,
                        content = actions
                    )
                } else {
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = ChatLayout.headerHeight)
                            .padding(start = ChatSpacing.large, end = ChatSpacing.small),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        titleLabel(Modifier.weight(1f).padding(end = ChatSpacing.tiny))
                        actions()
                    }
                }
                HorizontalDivider(color = colors.chatOutline)
            }
        }
    }
}

@Preview
@Composable
fun CharacterInteractionPagePreview() {
    AppTheme {
        CharacterInteractionContent(
            useDrawer = true,
            isFullScreen = false,
            onFullScreenToggle = {},
            viewMode = ChatViewMode.REGULAR,
            onViewModeChange = {},
            chatHistory = emptyList<ChatMessage>(),
            text = "Hello",
            onTextChange = {},
            onSendMessage = {},
            selectedProvider = null,
            onProviderClick = {},
            showProviderPicker = false,
            availableProviders = emptyList(),
            onProviderSelect = {},
            onDismissPicker = {},
            selectedModel = null,
            availableModels = emptyList(),
            onModelSelect = {},
            showModelPicker = false,
            onModelClick = {},
            onDismissModelPicker = {}
        )
    }
}
