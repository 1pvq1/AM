package com.example.androidmaiden.data.local

import androidx.room.*
import kotlinx.coroutines.flow.Flow

// Classify existing indexes immediately, including files discovered before this view existed.
internal const val DISPLAY_TYPE = """
    CASE WHEN category = 'Images' AND instr(lower(path), '/.thumbnails/') > 0
         THEN 'Thumbnails' ELSE category END
"""

/**
 * Data Access Object (DAO) for managing file metadata and related entities in the local database.
 */
@Dao
interface FileMetadataDao {
    @Query("SELECT * FROM CleanReview WHERE scope = 'all'")
    suspend fun cleanReview(): CleanReview?

    @Query("SELECT * FROM CleanRow")
    suspend fun previousFindings(): List<CleanRow>

    @Query("SELECT reason, COUNT(*) AS count, SUM(bytes) AS bytes FROM CleanRow WHERE generation = :generation GROUP BY reason ORDER BY bytes DESC, reason")
    suspend fun cleanTotals(generation: String): List<CleanTotal>

    @Query("""SELECT * FROM CleanRow WHERE generation = :generation
        AND (:exact IS NULL OR path = :exact) AND (:reason IS NULL OR reason = :reason)
        AND (:query = '' OR instr(lower(path), lower(:query)) > 0 OR instr(lower(label), lower(:query)) > 0
            OR instr(lower(packageId), lower(:query)) > 0)
        ORDER BY bytes DESC, path LIMIT :limit OFFSET :offset""")
    suspend fun cleanPage(generation: String, reason: String?, query: String, exact: String?, limit: Int, offset: Int): List<CleanRow>

    @Query("UPDATE CleanRow SET cached = 1 WHERE path = :path OR keeper = :path")
    suspend fun invalidateFinding(path: String)

    @Query("DELETE FROM CleanRow")
    suspend fun clearCleanRows()

    @Insert suspend fun insertCleanRows(rows: List<CleanRow>)
    @Upsert suspend fun saveCleanReview(review: CleanReview)

    /** Readers see one complete generation even if publication is interrupted. */
    @Transaction
    suspend fun publishCleanReview(review: CleanReview, rows: List<CleanRow>) {
        clearCleanRows()
        insertCleanRows(rows)
        saveCleanReview(review)
    }

    @Query("SELECT * FROM file_app_scan_state WHERE volume = :volume")
    suspend fun appScan(volume: String): AppScan?

    @Query("SELECT * FROM file_app_summary WHERE volume = :volume ORDER BY category, displayName COLLATE NOCASE, packageName")
    suspend fun appSummaries(volume: String): List<AppSummary>

    @Query("""SELECT a.path, f.size, a.evidence FROM file_app_association a
        JOIN file_metadata f ON f.path = a.path
        WHERE a.volume = :volume AND a.packageName = :pkg AND f.isTrash = 0 AND f.isDirectory = 0
        ORDER BY a.path""")
    fun appMembers(volume: String, pkg: String): Flow<List<com.example.androidmaiden.data.repository.AppFile>>

    @Query("""SELECT a.path, a.packageName, s.displayName, a.evidence FROM file_app_association a
        JOIN file_app_summary s ON s.packageName = a.packageName AND a.volume = s.volume
        WHERE a.path IN (:paths) ORDER BY s.scannedAt DESC, a.packageName""")
    suspend fun appSources(paths: List<String>): List<AppSource>

    @Query("DELETE FROM file_app_summary WHERE volume = :volume")
    suspend fun clearSummaries(volume: String)

    @Query("DELETE FROM file_app_association WHERE volume = :volume")
    suspend fun clearAssociations(volume: String)

    @Insert suspend fun insertSummaries(rows: List<AppSummary>)
    @Insert suspend fun insertAssociations(rows: List<AppAssociation>)
    @Upsert suspend fun saveAppScan(scan: AppScan)

    @Transaction
    suspend fun replaceApps(scan: AppScan, summaries: List<AppSummary>, links: List<AppAssociation>) {
        clearAssociations(scan.volume)
        clearSummaries(scan.volume)
        insertSummaries(summaries)
        insertAssociations(links)
        saveAppScan(scan)
    }

