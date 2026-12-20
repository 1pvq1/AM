package com.example.androidmaiden.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL

@Entity(tableName = "file_app_summary", primaryKeys = ["volume", "packageName"])
data class AppSummary(
    val volume: String, val packageName: String, val displayName: String, val category: String,
    val fileCount: Int, val bytes: Long, val scannedAt: Long
)

@Entity(tableName = "file_app_association", primaryKeys = ["volume", "packageName", "path"],
    indices = [Index("path")])
data class AppAssociation(val volume: String, val packageName: String, val path: String, val evidence: String)

@Entity(tableName = "file_app_scan_state")
data class AppScan(@PrimaryKey val volume: String, val scannedAt: Long, val partial: Boolean)

data class AppSource(val path: String, val packageName: String, val displayName: String, val evidence: String)

val fileAppMigration14To15 = object : Migration(14, 15) {
    override fun migrate(connection: SQLiteConnection) {
        connection.execSQL("""CREATE TABLE file_app_summary (
            volume TEXT NOT NULL, packageName TEXT NOT NULL, displayName TEXT NOT NULL,
            category TEXT NOT NULL, fileCount INTEGER NOT NULL, bytes INTEGER NOT NULL,
            scannedAt INTEGER NOT NULL, PRIMARY KEY(volume, packageName))""")
        connection.execSQL("""CREATE TABLE file_app_association (
            volume TEXT NOT NULL, packageName TEXT NOT NULL, path TEXT NOT NULL, evidence TEXT NOT NULL,
            PRIMARY KEY(volume, packageName, path))""")
        connection.execSQL("CREATE INDEX index_file_app_association_path ON file_app_association(path)")
        connection.execSQL("""CREATE TABLE file_app_scan_state (
            volume TEXT NOT NULL PRIMARY KEY, scannedAt INTEGER NOT NULL, partial INTEGER NOT NULL)""")
    }
}
