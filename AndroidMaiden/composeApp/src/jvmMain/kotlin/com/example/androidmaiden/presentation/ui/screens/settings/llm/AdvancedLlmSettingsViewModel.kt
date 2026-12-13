package com.example.androidmaiden.presentation.ui.screens.settings.llm

import androidx.compose.runtime.Composable
import org.koin.compose.viewmodel.koinViewModel

@Composable
actual fun rememberAdvancedLlmSettingsViewModel(): AdvancedLlmSettingsViewModel = koinViewModel()

actual typealias AdvancedLlmSettingsViewModel = NetworkLlmSettingsViewModel
