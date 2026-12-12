package com.example.androidmaiden.data.local

import androidx.room.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL

val fileDiagnosticsMigration10To11 = object : Migration(10, 11) {
    override fun migrate(connection: SQLiteConnection) {
        connection.execSQL("ALTER TABLE file_scan_directories ADD COLUMN lastAttemptAt INTEGER")
        connection.execSQL("ALTER TABLE file_scan_directories ADD COLUMN reason TEXT")
        connection.execSQL("ALTER TABLE file_scan_directories ADD COLUMN verifiedEntries INTEGER")
        connection.execSQL("CREATE TABLE file_scan_runs (id TEXT NOT NULL PRIMARY KEY, scope TEXT NOT NULL, recursive INTEGER NOT NULL, startedAt INTEGER NOT NULL, finishedAt INTEGER, state TEXT NOT NULL)")
        connection.execSQL("CREATE TABLE cleanup_rules (id TEXT NOT NULL PRIMARY KEY, kind TEXT NOT NULL, value TEXT NOT NULL, volume TEXT)")
        connection.execSQL("CREATE TABLE cleanup_fingerprints (volume TEXT NOT NULL, path TEXT NOT NULL, stamp TEXT NOT NULL, sha256 TEXT NOT NULL, PRIMARY KEY(volume, path))")
        connection.execSQL("""
            CREATE TABLE file_recycle_bin (
                id TEXT NOT NULL PRIMARY KEY, volume TEXT NOT NULL, path TEXT NOT NULL, name TEXT NOT NULL,
                bytes INTEGER NOT NULL, directory INTEGER NOT NULL, createdAt INTEGER NOT NULL, state TEXT NOT NULL,
                reason TEXT NOT NULL, issue TEXT, sourceStamp TEXT NOT NULL, payloadSha256 TEXT,
                restoreStamp TEXT, tagIds TEXT NOT NULL, journalItemId TEXT NOT NULL, appPackage TEXT
            )
        """.trimIndent())
    }
}
