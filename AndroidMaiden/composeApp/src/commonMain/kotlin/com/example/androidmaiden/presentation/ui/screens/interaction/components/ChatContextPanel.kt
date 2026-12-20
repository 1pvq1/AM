package com.example.androidmaiden.presentation.ui.screens.interaction.components

import com.example.androidmaiden.domain.model.DeveloperDisplaySettings
import com.example.androidmaiden.presentation.privacy.LocalDeveloperDisplay
import com.example.androidmaiden.presentation.privacy.LocalPrivacy
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DataUsage
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Token
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.androidmaiden.data.network.LlmProvider
import com.example.androidmaiden.platform.ChatHardwareSample
import com.example.androidmaiden.platform.rememberChatHardware
import com.example.androidmaiden.platform.stringResource
import com.example.androidmaiden.presentation.ui.components.AdaptiveActionButton
import com.example.androidmaiden.presentation.ui.screens.interaction.ChatTurnMetrics
import com.example.androidmaiden.presentation.ui.screens.interaction.LocalChatWorkspace
import com.example.androidmaiden.presentation.ui.theme.core.ChatLayout
import com.example.androidmaiden.presentation.ui.theme.core.ChatSpacing
import com.example.androidmaiden.presentation.ui.theme.core.chatIncoming
import com.example.androidmaiden.presentation.ui.theme.core.chatOutline
import com.example.androidmaiden.presentation.ui.theme.core.chatPanel
import com.example.androidmaiden.presentation.ui.theme.core.withTabularFigures
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.math.roundToInt
import kotlin.math.roundToLong

@Composable
internal fun ChatContextButton(provider: LlmProvider?, modelId: String?, modelName: String?) {
    val display = LocalDeveloperDisplay.current
    if (!display.hasDetails) return
    val workspace = LocalChatWorkspace.current
    val recorded = workspace?.metrics?.collectAsState()?.value ?: ChatTurnMetrics()
    val recent = recorded.takeIf { it.providerId == provider?.id && it.modelId == modelId } ?: ChatTurnMetrics()
    val capacity = workspace?.capabilities?.collectAsState()?.value?.contextLimit
    val metrics = recent.copy(contextLimit = recent.contextLimit ?: capacity)
    val progress = metrics.promptContextFraction.takeIf { display.context }
    val usageDescription = progress?.let { stringResource("chat_context_percent", "${(it * 100).roundToInt()}%") }
    val focus = LocalFocusManager.current
    var open by rememberSaveable(workspace?.currentSessionId) { mutableStateOf(false) }

    AdaptiveActionButton(
        icon = Icons.Default.DataUsage,
        label = stringResource("chat_context_title"),
        tooltip = stringResource("chat_open_context_details"),
        modifier = Modifier.semantics { usageDescription?.let { stateDescription = it } },
        onClick = { focus.clearFocus(); open = true },
        iconContent = { description -> ContextGlyph(progress, description) }
    )
    if (open) {
        ChatContextPanel(provider, modelId, modelName, metrics, display) { open = false }
    }
}

@Composable
private fun ContextGlyph(progress: Float?, description: String?) {
    val colors = MaterialTheme.colorScheme
    Box(Modifier.size(ChatLayout.contextSize), contentAlignment = Alignment.Center) {
        if (progress == null) {
            Box(Modifier.matchParentSize().border(ChatSpacing.ringStroke, colors.outlineVariant, CircleShape))
        } else {
            CircularProgressIndicator(
                progress = { progress },
                modifier = Modifier.matchParentSize().clearAndSetSemantics {},
                strokeWidth = ChatSpacing.ringStroke,
                strokeCap = StrokeCap.Round,
                trackColor = colors.outlineVariant,
                color = if (progress >= 0.9f) colors.error else colors.primary
            )
        }
        Icon(Icons.Default.Layers, description, Modifier.size(ChatLayout.contextGlyphSize))
    }
}

