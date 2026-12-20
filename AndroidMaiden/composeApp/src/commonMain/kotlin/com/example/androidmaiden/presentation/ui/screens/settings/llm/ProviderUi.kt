package com.example.androidmaiden.presentation.ui.screens.settings.llm

import com.example.androidmaiden.domain.service.ConnectionCheckResult.FailureKind
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import com.example.androidmaiden.presentation.ui.theme.core.*

internal fun AdvancedLlmSettingsUiState.keyFor(id: String) = when (id) {
    "gemini" -> geminiApiKey
    "openai" -> openaiApiKey
    "custom" -> customProviderApiKey
    "local" -> localApiKey
    else -> ""
}

enum class DeviceReadiness { Scanning, Unselected, Unavailable, Available, Loading, Ready, Busy, Error }

internal val LocalModelUiState.readiness get() = when {
    isScanning -> DeviceReadiness.Scanning
    runtimeCommand == RuntimeCommand.LOAD -> DeviceReadiness.Loading
    runtimeBusy -> DeviceReadiness.Busy
    runtimeError != null || errorMessage != null -> DeviceReadiness.Error
    activeModel == null -> DeviceReadiness.Unselected
    !activeModel.isAvailable -> DeviceReadiness.Unavailable
    selectedLoaded -> DeviceReadiness.Ready
    else -> DeviceReadiness.Available
}

internal enum class ModelSource { Device, Lan, Cloud }
internal val AdvancedLlmSettingsUiState.mode get() = when (provider) {
    "on_device", "local_file" -> ModelSource.Device
    "local" -> ModelSource.Lan
    else -> ModelSource.Cloud
}
internal val AdvancedLlmSettingsUiState.device get() = mode == ModelSource.Device
internal val AdvancedLlmSettingsUiState.currentModel get() =
    if (device) selected else defaults[provider]?.takeIf { it.isNotBlank() } ?: selected

internal val AdvancedLlmSettingsUiState.source get() = when {
    device -> "On-device"
    provider == "local" -> "LAN service"
    else -> "Cloud API · " + when (provider) {
        "gemini" -> "Gemini"
        "openai" -> "OpenAI"
        else -> "Custom"
    }
}
internal fun AdvancedLlmSettingsUiState.status(id: String): String {
    val lan = id == "local"
    val result = if (lan) probe(NetworkProbe.LOCAL) else checks[id] ?: ProbeState.Idle
    return when (result) {
        ProbeState.Checking -> "Checking…"
        is ProbeState.Failed -> if (result.reason == FailureKind.INVALID_URL) "Invalid URL" else "Unreachable"
        is ProbeState.Http -> when {
            result.code == 401 -> "Invalid key"
            result.code == 403 -> "Access denied"
            !result.success -> "HTTP ${result.code}"
            else -> "Online · ${result.millis} ms"
        }
        ProbeState.Idle -> when {
            lan && localLlmAddress.isNotBlank() -> "Configured · untested"
            id == "custom" && customProviderUrl.isNotBlank() -> "Configured"
            keyFor(id).isNotBlank() && !lan && id != "custom" -> "Key configured"
            else -> "Not set"
        }
    }
}

@Composable
internal fun FieldGrid(content: @Composable (Modifier) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val gap = AppSpacing.medium
        val pixels = constraints.maxWidth
        val field = Modifier.width(with(LocalDensity.current) {
            if (maxWidth.value / fontScale >= 520) ((pixels - gap.roundToPx()) / 2).toDp() else maxWidth
        })
        FlowRow(horizontalArrangement = Arrangement.spacedBy(gap), verticalArrangement = Arrangement.spacedBy(gap)) { content(field) }
    }
}

@Composable
internal fun CheckAction(state: AdvancedLlmSettingsUiState, id: String, check: () -> Unit) {
    val label = state.status(id)
    val checking = (if (id == "local") state.probe(NetworkProbe.LOCAL) else state.checks[id]) == ProbeState.Checking
    val ready = when (id) {
        "local" -> state.localLlmAddress.isNotBlank()
        "custom" -> state.customProviderUrl.isNotBlank()
        else -> state.keyFor(id).isNotBlank()
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        TextButton(check, enabled = ready && !checking) { Text("Test") }
        Text(label, style = MaterialTheme.typography.labelSmall.withTabularFigures())
    }
}
