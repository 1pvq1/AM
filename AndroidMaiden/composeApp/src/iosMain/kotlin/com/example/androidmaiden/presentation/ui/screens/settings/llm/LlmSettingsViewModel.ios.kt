package com.example.androidmaiden.presentation.ui.screens.settings.llm

import androidx.compose.runtime.Composable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.androidmaiden.data.network.validateApiKey
import com.example.androidmaiden.data.repository.SettingsRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.koin.compose.viewmodel.koinViewModel

@Composable
actual fun rememberLlmSettingsViewModel(): LlmSettingsViewModel = koinViewModel()

actual class LlmSettingsViewModel(private val settingsRepository: SettingsRepository) : ViewModel() {
    private val state = MutableStateFlow(LlmSettingsUiState())
    actual val uiState = state.asStateFlow()

    init {
        viewModelScope.launch {
            val key = settingsRepository.geminiApiKey.first()
            state.update { it.copy(apiKey = key) }
        }
    }

    actual fun onApiKeyChange(apiKey: String) {
        state.update { it.copy(apiKey = apiKey, apiKeyValidated = false) }
    }

    actual fun validateApiKey() {
        val key = state.value.apiKey
        viewModelScope.launch {
            state.update { it.copy(isLoading = true, error = null, apiKeyValidated = false) }
            val valid = validateApiKey(key)
            if (valid) settingsRepository.saveGeminiApiKey(key)
            state.update {
                it.copy(
                    isLoading = false,
                    apiKeyValidated = valid,
                    error = if (valid) null else "Could not validate the Gemini API key."
                )
            }
        }
    }
}