@Composable
private fun ChatContextPanel(
    provider: LlmProvider?,
    modelId: String?,
    modelName: String?,
    metrics: ChatTurnMetrics,
    display: DeveloperDisplaySettings,
    onClose: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val privacy = LocalPrivacy.current
        val hardware = if (display.hardware) rememberChatHardware().collectAsState(ChatHardwareSample()).value
            else ChatHardwareSample()
        Surface(
            modifier = Modifier.padding(ChatSpacing.large).widthIn(max = ChatLayout.detailWidth).fillMaxWidth(),
            shape = MaterialTheme.shapes.extraLarge,
            color = colors.chatPanel,
            contentColor = colors.onSurface,
            border = BorderStroke(ChatSpacing.hairline, colors.chatOutline)
        ) {
            Column {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = ChatSpacing.large, end = ChatSpacing.small, top = ChatSpacing.small),
                    horizontalArrangement = Arrangement.spacedBy(ChatSpacing.small),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.DataUsage, contentDescription = null, tint = colors.primary)
                    Column(Modifier.weight(1f)) {
                        Text(stringResource("chat_context_title"), style = MaterialTheme.typography.titleLarge)
                        val selection = listOfNotNull(modelName, provider?.name).joinToString(" · ")
                        if (display.model && selection.isNotEmpty()) {
                            Text(privacy.detail(selection), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
                                maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    if (display.developer && display.export) CopyChatSnapshot(provider?.id, modelId, metrics, hardware, display)
                    AdaptiveActionButton(
                        Icons.Default.Close, stringResource("chat_action_close"), onClick = onClose,
                        tooltip = stringResource("chat_close_context_details")
                    )
                }
                Column(
                    Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(ChatSpacing.large),
                    verticalArrangement = Arrangement.spacedBy(ChatSpacing.medium)
                ) {
                    if (display.context) ContextWindowCard(metrics)
                    if (display.developer && display.attachments) LocalChatWorkspace.current?.let { workspace ->
                        val support = workspace.capabilities.collectAsState().value.inputs
                        val draft = workspace.composer.collectAsState().value
                        val files = workspace.attachments.collectAsState().value
                            .takeIf { it.first == (draft.sessionId to draft.attachmentId) }?.second.orEmpty()
                        MiniView(Icons.Default.Layers, stringResource("media_files"), Modifier.fillMaxWidth()) {
                            workspace.encoderStatus?.collectAsState()?.value?.let {
                                MetricLine(stringResource("media_engine"), listOfNotNull(it.backend?.name, it.activity.name).joinToString(" · "))
                                if (it.encoders.isNotEmpty()) MetricLine(stringResource("media_encoder"),
                                    it.encoders.joinToString { kind -> kind.name.lowercase() })
                            }
                            MetricLine(stringResource("media_model"), stringResource("media_limits", support.images, support.audio))
                            MetricLine(stringResource("media_draft"), "${files.size}/${support.maximumFiles} · ${files.sumOf { it.member.size } / 1024} KiB")
                            files.forEach { item ->
                                val details = if (item.waveform != null) "${item.details} · 16 kHz" else item.details
                                MetricLine(privacy.name(item.member.key, item.member.name), privacy.detail(item.problem ?: details))
                            }
                            workspace.preparationMillis?.takeIf { files.isNotEmpty() }?.let { MetricLine(stringResource("media_preparation"), "$it ms") }
                            workspace.attachmentProgress?.let { DetailNote(privacy.detail(it)) }
                        }
                    }
                    BoxWithConstraints(Modifier.fillMaxWidth()) {
                        if (display.tokens && display.hardware && maxWidth >= ChatLayout.detailGridWidth) {
                            Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(ChatSpacing.medium)) {
                                TokenCard(metrics, Modifier.weight(1f).fillMaxHeight())
                                DeviceCard(hardware, Modifier.weight(1f).fillMaxHeight())
                            }
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(ChatSpacing.medium)) {
                                if (display.tokens) TokenCard(metrics, Modifier.fillMaxWidth())
                                if (display.hardware) DeviceCard(hardware, Modifier.fillMaxWidth())
                            }
                        }
                    }
                    if (display.developer && display.timing) PerformanceCard(metrics)
                }
            }
        }
    }
}

