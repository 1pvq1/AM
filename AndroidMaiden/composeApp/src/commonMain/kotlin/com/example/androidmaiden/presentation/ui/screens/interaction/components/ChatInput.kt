package com.example.androidmaiden.presentation.ui.screens.interaction.components

import com.example.androidmaiden.presentation.privacy.LocalPrivacy
import com.example.androidmaiden.presentation.privacy.LocalDeveloperDisplay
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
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
import com.example.androidmaiden.platform.rememberAttachmentPicker
import com.example.androidmaiden.platform.composerDrop
import com.example.androidmaiden.domain.service.*
import com.example.androidmaiden.platform.rememberDictationAction
import com.example.androidmaiden.platform.stringResource
import com.example.androidmaiden.presentation.ui.components.AdaptiveActionButton
import com.example.androidmaiden.presentation.ui.screens.interaction.CharacterInteractionViewModel
import com.example.androidmaiden.presentation.ui.screens.interaction.DirectoryState
import com.example.androidmaiden.presentation.ui.screens.interaction.ChatTurnMetrics
import com.example.androidmaiden.presentation.ui.components.LocalNavigation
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
    val voiceSettings = workspace?.voicePreferences?.collectAsState()?.value
    val recording = workspace?.voice?.recording?.collectAsState()?.value == true
    val voiceState = workspace?.voice?.state?.collectAsState()?.value ?: VoiceState.Idle
    val focus = remember { FocusRequester() }
    val dictate = rememberDictationAction { sessionId -> workspace?.startDictation(sessionId) }
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val openMic: () -> Unit = {
        if (workspace != null) {
            keyboard?.hide()
            focusManager.clearFocus()
            if (workspace.supportsDictation()) dictate(workspace.currentSessionId)
            else workspace.startDictation(workspace.currentSessionId)
        }
    }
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

    val privacy = LocalPrivacy.current
    var hovering by remember { mutableStateOf(false) }
    var pickingFor by remember { mutableStateOf<String?>(null) }
    val picker = rememberAttachmentPicker { files ->
        pickingFor?.let { workspace?.importFiles(it, files) }
        pickingFor = null
    }
    val intake = workspace?.attachmentProgress
    val enabled = !privacy.active && workspace != null && mode == ComposerMode.DRAFT && intake == null && !voiceState.isCapturing
    val caps = workspace?.capabilities?.collectAsState()?.value?.inputs
    val batch = workspace?.attachments?.collectAsState()?.value
    val items = batch?.takeIf { it.first == (draft?.sessionId to draft?.attachmentId) }?.second.orEmpty()
    val preparing = draft?.attachmentId != null && (items.isEmpty() || items.any { it.preparing })
    val queued = workspace?.waitingToSend == true
    val hasAudio = items.any { it.kind == ChatAttachmentKind.AUDIO }
    val transcribe = stringResource("audio_transcribe_prompt")
    val translate = stringResource("audio_translate_prompt", voiceSettings?.translation ?: "zh-CN")
    val stage = when {
        intake != null -> AttachmentState.IMPORTING
        preparing -> AttachmentState.PROCESSING
        else -> null
    }
    val compatible = caps == null || (items.all { it.state(caps) == AttachmentState.READY } &&
        caps.accepts(items.map { it.kind }))
    val audioQuestion = stringResource("media_question")
    val drop = if (enabled && workspace != null) Modifier.composerDrop({ hovering = it }) {
        workspace.importFiles(workspace.currentSessionId, it)
    } else Modifier
    val providerIssue = workspace?.providerIssue
    val models = chatModels(workspace)
    val local = selectedProvider?.type == LlmProviderType.ON_DEVICE
    val activeId = if (local) models.target(selectedModel) else selectedModel
    val target = models.local.find { it.id == activeId }
    val modelName = activeId?.let { privacy.name(it, modelLabels[it] ?: target?.name ?: it.substringAfterLast('/')) }
    val title = modelName ?: selectedProvider?.name ?: stringResource("chat_action_model")
    val readiness = when {
        workspace == null -> ChatReadiness.Ready
        workspace.directoryState == DirectoryState.Loading -> ChatReadiness.Loading
        selectedProvider == null || !workspace.supportsProvider(selectedProvider) -> ChatReadiness.Unavailable
        selectedProvider.type == LlmProviderType.LOCAL_LM_STUDIO && selectedProvider.baseUrl.isNullOrBlank() ->
            ChatReadiness.Unconfigured
        workspace.directoryState == DirectoryState.Unavailable -> if (local) ChatReadiness.Unavailable else ChatReadiness.Offline
        activeId == null -> ChatReadiness.Empty
        local -> models.state(activeId)
        else -> ChatReadiness.Ready
    }
    var panel by remember { mutableStateOf(ComposerPanel.Closed) }
    val nav = LocalNavigation.current
    fun configure(provider: LlmProvider?) {
        nav?.openModelSettings(online = provider != null && provider.type != LlmProviderType.ON_DEVICE)
    }
    val dismissPicker = {
        if (showProviderPicker) onDismissPicker()
        if (showModelPicker) onDismissModelPicker()
    }
    val display = LocalDeveloperDisplay.current
    val measured = composerMetrics(selectedProvider, selectedModel)
    // A new turn clears request telemetry. Retain only the last reading for this same target while generating.
    var previousReading by remember(workspace?.currentSessionId, selectedProvider?.id, activeId) {
        mutableStateOf<ChatTurnMetrics?>(null)
    }
    SideEffect {
        if (!isSending || measured.promptContextFraction != null) previousReading = measured
    }
    val metrics = if (isSending && measured.promptContextFraction == null &&
        (measured.capacity == null || measured.capacity == previousReading?.capacity)) previousReading ?: measured else measured
    when (panel) {
        ComposerPanel.Context -> ChatContextPanel(selectedProvider, selectedModel, modelName, metrics, display) {
            panel = ComposerPanel.Closed
        }
        ComposerPanel.Review, ComposerPanel.Routing -> workspace?.router?.let { router ->
            ModelSheet(panel, router, target) { panel = ComposerPanel.Closed }
        }
        else -> Unit
    }
    val colors = MaterialTheme.colorScheme
    val panelColor = colors.chatPanel.copy(alpha = if (useTransparentStyle) ChatOpacity.overlay else 1f)

    workspace?.fileReview?.let { review ->
        val name = modelLabels[review.model] ?: review.model.substringAfterLast('/')
        val action = when (review.intent) {
            AudioIntent.TRANSCRIBE -> "media_transcribe"
            AudioIntent.TRANSLATE -> "media_translate"
            else -> "chat_reprocess"
        }
        AlertDialog(onDismissRequest = workspace::cancelPendingSend,
            title = { Text(stringResource(action)) },
            text = {
                Column {
                    Text(privacy.detail(review.files.joinToString { it.name }))
                    Text(privacy.detail("${review.provider.name} · $name"))
                    if (privacy.active) com.example.androidmaiden.presentation.privacy.ProtectionHint()
                }
            },
            confirmButton = {
                TextButton({ workspace.confirmReview(review) },
                    enabled = enabled && selectedModel == review.model && selectedProvider == review.provider) {
                    Text(stringResource("chat_reprocess"))
                }
            }, dismissButton = {
                FlowRow {
                    TextButton({ workspace.cancelPendingSend(); onModelClick() }) { Text(stringResource("media_switch")) }
                    TextButton(workspace::cancelPendingSend) { Text(stringResource("chat_action_cancel")) }
                }
            })
    }
    if (workspace?.reviewAudio == true) {
        AlertDialog(
            onDismissRequest = workspace::cancelPendingSend,
            title = { Text(stringResource("audio_file")) },
            text = { Text(stringResource("audio_review")) },
            confirmButton = {
                FlowRow {
                    AdaptiveActionButton(Icons.Default.SwapHoriz, stringResource("media_switch"),
                        onClick = { workspace.cancelPendingSend(); onProviderClick() })
                    AdaptiveActionButton(Icons.AutoMirrored.Filled.Send, stringResource("audio_text_only"),
                        onClick = workspace::sendTextOnly, enabled = composeText.isNotBlank() && providerIssue == null)
                    AdaptiveActionButton(Icons.Default.Close, stringResource("chat_action_cancel"),
                        onClick = workspace::cancelPendingSend)
                }
            }
        )
    }

    Surface(
        modifier = Modifier.fillMaxWidth().then(drop),
        shape = MaterialTheme.shapes.large,
        border = BorderStroke(ChatSpacing.hairline, if (hovering || editing != null || fieldFocused) colors.primary else colors.chatOutline),
        color = panelColor,
        contentColor = colors.onSurface
    ) {
        Column(if (useTransparentStyle) Modifier.verticalScroll(rememberScrollState()) else Modifier) {
            ModelDispatchBar(readiness, title, !isSending && workspace?.loadingModel == null,
                load = { if (target != null) workspace?.loadChatModel(target) },
                review = { panel = ComposerPanel.Review }, switch = onModelClick, settings = { configure(selectedProvider) })
            ReadAloudDock(workspace)
            if (workspace != null && isSending) DispatchIndicator(workspace)
            if (workspace != null) {
                VoiceComposerPanel(
                    state = voiceState,
                    recording = recording,
                    visualization = voiceSettings?.visualization ?: "bars",
                    frames = workspace.voice.waveform,
                    retry = if (recording) workspace::recordAttachment else openMic,
                    finish = workspace.voice::finish,
                    discard = workspace.voice::discard,
                    keyboard = {
                        workspace.voice.finish()
                        focus.requestFocus()
                        keyboard?.show()
                    }
                )
            }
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
            val error = generationError?.let { privacy.detail(it) }
            if (error != null) {
                ComposerNotice(Icons.Default.ErrorOutline, error, critical = true)
            }
            if (workspace != null && editing == null) {
                if (hovering) DropNotice()
                if (stage != null) {
                    ComposerNotice(Icons.Default.HourglassTop, if (queued) stringResource("audio_queued")
                        else intake?.let { stringResource("audio_import", privacy.detail(it)) } ?: stringResource("media_processing")) {
                        if (intake != null) AdaptiveActionButton(Icons.Default.Close, stringResource("chat_action_cancel"),
                            onClick = workspace::skipCurrentImport)
                    }
                }
                for ((file, reason) in workspace.importFailures) {
                    ComposerNotice(Icons.Default.ErrorOutline, privacy.detail(file.name), detail = privacy.detail(reason), critical = true) {
                        AdaptiveActionButton(Icons.Default.Refresh, stringResource("chat_voice_retry"), onClick = {
                            workspace.dismissFailure(file)
                            workspace.importFiles(workspace.currentSessionId, listOf(file))
                        }, enabled = enabled)
                        AdaptiveActionButton(Icons.Default.Close, stringResource("chat_voice_dismiss"),
                            onClick = { workspace.dismissFailure(file) })
                    }
                }
                if (privacy.active && draft?.attachmentId != null) com.example.androidmaiden.presentation.privacy.ProtectionHint()
                if (items.isNotEmpty()) {
                    AttachmentTray(items, compatible || preparing, !isSending, workspace::removeFile,
                        workspace::retryPreparation, { item, intent ->
                            workspace.chooseAudio(item, intent, when (intent) {
                                AudioIntent.TRANSCRIBE, AudioIntent.SPEECH, AudioIntent.LYRICS -> transcribe
                                AudioIntent.TRANSLATE -> translate
                                AudioIntent.ASK -> audioQuestion
                            })
                            focus.requestFocus()
                        }, if (hasAudio) onProviderClick else if (availableModels.size > 1) onModelClick else onProviderClick,
                        draft?.audioIntent, workspace::insertDictation)
                    draft?.audioInstruction?.let { instruction ->
                        OutlinedTextField(instruction, workspace::editInstruction, maxLines = 3,
                            label = { Text(stringResource("audio_instruction")) },
                            trailingIcon = {
                                AdaptiveActionButton(Icons.Default.Close, stringResource("chat_action_remove"),
                                    onClick = { workspace.editInstruction("") })
                            }, modifier = Modifier.fillMaxWidth().padding(horizontal = ChatSpacing.medium))
                    }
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
                    .focusRequester(focus)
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
                add = {
                    Box {
                        AdaptiveActionButton(Icons.Default.Add, stringResource("chat_action_attach"),
                            onClick = { panel = ComposerPanel.Add }, enabled = editing == null && (draft != null || composerPresets.isNotEmpty()))
                        DropdownMenu(panel == ComposerPanel.Add, { panel = ComposerPanel.Closed }) {
                            if (workspace != null && editing == null && draft != null) {
                                DropdownMenuItem({ Text(stringResource("media_attach")) },
                                    leadingIcon = { Icon(Icons.Default.AttachFile, null) },
                                    enabled = enabled && items.size < 8, onClick = {
                                        panel = ComposerPanel.Closed
                                        pickingFor = draft.sessionId
                                        picker()
                                    })
                                if (workspace.voice.canRecord && caps?.audio == 1) {
                                    DropdownMenuItem({ Text(stringResource("media_record")) },
                                        leadingIcon = { Icon(Icons.Default.Mic, null) },
                                        enabled = enabled && items.size < 8, onClick = {
                                            panel = ComposerPanel.Closed
                                            workspace.recordAttachment()
                                        })
                                }
                            }
                            if (editing == null && composerPresets.isNotEmpty()) {
                                HorizontalDivider()
                                Text(stringResource("chat_prompt_presets"), Modifier.padding(ChatSpacing.medium),
                                    style = MaterialTheme.typography.labelMedium)
                                composerPresets.forEach { preset ->
                                    DropdownMenuItem({ Text(preset.name) }, onClick = {
                                        panel = ComposerPanel.Closed
                                        onTextChange(if (composeText.isBlank()) preset.text else "$composeText\n\n${preset.text}")
                                    })
                                }
                            }
                        }
                    }
                },
                model = { wide ->
                    ModelPill(selectedProvider, title, readiness, onModelClick)
                    if (showProviderPicker || showModelPicker) {
                        ModelMenu(wide, availableProviders, selectedProvider, activeId,
                            availableModels.associateWith { modelLabels[it] ?: it }, models, readiness, dismissPicker,
                            choose = { provider, id ->
                                dismissPicker()
                                if (workspace != null) workspace.chooseChatModel(provider, id)
                                else {
                                    if (provider.id != selectedProvider?.id) onProviderSelect(provider)
                                    onModelSelect(id)
                                }
                            }, configure = { provider -> dismissPicker(); configure(provider) },
                            routing = { dismissPicker(); panel = ComposerPanel.Routing })
                    }
                },
                thinking = {
                    if (workspace != null && selectedModel != null) {
                        val profiles = workspace.thinkingProfiles.collectAsState().value
                        val choices = workspace.thinkingChoices.collectAsState().value
                        val targets = profiles.entries.mapIndexed { index, (id, profile) ->
                            val label = if (privacy.active) "#" + (index + 1) else modelLabels[id] ?: id.substringAfterLast('/')
                            ThinkingTarget(id, label,
                                choices.second[id], profile.thinking, profile.replyTokens)
                        }.sortedByDescending { it.id == activeId }
                        if (activeId != null && activeId in profiles) key(workspace.currentSessionId, targets.map { it.id }) {
                            ThinkingControl(targets, !isSending && choices.first == workspace.currentSessionId, workspace::setThinking)
                        }
                    }
                },
                actions = {
                    if (display.hasDetails) {
                        ContextGauge(if (display.context) metrics else ChatTurnMetrics(), activeId,
                            items.map { it.member.key }, isSending) { panel = ComposerPanel.Context }
                    }
                    if (workspace != null && mode == ComposerMode.DRAFT && intake == null && voiceSettings?.engine != "off" && !voiceState.isCapturing && voiceState !is VoiceState.Error) {
                        AdaptiveActionButton(
                            Icons.Default.Mic, stringResource("chat_voice_dictate"),
                            tooltip = stringResource("chat_voice_dictate_tooltip"), onClick = openMic
                        )
                    }
                    ComposerSubmit(
                        if (queued) ComposerMode.REPLYING else mode,
                        canSend = !(privacy.active && (draft?.attachmentId != null || editing?.hasImage == true || intake != null)) &&
                            !voiceState.isCapturing && (providerIssue == null || hasAudio || preparing || intake != null) &&
                            (editing != null || hasAudio || preparing || intake != null || compatible) &&
                            (composeText.isNotBlank() || intake != null || (editing?.hasImage ?: (draft?.attachmentId != null))),
                        onSendMessage,
                        if (queued && workspace != null) workspace::cancelPendingSend else onStopMessage
                    )
                }
            )
        }
    }
}

