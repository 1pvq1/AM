package com.example.androidmaiden.di

import com.example.androidmaiden.data.network.LlmServiceImpl
import com.example.androidmaiden.data.repository.*
import com.example.androidmaiden.data.util.DefaultHostResolver
import com.example.androidmaiden.domain.themematching.repository.*
import com.example.androidmaiden.data.themematching.repository.*
import com.example.androidmaiden.domain.hardware.repository.HardwareRepository
import com.example.androidmaiden.data.hardware.repository.HardwareRepositoryImpl
import com.example.androidmaiden.domain.service.*
import com.example.androidmaiden.core.experimental.time.*
import com.example.androidmaiden.domain.repository.TodoRepository
import com.example.androidmaiden.domain.usecase.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.Dispatchers
import org.koin.dsl.module
import kotlin.time.ExperimentalTime

/**
 * Dependency injection module for core application components.
 */
@OptIn(ExperimentalTime::class)
val sharedModule = module {
    // Core Utilities
    single<TimeProvider> { SystemTimeProvider() }

    // 1. Provide a long-lived scope for the Repository
    single { CoroutineScope(SupervisorJob() + Dispatchers.Default) }

    // 2. Provide the Repository
    single { FileRepository(get(), get(), get(), get()) }
    single { SettingsRepository(get()) }
    single { LocalModelProfiles(get(), get()) }
    single { ChatRepository(get(), get()) }
    single<TodoRepository> { TodoRepositoryImpl(get(), get()) }
    factory { GetTodosUseCase(get()) }
    single<FileClearRepository> {
        FileClearRepositoryImpl(get(), get(), get(), "/tmp/trash") // Trash dir should be platform-specific in a real app
    }
    single<ThemeMatchingRepository> { ThemeMatchingRepositoryImpl() }
    single<HardwareRepository> { HardwareRepositoryImpl() }

    // Services
    single<HostResolver> { DefaultHostResolver() }
    single<LlmService> { LlmServiceImpl(get(), get(), get(), getOrNull(), getOrNull()) }
}