@Composable
private fun ContextWindowCard(metrics: ChatTurnMetrics) {
    MiniView(Icons.Default.DataUsage, stringResource("chat_context_window"), Modifier.fillMaxWidth()) {
        val used = metrics.usage?.promptTokens?.takeIf { it >= 0 }
        val capacity = metrics.contextLimit?.takeIf { it > 0 }
        val figure = when {
            used != null && capacity != null -> stringResource("chat_context_token_ratio", used, capacity)
            capacity != null -> stringResource("chat_context_token_count", capacity)
            used != null -> stringResource("chat_context_token_count", used)
            else -> stringResource("chat_metric_unreported")
        }
        Text(figure, style = MaterialTheme.typography.headlineSmall.withTabularFigures())
        DetailNote(stringResource(when {
            used != null && capacity != null -> "chat_context_last_prompt"
            capacity != null -> "chat_context_capacity"
            used != null -> "chat_context_prompt_only"
            else -> "chat_context_pending"
        }))
        metrics.promptContextFraction?.let { progress ->
            LinearProgressIndicator(
                progress = { progress }, modifier = Modifier.fillMaxWidth().padding(top = ChatSpacing.tiny),
                trackColor = MaterialTheme.colorScheme.outlineVariant,
                color = if (progress >= 0.9f) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
            )
        }
        if (metrics.firstIncludedMessageId != null) DetailNote(stringResource("chat_context_trimmed"))
    }
}

@Composable
private fun TokenCard(metrics: ChatTurnMetrics, modifier: Modifier) {
    MiniView(Icons.Default.Token, stringResource("chat_metrics_tokens"), modifier) {
        MetricLine(stringResource("chat_metric_input"), metrics.usage?.promptTokens?.toString())
        MetricLine(stringResource("chat_metric_output"), metrics.usage?.completionTokens?.toString())
        MetricLine(stringResource("chat_metric_cached"), metrics.usage?.cachedTokens?.toString())
        if (metrics.outputLimitReached) DetailNote(stringResource("chat_metric_output_limit"))
    }
}

@Composable
private fun DeviceCard(hardware: ChatHardwareSample, modifier: Modifier) {
    MiniView(Icons.Default.Memory, stringResource("chat_metrics_device"), modifier) {
        if (hardware == ChatHardwareSample()) DetailNote(stringResource("chat_metrics_device_pending"))
        hardware.residentMemoryMiB?.let {
            MetricLine(stringResource("chat_metric_rss"), stringResource("chat_metric_mib", it))
        }
        hardware.proportionalMemoryMiB?.let {
            MetricLine(stringResource("chat_metric_pss"), stringResource("chat_metric_mib", it))
        }
        hardware.processCpuPercent?.let {
            MetricLine(stringResource("chat_metric_cpu"), "$it%")
        }
        hardware.batteryPercent?.let {
            MetricLine(stringResource("chat_metric_battery"), "$it%")
        }
        hardware.thermalStatus?.let { MetricLine(stringResource("chat_metric_thermal"), it) }
    }
}

