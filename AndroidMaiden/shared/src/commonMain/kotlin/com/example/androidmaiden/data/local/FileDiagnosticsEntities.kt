package com.example.androidmaiden.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "file_scan_runs")
data class FileScanRun(
    @PrimaryKey val id: String,
    val scope: String,
    val recursive: Boolean,
    val startedAt: Long,
    val finishedAt: Long?,
    val state: String
)

@Entity(tableName = "cleanup_rules")
data class CleanupRule(
    @PrimaryKey val id: String,
    val kind: String,
    val value: String,
    val volume: String?
)

@Entity(tableName = "cleanup_fingerprints", primaryKeys = ["volume", "path"])
data class CleanupFingerprint(val volume: String, val path: String, val stamp: String, val sha256: String)

@Entity(tableName = "file_recycle_bin")
data class RecycleEntry(
    @PrimaryKey val id: String,
    val volume: String,
    val path: String,
    val name: String,
    val bytes: Long,
    val directory: Boolean,
    val createdAt: Long,
    val state: String,
    val reason: String,
    val issue: String?,
    val sourceStamp: String,
    val payloadSha256: String?,
    val restoreStamp: String?,
    val tagIds: String,
    val journalItemId: String,
    val appPackage: String? = null
)

data class FolderIndexEntry(
    val path: String,
    val name: String,
    val isDirectory: Boolean,
    val size: Long,
    val lastModified: Long,
    val tagged: Boolean
)

data class FolderIndex(
    val entries: List<FolderIndexEntry>,
    val directories: List<FileScanDirectory>
)
