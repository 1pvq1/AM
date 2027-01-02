package com.example.androidmaiden.di

import com.example.androidmaiden.domain.models.*
import com.example.androidmaiden.platform.litert.*
import com.example.androidmaiden.data.repository.LocalModelProfiles
import androidx.room.*
import androidx.sqlite.driver.bundled.*
import kotlinx.coroutines.*
import com.example.androidmaiden.core.experimental.job.BackgroundJobManager
import com.example.androidmaiden.data.local.*
import com.example.androidmaiden.domain.service.*
import com.example.androidmaiden.data.repository.AppFilesRepository
import com.example.androidmaiden.platform.audio.*
import com.example.androidmaiden.platform.files.*
import com.example.androidmaiden.data.repository.FileIndexer
import com.example.androidmaiden.data.repository.FileClearRepository
import com.example.androidmaiden.data.repository.FileDiagnosticsRepository
import com.example.androidmaiden.data.repository.FileStorageCoordinator
import com.example.androidmaiden.data.repository.FileWorkspaceRepository
import com.example.androidmaiden.data.repository.FileOrganizationRepository
import com.example.androidmaiden.domain.model.PlatformCapabilities
import com.example.androidmaiden.platform.*
import com.example.androidmaiden.platform.job.*
import org.koin.android.ext.koin.androidContext
import org.koin.dsl.module

/**
 * Android-specific dependency injection module.
 */
val platformModule = module {
    single<MusicFolders> { AndroidMusicFolders(androidContext()) }
    single { com.example.androidmaiden.data.repository.AttachmentStore(androidContext().filesDir.resolve("chat-media").absolutePath, MobileAttachmentProcessor(androidContext())) }
    single<SttEngine> { AndroidSttEngine(androidContext()) }
    single<SpeechEngine> { AndroidSpeechEngine(androidContext()) }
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
        .addMigrations(AppDatabase.MIGRATION_2_3, AppDatabase.MIGRATION_5_6, todoMigration6To7, todoMigration7To8, chatMigration8To9, fileWorkspaceMigration9To10, fileDiagnosticsMigration10To11, fileOrganizationMigration11To12, com.example.androidmaiden.data.local.chatMigration12To13, com.example.androidmaiden.data.local.chatMigration13To14, com.example.androidmaiden.data.local.fileAppMigration14To15, com.example.androidmaiden.data.local.modelMigration15To16, com.example.androidmaiden.data.local.cleanMigration16To17, com.example.androidmaiden.data.local.cleanMigration17To18, com.example.androidmaiden.data.local.fileMigration18To19, com.example.androidmaiden.data.local.chatMigration19To20)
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
    single<FileSystemScanner> { AndroidFileSystemScanner(get()) }

    // 5. Provide the Android-specific FileProvider implementation
    single<FileProvider> { AndroidFileProvider() }
    single { AndroidFileStorage(androidContext(), get()) }
    single<FileStorage> { get<AndroidFileStorage>() }
    single<CleanupStorage> { get<AndroidFileStorage>() }
    single { FileClearRepository(get(), get(), get(), get(), privacy = get(), indexer = get()) }
    single { AppFilesRepository(get(), AndroidAppAttribution(androidContext(), get())) }
    single { FileDiagnosticsRepository(get(), get(), get()) }
    single { FileStorageCoordinator() }
    single { FileIndexer(get(), get(), get(), get()) }
    single { FileWorkspaceRepository(get(), get(), get(), get(), get(), get(), privacy = get()) }
    single { FileOrganizationRepository(get(), get(), get(), get(), privacy = get()) }

    // 6. Provide Local Model Scanner, Repository, and On-Device Inference Engine
    single<ModelScanner> { AndroidModelScanner(androidContext(), get<AppDatabase>().modelDao()) }
    single<com.example.androidmaiden.domain.repository.LocalModelRepository> { 
        DesktopLocalModelRepository(get(), get())
    }
    single {
        val app = androidContext()
        val storage = ModelStorage(app.filesDir.resolve("models"), AndroidModelVault(app), { dir ->
            DeviceFit(dir.usableSpace, app.memoryInfo().totalMem, dir.canWrite(), app.connection(),
                "Android · " + android.os.Build.SUPPORTED_ABIS.firstOrNull().orEmpty(), when (if (android.os.Build.VERSION.SDK_INT >= 31) android.os.Build.SOC_MODEL else null) {
                    "Google Tensor G5" -> ModelTarget.TensorG5
                    "Google Tensor G6" -> ModelTarget.TensorG6
                    else -> null
                }, host = ModelHost.Android)
        })
        ModelLibrary(get(), get<AppDatabase>().modelDao(), SharedModelStorage(app, storage), get(), get(), app::scheduleModels)
    }
    single { TierRouter(get(), get(), get(), 120000L, { androidContext().memoryInfo().availMem }) { get() } }
    single<ModelActions> { get<TierRouter>() }
    single {
        DesktopInferenceEngine(
            profileFor = { get<LocalModelProfiles>().snapshot(it.id) }, router = get(),
            openRuntime = LiteRtRuntimeFactory(androidContext().cacheDir.resolve("litert-lm"))::open
        )
    }
    single<OnDeviceInferenceEngine> { get<DesktopInferenceEngine>() }
    single<LocalInferenceControls> { get<DesktopInferenceEngine>() }
}
