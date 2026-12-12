package com.example.androidmaiden.data.local

import androidx.room.*
import kotlinx.coroutines.flow.Flow

/**
 * Data Access Object (DAO) for managing file metadata and related entities in the local database.
 */
@Dao
interface FileMetadataDao {
    /**
     * Returns a flow of file metadata for children of the given parent path.
     */
    @Query("SELECT * FROM file_metadata WHERE parentPath = :path AND isTrash = 0")
    fun getFilesByParent(path: String): Flow<List<FileMetadata>>

    /**
     * Returns a flow of all file metadata records.
     */
    @Query("SELECT * FROM file_metadata WHERE isTrash = 0")
    fun getAllFiles(): Flow<List<FileMetadata>>

    /**
     * Searches for files by name.
     */
    @Query("SELECT * FROM file_metadata WHERE isTrash = 0 AND name LIKE '%' || :query || '%'")
    fun searchFiles(query: String): Flow<List<FileMetadata>>

    /**
     * Returns all files that are not in the trash.
     */
    @Query("SELECT * FROM file_metadata WHERE isTrash = 0")
    fun getAllNonTrashFiles(): Flow<List<FileMetadata>>

    /**
     * Returns all files currently in the trash.
     */
    @Query("SELECT * FROM file_metadata WHERE isTrash = 1")
    fun getTrashFiles(): Flow<List<FileMetadata>>

    /**
     * Returns duplicate files based on size.
     */
    @Query("SELECT * FROM file_metadata WHERE size IN (SELECT size FROM file_metadata WHERE isDirectory = 0 AND isTrash = 0 GROUP BY size HAVING COUNT(*) > 1) AND isDirectory = 0 AND isTrash = 0 ORDER BY size DESC")
    fun getDuplicateFiles(): Flow<List<FileMetadata>>

    /**
     * Returns empty folders that are not in the trash.
     */
    @Query("SELECT * FROM file_metadata WHERE isDirectory = 1 AND isTrash = 0 AND path NOT IN (SELECT parentPath FROM file_metadata)")
    fun getEmptyFolders(): Flow<List<FileMetadata>>

    /**
     * Inserts a new trash entry.
     */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTrashEntry(entry: TrashEntry)

    /**
     * Returns all trash metadata entries ordered by deletion date.
     */
    @Query("SELECT * FROM trash_metadata ORDER BY deletedAt DESC")
    fun getAllTrashEntries(): Flow<List<TrashEntry>>

    /**
     * Deletes a trash entry by its trash path.
     */
    @Query("DELETE FROM trash_metadata WHERE trashPath = :trashPath")
    suspend fun deleteTrashEntry(trashPath: String)

    /**
     * Retrieves a single trash entry by its trash path.
     */
    @Query("SELECT * FROM trash_metadata WHERE trashPath = :trashPath LIMIT 1")
    suspend fun getTrashEntry(trashPath: String): TrashEntry?

    /**
     * Updates the trash status of a file.
     */
    @Query("UPDATE file_metadata SET isTrash = :isTrash WHERE path = :path")
    suspend fun updateTrashStatus(path: String, isTrash: Boolean)

    /**
     * Bulk inserts or updates file metadata records.
     */
    @Upsert
    suspend fun upsertFiles(files: List<FileMetadata>)

    /**
     * Deletes a file metadata record by its path.
     */
    @Query("DELETE FROM file_metadata WHERE path = :path")
    suspend fun deleteByPath(path: String)

    /**
     * Deletes multiple file metadata records by their paths.
     */
    @Query("DELETE FROM file_metadata WHERE path IN (:paths)")
    suspend fun deleteByPaths(paths: List<String>)

    /**
     * Returns a list of paths for children of the given parent path.
     */
    @Query("SELECT path FROM file_metadata WHERE parentPath = :path")
    suspend fun getPathsByParent(path: String): List<String>

    /**
     * Returns the stored last modified timestamp for a path.
     */
    @Query("SELECT lastModified FROM file_metadata WHERE path = :path LIMIT 1")
    suspend fun getStoredTimestamp(path: String): Long?

    /**
     * Checks if any files in a directory are missing metadata extraction.
     */
    @Query("SELECT EXISTS(SELECT 1 FROM file_metadata WHERE parentPath = :path AND metadataStatus = 0 AND isDirectory = 0)")
    suspend fun hasPendingMetadata(path: String): Boolean

