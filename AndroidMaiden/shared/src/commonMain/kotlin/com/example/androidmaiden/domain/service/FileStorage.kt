package com.example.androidmaiden.domain.service

import com.example.androidmaiden.domain.model.FileItem
import com.example.androidmaiden.domain.model.StorageLocationInfo

enum class FileAccess { Ready, Restricted, Partial, Missing, Error, Unavailable }

enum class DirectoryIssue { ProtectedPath, PermissionRequired, IncompleteListing, VolumeUnavailable, ReadOnlyMount, IoFailure }

data class StorageCapability(val read: FileAccess, val write: FileAccess, val issue: DirectoryIssue? = null)

data class DirectoryListing(
    val access: FileAccess,
    val entries: List<FileItem> = emptyList(),
    val entryCount: Int? = if (access == FileAccess.Ready) entries.size else null,
    val issue: DirectoryIssue? = null
)

data class FileIdentity(
    val file: FileItem,
    val stamp: String,
    val objectKey: String
)

class FileStorageException(val reason: FileAccess, val detail: String? = null) : Exception(detail ?: reason.name)

/** Physical storage and app-private recovery files. All writes revalidate identities in the adapter. */
interface FileStorage {
    suspend fun capability(path: String): StorageCapability = StorageCapability(FileAccess.Ready, FileAccess.Ready)
    suspend fun volumes(): List<StorageLocationInfo>
    suspend fun list(path: String): DirectoryListing
    suspend fun identify(path: String): FileIdentity?
    suspend fun backup(path: String, expected: String, key: String): String
    suspend fun backupIdentity(key: String): String?
    suspend fun copy(source: String, expected: String, destination: String): FileIdentity
    suspend fun restore(key: String, expected: String, destination: String): FileIdentity
    suspend fun remove(path: String, expected: String)
    suspend fun discardBackup(key: String)
}
