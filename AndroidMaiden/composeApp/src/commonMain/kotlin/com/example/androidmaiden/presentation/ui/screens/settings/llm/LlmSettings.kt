package com.example.androidmaiden.presentation.ui.screens.settings.llm

import com.example.androidmaiden.presentation.ui.screens.settings.SettingRow
import com.example.androidmaiden.presentation.ui.screens.settings.SettingTarget
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.runtime.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.saveable.rememberSaveable
import org.koin.compose.viewmodel.koinViewModel
import androidx.compose.material3.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import com.example.androidmaiden.presentation.ui.theme.core.*
import com.example.androidmaiden.platform.stringResource
import com.example.androidmaiden.presentation.ui.components.*
import com.example.androidmaiden.presentation.ui.screens.settings.llm.components.*
import org.jetbrains.compose.ui.tooling.preview.Preview

/**
 * Preview for the LLM settings Content.
 */
@Preview
@Composable
fun PreviewLlmSettingsContent() {
    LlmSettingsContent(
        apiKey = "preview-api-key",
        onApiKeyChange = {},
        localLlmAddress = "http://localhost:1234/v1",
        onLocalLlmAddressChange = {},
        onNavigateToAdvancedLlmSettings = {},
    )
}

@Preview
@Composable
fun PreviewSettingsGroup() {
    // Use dummy values for preview
    LlmSettingsContent(
        apiKey = "",
        onApiKeyChange = {},
        localLlmAddress = "",
        onLocalLlmAddressChange = {},
        onNavigateToAdvancedLlmSettings = {},
    )
}

/**
 * Stateless content for LLM settings group.
 */
@Composable
fun LlmSettingsContent(
    apiKey: String,
    onApiKeyChange: (String) -> Unit,
    localLlmAddress: String,
    onLocalLlmAddressChange: (String) -> Unit,
    onNavigateToAdvancedLlmSettings: () -> Unit,
    state: AdvancedLlmSettingsUiState = AdvancedLlmSettingsUiState(geminiApiKey = apiKey, localLlmAddress = localLlmAddress),
    checkProvider: (String) -> Unit = {},
    chooseModel: (String, String) -> Unit = { _, _ -> }
) {
    val id = state.provider
    var presets by rememberSaveable { mutableStateOf(false) }
    if (presets) {
        val viewModel = koinViewModel<LocalModelViewModel>()
        val local by viewModel.uiState.collectAsState()
        AlertDialog(onDismissRequest = { presets = false }, text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                PromptPresetLibrary(local.presets, viewModel::savePreset, viewModel::deletePreset)
                local.errorMessage?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        }, confirmButton = { TextButton({ presets = false }) { Text(catalogText("close")) } })
    }
    SettingsGroup(title = stringResource(id = "settings_llm_title")) {
        SettingRow(SettingTarget.MODEL) {
            Column(Modifier.padding(AppSpacing.large), verticalArrangement = Arrangement.spacedBy(AppSpacing.small)) {
                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                    itemVerticalAlignment = Alignment.CenterVertically) {
                    Text(state.source, style = MaterialTheme.typography.titleMedium)
                    Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.secondaryContainer) {
                        Text(if (state.device) state.deviceState.name else state.status(id),
                            Modifier.padding(horizontal = AppSpacing.small, vertical = AppSpacing.tiny),
                            style = MaterialTheme.typography.labelLarge.withTabularFigures())
                    }
                }
                if (state.device) Text(state.selected ?: "Choose a model in Advanced Settings")
                else ModelSelectionSetting(state, id, chooseModel)
            }
        }
        SettingRow(SettingTarget.API_KEY) {
            if (state.device) {
                TextButton(onNavigateToAdvancedLlmSettings, Modifier.padding(horizontal = AppSpacing.small)) {
                    Text("Manage provider keys in Advanced Settings")
                }
            } else Row(Modifier.fillMaxWidth().padding(end = AppSpacing.large), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { ApiKeySetting(apiKey, onApiKeyChange, optional = id == "local" || id == "custom") }
                if (id != "local") CheckAction(state, id) { checkProvider(id) }
            }
        }
        SettingRow(SettingTarget.ADDRESS) {
            Row(Modifier.fillMaxWidth().padding(end = AppSpacing.large), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { LocalLlmAddressSetting(localLlmAddress, onLocalLlmAddressChange) }
                CheckAction(state, "local") { checkProvider("local") }
            }
        }
        SettingRow(SettingTarget.PRESETS) {
            AboutSetting(icon = Icons.Default.Bookmarks, title = stringResource("llm_prompt_presets"), value = "",
                onClick = { presets = true })
        }
        SettingRow(SettingTarget.ADVANCED) {
            AboutSetting(
                icon = Icons.Default.Tune,
                title = stringResource(id = "settings_advanced_title"),
                value = "",
                onClick = onNavigateToAdvancedLlmSettings
            )
        }
    }
}