@Composable
internal fun ComposerDock(
    add: @Composable () -> Unit,
    model: @Composable (Boolean) -> Unit,
    thinking: @Composable () -> Unit,
    actions: @Composable RowScope.() -> Unit
) {
    BoxWithConstraints(Modifier.fillMaxWidth().padding(vertical = ChatSpacing.tiny)) {
        val wide = maxWidth >= ChatLayout.detailGridWidth
        val compact = maxWidth < ChatLayout.compactDockWidth
        val touch = if (compact) ChatLayout.compactControl else ChatLayout.dockHeight
        CompositionLocalProvider(LocalButtonDisplayStyle provides ButtonDisplayStyle.ICON_ONLY,
            LocalMinimumInteractiveComponentSize provides touch) {
            Row(Modifier.fillMaxWidth().heightIn(min = ChatLayout.dockHeight)
                .then(if (compact) Modifier else Modifier.padding(horizontal = ChatSpacing.tiny)),
                verticalAlignment = Alignment.CenterVertically) {
                add()
                Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f, fill = false)) { model(wide) }
                    thinking()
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
internal fun ComposerNotice(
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

@Composable
private fun DispatchIndicator(workspace: CharacterInteractionViewModel) {
    val turn = workspace.progress.collectAsState().value ?: return
    if (turn.replyId == null) TurnIndicator(turn, limited = true)
}
