package com.example.androidmaiden.presentation.ui.screens.interaction.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.androidmaiden.data.network.LlmProvider
import com.example.androidmaiden.data.network.LlmProviderType
import com.example.androidmaiden.domain.model.*
import com.example.androidmaiden.platform.stringResource
import org.jetbrains.compose.ui.tooling.preview.Preview

/**
 * Composable for the chat input field and related actions.
 */
@Composable
fun ChatInput(
    text: String,
    onTextChange: (String) -> Unit,
    onSendMessage: () -> Unit,
    useTransparentStyle: Boolean = false,
    selectedProvider: LlmProvider? = null,
    onProviderClick: () -> Unit = {},
    showProviderPicker: Boolean = false,
    availableProviders: List<LlmProvider> = emptyList(),
    onProviderSelect: (LlmProvider) -> Unit = {},
    onDismissPicker: () -> Unit = {},
    selectedModel: String? = null,
    availableModels: List<String> = emptyList(),
    onModelSelect: (String) -> Unit = {},
    showModelPicker: Boolean = false,
    onModelClick: () -> Unit = {},
    onDismissModelPicker: () -> Unit = {},
    tokenUsage: Float = 0f,
    isSending: Boolean = false,
    onStopMessage: () -> Unit = {},
    generationError: String? = null,
    modelLabels: Map<String, String> = emptyMap(),
    composerPresets: List<PromptPreset> = emptyList()
) {
    val colors = MaterialTheme.colorScheme
    var fieldFocused by remember { mutableStateOf(false) }
    val background = if (useTransparentStyle) {
        val target = if (fieldFocused) colors.surfaceContainerHighest.copy(alpha = 0.97f)
        else colors.surfaceContainerHigh.copy(alpha = 0.72f)
        val animated by animateColorAsState(target, tween(150), label = "Composer background")
        animated
    } else {
        colors.surface
    }
    Surface(
        tonalElevation = if (useTransparentStyle) 0.dp else 3.dp,
        shape = if (useTransparentStyle) MaterialTheme.shapes.large else MaterialTheme.shapes.medium,
        color = background,
        contentColor = colors.onSurface
    ) {
        Column(if (useTransparentStyle) Modifier.verticalScroll(rememberScrollState()) else Modifier) {
            generationError?.let {
                val errorBounds = if (useTransparentStyle) {
                    Modifier.heightIn(max = 48.dp).verticalScroll(rememberScrollState()).padding(top = 8.dp)
                } else Modifier
                Text(it, color = colors.error, modifier = errorBounds.padding(horizontal = 16.dp))
            }
            MsgInputArea(
                text, onTextChange, useTransparentStyle, onSendMessage, isSending, onStopMessage,
                composerPresets,
                onFocusChange = { fieldFocused = it }
            )

            ModelConfigBar(
                onProviderClick,
                selectedProvider,
                showProviderPicker,
                onDismissPicker,
                availableProviders,
                onProviderSelect,
                onModelClick,
                selectedModel,
                showModelPicker,
                onDismissModelPicker,
                availableModels,
                onModelSelect,
                tokenUsage,
                modelLabels,
                compactStatus = useTransparentStyle
            )
        }
    }
}

/** Displays provider and model selectors using stable model identifiers. */
@Composable
private fun ModelConfigBar(
    onProviderClick: () -> Unit,
    selectedProvider: LlmProvider?,
    showProviderPicker: Boolean,
    onDismissPicker: () -> Unit,
    availableProviders: List<LlmProvider>,
    onProviderSelect: (LlmProvider) -> Unit,
    onModelClick: () -> Unit,
    selectedModel: String?,
    showModelPicker: Boolean,
    onDismissModelPicker: () -> Unit,
    availableModels: List<String>,
    onModelSelect: (String) -> Unit,
    tokenUsage: Float,
    modelLabels: Map<String, String>,
    compactStatus: Boolean
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Provider Selection Button
        ModelsProvider(
            onProviderClick,
            selectedProvider,
            showProviderPicker,
            onDismissPicker,
            availableProviders,
            onProviderSelect
        )

        // Model Selector Button
        Box {
            TextButton(onClick = onModelClick) {
                Icon(
                    Icons.Default.AutoAwesome,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = selectedModel?.let { modelLabels[it] ?: it } ?: "Select Model",
                    style = MaterialTheme.typography.labelMedium,
                    overflow = TextOverflow.Ellipsis,
                    maxLines = 1,
                    modifier = Modifier.width(80.dp)
                )
            }
            DropdownMenu(
                expanded = showModelPicker,
                onDismissRequest = onDismissModelPicker
            ) {
                availableModels.forEach { model ->
                    DropdownMenuItem(
                        text = { Text(modelLabels[model] ?: model) },
                        onClick = { onModelSelect(model) }
                    )
                }
            }
        }

        if (selectedProvider?.type == LlmProviderType.LOCAL_LM_STUDIO) {
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "Local Host Connected",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.tertiary,
                modifier = if (compactStatus) Modifier.weight(1f, fill = false) else Modifier,
                maxLines = if (compactStatus) 1 else Int.MAX_VALUE,
                overflow = if (compactStatus) TextOverflow.Ellipsis else TextOverflow.Clip
            )
        }

        Spacer(Modifier.size(12.dp))

        // Token Usage Progress Ring
        TokenUsageRing(tokenUsage)
    }
}