    /**
     * Returns the total count of files (excluding directories).
     */
    @Query("SELECT COUNT(*) FROM file_metadata WHERE isDirectory = 0")
    fun getTotalFileCount(): Flow<Int>

    // --- Tag Management ---

    /**
     * Inserts a new tag and returns its ID.
     */
    @Upsert
    suspend fun insertTag(tag: Tag): Long

    /**
     * Deletes an existing tag.
     */
    @Delete
    suspend fun deleteTag(tag: Tag)

    /**
     * Returns a flow of all available tags.
     */
    @Query("SELECT * FROM tags")
    fun getAllTags(): Flow<List<Tag>>

    /**
     * Inserts a file-tag cross-reference record.
     */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFileTagXRef(xref: FileTagXRef)

    /**
     * Deletes a file-tag cross-reference record.
     */
    @Delete
    suspend fun deleteFileTagXRef(xref: FileTagXRef)

    /**
     * Returns a flow of a file and its associated tags.
     */
    @Transaction
    @Query("SELECT * FROM file_metadata WHERE path = :path")
    fun getFileWithTags(path: String): Flow<FileWithTags?>

    /**
     * Returns a flow of a tag and its associated files.
     */
    @Transaction
    @Query("SELECT * FROM tags WHERE id = :tagId")
    fun getTagWithFiles(tagId: Long): Flow<TagWithFiles?>

    @Transaction
    @Query("SELECT * FROM file_metadata WHERE parentPath = :path AND isTrash = 0")
    fun observeFilesWithTags(path: String): Flow<List<FileWithTags>>

    @Transaction
    @Query("SELECT * FROM file_metadata WHERE isTrash = 0 AND isDirectory = 0 AND name LIKE '%' || :query || '%'")
    fun observeSearchWithTags(query: String): Flow<List<FileWithTags>>

    @Query("SELECT * FROM file_metadata WHERE path = :path")
    suspend fun metadata(path: String): FileMetadata?

    @Query("SELECT * FROM file_metadata WHERE parentPath = :path")
    suspend fun indexedChildren(path: String): List<FileMetadata>

    @Query("SELECT tagId FROM file_tag_xref WHERE path = :path ORDER BY tagId")
    suspend fun tagIds(path: String): List<Long>

    @Query("DELETE FROM file_tag_xref WHERE path = :path")
    suspend fun clearPathTags(path: String)

    @Query("INSERT OR IGNORE INTO file_tag_xref(path, tagId) SELECT :path, id FROM tags WHERE id IN (:ids)")
    suspend fun addExistingTags(path: String, ids: List<Long>)

    suspend fun setPathTags(path: String, ids: List<Long>) {
        clearPathTags(path)
        ids.chunked(500).forEach { addExistingTags(path, it) }
    }

    @Query("""
        SELECT * FROM file_metadata WHERE isTrash = 0 AND parentPath IN
          (SELECT path FROM file_metadata WHERE parentPath = :path AND isDirectory = 1 AND isTrash = 0)
    """)
    fun observeSecondLevel(path: String): Flow<List<FileMetadata>>

    @Query("""
        SELECT * FROM file_scan_directories WHERE path IN
          (SELECT path FROM file_metadata WHERE parentPath = :path AND isDirectory = 1 AND isTrash = 0)
    """)
    fun observeChildDirectoryStatuses(path: String): Flow<List<FileScanDirectory>>

    @Query("SELECT * FROM file_scan_volumes")
    fun observeVolumes(): Flow<List<FileScanVolume>>

    @Query("SELECT * FROM file_scan_volumes")
    suspend fun scanVolumes(): List<FileScanVolume>

    @Query("SELECT * FROM file_scan_volumes WHERE path = :path")
    suspend fun scanVolume(path: String): FileScanVolume?

    @Upsert
    suspend fun saveVolume(volume: FileScanVolume)

    @Query("SELECT * FROM file_scan_directories WHERE path = :path")
    fun observeDirectory(path: String): Flow<FileScanDirectory?>

    @Query("SELECT * FROM file_scan_directories WHERE path = :path")
    suspend fun scanDirectory(path: String): FileScanDirectory?

    @Upsert
    suspend fun saveDirectory(directory: FileScanDirectory)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun discoverDirectories(directories: List<FileScanDirectory>)

    @Query("UPDATE file_scan_directories SET state = 'Unavailable', reason = 'VolumeUnavailable' WHERE volume = :volume")
    suspend fun markVolumeUnavailable(volume: String)

