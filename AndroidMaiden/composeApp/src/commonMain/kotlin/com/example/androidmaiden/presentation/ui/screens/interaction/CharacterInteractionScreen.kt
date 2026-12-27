package com.example.androidmaiden.presentation.ui.screens.interaction

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.*
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.*
import com.example.androidmaiden.domain.model.ChatViewMode
import com.example.androidmaiden.domain.model.AvatarArtStyle
import com.example.androidmaiden.presentation.ui.adaptive.LocalWindowSizeClass
import com.example.androidmaiden.presentation.ui.screens.interaction.components.ModelDrivenAvatarActions
import com.example.androidmaiden.presentation.ui.screens.interaction.components.LocalReadAloudButtons
import com.example.androidmaiden.presentation.ui.screens.interaction.components.ReadAloudButtons
import com.example.androidmaiden.presentation.ui.screens.interaction.components.ReadAloudError

internal val LocalChatWorkspace = staticCompositionLocalOf<CharacterInteractionViewModel?> { null }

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
    val music = com.example.androidmaiden.presentation.ui.screens.music.LocalMusic.current
    DisposableEffect(music, viewModel) {
        music?.beforeChatPlayback = viewModel::endVoice
        viewModel.pauseMusic = music?.let { it::pause }
        onDispose {
            music?.beforeChatPlayback = null
            viewModel.pauseMusic = null
        }
    }
    val local = viewModel.selectedProvider?.id == "on_device"
    if (local) {
        LifecycleStartEffect(viewModel) {
            viewModel.router?.visible(true)
            onStopOrDispose { viewModel.router?.visible(false) }
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        viewModel.endVoice()
        viewModel.flushDrafts()
    }
    DisposableEffect(viewModel) {
        onDispose {
            viewModel.endVoice()
            viewModel.flushDrafts()
        }
    }

    val windowSizeClass = LocalWindowSizeClass.current
    val composerPresets by viewModel.composerPresets.collectAsState()

    val modelDrivenEnabled by viewModel.modelDrivenAvatarActions.collectAsState()
    val modelDrivenActions = if (viewModel.supportsModelDrivenActions) {
        ModelDrivenAvatarActions(modelDrivenEnabled, viewModel::setModelDrivenAvatarActions)
    } else null

    if (viewModel.viewMode == ChatViewMode.VIRTUAL) {
        DisposableEffect(viewModel) {
            viewModel.openVirtualScene()
            onDispose(viewModel::closeVirtualScene)
        }
    }

    val audioQuestion = com.example.androidmaiden.platform.stringResource("media_question")
    val playbackButtons = remember(viewModel) { ReadAloudButtons() }
    CompositionLocalProvider(LocalChatWorkspace provides viewModel, LocalReadAloudButtons provides playbackButtons) {
        ReadAloudError(viewModel.readAloud)
        CharacterInteractionAdaptiveCoordinator(
            windowSizeClass = windowSizeClass,
            appContentPadding = appContentPadding,
            isFullScreen = viewModel.isFullScreen,
            onFullScreenToggle = { viewModel.onFullScreenToggle(onFullScreenChange) },
            viewMode = viewModel.viewMode,
            onViewModeChange = { viewModel.onViewModeChange(it) },
            chatHistory = emptyList(),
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
            onRenameSession = {},
            onPinSession = { viewModel.togglePinSession(it) },
            text = "",
            onTextChange = { viewModel.onTextChanged(it) },
            onSendMessage = { viewModel.sendMessage(audioQuestion) },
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
            composerPresets = composerPresets
        )
    }
}