    @RawQuery(observedEntities = [FileMetadata::class, FileTagXRef::class])
    fun classifyGroups(query: RoomRawQuery): Flow<List<FileBucket>>

    @RawQuery(observedEntities = [FileMetadata::class, FileTagXRef::class])
    fun classifyWindow(query: RoomRawQuery): Flow<List<FileMetadata>>

    @RawQuery
    suspend fun classifyPosition(query: RoomRawQuery): Int?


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
    @Query("SELECT * FROM file_metadata WHERE isTrash = 0 AND instr(lower(name), lower(:query)) > 0")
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
    @Query("SELECT * FROM file_metadata WHERE isTrash = 0 AND isDirectory = 0 AND instr(lower(name), lower(:query)) > 0")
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

    // A cheap invalidation signal for both tables. Read related rows in a single transaction.
    @Query("SELECT 1 FROM file_metadata UNION ALL SELECT 1 FROM file_scan_directories LIMIT 1")
    fun directoryChanges(): Flow<List<Int>>

    @Query("""
        SELECT * FROM file_metadata WHERE isTrash = 0 AND parentPath IN
          (SELECT path FROM file_metadata WHERE parentPath = :path AND isDirectory = 1 AND isTrash = 0)
    """)
    suspend fun nestedEntries(path: String): List<FileMetadata>

    @Query("""
        SELECT * FROM file_scan_directories WHERE path IN
          (SELECT path FROM file_metadata WHERE parentPath = :path AND isDirectory = 1 AND isTrash = 0)
    """)
    suspend fun childStatuses(path: String): List<FileScanDirectory>

    @Transaction
    suspend fun directorySnapshot(path: String) = DirectorySnapshot(
        scanDirectory(path), indexedChildren(path).filterNot { it.isTrash }, nestedEntries(path), childStatuses(path)
    )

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

    @Query("UPDATE file_scan_directories SET state = :state, reason = :reason WHERE volume = :volume")
    suspend fun markVolumeAccess(volume: String, state: String, reason: String?)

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

    @Query("""
        SELECT path, name, isDirectory, size, lastModified,
            EXISTS(SELECT 1 FROM file_tag_xref tag WHERE tag.path = file_metadata.path) AS tagged
        FROM file_metadata WHERE path >= :prefix AND path < :upper AND isTrash = 0 AND isDirectory = 0
            AND ((:large AND size > $LARGE_FILE_BYTES) OR
                (NOT :large AND NOT EXISTS (SELECT 1 FROM file_tag_xref x WHERE x.path = file_metadata.path)))
        ORDER BY size DESC, path LIMIT :limit OFFSET :offset
    """)
    suspend fun diagnosticPage(prefix: String, upper: String, large: Boolean, limit: Int, offset: Int): List<FolderIndexEntry>

    @Query("""SELECT size FROM file_metadata WHERE isTrash = 0 AND isDirectory = 0 AND size > :after
        GROUP BY size HAVING COUNT(*) > 1 ORDER BY size LIMIT 128""")
    suspend fun duplicateSizes(after: Long): List<Long>

    @Query("""SELECT path, name, isDirectory, size, lastModified,
        EXISTS(SELECT 1 FROM file_tag_xref x WHERE x.path = file_metadata.path) AS tagged
        FROM file_metadata WHERE isTrash = 0 AND isDirectory = 0 AND size IN (:sizes)
        AND (size > :lastSize OR (size = :lastSize AND path > :lastPath))
        ORDER BY size, path LIMIT 256""")
    suspend fun duplicateCandidates(sizes: List<Long>, lastSize: Long, lastPath: String): List<FolderIndexEntry>

    @Query("""SELECT path, name, isDirectory, size, lastModified,
        EXISTS(SELECT 1 FROM file_tag_xref x WHERE x.path = file_metadata.path) AS tagged
        FROM file_metadata WHERE isTrash = 0 AND path >= :prefix AND path < :upper AND path > :after
        AND ((isDirectory AND EXISTS (SELECT 1 FROM file_scan_directories d WHERE d.path = file_metadata.path
                AND d.state = 'Ready' AND d.verifiedEntries = 0))
            OR (NOT isDirectory AND (size = 0 OR size >= :large OR lower(name) LIKE '%.apk'
                OR lower(path) LIKE '%/android/media/%' OR lower(path) LIKE '%/ads/%'
                OR lower(path) LIKE '%/advertising/%' OR lower(path) LIKE '%/adcache/%'
                OR lower(path) LIKE '%/ad_cache/%' OR (lastModified BETWEEN 1 AND :before
                AND (lower(path) LIKE '%/download/%' OR lower(path) LIKE '%/downloads/%')))))
        ORDER BY path LIMIT 256""")
    suspend fun reviewCandidates(prefix: String, upper: String, after: String, large: Long, before: Long): List<FolderIndexEntry>