    @Query("DELETE FROM file_metadata WHERE (path = :path OR substr(path, 1, length(:prefix)) = :prefix) AND isTrash = 0")
    suspend fun pruneMetadata(path: String, prefix: String)

    @Query("DELETE FROM file_scan_directories WHERE path = :path OR substr(path, 1, length(:prefix)) = :prefix")
    suspend fun pruneDirectoryStatuses(path: String, prefix: String)

    @Transaction
    suspend fun reconcileDirectory(directory: FileScanDirectory, complete: Boolean, entries: List<FileMetadata>) {
        val previous = indexedChildren(directory.path).associateBy { it.path }
        if (complete) {
            val observed = entries.associateBy { it.path }
            for (entry in previous.values) {
                if (entry.isTrash) continue
                val current = observed[entry.path]
                if (entry.isDirectory && current?.isDirectory != true) {
                    val prefix = entry.path.trimEnd('/') + "/"
                    pruneMetadata(entry.path, prefix)
                    pruneDirectoryStatuses(entry.path, prefix)
                } else if (current == null) {
                    deleteByPath(entry.path)
                }
            }
        }
        val updated = entries.mapNotNull { entry ->
            val old = previous[entry.path]
            when {
                old == null -> entry
                old.isTrash -> null
                old.lastModified == entry.lastModified && old.size == entry.size && old.isDirectory == entry.isDirectory -> null
                else -> entry.copy(isFavorite = old.isFavorite)
            }
        }
        if (updated.isNotEmpty()) upsertFiles(updated)
        discoverDirectories(entries.filter { it.isDirectory }.map {
            FileScanDirectory(it.path, directory.volume, "Pending", null)
        })
        saveDirectory(directory)
    }

    @Query("SELECT * FROM file_scan_runs")
    fun observeScanRuns(): Flow<List<FileScanRun>>

    @Upsert
    suspend fun saveScanRun(run: FileScanRun)

    @Query("UPDATE file_scan_runs SET state = 'Interrupted', finishedAt = :now WHERE state = 'Running'")
    suspend fun interruptScanRuns(now: Long)

    @Query("""
        SELECT path, name, isDirectory, size, lastModified,
            EXISTS(SELECT 1 FROM file_tag_xref tag WHERE tag.path = file_metadata.path) AS tagged
        FROM file_metadata
        WHERE path >= :prefix AND path < :upperBound AND isTrash = 0
    """)
    suspend fun scopeEntries(prefix: String, upperBound: String): List<FolderIndexEntry>

    @Query("""
        SELECT * FROM file_scan_directories
        WHERE path = :path OR (path >= :prefix AND path < :upperBound)
    """)
    suspend fun scopeDirectories(path: String, prefix: String, upperBound: String): List<FileScanDirectory>

    @Transaction
    suspend fun folderIndex(path: String): FolderIndex {
        val root = path.trimEnd('/')
        val prefix = "$root/"
        val upperBound = "${root}0"
        return FolderIndex(scopeEntries(prefix, upperBound), scopeDirectories(path, prefix, upperBound))
    }

    @Query("SELECT * FROM cleanup_rules ORDER BY kind, value")
    fun observeCleanupRules(): Flow<List<CleanupRule>>

    @Query("SELECT * FROM cleanup_rules")
    suspend fun cleanupRules(): List<CleanupRule>

    @Upsert
    suspend fun saveCleanupRule(rule: CleanupRule)

    @Query("DELETE FROM cleanup_rules WHERE id = :id")
    suspend fun removeCleanupRule(id: String)

    @Query("SELECT * FROM cleanup_fingerprints WHERE volume = :volume AND path = :path AND stamp = :stamp")
    suspend fun cleanupFingerprint(volume: String, path: String, stamp: String): CleanupFingerprint?

    @Upsert
    suspend fun saveCleanupFingerprint(fingerprint: CleanupFingerprint)

    @Query("SELECT * FROM file_recycle_bin WHERE state NOT IN ('Restored', 'Purged') ORDER BY createdAt DESC")
    fun observeRecycleBin(): Flow<List<RecycleEntry>>

    @Query("SELECT * FROM file_recycle_bin WHERE state IN ('Preparing', 'PayloadVerified', 'Restoring', 'RestoreVerified', 'Purging')")
    suspend fun pendingRecycleEntries(): List<RecycleEntry>

    @Query("SELECT * FROM file_recycle_bin WHERE id = :id")
    suspend fun recycleEntry(id: String): RecycleEntry?

    @Upsert
    suspend fun saveRecycleEntry(entry: RecycleEntry)

