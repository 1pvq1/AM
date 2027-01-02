package com.example.androidmaiden.di

import com.example.androidmaiden.domain.character.CharacterActionCatalog
import com.example.androidmaiden.domain.model.PlatformCapabilities
import com.example.androidmaiden.domain.service.UnsupportedTodoReminderScheduler
import com.example.androidmaiden.presentation.ui.components.NavigationViewModel
import com.example.androidmaiden.presentation.ui.features.character.BundledCharacterActionCatalog
import com.example.androidmaiden.presentation.ui.screens.fileSystem.FileClearViewModel
import com.example.androidmaiden.presentation.ui.screens.fileSystem.FileOrganizeViewModel
import com.example.androidmaiden.presentation.ui.screens.fileSystem.FileScannerViewModel
import com.example.androidmaiden.presentation.ui.screens.fileSystem.PersistentFileViewModel
import com.example.androidmaiden.presentation.ui.screens.hardware.HardwareViewModel
import com.example.androidmaiden.presentation.ui.screens.interaction.CharacterInteractionViewModel
import com.example.androidmaiden.presentation.ui.screens.music.lyrics.LocalLyricSync
import com.example.androidmaiden.presentation.ui.screens.music.player.MusicPlayer
import com.example.androidmaiden.presentation.ui.screens.music.MusicViewModel
import com.example.androidmaiden.presentation.ui.screens.settings.SettingsViewModel
import com.example.androidmaiden.presentation.ui.screens.settings.llm.AdvancedLlmSettingsViewModel
import com.example.androidmaiden.presentation.ui.screens.settings.llm.LocalModelViewModel
import com.example.androidmaiden.presentation.ui.screens.themeMatching.ThemeMatchingViewModel
import com.example.androidmaiden.presentation.ui.screens.todo.TodoViewModel
import com.example.androidmaiden.presentation.ui.screens.usbtransfer.UsbTransferViewModel
import org.koin.dsl.module

/** Dependency injection bindings for presentation ViewModels. */
internal val presentationModule = module {
    single<CharacterActionCatalog> { BundledCharacterActionCatalog() }
    factory { PersistentFileViewModel(get(), get()) }
    // Process lifetime. Never attach this instance to a navigation destination's ViewModelStore.
    single { com.example.androidmaiden.presentation.ui.assistant.AssistantViewModel(get(), get(), get(), getOrNull(), get()) }
    single {
        val files = get<com.example.androidmaiden.data.repository.AttachmentStore>()
        MusicViewModel(get(), get(), files.companionFiles, LocalLyricSync(get(), get(), files, getOrNull())) {
            get<MusicPlayer>()
        }
    }
    factory { UsbTransferViewModel(get()) }
    factory { NavigationViewModel(getOrNull<PlatformCapabilities>() ?: PlatformCapabilities(), get()) }
    factory { FileScannerViewModel(get(), get(), getOrNull(), getOrNull()) }
    factory { FileOrganizeViewModel(get()) }
    factory { FileClearViewModel(get()) }
    factory { TodoViewModel(get(), get(), get(), getOrNull() ?: UnsupportedTodoReminderScheduler) }
    factory { CharacterInteractionViewModel(get(), get(), get(), get(), getOrNull(), getOrNull(), get(), get(), get(), get(), getOrNull()) }
    factory { AdvancedLlmSettingsViewModel(get(), get(), get()) }
    factory { LocalModelViewModel(getOrNull(), getOrNull(), getOrNull(), get(), getOrNull(), getOrNull()) }
    factory { ThemeMatchingViewModel(get(), get()) }
    factory { HardwareViewModel(get(), getOrNull(), getOrNull(), get(), getOrNull()) }
    single { SettingsViewModel(get(), get(), getOrNull() ?: UnsupportedTodoReminderScheduler, get()) }
}
