package com.example.androidmaiden.di

import com.example.androidmaiden.domain.service.LocalModelFilePicker
import com.example.androidmaiden.platform.litert.DesktopModelFilePicker
import org.koin.dsl.module

internal val desktopPresentationModule = module {
    single<LocalModelFilePicker> { DesktopModelFilePicker() }
}
