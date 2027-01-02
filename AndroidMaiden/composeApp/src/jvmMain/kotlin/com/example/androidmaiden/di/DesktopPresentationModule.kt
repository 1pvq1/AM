package com.example.androidmaiden.di

import com.example.androidmaiden.domain.service.LocalModelFilePicker
import com.example.androidmaiden.platform.litert.DesktopModelFilePicker
import com.example.androidmaiden.presentation.ui.screens.music.DesktopMusicPlayer
import com.example.androidmaiden.presentation.ui.screens.music.player.MusicPlayer
import org.koin.dsl.module

internal val desktopPresentationModule = module {
    factory<MusicPlayer> { DesktopMusicPlayer() }
    single<LocalModelFilePicker> { DesktopModelFilePicker() }
}