/** Shows Stop while a response is in flight and Send when a prompt can be submitted. */
@Composable
private fun MsgInputArea(
    text: String,
    onTextChange: (String) -> Unit,
    useTransparentStyle: Boolean,
    onSendMessage: () -> Unit,
    isSending: Boolean,
    onStopMessage: () -> Unit,
    composerPresets: List<PromptPreset>,
    onFocusChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (composerPresets.isNotEmpty()) {
            ComposerPresetMenu(composerPresets) { preset ->
                onTextChange(if (text.isBlank()) preset.text else "$text\n\n${preset.text}")
            }
        }
        OutlinedTextField(
            value = text,
            onValueChange = onTextChange,
            label = { Text(stringResource(id = "message_input_label")) },
            modifier = Modifier.weight(1f).then(
                if (useTransparentStyle) Modifier.onFocusChanged { onFocusChange(it.isFocused) } else Modifier
            ),
            maxLines = if (useTransparentStyle) 3 else Int.MAX_VALUE,
            colors = if (useTransparentStyle) {
                OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outline
                )
            } else {
                TextFieldDefaults.colors()
            }
        )

        IconButton(
            onClick = if (isSending) onStopMessage else onSendMessage,
            enabled = isSending || text.isNotBlank()
        ) {
            Icon(
                if (isSending) Icons.Default.Stop else Icons.AutoMirrored.Filled.Send,
                contentDescription = if (isSending) "Stop generation" else stringResource(id = "send_message")
            )
        }
    }
}

@Composable
private fun ModelsProvider(
    onProviderClick: () -> Unit,
    selectedProvider: LlmProvider?,
    showProviderPicker: Boolean,
    onDismissPicker: () -> Unit,
    availableProviders: List<LlmProvider>,
    onProviderSelect: (LlmProvider) -> Unit
) {
    Box {
        IconButton(onClick = onProviderClick) {
            Icon(
                imageVector = Icons.Default.SmartToy,
                contentDescription = "Select Provider",
                tint = if (selectedProvider?.type == LlmProviderType.LOCAL_LM_STUDIO)
                    MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary
            )
        }
        DropdownMenu(
            expanded = showProviderPicker,
            onDismissRequest = onDismissPicker
        ) {
            availableProviders.forEach { provider ->
                DropdownMenuItem(
                    text = { Text(provider.name) },
                    onClick = { onProviderSelect(provider) },
                    leadingIcon = {
                        Icon(
                            Icons.Default.SmartToy,
                            contentDescription = null,
                            tint = if (provider.type == LlmProviderType.LOCAL_LM_STUDIO)
                                MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary
                        )
                    }
                )
            }
        }
    }
}

@Composable
private fun TokenUsageRing(tokenUsage: Float) {
    Box(
        modifier = Modifier
            .size(30.dp)
            .clip(CircleShape)
            .clickable { /* Toggle usage details */ },
        contentAlignment = Alignment.Center
    ) {
        CircularProgressIndicator(
            progress = { tokenUsage },
            modifier = Modifier.fillMaxSize(),
            strokeWidth = 3.dp,
            color = if (tokenUsage > 0.8f) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
            trackColor = MaterialTheme.colorScheme.surfaceVariant
        )
        Text(
            text = "${(tokenUsage * 100).toInt()}%",
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp)
        )
    }
}

/** Inserts a reusable prompt into the draft and leaves the send action available separately. */
@Composable
private fun ComposerPresetMenu(presets: List<PromptPreset>, onInsert: (PromptPreset) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { expanded = true }) { Icon(Icons.Default.Description, "Prompt presets") }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            presets.forEach { preset ->
                DropdownMenuItem(text = { Text(preset.name) }, onClick = {
                    onInsert(preset)
                    expanded = false
                })
            }
        }
    }
}

/** Previews a reusable prompt alongside an existing draft. */
@Preview
@Composable
private fun ComposerPresetPreview() {
    MaterialTheme {
        ChatInput(
            text = "My draft", onTextChange = {}, onSendMessage = {},
            composerPresets = listOf(PromptPreset("summary", "Summarize", "Summarize in three points.", PromptPresetType.COMPOSER))
        )
    }
}

/** Previews a normal sendable chat input. */
@Preview
@Composable
fun PreviewChatInput() {
    ChatInput(
        text = "Hello!",
        onTextChange = {},
        onSendMessage = {},
        onProviderClick = { },
        onProviderSelect = { },
        onDismissPicker = {}
    )
}

/** Previews the Stop action while the local model is generating. */
@Preview
@Composable
private fun StreamingChatInputPreview() {
    MaterialTheme {
        ChatInput(text = "", onTextChange = {}, onSendMessage = {}, isSending = true)
    }
}

/** Previews a runtime error outside the assistant's reply history. */
@Preview
@Composable
private fun ChatInputErrorPreview() {
    MaterialTheme {
        ChatInput(text = "Try again", onTextChange = {}, onSendMessage = {},
            generationError = "Select a readable model in Advanced LLM Settings.")
    }
}
