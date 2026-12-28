package com.example.androidmaiden.di

import com.example.androidmaiden.platform.IosSttEngine
import com.example.androidmaiden.domain.service.SttEngine
import com.example.androidmaiden.platform.IosSpeechEngine
import com.example.androidmaiden.domain.service.SpeechEngine
import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.example.androidmaiden.data.local.AppDatabase
import com.example.androidmaiden.data.local.chatMigration8To9
import com.example.androidmaiden.data.local.fileWorkspaceMigration9To10
import com.example.androidmaiden.data.local.fileDiagnosticsMigration10To11
import com.example.androidmaiden.data.local.fileOrganizationMigration11To12
import com.example.androidmaiden.data.local.todoMigration6To7
import com.example.androidmaiden.data.local.todoMigration7To8
import com.example.androidmaiden.platform.createDataStore
import com.example.androidmaiden.platform.documentsDirectory
import org.koin.dsl.module

val platformModule = module {
    single<com.example.androidmaiden.domain.service.MusicFolders> { com.example.androidmaiden.platform.IosMusicFolders() }
    single { com.example.androidmaiden.data.repository.AttachmentStore(com.example.androidmaiden.platform.documentsDirectory() + "/chat-media", com.example.androidmaiden.platform.MobileAttachmentProcessor()) }
    single<SttEngine> { IosSttEngine() }
    single<SpeechEngine> { IosSpeechEngine() }
    single { createDataStore() }
    single {
        Room.databaseBuilder<AppDatabase>(name = "${documentsDirectory()}/app_database.db")
            .addMigrations(AppDatabase.MIGRATION_2_3, AppDatabase.MIGRATION_5_6, todoMigration6To7, todoMigration7To8, chatMigration8To9, fileWorkspaceMigration9To10, fileDiagnosticsMigration10To11, fileOrganizationMigration11To12, com.example.androidmaiden.data.local.chatMigration12To13, com.example.androidmaiden.data.local.chatMigration13To14, com.example.androidmaiden.data.local.fileAppMigration14To15, com.example.androidmaiden.data.local.modelMigration15To16, com.example.androidmaiden.data.local.cleanMigration16To17, com.example.androidmaiden.data.local.cleanMigration17To18, com.example.androidmaiden.data.local.fileMigration18To19, com.example.androidmaiden.data.local.chatMigration19To20)
            .setDriver(BundledSQLiteDriver())
            .build()
    }
    single { com.example.androidmaiden.data.repository.AppFilesRepository(get<AppDatabase>().fileMetadataDao()) }
    single { get<AppDatabase>().chatDao() }
    single { get<AppDatabase>().todoDao() }
}
