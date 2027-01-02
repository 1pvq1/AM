package com.example.androidmaiden.di

import android.content.ComponentName
import com.example.androidmaiden.MainActivity
import com.example.androidmaiden.presentation.ui.screens.music.AndroidMusicPlayer
import com.example.androidmaiden.presentation.ui.screens.music.player.MusicPlayer
import com.example.androidmaiden.worker.TodoNotificationWorker
import org.koin.android.ext.koin.androidContext
import org.koin.core.qualifier.named
import org.koin.dsl.module

internal val androidPresentationModule = module {
    factory<MusicPlayer> { AndroidMusicPlayer(androidContext()) }
    single(named(TodoNotificationWorker.DESTINATION)) { ComponentName(androidContext(), MainActivity::class.java) }
}
