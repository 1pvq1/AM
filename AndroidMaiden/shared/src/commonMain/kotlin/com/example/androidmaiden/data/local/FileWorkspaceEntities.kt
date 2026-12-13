package com.example.androidmaiden.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "file_scan_volumes")
data class FileScanVolume(
    @PrimaryKey val path: String,
    val state: String,
    val finishedAt: Long?,
    val lastSuccessfulAt: Long?
)

@Entity(tableName = "file_scan_directories", indices = [Index("volume")])
data class FileScanDirectory(
    @PrimaryKey val path: String,
    val volume: String,
    val state: String,
    val lastSuccessfulAt: Long?,
    val lastAttemptAt: Long? = null,
    val reason: String? = null,
    val verifiedEntries: Int? = null
)

@Entity(tableName = "file_workspace")
data class FileWorkspaceSetting(@PrimaryKey val key: String, val value: String)

@Entity(tableName = "file_tray")
data class FileTrayEntry(
    @PrimaryKey val path: String,
    val name: String,
    val size: Long,
    val stamp: String,
    val addedAt: Long,
    val issue: String?,
    val stagingOperationId: String? = null
)

@Entity(tableName = "file_operations")
data class FileOperation(
    @PrimaryKey val id: String,
    val kind: String,
    val startedAt: Long,
    val ruleId: String? = null,
    val ruleName: String? = null
)

@Entity(
    tableName = "file_operation_items",
    indices = [Index("operationId")],
    foreignKeys = [
        ForeignKey(entity = FileOperation::class, parentColumns = ["id"], childColumns = ["operationId"], onDelete = ForeignKey.CASCADE)
    ]
)
data class FileOperationItem(
    @PrimaryKey val id: String,
    val operationId: String,
    val source: String,
    val destination: String?,
    val sourceStamp: String,
    val destinationStamp: String?,
    val overwrittenStamp: String?,
    val backupStamp: String?,
    val state: String,
    val issue: String?,
    val sourceTags: String,
    val previousDestinationTags: String,
    val appliedTags: String
)

data class FileOperationHistory(
    @androidx.room.Embedded val operation: FileOperation,
    @androidx.room.Relation(parentColumn = "id", entityColumn = "operationId") val items: List<FileOperationItem>
)
