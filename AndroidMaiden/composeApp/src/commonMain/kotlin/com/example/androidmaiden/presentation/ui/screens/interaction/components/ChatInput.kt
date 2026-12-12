package com.example.androidmaiden.presentation.ui.screens.interaction.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import com.example.androidmaiden.data.network.LlmProvider
import com.example.androidmaiden.data.network.LlmProviderType
import com.example.androidmaiden.domain.model.ButtonDisplayStyle
import com.example.androidmaiden.domain.model.PromptPreset
import com.example.androidmaiden.domain.model.PromptPresetType
import com.example.androidmaiden.platform.rememberChatImagePicker
import com.example.androidmaiden.platform.stringResource
import com.example.androidmaiden.presentation.ui.components.AdaptiveActionButton
import com.example.androidmaiden.presentation.ui.screens.interaction.ChatProviderIssue
import com.example.androidmaiden.presentation.ui.screens.interaction.LocalChatWorkspace
import com.example.androidmaiden.presentation.ui.theme.core.*
import org.jetbrains.compose.ui.tooling.preview.Preview

private enum class ComposerMode { DRAFT, EDITING, REPLYING }

/** A single editor and action row shared by both chat layouts. */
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
    onModelClick: () -> Unit = {},
    showModelPicker: Boolean = false,
    onDismissModelPicker: () -> Unit = {},
    isSending: Boolean = false,
    onStopMessage: () -> Unit = {},
    generationError: String? = null,
    modelLabels: Map<String, String> = emptyMap(),
    composerPresets: List<PromptPreset> = emptyList()
) {
    val workspace = LocalChatWorkspace.current
    val draft = workspace?.composer?.collectAsState()?.value
    val editing = workspace?.editMessage
    val mode = when {
        isSending -> ComposerMode.REPLYING
        editing != null -> ComposerMode.EDITING
        else -> ComposerMode.DRAFT
    }
    val composeText = if (editing != null) workspace.editText.collectAsState().value else draft?.text ?: text
    val selection = if (editing == null && draft != null) {
        TextRange(draft.selectionStart.coerceIn(0, composeText.length), draft.selectionEnd.coerceIn(0, composeText.length))
    } else TextRange(composeText.length)
    var field by remember(draft?.sessionId, editing?.id) { mutableStateOf(TextFieldValue(composeText, selection)) }
    var fieldFocused by remember { mutableStateOf(false) }
    val fieldValue = when {
        field.text != composeText -> TextFieldValue(composeText, selection)
        editing == null && draft != null && field.selection != selection -> TextFieldValue(composeText, selection)
        else -> field
    }

    var imageError by remember(draft?.sessionId) { mutableStateOf<String?>(null) }
    var pickingFor by remember { mutableStateOf<String?>(null) }
    val picker = if (workspace == null) ({}) else rememberChatImagePicker { result ->
        val target = pickingFor
        pickingFor = null
        if (target != null && target == workspace.currentSessionId) {
            result.onSuccess { workspace.attachImage(target, it) }.onFailure { imageError = it.message }
        }
    }
    val canAttach = workspace?.capabilities?.collectAsState()?.value?.supportsImages == true
    val providerIssue = workspace?.providerIssue
    val modelName = selectedModel?.let { modelLabels[it] ?: it }
    val colors = MaterialTheme.colorScheme
    val panelColor = colors.chatPanel.copy(alpha = if (useTransparentStyle) ChatOpacity.overlay else 1f)

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        border = BorderStroke(ChatSpacing.hairline, if (editing != null || fieldFocused) colors.primary else colors.chatOutline),
        color = panelColor,
        contentColor = colors.onSurface
    ) {
        Column(if (useTransparentStyle) Modifier.verticalScroll(rememberScrollState()) else Modifier) {
            ReadAloudDock(workspace)
            if (editing != null) {
                Surface(color = colors.primaryContainer.copy(alpha = ChatOpacity.selected), contentColor = colors.onSurface) {
                    ComposerNotice(
                        Icons.Default.Edit,
                        stringResource("chat_editing_message"),
                        detail = editing.message.ifBlank { stringResource("chat_attachment_added") }
                    ) {
                        AdaptiveActionButton(
                            Icons.Default.Close, stringResource("chat_action_cancel"), onClick = workspace::cancelEdit,
                            tooltip = stringResource("chat_cancel_edit")
                        )
                    }
                }
            }
            val error = imageError ?: generationError
            if (error != null) {
                ComposerNotice(Icons.Default.ErrorOutline, error, critical = true)
            } else if (providerIssue != null) {
                ComposerNotice(
                    Icons.Default.Info, stringResource(providerIssue.messageResId),
                    critical = providerIssue != ChatProviderIssue.LOADING
                )
            }
            if (editing == null && draft?.attachmentId != null) {
                ComposerNotice(Icons.Default.Image, stringResource("chat_attachment_added")) {
                    AdaptiveActionButton(
                        Icons.Default.Close, stringResource("chat_action_remove"),
                        onClick = { workspace?.removeImage() }, tooltip = stringResource("chat_remove_image")
                    )
                }
            }

            val placeholder = stringResource(if (editing != null) "chat_edit_placeholder" else "message_input_label")
            BasicTextField(
                value = fieldValue,
                onValueChange = {
                    field = it
                    when {
                        workspace == null -> onTextChange(it.text)
                        editing != null -> workspace.onEditChanged(it.text)
                        else -> workspace.updateDraft(it.text, it.selection.start, it.selection.end)
                    }
                },
                modifier = Modifier.fillMaxWidth()
                    .onFocusChanged { fieldFocused = it.isFocused }
                    .semantics { contentDescription = placeholder },
                cursorBrush = SolidColor(colors.primary),
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface),
                maxLines = if (useTransparentStyle) 3 else 6,
                decorationBox = { editor ->
                    Box(
                        Modifier.fillMaxWidth()
                            .padding(horizontal = ChatSpacing.large, vertical = ChatSpacing.medium)
                    ) {
                        if (composeText.isEmpty()) {
                            Text(
                                placeholder, style = MaterialTheme.typography.bodyLarge, color = colors.onSurfaceVariant
                            )
                        }
                        editor()
                    }
                }
            )

            HorizontalDivider(Modifier.padding(horizontal = ChatSpacing.small), color = colors.chatOutline)
            ComposerDock(
                modelSummary = modelName ?: selectedProvider?.name,
                tools = {
                    ModelsProvider(
                        onProviderClick, selectedProvider, showProviderPicker, onDismissPicker,
                        availableProviders, onProviderSelect
                    )
                    ModelPicker(showModelPicker, onDismissModelPicker, onModelClick, availableModels, modelLabels, onModelSelect)
                    if (canAttach && editing == null && draft != null) {
                        AdaptiveActionButton(
                            Icons.Default.AttachFile, stringResource("chat_action_attach"),
                            tooltip = stringResource("chat_attach_image"),
                            onClick = {
                                pickingFor = draft.sessionId
                                imageError = null
                                picker()
                            }
                        )
                    }
                    if (composerPresets.isNotEmpty() && editing == null) {
                        ComposerPresetMenu(composerPresets) { preset ->
                            onTextChange(if (composeText.isBlank()) preset.text else "$composeText\n\n${preset.text}")
                        }
                    }
                },
                actions = {
                    ChatContextButton(selectedProvider, selectedModel, modelName)
                    ComposerSubmit(
                        mode,
                        canSend = providerIssue == null &&
                            (composeText.isNotBlank() || (editing?.hasImage ?: (draft?.attachmentId != null))),
                        onSendMessage,
                        onStopMessage
                    )
                }
            )
        }
    }
}

