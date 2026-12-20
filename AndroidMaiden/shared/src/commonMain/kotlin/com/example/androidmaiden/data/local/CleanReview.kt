package com.example.androidmaiden.data.local

import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL

@Entity
data class CleanReview(
    @PrimaryKey val scope: String,
    val generation: String,
    val finishedAt: Long,
    val status: String,
    val issues: Int,
    val downloadDays: Int,
    val duplicates: Boolean,
    val volumes: String
)

@Entity(indices = [Index("generation", "reason", "bytes")])
data class CleanRow(
    @PrimaryKey val path: String,
    val generation: String,
    val volume: String,
    val reason: String,
    val name: String,
    val bytes: Long,
    val modified: Long,
    val directory: Boolean,
    val tagged: Boolean,
    val stamp: String?,
    val objectKey: String?,
    val ownedCache: Boolean,
    val managed: Boolean,
    val protection: String?,
    val keeper: String?,
    val keeperStamp: String?,
    val keeperVolume: String?,
    val sha256: String?,
    val packageId: String?,
    val label: String?,
    val evidence: String?,
    val installed: Boolean?,
    val cached: Boolean
)

data class CleanTotal(val reason: String, val count: Int, val bytes: Long)

val cleanMigration16To17 = object : Migration(16, 17) {
    override fun migrate(connection: SQLiteConnection) {
        connection.execSQL("""CREATE TABLE IF NOT EXISTS CleanReview (
            scope TEXT NOT NULL PRIMARY KEY,
            generation TEXT NOT NULL,
            finishedAt INTEGER NOT NULL,
            status TEXT NOT NULL,
            issues INTEGER NOT NULL,
            downloadDays INTEGER NOT NULL,
            duplicates INTEGER NOT NULL,
            volumes TEXT NOT NULL)""")
        connection.execSQL("""CREATE TABLE IF NOT EXISTS CleanRow (
            path TEXT NOT NULL PRIMARY KEY,
            generation TEXT NOT NULL,
            volume TEXT NOT NULL,
            reason TEXT NOT NULL,
            name TEXT NOT NULL,
            bytes INTEGER NOT NULL,
            modified INTEGER NOT NULL,
            directory INTEGER NOT NULL,
            tagged INTEGER NOT NULL,
            stamp TEXT,
            objectKey TEXT,
            ownedCache INTEGER NOT NULL,
            managed INTEGER NOT NULL,
            protection TEXT,
            keeper TEXT,
            sha256 TEXT,
            packageId TEXT,
            label TEXT,
            evidence TEXT,
            installed INTEGER,
            cached INTEGER NOT NULL)""")
        connection.execSQL("CREATE INDEX IF NOT EXISTS index_CleanRow_generation_reason_bytes ON CleanRow(generation, reason, bytes)")
    }
}

/** Some development builds already wrote the two optional keeper columns at version 17. */
val cleanMigration17To18 = object : Migration(17, 18) {
    override fun migrate(connection: SQLiteConnection) {
        val columns = mutableSetOf<String>()
        val info = connection.prepare("PRAGMA table_info(CleanRow)")
        try {
            while (info.step()) columns.add(info.getText(1))
        } finally {
            info.close()
        }
        if ("keeperStamp" !in columns) connection.execSQL("ALTER TABLE CleanRow ADD COLUMN keeperStamp TEXT")
        if ("keeperVolume" !in columns) connection.execSQL("ALTER TABLE CleanRow ADD COLUMN keeperVolume TEXT")
        // Keep older results visible, but require a fresh verification before recycling.
        connection.execSQL("""UPDATE CleanRow SET cached = 1
            WHERE reason = 'Duplicate' AND (keeperStamp IS NULL OR keeperVolume IS NULL)""")
    }
}
