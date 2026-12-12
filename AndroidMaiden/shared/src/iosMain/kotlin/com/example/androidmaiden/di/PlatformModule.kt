package com.example.androidmaiden.di

import com.example.androidmaiden.platform.IosSpeechEngine
import com.example.androidmaiden.domain.service.SpeechEngine
import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.example.androidmaiden.data.local.AppDatabase
import com.example.androidmaiden.data.local.chatMigration8To9
import com.example.androidmaiden.data.local.fileWorkspaceMigration9To10
import com.example.androidmaiden.data.local.fileDiagnosticsMigration10To11
import com.example.androidmaiden.data.local.todoMigration6To7
import com.example.androidmaiden.data.local.todoMigration7To8
import com.example.androidmaiden.platform.createDataStore
import com.example.androidmaiden.platform.documentsDirectory
import org.koin.dsl.module

val platformModule = module {
    single<SpeechEngine> { IosSpeechEngine() }
    single { createDataStore() }
    single {
        Room.databaseBuilder<AppDatabase>(name = "${documentsDirectory()}/app_database.db")
            .addMigrations(AppDatabase.MIGRATION_2_3, AppDatabase.MIGRATION_5_6, todoMigration6To7, todoMigration7To8, chatMigration8To9, fileWorkspaceMigration9To10, fileDiagnosticsMigration10To11)
            .setDriver(BundledSQLiteDriver())
            .build()
    }
    single { get<AppDatabase>().chatDao() }
    single { get<AppDatabase>().todoDao() }
}