@Composable
private fun ComposerDock(
    modelSummary: String?,
    tools: @Composable () -> Unit,
    actions: @Composable RowScope.() -> Unit
) {
    val style = LocalButtonDisplayStyle.current
    BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = ChatSpacing.small, vertical = ChatSpacing.tiny)) {
        val separateRows = style != ButtonDisplayStyle.ICON_ONLY && maxWidth < ChatLayout.labelledDockWidth
        if (separateRows) {
            Column(Modifier.fillMaxWidth()) {
                FlowRow(itemVerticalAlignment = Alignment.CenterVertically) { tools() }
                Row(Modifier.align(Alignment.End), verticalAlignment = Alignment.CenterVertically, content = actions)
            }
        } else {
            val showModel = maxWidth >= ChatLayout.detailGridWidth && style == ButtonDisplayStyle.ICON_ONLY
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                FlowRow(Modifier.weight(1f), itemVerticalAlignment = Alignment.CenterVertically) {
                    tools()
                    if (showModel && modelSummary != null) {
                        Text(
                            modelSummary, modifier = Modifier.padding(horizontal = ChatSpacing.small),
                            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, content = actions)
            }
        }
    }
}

@Composable
private fun ComposerSubmit(mode: ComposerMode, canSend: Boolean, onSend: () -> Unit, onStop: () -> Unit) {
    val (label, description) = when (mode) {
        ComposerMode.DRAFT -> "chat_action_send" to "send_message"
        ComposerMode.EDITING -> "chat_action_resend" to "chat_resend_message"
        ComposerMode.REPLYING -> "chat_action_stop" to "chat_stop_reply"
    }
    val replying = mode == ComposerMode.REPLYING
    AdaptiveActionButton(
        icon = if (replying) Icons.Default.Stop else Icons.AutoMirrored.Filled.Send,
        label = stringResource(label),
        tooltip = stringResource(description),
        onClick = if (replying) onStop else onSend,
        enabled = replying || canSend,
        prominent = true
    )
}