    @Query("""SELECT path FROM file_scan_directories WHERE (path = :root OR (path >= :prefix AND path < :upper))
        AND state NOT IN ('Ready', 'Missing')""")
    suspend fun incompletePaths(root: String, prefix: String, upper: String): List<String>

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
        addDirtyDirectory(FileDirtyDirectory(entry.path.substringBeforeLast('/').ifEmpty { "/" }, false))
    }

    @Transaction
    suspend fun finishRecycle(entry: RecycleEntry, item: FileOperationItem, restored: FileMetadata? = null) {
        when (entry.state) {
            "Trashed" -> {
                invalidateFinding(entry.path)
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

    @Query("""
        SELECT COUNT(CASE WHEN isDirectory = 0 THEN 1 END) AS files,
            COUNT(CASE WHEN isDirectory = 1 THEN 1 END) AS folders,
            COALESCE(SUM(CASE WHEN isDirectory = 0 THEN size END), 0) AS bytes,
            MAX(NULLIF(lastModified, 0)) AS latestModified
        FROM file_metadata WHERE isTrash = 0
    """)
    fun observeIndexTotals(): Flow<FileIndexTotals>

    @Query("""
        SELECT COUNT(CASE WHEN isDirectory = 0 THEN 1 END) AS files,
            COUNT(CASE WHEN isDirectory = 1 THEN 1 END) AS folders,
            COALESCE(SUM(CASE WHEN isDirectory = 0 THEN size END), 0) AS bytes,
            MAX(NULLIF(lastModified, 0)) AS latestModified
        FROM file_metadata WHERE path >= :prefix AND path < :upper AND isTrash = 0
    """)
    suspend fun folderTotals(prefix: String, upper: String): FileIndexTotals

    @Query("""
        SELECT $DISPLAY_TYPE AS category, subcategory, COUNT(*) AS count, SUM(size) AS bytes,
            COUNT(CASE WHEN size > $LARGE_FILE_BYTES THEN 1 END) AS largeCount,
            COALESCE(SUM(CASE WHEN size > $LARGE_FILE_BYTES THEN size END), 0) AS largeBytes,
            COUNT(CASE WHEN lastModified > :recentSince THEN 1 END) AS recentCount,
            COALESCE(SUM(CASE WHEN lastModified > :recentSince THEN size END), 0) AS recentBytes
        FROM file_metadata
        WHERE path >= :prefix AND (:upper IS NULL OR path < :upper) AND isTrash = 0 AND isDirectory = 0
        GROUP BY 1, subcategory
    """)
    fun observeCategoryTotals(prefix: String, upper: String?, recentSince: Long): Flow<List<FileCategoryTotals>>

    @Query("""
        SELECT path, size FROM file_metadata
        WHERE isTrash = 0 AND isDirectory = 0 AND path >= :prefix AND (:upper IS NULL OR path < :upper)
          AND (instr(lower(path), '/android/media/') > 0 OR lower(name) LIKE '%.apk')
        ORDER BY path
    """)
    fun observePackageFiles(prefix: String, upper: String?): Flow<List<IndexedAppFile>>

    @Query("SELECT path, size FROM file_metadata WHERE path IN (:paths) AND isTrash = 0 AND isDirectory = 0")
    suspend fun indexedAppFiles(paths: List<String>): List<IndexedAppFile>

    @Query("""
        SELECT category, SUM(size) AS bytes FROM file_metadata
        WHERE path >= :prefix AND path < :upper AND isTrash = 0 AND isDirectory = 0
        GROUP BY category ORDER BY bytes DESC
    """)
    suspend fun summaryTypes(prefix: String, upper: String): List<FolderTypeBytes>

    @Query("""
        WITH paths AS (
            SELECT substr(path, length(:prefix) + 1) AS relative, size
            FROM file_metadata WHERE path >= :prefix AND path < :upper AND isTrash = 0 AND isDirectory = 0
        ), sizes AS (
            SELECT CASE WHEN instr(relative, '/') = 0 THEN relative
                ELSE substr(relative, 1, instr(relative, '/') - 1) END AS childName, SUM(size) AS bytes
            FROM paths GROUP BY childName
        ), largest AS (
            SELECT :prefix || childName AS childPath, bytes
            FROM sizes
            WHERE bytes > 0 AND EXISTS (
                SELECT 1 FROM file_metadata f
                WHERE f.path = :prefix || sizes.childName AND f.parentPath = :path AND f.isTrash = 0
            )
            ORDER BY bytes DESC, childPath LIMIT 8
        ), fallback AS (
            SELECT path AS childPath, 0 AS bytes FROM file_metadata
            WHERE parentPath = :path AND isTrash = 0 AND path NOT IN (SELECT childPath FROM largest)
            ORDER BY childPath LIMIT 8
        ), candidates AS (
            SELECT * FROM largest UNION ALL SELECT * FROM fallback
        )
        SELECT f.path, f.name, f.isDirectory, f.size, f.lastModified,
            EXISTS(SELECT 1 FROM file_tag_xref WHERE file_tag_xref.path = f.path) AS tagged,
            candidates.bytes AS indexedBytes
        FROM candidates JOIN file_metadata f ON f.path = candidates.childPath
        ORDER BY indexedBytes DESC, f.path LIMIT 8
    """)
    suspend fun largestIndexedChildren(path: String, prefix: String, upper: String): List<FolderIndexedChild>

    @Query("""
        SELECT EXISTS(SELECT 1 FROM file_scan_directories WHERE path >= :prefix AND path < :upper
            AND (state != 'Ready' OR lastAttemptAt IS NULL))
    """)
    suspend fun hasIncompleteDescendants(prefix: String, upper: String): Boolean

    @Transaction
    suspend fun folderReport(path: String): FolderIndexReport {
        val root = path.trimEnd('/')
        return FolderIndexReport(folderTotals("$root/", "${root}0"), summaryTypes("$root/", "${root}0"),
            largestIndexedChildren(path, "$root/", "${root}0"), scanDirectory(path),
            hasIncompleteDescendants("$root/", "${root}0"))
    }

    @Query("""
        SELECT * FROM file_metadata
        WHERE path >= :prefix AND (:upper IS NULL OR path < :upper) AND (:search != '' OR isDirectory = 0) AND isTrash = 0
            AND (:category IS NULL OR ($DISPLAY_TYPE) = :category)
            AND (:subcategory IS NULL OR subcategory = :subcategory)
            AND (:recentSince IS NULL OR lastModified > :recentSince)
            AND (:largeOnly = 0 OR size > $LARGE_FILE_BYTES)
            AND (:search = '' OR instr(lower(name), lower(:search)) > 0)
        ORDER BY CASE WHEN :sort = 'NAME' THEN name END,
            CASE WHEN :sort = 'SIZE' THEN size END DESC,
            CASE WHEN :sort = 'DATE' THEN lastModified END DESC, path
        LIMIT :limit OFFSET :offset
    """)
    fun observeClassifyPage(
        prefix: String, upper: String?, category: String?, subcategory: String?, recentSince: Long?,
        largeOnly: Boolean, search: String, sort: String, limit: Int, offset: Int = 0
    ): Flow<List<FileMetadata>>

    @Transaction
    @Query("""SELECT * FROM file_metadata WHERE parentPath = :folder AND isTrash = 0
        ORDER BY isDirectory DESC, lower(name), path LIMIT :limit OFFSET :offset""")
    fun folderPage(folder: String, limit: Int, offset: Int): Flow<List<FileWithTags>>

    @Transaction
    @Query("""
        SELECT * FROM file_metadata
        WHERE isTrash = 0 AND (:folder IS NULL OR parentPath = :folder)
            AND (:root IS NULL OR substr(path, 1, length(:root) + 1) = :root || '/')
            AND (:search = '' OR instr(lower(name), lower(:search)) > 0)
            AND (:untagged = 0 OR NOT EXISTS (
                SELECT 1 FROM file_tag_xref x WHERE x.path = file_metadata.path
            ))
            AND (:includedCount = 0 OR :includedCount = (
                SELECT COUNT(*) FROM file_tag_xref x WHERE x.path = file_metadata.path AND x.tagId IN (:include)
            ))
            AND NOT EXISTS (
                SELECT 1 FROM file_tag_xref x WHERE x.path = file_metadata.path AND x.tagId IN (:exclude)
            )
        ORDER BY isDirectory DESC, lower(name), path LIMIT :limit OFFSET :offset
    """)
    fun observeOrganizePage(
        folder: String?, search: String, include: Set<Long>, exclude: Set<Long>,
        includedCount: Int, untagged: Boolean, limit: Int, root: String? = null, offset: Int = 0
    ): Flow<List<FileWithTags>>

    @Query("SELECT * FROM file_organization_rules ORDER BY name, id")
    fun organizationRules(): Flow<List<FileOrganizationRule>>

    @Query("SELECT * FROM file_organization_rules WHERE id = :id")
    suspend fun organizationRule(id: String): FileOrganizationRule?

    @Upsert
    suspend fun saveOrganizationRule(rule: FileOrganizationRule)

    @Query("DELETE FROM file_organization_rules WHERE id = :id")
    suspend fun deleteOrganizationRule(id: String)

    @Query("DELETE FROM file_suggestion_draft WHERE ruleId = :ruleId")
    suspend fun deleteRuleDraft(ruleId: String)

    @Transaction
    suspend fun removeOrganizationRule(id: String) {
        deleteRuleDraft(id)
        deleteOrganizationRule(id)
    }

    @Query("SELECT * FROM file_suggestion_draft WHERE id = 0")
    fun observeSuggestionDraft(): Flow<FileSuggestionDraft?>

    @Query("SELECT * FROM file_suggestion_draft WHERE id = 0")
    suspend fun suggestionDraft(): FileSuggestionDraft?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun replaceSuggestionDraft(draft: FileSuggestionDraft)

    @Query("SELECT * FROM file_suggestion_selection WHERE draftId = 0 ORDER BY path")
    fun observeSuggestionSelection(): Flow<List<FileSuggestionSelection>>

    @Query("SELECT * FROM file_suggestion_selection WHERE draftId = 0 ORDER BY path")
    suspend fun suggestionSelection(): List<FileSuggestionSelection>

    @Upsert
    suspend fun selectSuggestion(item: FileSuggestionSelection)

    @Query("DELETE FROM file_suggestion_selection WHERE draftId = 0 AND path = :path")
    suspend fun unselectSuggestion(path: String)

    @Query("""
        SELECT * FROM file_metadata
        WHERE isTrash = 0 AND isDirectory = 0 AND path > :after
          AND path >= :start AND (:end IS NULL OR path < :end)
          AND (:category IS NULL OR ($DISPLAY_TYPE) = :category)
          AND (:subcategory IS NULL OR subcategory = :subcategory)
          AND (:modifiedAfter IS NULL OR lastModified > :modifiedAfter)
          AND (:tag IS NULL OR EXISTS (
              SELECT 1 FROM file_tag_xref x WHERE x.path = file_metadata.path AND x.tagId = :tag
          ))
          AND size >= :minimumBytes
          AND (:modifiedBefore IS NULL OR lastModified BETWEEN 1 AND :modifiedBefore)
          AND (:search = '' OR instr(lower(name), lower(:search)) > 0)
        ORDER BY path LIMIT :limit
    """)
    suspend fun suggestionPage(
        start: String, end: String?, category: String?, subcategory: String?, minimumBytes: Long, modifiedBefore: Long?,
        modifiedAfter: Long?, search: String, after: String, limit: Int, tag: Long? = null
    ): List<FileMetadata>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addDirtyDirectory(directory: FileDirtyDirectory)

    @Upsert
    suspend fun saveDirtyDirectory(directory: FileDirtyDirectory)

    @Transaction
    suspend fun beginScanRun(run: FileScanRun, directory: FileDirtyDirectory) {
        saveScanRun(run)
        if (directory.recursive) saveDirtyDirectory(directory) else addDirtyDirectory(directory)
    }

    @Query("SELECT * FROM file_dirty_directories WHERE path = :path")
    suspend fun dirtyDirectory(path: String): FileDirtyDirectory?

    @Query("DELETE FROM file_dirty_directories WHERE path = :path AND recursive = 0")
    suspend fun clearDirtyListing(path: String)

    @Query("DELETE FROM file_dirty_directories WHERE path = :path")
    suspend fun clearDirtyDirectory(path: String)

    @Query("SELECT * FROM file_tray WHERE path = :path")
    suspend fun stagedFile(path: String): FileTrayEntry?

    @Transaction
    suspend fun applyStage(item: FileOperationItem, entry: FileTrayEntry) {
        val previous = stagedFile(entry.path)
        if (previous == null) stageFile(entry)
        saveOperationItems(listOf(if (previous == null) item.copy(state = "Succeeded") else
            item.copy(state = "Skipped", issue = "Already in Staging Tray")))
    }

    @Transaction
    suspend fun undoStage(item: FileOperationItem) {
        val entry = stagedFile(item.source)
        check(entry?.stagingOperationId == item.operationId && entry.stamp == item.sourceStamp && entry.issue == null) {
            "Staged entry changed"
        }
        unstageFile(item.source)
        saveOperationItems(listOf(item.copy(state = "Undone", issue = null)))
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
    suspend fun beginSuggestionOperation(
        draft: FileSuggestionDraft,
        selection: List<FileSuggestionSelection>,
        operation: FileOperation,
        items: List<FileOperationItem>
    ) {
        check(suggestionDraft() == draft && organizationRule(draft.ruleId)?.revision == draft.revision &&
            suggestionSelection() == selection) { "Review changed. Open a fresh preview." }
        draft.filterTag?.let { tag ->
            check(selection.all { tag in tagIds(it.path) }) { "Tag filter changed. Refresh the preview." }
        }
        beginOperation(operation, items)
    }

    @Transaction
    suspend fun applyTransfer(
        item: FileOperationItem, destination: FileMetadata, moved: Boolean, tags: List<Long>, unstage: Boolean = true
    ) {
        invalidateFinding(destination.path)
        if (moved) invalidateFinding(item.source)
        upsertFiles(listOf(destination))
        setPathTags(destination.path, tags)
        if (moved) {
            clearPathTags(item.source)
            deleteByPath(item.source)
        }
        if (unstage) unstageFile(item.source)
        addDirtyDirectory(FileDirtyDirectory(destination.parentPath, false))
        if (moved) addDirtyDirectory(FileDirtyDirectory(item.source.substringBeforeLast('/').ifEmpty { "/" }, false))
        saveOperationItems(listOf(item))
    }

    @Transaction
    suspend fun applyUndo(item: FileOperationItem, restored: List<FileMetadata>, sourceTags: List<Long>, previousTags: List<Long>) {
        val destination = requireNotNull(item.destination)
        addDirtyDirectory(FileDirtyDirectory(destination.substringBeforeLast('/').ifEmpty { "/" }, false))
        addDirtyDirectory(FileDirtyDirectory(item.source.substringBeforeLast('/').ifEmpty { "/" }, false))
        invalidateFinding(destination)
        invalidateFinding(item.source)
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

data class FileIndexTotals(val files: Int, val folders: Int, val bytes: Long, val latestModified: Long?)
data class FileCategoryTotals(
    val category: String, val subcategory: String, val count: Int, val bytes: Long,
    val largeCount: Int, val largeBytes: Long, val recentCount: Int, val recentBytes: Long
)
data class FolderTypeBytes(val category: String, val bytes: Long)
data class FolderIndexedChild(@Embedded val entry: FolderIndexEntry, val indexedBytes: Long)
data class FolderIndexReport(
    val totals: FileIndexTotals, val types: List<FolderTypeBytes>, val largest: List<FolderIndexedChild>,
    val root: FileScanDirectory?, val incomplete: Boolean
)

data class IndexedAppFile(val path: String, val size: Long)

data class DirectorySnapshot(
    val status: FileScanDirectory?,
    val children: List<FileMetadata>,
    val nested: List<FileMetadata>,
    val statuses: List<FileScanDirectory>
)
