package com.example.androidmaiden.presentation.ui.screens.interaction

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.*
import androidx.compose.ui.unit.dp
import com.example.androidmaiden.data.network.LlmProviderType
import com.example.androidmaiden.domain.model.ChatViewMode
import com.example.androidmaiden.domain.model.AvatarArtStyle
import com.example.androidmaiden.domain.model.ChatMessage
import com.example.androidmaiden.domain.model.Sender
import com.example.androidmaiden.platform.stringResource
import com.example.androidmaiden.presentation.ui.adaptive.LocalWindowSizeClass
import com.example.androidmaiden.presentation.ui.screens.interaction.components.ModelDrivenAvatarActions

/**
 * The Stateful Entry Point for the Character Interaction screen.
 */
@Composable
internal fun CharacterInteractionScreen(
    viewModel: CharacterInteractionViewModel,
    defaultAvatarArtStyle: AvatarArtStyle,
    onFullScreenChange: (Boolean) -> Unit = {},
    appContentPadding: PaddingValues = PaddingValues(0.dp)
) {
    // Load strings for initial chat history if needed
    val initialChatMessages = initSampleMessages()

    LaunchedEffect(Unit) {
        viewModel.initChat(initialChatMessages)
    }

    val windowSizeClass = LocalWindowSizeClass.current
    val composerPresets by viewModel.composerPresets.collectAsState()

    val modelDrivenEnabled by viewModel.modelDrivenAvatarActions.collectAsState()
    val modelDrivenActions = if (viewModel.selectedProvider?.type == LlmProviderType.LOCAL_LM_STUDIO) {
        ModelDrivenAvatarActions(modelDrivenEnabled, viewModel::setModelDrivenAvatarActions)
    } else null

    if (viewModel.viewMode == ChatViewMode.VIRTUAL) {
        DisposableEffect(viewModel) {
            viewModel.openVirtualScene()
            onDispose(viewModel::closeVirtualScene)
        }
    }

    CharacterInteractionAdaptiveCoordinator(
        windowSizeClass = windowSizeClass,
        appContentPadding = appContentPadding,
        isFullScreen = viewModel.isFullScreen,
        onFullScreenToggle = { viewModel.onFullScreenToggle(onFullScreenChange) },
        viewMode = viewModel.viewMode,
        onViewModeChange = { viewModel.onViewModeChange(it) },
        chatHistory = viewModel.chatHistory,
        isSending = viewModel.isSending,
        animation = viewModel.animation,
        modelDrivenActions = modelDrivenActions,
        defaultAvatarArtStyle = defaultAvatarArtStyle,
        avatarArtStyleOverride = viewModel.avatarArtStyleOverride,
        onAvatarArtStyleChange = viewModel::setAvatarArtStyleOverride,
        allSessions = viewModel.allSessions,
        selectedSessionId = viewModel.currentSessionId,
        onSessionSelect = { viewModel.onSessionSelect(it) },
        onCreateNewSession = { viewModel.createNewSession() },
        onDeleteSession = { viewModel.deleteSession(it) },
        onRenameSession = { viewModel.renameSession(it, "New Name") },
        onPinSession = { viewModel.togglePinSession(it) },
        text = viewModel.text,
        onTextChange = { viewModel.onTextChanged(it) },
        onSendMessage = { viewModel.sendMessage() },
        selectedProvider = viewModel.selectedProvider,
        onProviderClick = { viewModel.toggleProviderPicker() },
        showProviderPicker = viewModel.showProviderPicker,
        availableProviders = viewModel.availableProviders,
        onProviderSelect = { viewModel.onProviderSelect(it) },
        onDismissPicker = { viewModel.toggleProviderPicker() },
        selectedModel = viewModel.selectedModel,
        availableModels = viewModel.availableModels,
        onModelSelect = { viewModel.onModelSelect(it) },
        showModelPicker = viewModel.showModelPicker,
        onModelClick = { viewModel.toggleModelPicker() },
        onDismissModelPicker = { viewModel.toggleModelPicker() },
        onStopMessage = viewModel::stopMessage,
        generationError = viewModel.generationError,
        modelLabels = viewModel.modelLabels,
        composerPresets = composerPresets,
        tokenUsage = viewModel.tokenUsage
    )
}

@Composable
private fun initSampleMessages(): List<ChatMessage> {
    return listOf(
        ChatMessage(stringResource(id = "chat_greeting_1"), Sender.CHARACTER),
        ChatMessage(stringResource(id = "chat_greeting_2"), Sender.USER),
        ChatMessage(stringResource(id = "chat_greeting_3"), Sender.CHARACTER),
        ChatMessage(stringResource(id = "chat_greeting_4"), Sender.CHARACTER),
        ChatMessage(stringResource(id = "chat_greeting_5"), Sender.USER)
    )
}
