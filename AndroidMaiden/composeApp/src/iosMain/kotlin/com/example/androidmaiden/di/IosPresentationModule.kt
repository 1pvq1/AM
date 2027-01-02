package com.example.androidmaiden.di

import com.example.androidmaiden.presentation.ui.screens.music.IosMusicPlayer
import com.example.androidmaiden.presentation.ui.screens.music.player.MusicPlayer
import com.example.androidmaiden.presentation.ui.screens.settings.llm.LlmSettingsViewModel
import org.koin.dsl.module

internal val iosPresentationModule = module {
    factory<MusicPlayer> { IosMusicPlayer() }
    factory { LlmSettingsViewModel(get()) }
}
