package com.example.androidmaiden.presentation.ui.screens.settings.general

import com.example.androidmaiden.presentation.ui.screens.settings.SettingRow
import com.example.androidmaiden.presentation.ui.screens.settings.SettingTarget
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.platform.LocalDensity
import com.example.androidmaiden.domain.service.ConnectionCheckResult.FailureKind
import com.example.androidmaiden.presentation.ui.screens.settings.llm.NetworkProbe
import com.example.androidmaiden.presentation.ui.screens.settings.llm.ProbeState
import com.example.androidmaiden.presentation.ui.theme.core.AppSpacing
import com.example.androidmaiden.presentation.ui.theme.core.withTabularFigures
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.androidmaiden.platform.*
import com.example.androidmaiden.presentation.ui.screens.*
import com.example.androidmaiden.presentation.ui.components.*
import com.example.androidmaiden.presentation.ui.screens.settings.llm.AdvancedLlmSettingsUiState
import com.example.androidmaiden.presentation.ui.screens.settings.llm.AdvancedLlmSettingsViewModel
import com.example.androidmaiden.presentation.ui.screens.settings.llm.rememberAdvancedLlmSettingsViewModel
import org.jetbrains.compose.ui.tooling.preview.Preview

/**
 * Preview for the Network settings group.
 */
@Preview
@Composable
fun NetworkSettingsGroupPreview() {
    NetworkSettingsContent(
        uiState = AdvancedLlmSettingsUiState(),
        onUrlChange = {},
        checkConnection = {},
        checkLocalConnection = {}
    )
}

/**
 * A group of settings related to network connectivity.
 */
@Composable
fun NetworkSettingsGroup(
    viewModel: AdvancedLlmSettingsViewModel = rememberAdvancedLlmSettingsViewModel()
) {
    val uiState by viewModel.uiState.collectAsState()

    NetworkSettingsContent(
        uiState = uiState,
        onUrlChange = viewModel::onOnlineCheckUrlChange,
        checkConnection = viewModel::checkOnlineConnection,
        checkPreset = viewModel::checkPreset,
        checkLocalConnection = viewModel::checkLocalLlmConnection
    )
}

@Composable
fun NetworkSettingsContent(
    uiState: AdvancedLlmSettingsUiState,
    onUrlChange: (String) -> Unit,
    checkConnection: () -> Unit,
    checkLocalConnection: () -> Unit,
    checkPreset: (NetworkProbe?) -> Unit = {}
) {
    SettingsGroup(stringResource("settings_network_title")) {
        Column(Modifier.padding(horizontal = AppSpacing.medium), verticalArrangement = Arrangement.spacedBy(AppSpacing.medium)) {
            SettingRow(SettingTarget.TEST_ALL) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource("probe_services"), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    FilledTonalButton(onClick = { checkPreset(null) },
                        enabled = NetworkProbe.presets.none { uiState.probe(it) == ProbeState.Checking }) {
                        Text(stringResource("probe_all"))
                    }
                }
            }
            BoxWithConstraints {
                val count = when {
                    maxWidth.value / LocalDensity.current.fontScale < 288 -> 1
                    else -> 2
                }
                Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.small)) {
                    NetworkProbe.presets.chunked(count).forEach { group ->
                        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                            horizontalArrangement = Arrangement.spacedBy(AppSpacing.small)) {
                            group.forEach { target ->
                                Box(Modifier.weight(1f)) {
                                    SettingRow(when (target) {
                                        NetworkProbe.GOOGLE -> SettingTarget.GOOGLE
                                        NetworkProbe.HUGGING_FACE -> SettingTarget.HUGGING_FACE
                                        NetworkProbe.CIVITAI -> SettingTarget.CIVITAI
                                        NetworkProbe.GITHUB -> SettingTarget.GITHUB
                                        else -> error("Not a preset")
                                    }) {
                                        ServiceCard(target, uiState.probe(target)) { checkPreset(target) }
                                    }
                                }
                            }
                            repeat(count - group.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
            HorizontalDivider()
            SettingRow(SettingTarget.URL) {
                OutlinedTextField(
                    value = uiState.onlineCheckUrl, onValueChange = onUrlChange,
                    label = { Text(stringResource("settings_network_website_url_label")) },
                    textStyle = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Ltr),
                    singleLine = true, modifier = Modifier.fillMaxWidth()
                )
            }
            SettingRow(SettingTarget.ONLINE_CHECK) {
                EndpointCheck(stringResource("settings_network_check_connectivity_button"),
                    uiState.probe(NetworkProbe.CUSTOM), checkConnection)
            }
            HorizontalDivider()
            SettingRow(SettingTarget.LOCAL_CHECK) {
                Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.small)) {
                    Text(uiState.localLlmAddress, style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Ltr))
                    EndpointCheck(stringResource("settings_check_local_model"), uiState.probe(NetworkProbe.LOCAL), checkLocalConnection)
                }
            }
        }
    }
}