@Composable
private fun PerformanceCard(metrics: ChatTurnMetrics) {
    MiniView(Icons.Default.Speed, stringResource("chat_metrics_performance"), Modifier.fillMaxWidth()) {
        MetricLine(stringResource("chat_metric_first_text"), metrics.firstTextMillis?.let { stringResource("chat_metric_ms", it) })
        MetricLine(stringResource("chat_metric_request"), metrics.elapsedMillis?.let { stringResource("chat_metric_ms", it) })
        metrics.usage?.inferenceSeconds?.takeIf { it.isFinite() && it >= 0 }?.let {
            MetricLine(stringResource("chat_metric_inference"), stringResource("chat_metric_ms", (it * 1_000).roundToLong()))
        }
        metrics.usage?.tokensPerSecond?.takeIf { it.isFinite() && it >= 0 }?.let {
            val rate = (it * 10).roundToLong() / 10.0
            MetricLine(stringResource("chat_metric_throughput"), stringResource("chat_metric_tokens_per_second", rate.toString()))
        }
    }
}

@Composable
private fun MiniView(icon: ImageVector, title: String, modifier: Modifier, body: @Composable ColumnScope.() -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier, shape = MaterialTheme.shapes.large, color = colors.chatIncoming,
        contentColor = colors.onSurface, border = BorderStroke(ChatSpacing.hairline, colors.chatOutline)
    ) {
        Column(Modifier.padding(ChatSpacing.large), verticalArrangement = Arrangement.spacedBy(ChatSpacing.small)) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(ChatSpacing.small),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(icon, contentDescription = null, Modifier.size(ChatLayout.iconSize), tint = colors.onSurfaceVariant)
                Text(title, style = MaterialTheme.typography.titleSmall)
            }
            body()
        }
    }
}

@Composable
private fun MetricLine(label: String, figure: String?) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(ChatSpacing.small)) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(figure ?: stringResource("chat_metric_unknown"), style = MaterialTheme.typography.labelMedium.withTabularFigures())
    }
}

@Composable
private fun DetailNote(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Suppress("DEPRECATION")
@Composable
private fun CopyChatSnapshot(
    providerId: String?, modelId: String?, metrics: ChatTurnMetrics, hardware: ChatHardwareSample,
    display: DeveloperDisplaySettings
) {
    val clipboard = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }
    AdaptiveActionButton(
        icon = if (copied) Icons.Default.Check else Icons.Default.ContentCopy,
        label = stringResource(if (copied) "chat_snapshot_copied" else "chat_action_copy"),
        tooltip = stringResource(if (copied) "chat_snapshot_copied" else "chat_copy_snapshot"),
        onClick = {
            val snapshot = diagnosticSnapshot(display, providerId, modelId, metrics, hardware)
            clipboard.setText(AnnotatedString(snapshot.toString()))
            copied = true
        }
    )
}

internal fun diagnosticSnapshot(
    display: DeveloperDisplaySettings,
    providerId: String?,
    modelId: String?,
    metrics: ChatTurnMetrics,
    hardware: ChatHardwareSample
) = buildJsonObject {
    if (!display.developer || !display.export) return@buildJsonObject
    if (display.model && !display.privacy.enabled) {
        put("provider", providerId)
        put("model", modelId)
    }
    if (display.context) {
        put("context_limit", metrics.contextLimit)
        put("history_trimmed", metrics.firstIncludedMessageId != null)
    }
    if (display.tokens) {
        put("prompt_tokens", metrics.usage?.promptTokens)
        put("completion_tokens", metrics.usage?.completionTokens)
        put("cached_tokens", metrics.usage?.cachedTokens)
        put("output_limit_reached", metrics.outputLimitReached)
    }
    if (display.timing) {
        put("first_text_ms", metrics.firstTextMillis)
        put("request_ms", metrics.elapsedMillis)
        put("inference_seconds", metrics.usage?.inferenceSeconds?.takeIf { it.isFinite() })
        put("tokens_per_second", metrics.usage?.tokensPerSecond?.takeIf { it.isFinite() })
    }
    if (display.hardware) {
        put("process_rss_mib", hardware.residentMemoryMiB)
        put("process_pss_mib", hardware.proportionalMemoryMiB)
        put("process_cpu_percent", hardware.processCpuPercent)
        put("battery_percent", hardware.batteryPercent)
        put("thermal_status", hardware.thermalStatus)
    }
}
