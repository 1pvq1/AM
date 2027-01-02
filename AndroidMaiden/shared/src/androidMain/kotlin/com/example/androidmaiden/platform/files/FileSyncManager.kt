package com.example.androidmaiden.platform.files

import com.example.androidmaiden.data.local.*
import java.io.File

/**
 * Manager for synchronizing file system with the local database.
 */
class FileSyncManager(private val dao: FileMetadataDao) {

    /**
     * Synchronizes a directory and its subdirectories.
     */
    suspend fun syncDirectory(directory: File) {
        if (!directory.exists() || !directory.isDirectory) return

        val realTimestamp = directory.lastModified()
        val storedTimestamp = dao.getStoredTimestamp(directory.absolutePath)

        // Optimization: If timestamps match, this folder's direct children haven't changed
        if (realTimestamp == storedTimestamp) {
            // We still need to check subdirectories because changes deep inside
            // don't always update the parent folder's timestamp on Android.
            directory.listFiles()?.filter { it.isDirectory }?.forEach { syncDirectory(it) }
            return
        }

        // Folder has changed, refresh direct children
        val children = directory.listFiles() ?: return
        val metadataList = children.map { file ->
            FileMetadata(
                path = file.absolutePath,
                name = file.name,
                isDirectory = file.isDirectory,
                lastModified = file.lastModified(),
                size = if (file.isDirectory) 0L else file.length(),
                parentPath = directory.absolutePath
            )
        }

        dao.upsertFiles(metadataList)

        // Recursively sync subdirectories
        children.filter { it.isDirectory }.forEach { syncDirectory(it) }
    }
}