@Composable
private fun ServiceCard(target: NetworkProbe, state: ProbeState, test: () -> Unit) {
    Surface(onClick = test, enabled = state != ProbeState.Checking, shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface, border = BorderStroke(AppSpacing.hairline, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxSize()) {
        Column(Modifier.padding(AppSpacing.medium), verticalArrangement = Arrangement.spacedBy(AppSpacing.tiny)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.secondaryContainer) {
                    Text(when (target) {
                        NetworkProbe.GITHUB -> "GH"
                        NetworkProbe.HUGGING_FACE -> "HF"
                        else -> target.title.take(1)
                    }, Modifier.padding(horizontal = AppSpacing.small, vertical = AppSpacing.tiny),
                        style = MaterialTheme.typography.labelLarge)
                }
                Spacer(Modifier.weight(1f))
                if (state == ProbeState.Checking) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = AppSpacing.ringStroke)
                else Icon(Icons.Default.Refresh, stringResource("probe_retest"), Modifier.size(20.dp))
            }
            Text(target.title, style = MaterialTheme.typography.titleSmall)
            Text(target.host, style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Ltr), color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(AppSpacing.tiny))
            ProbeResult(state)
        }
    }
}

@Composable
private fun EndpointCheck(title: String, state: ProbeState, onCheck: () -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(AppSpacing.medium), itemVerticalAlignment = Alignment.CenterVertically) {
        OutlinedButton(onClick = onCheck, enabled = state != ProbeState.Checking) { Text(title) }
        if (state != ProbeState.Idle) ProbeResult(state)
    }
}

@Composable
internal fun ProbeResult(state: ProbeState) {
    val colors = MaterialTheme.colorScheme
    val background = when {
        state is ProbeState.Http && state.success -> colors.primaryContainer
        state is ProbeState.Failed || state is ProbeState.Http -> colors.errorContainer
        else -> colors.surfaceContainerHighest
    }
    val status = when (state) {
        ProbeState.Idle -> stringResource("probe_idle")
        ProbeState.Checking -> stringResource("probe_checking")
        is ProbeState.Http -> {
            val code = if (state.code == 200) "200 OK" else "HTTP ${state.code}"
            "\u2066$code · ${state.millis} ms\u2069"
        }
        is ProbeState.Failed -> stringResource("probe_failed") + " · \u2066${state.millis} ms\u2069"
    }
    val hint = when (state) {
        is ProbeState.Failed -> when (state.reason) {
            FailureKind.DNS -> "probe_dns"
            FailureKind.TLS -> "probe_tls"
            FailureKind.TIMEOUT -> "probe_timeout"
            FailureKind.INVALID_URL -> "probe_invalid"
            FailureKind.CLEARTEXT_BLOCKED -> "probe_https"
            FailureKind.CONNECTION_REFUSED -> "probe_refused"
            FailureKind.OTHER -> "probe_offline"
        }
        is ProbeState.Http -> when (state.code) {
            401, 403, 451 -> "probe_restricted"
            429 -> "probe_limited"
            in 500..599 -> "probe_server"
            in 200..299 -> null
            else -> "probe_address"
        }
        else -> null
    }
    Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.tiny)) {
        Surface(shape = MaterialTheme.shapes.medium, color = background) {
            Text(status, Modifier.padding(horizontal = AppSpacing.small, vertical = AppSpacing.tiny),
                style = MaterialTheme.typography.labelSmall.withTabularFigures())
        }
        if (hint != null) Text(stringResource(hint), style = MaterialTheme.typography.bodySmall)
    }
}