@Composable
private fun ComposerNotice(
    icon: ImageVector,
    title: String,
    detail: String? = null,
    critical: Boolean = false,
    action: (@Composable () -> Unit)? = null
) {
    val colors = MaterialTheme.colorScheme
    val tint = if (critical) colors.error else colors.onSurfaceVariant
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = ChatSpacing.large, end = ChatSpacing.small, top = ChatSpacing.small),
        horizontalArrangement = Arrangement.spacedBy(ChatSpacing.small),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(ChatLayout.iconSize), tint = tint)
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.labelMedium, color = tint, maxLines = 3, overflow = TextOverflow.Ellipsis)
            if (detail != null) {
                Text(detail, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        action?.invoke()
    }
}

@Composable
private fun ModelPicker(
    show: Boolean,
    onDismiss: () -> Unit,
    onOpen: () -> Unit,
    models: List<String>,
    labels: Map<String, String>,
    onModelSelect: (String) -> Unit
) {
    Box {
        AdaptiveActionButton(
            Icons.Default.AutoAwesome, stringResource("chat_action_model"),
            onClick = onOpen, tooltip = stringResource("chat_select_model"), enabled = models.isNotEmpty()
        )
        DropdownMenu(expanded = show, onDismissRequest = onDismiss) {
            models.forEach { model ->
                DropdownMenuItem(text = { Text(labels[model] ?: model) }, onClick = { onModelSelect(model) })
            }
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
    val workspace = LocalChatWorkspace.current
    Box {
        AdaptiveActionButton(
            Icons.Default.SmartToy, stringResource(id = "chat_action_provider"),
            onClick = onProviderClick, tooltip = stringResource(id = "chat_select_provider"),
            prominent = workspace?.providerIssue?.let { it != ChatProviderIssue.LOADING } == true
        )
        DropdownMenu(
            expanded = showProviderPicker,
            onDismissRequest = onDismissPicker
        ) {
            availableProviders.forEach { provider ->
                val supported = workspace?.supportsProvider(provider) ?: true
                DropdownMenuItem(
                    text = { Text(provider.name) },
                    enabled = supported,
                    trailingIcon = {
                        if (!supported) Text(stringResource(id = "chat_provider_unavailable_short"))
                        else if (selectedProvider?.id == provider.id) Icon(Icons.Default.Check, contentDescription = null)
                    },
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

/** Inserts a reusable prompt into the draft and leaves the send action available separately. */
@Composable
private fun ComposerPresetMenu(presets: List<PromptPreset>, onInsert: (PromptPreset) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        AdaptiveActionButton(
            Icons.Default.Description, stringResource(id = "chat_action_presets"),
            onClick = { expanded = true }, tooltip = stringResource(id = "chat_prompt_presets")
        )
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
