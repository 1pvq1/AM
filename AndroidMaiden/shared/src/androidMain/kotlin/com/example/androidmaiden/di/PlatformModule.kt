package com.example.androidmaiden.di

import androidx.room.*
import androidx.sqlite.driver.bundled.*
import kotlinx.coroutines.*
import com.example.androidmaiden.core.experimental.job.BackgroundJobManager
import com.example.androidmaiden.data.local.*
import com.example.androidmaiden.domain.service.*
import com.example.androidmaiden.domain.model.PlatformCapabilities
import com.example.androidmaiden.platform.*
import com.example.androidmaiden.platform.job.*
import org.koin.android.ext.koin.androidContext
import org.koin.dsl.module

/**
 * Android-specific dependency injection module.
 */
val platformModule = module {
    single { PlatformCapabilities(deviceFileManagement = true) }
    // 0. Provide DataStore
    single { createDataStore(androidContext()) }

    // Core Android Services
    single<BackgroundJobManager> { AndroidBackgroundJobManager(androidContext()) }
    single<TodoReminderScheduler> { AndroidTodoReminderScheduler(androidContext()) }
    single { TodoReminderReconciler(get(), get(), get()) }

    // 1. Database Builder (Android-specific)
    single {
        val dbFile = androidContext().getDatabasePath("app_database.db")
        Room.databaseBuilder<AppDatabase>(
            context = androidContext(),
            name = dbFile.absolutePath
        )
        .addMigrations(AppDatabase.MIGRATION_2_3, AppDatabase.MIGRATION_5_6, todoMigration6To7, todoMigration7To8, chatMigration8To9)
        /* Require explicit upgrades so a missing migration cannot clear the database. */
        .setDriver(BundledSQLiteDriver())
        .setQueryCoroutineContext(Dispatchers.IO)
        .build()
    }

    // 2. Provide the DAO from the Database
    single { get<AppDatabase>().fileMetadataDao() }
    single { get<AppDatabase>().chatDao() }
    single { get<AppDatabase>().todoDao() }

    // 3. Provide the Android-specific HostResolver
    single<HostResolver> { AndroidHostResolver() }

    // 4. Provide the Android-specific Scanner implementation
    single<FileSystemScanner> { AndroidFileSystemScanner(get(), get()) }

    // 5. Provide the Android-specific FileProvider implementation
    single<FileProvider> { AndroidFileProvider() }

    // 6. Provide Local Model Scanner, Repository, and On-Device Inference Engine
    single<ModelScanner> { AndroidModelScanner(androidContext()) }
    single<com.example.androidmaiden.domain.repository.LocalModelRepository> { 
        com.example.androidmaiden.data.repository.LocalModelRepositoryImpl(get(), get()) 
    }
    single<OnDeviceInferenceEngine> { MediaPipeInferenceEngine(androidContext()) }
}
