package com.example.androidmaiden.presentation.ui.screens.settings.llm.sections

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import com.example.androidmaiden.presentation.ui.screens.settings.llm.*
import com.example.androidmaiden.presentation.ui.screens.settings.llm.components.ModelSelectionSetting
import com.example.androidmaiden.presentation.ui.views.*
import com.example.androidmaiden.presentation.ui.theme.core.AppSpacing

@Composable
internal fun OnlineModelsSection(
    state: AdvancedLlmSettingsUiState,
    gemini: (String) -> Unit,
    openai: (String) -> Unit,
    customUrl: (String) -> Unit,
    customKey: (String) -> Unit,
    check: (String) -> Unit,
    choose: (String, String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.medium)) {
        for (id in listOf("gemini", "openai", "custom")) key(id) {
            val name = when (id) {
                "gemini" -> "Google Gemini"
                "openai" -> "OpenAI"
                else -> "Custom Provider"
            }
            ExpandableLlmProviderItem(name, when (id) {
                "gemini" -> Icons.Default.Cloud
                "openai" -> Icons.Default.AutoAwesome
                else -> Icons.Default.Extension
            }, state.defaults[id] ?: when (id) {
                "gemini" -> "Google AI Studio"
                "openai" -> "OpenAI API"
                else -> "OpenAI-compatible HTTPS endpoint"
            }, state.status(id), state.checks[id].unsuccessful) {
                FieldGrid { field ->
                    Box(field) {
                        OnlineProviderFields(state.keyFor(id), when (id) {
                            "gemini" -> gemini
                            "openai" -> openai
                            else -> customKey
                        }, "API key", if (id == "custom") "Optional" else "Provider key")
                    }
                    if (id == "custom") OutlinedTextField(state.customProviderUrl, customUrl, field,
                        label = { Text("Base URL") }, singleLine = true)
                    ModelSelectionSetting(state, id, choose, field)
                    CheckAction(state, id) { check(id) }
                }
            }
        }
    }
}
