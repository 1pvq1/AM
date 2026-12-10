package com.example.androidmaiden.presentation.ui.screens.interaction.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.example.androidmaiden.data.network.LlmProvider
import com.example.androidmaiden.data.network.LlmProviderType
import com.example.androidmaiden.domain.model.*
import com.example.androidmaiden.platform.stringResource
import com.example.androidmaiden.presentation.ui.screens.interaction.LocalChatWorkspace
import com.example.androidmaiden.presentation.ui.screens.interaction.surfaceColor
import com.example.androidmaiden.presentation.ui.theme.core.ChatLayout
import com.example.androidmaiden.presentation.ui.theme.core.ChatSpacing
import org.jetbrains.compose.ui.tooling.preview.Preview

/**
 * Composable for the standard chat interface with bubbles.
 */
@Composable
fun RegularChatView(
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
    composerPresets: List<PromptPreset> = emptyList()
) {
    val display = LocalChatWorkspace.current?.displaySettings?.collectAsState()?.value ?: ChatDisplaySettings()
    Box(modifier.fillMaxSize().background(display.background.surfaceColor()), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = ChatLayout.readingWidth).fillMaxSize().padding(horizontal = ChatSpacing.large)) {
            ChatTranscript(chatHistory, display, Modifier.weight(1f))

            ChatInput(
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
                isSending = isSending,
                onStopMessage = onStopMessage,
                generationError = generationError,
                modelLabels = modelLabels,
                composerPresets = composerPresets
            )
            Spacer(Modifier.height(ChatSpacing.medium))
        }
    }
}

/**
 * Preview for the standard chat view.
 */
@Preview
@Composable
fun RegularChatViewPreview() {
    MaterialTheme {
        RegularChatView(
            chatHistory = listOf(
                ChatMessage(stringResource(id = "chat_greeting_1"), Sender.CHARACTER),
                ChatMessage(stringResource(id = "chat_greeting_2"), Sender.USER)
            ),
            text = stringResource(id = "chat_preview_1"),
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
