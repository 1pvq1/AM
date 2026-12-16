package com.example.androidmaiden.di

import androidx.room.*
import androidx.sqlite.driver.bundled.*
import com.example.androidmaiden.core.experimental.job.*
import com.example.androidmaiden.data.local.*
import com.example.androidmaiden.data.repository.*
import com.example.androidmaiden.domain.repository.*
import com.example.androidmaiden.domain.model.*
import com.example.androidmaiden.domain.usbtransfer.*
import com.example.androidmaiden.domain.hardware.repository.*
import com.example.androidmaiden.domain.service.*
import com.example.androidmaiden.platform.*
import com.example.androidmaiden.platform.job.*
import com.example.androidmaiden.platform.hardware.*
import com.example.androidmaiden.platform.litert.*
import com.example.androidmaiden.platform.usbtransfer.*
import kotlinx.coroutines.*
import org.koin.dsl.*
import kotlin.io.path.*

/** Desktop-specific dependency injection module. */
val platformModule = module {
    single<SpeechEngine> { DesktopSpeechEngine() }
    single { AttachmentStore(desktopDataDirectory.resolve("media").path, DesktopAttachmentProcessor()) }
    single<SttEngine> { DesktopSttEngine() }
    single { createDataStore() }
    val usbTransferAvailable = supportsMacUsbTransfer()
    single { PlatformCapabilities(usbFileTransfer = usbTransferAvailable) }
    if (usbTransferAvailable) single<UsbTransferGateway> {
        val runner = ProcessAdbCommandRunner()
        MacUsbTransferGateway(AdbTransferTransport(AdbExecutable(get(), runner), runner))
    }

    // Desktop Services
    single<BackgroundJobManager> { DesktopBackgroundJobManager() }

    single {
        val databasePath = desktopDataDirectory.toPath()
            .createDirectories().resolve("app_database.db")
        Room.databaseBuilder<AppDatabase>(name = databasePath.toString())
            .addMigrations(AppDatabase.MIGRATION_2_3, AppDatabase.MIGRATION_5_6, todoMigration6To7, todoMigration7To8, chatMigration8To9, fileWorkspaceMigration9To10, fileDiagnosticsMigration10To11, fileOrganizationMigration11To12, com.example.androidmaiden.data.local.chatMigration12To13, com.example.androidmaiden.data.local.chatMigration13To14)
            .setDriver(BundledSQLiteDriver())
            .setQueryCoroutineContext(Dispatchers.IO)
            .build()
    }
    single { get<AppDatabase>().fileMetadataDao() }
    single { get<AppDatabase>().chatDao() }
    single { get<AppDatabase>().todoDao() }

    single {
        val counters = MacResourceCounters()
        JvmResourceMonitor(get(), counters.logicalProcessors, counters::read)
    }
    single<DesktopResourceMonitor> { get<JvmResourceMonitor>() }

    single<ModelScanner> { DesktopModelScanner() }
    single<LocalModelRepository> { DesktopLocalModelRepository(get(), get()) }
    single {
        val cache = Path(System.getProperty("user.home"), "Library/Caches/com.example.androidmaiden/litert-lm")
        DesktopInferenceEngine(
            profileFor = { model -> get<LocalModelProfiles>().snapshot(model.id) },
            monitor = get<JvmResourceMonitor>(),
            openRuntime = LiteRtRuntimeFactory(cache)::open
        )
    }
    single<OnDeviceInferenceEngine> { get<DesktopInferenceEngine>() }
    single<LocalInferenceControls> { get<DesktopInferenceEngine>() }
}
