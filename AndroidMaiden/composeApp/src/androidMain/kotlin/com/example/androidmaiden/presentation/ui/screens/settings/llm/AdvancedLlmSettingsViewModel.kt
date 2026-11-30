package com.example.androidmaiden.presentation.ui.screens.settings.llm

import androidx.compose.runtime.Composable
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.annotation.KoinExperimentalAPI

@OptIn(KoinExperimentalAPI::class)
@Composable
actual fun rememberAdvancedLlmSettingsViewModel(): AdvancedLlmSettingsViewModel = koinViewModel()

actual typealias AdvancedLlmSettingsViewModel = NetworkLlmSettingsViewModel