    @Transaction
    suspend fun beginRecycleItem(entry: RecycleEntry, item: FileOperationItem) {
        saveOperationItems(listOf(item))
        saveRecycleEntry(entry)
    }

    @Transaction
    suspend fun finishRecycle(entry: RecycleEntry, item: FileOperationItem, restored: FileMetadata? = null) {
        when (entry.state) {
            "Trashed" -> {
                deleteByPath(entry.path)
                clearPathTags(entry.path)
                unstageFile(entry.path)
                if (entry.directory) pruneDirectoryStatuses(entry.path, entry.path.trimEnd('/') + "/")
            }
            "Restored" -> if (restored != null) {
                upsertFiles(listOf(restored))
                setPathTags(restored.path, entry.tagIds.split(',').mapNotNull(String::toLongOrNull))
            }
        }
        saveRecycleEntry(entry)
        saveOperationItems(listOf(item))
    }

    @Query("SELECT * FROM file_workspace")
    fun observeWorkspace(): Flow<List<FileWorkspaceSetting>>

    @Upsert
    suspend fun saveSetting(setting: FileWorkspaceSetting)

    @Query("SELECT * FROM file_tray ORDER BY addedAt, path")
    fun observeTray(): Flow<List<FileTrayEntry>>

    @Query("SELECT * FROM file_tray ORDER BY addedAt, path")
    suspend fun stagedFiles(): List<FileTrayEntry>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun stageFile(entry: FileTrayEntry)

    @Query("DELETE FROM file_tray WHERE path = :path")
    suspend fun unstageFile(path: String)

    @Query("UPDATE file_tray SET issue = :issue WHERE path = :path")
    suspend fun setTrayIssue(path: String, issue: String?)

    @Transaction
    @Query("SELECT * FROM file_operations ORDER BY startedAt DESC, id DESC")
    fun observeOperations(): Flow<List<FileOperationHistory>>

    @Insert
    suspend fun saveOperation(operation: FileOperation)

    @Upsert
    suspend fun saveOperationItems(items: List<FileOperationItem>)

    @Query("SELECT * FROM file_operation_items WHERE operationId = :id ORDER BY source")
    suspend fun operationItems(id: String): List<FileOperationItem>

    @Query("SELECT * FROM file_operations WHERE id = :id")
    suspend fun operation(id: String): FileOperation?

    @Query("SELECT * FROM file_operation_items WHERE state IN ('Prepared', 'BackingUp', 'RemovingTarget', 'Writing', 'Published', 'RemovingSource', 'Undoing')")
    suspend fun interruptedItems(): List<FileOperationItem>

    @Query("SELECT * FROM file_operation_items WHERE id = :id")
    suspend fun operationItem(id: String): FileOperationItem?

    @Transaction
    suspend fun beginOperation(operation: FileOperation, items: List<FileOperationItem>) {
        saveOperation(operation)
        saveOperationItems(items)
    }

    @Transaction
    suspend fun applyTransfer(item: FileOperationItem, destination: FileMetadata, moved: Boolean, tags: List<Long>) {
        upsertFiles(listOf(destination))
        setPathTags(destination.path, tags)
        if (moved) {
            clearPathTags(item.source)
            deleteByPath(item.source)
        }
        unstageFile(item.source)
        saveOperationItems(listOf(item))
    }

    @Transaction
    suspend fun applyUndo(item: FileOperationItem, restored: List<FileMetadata>, sourceTags: List<Long>, previousTags: List<Long>) {
        val destination = requireNotNull(item.destination)
        deleteByPath(destination)
        if (restored.isNotEmpty()) upsertFiles(restored)
        setPathTags(destination, previousTags)
        setPathTags(item.source, sourceTags)
        saveOperationItems(listOf(item))
    }

    @Transaction
    suspend fun applyTags(item: FileOperationItem, tags: List<Long>, unstage: Boolean) {
        setPathTags(item.source, tags)
        if (unstage) unstageFile(item.source)
        saveOperationItems(listOf(item))
    }

    /** Returns the tags assigned to the requested physical paths. */
    @Query(
        """
        SELECT file_tag_xref.path, tags.* FROM file_tag_xref
        INNER JOIN tags ON tags.id = file_tag_xref.tagId
        WHERE file_tag_xref.path IN (:paths)
        ORDER BY file_tag_xref.tagId
        """
    )
    suspend fun getTagsForPaths(paths: List<String>): List<FileTagRow>
}

data class FileTagRow(val path: String, @Embedded val tag: Tag)
