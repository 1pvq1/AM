package com.example.androidmaiden.di

import org.koin.dsl.module
import com.example.androidmaiden.presentation.ui.screens.settings.llm.LlmSettingsViewModel

internal val iosPresentationModule = module {
    factory { LlmSettingsViewModel(get()) }
}
