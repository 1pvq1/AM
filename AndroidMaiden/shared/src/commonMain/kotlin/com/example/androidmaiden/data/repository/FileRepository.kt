package com.example.androidmaiden.data.repository

import kotlinx.coroutines.flow.*
import com.example.androidmaiden.domain.service.FileAccess
import com.example.androidmaiden.domain.service.FileSystemScanner
import com.example.androidmaiden.domain.service.FileProvider
import com.example.androidmaiden.data.local.*
import com.example.androidmaiden.domain.model.FileItem
import com.example.androidmaiden.domain.model.FileWithTags
import com.example.androidmaiden.domain.model.Tag
import com.example.androidmaiden.domain.model.StorageLocationInfo
import kotlinx.coroutines.*

private const val TAG_PATH_BATCH_SIZE = 500

enum class ScanPhase { Idle, Running, Completed, Partial, Unavailable, Failed, Interrupted }

/**
 * Central repository for file metadata management.
 * Uses Room as the single source of truth to avoid re-scanning after restarts.
 */
class FileRepository(
    private val fileDao: FileMetadataDao,
    private val scanner: FileSystemScanner,
    private val fileProvider: FileProvider,
    private val repositoryScope: CoroutineScope,
    private val privacy: SettingsRepository? = null
) {
    /**
     * Flow of all file metadata stored in the database.
     */
    val allFiles: Flow<List<FileItem>> = fileDao.getAllFiles()
        .map { entities -> entities.map { it.toDomain() } }
        .stateIn(
            scope = repositoryScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    /**
     * Flow of the total count of files in the system.
     */
    val totalFileCount: Flow<Int> = fileDao.getTotalFileCount()

    // 2. Sync Status State
    private val _scanPhase = MutableStateFlow(ScanPhase.Idle)
    val scanPhase = _scanPhase.asStateFlow()
    private val _isSyncing = MutableStateFlow(false)

    /**
     * Flow indicating whether a background sync is currently in progress.
     */
    val isSyncing: StateFlow<Boolean> = _isSyncing.asStateFlow()

    /**
     * Triggers the platform-specific incremental sync.
     * Updates the database, which automatically refreshes all observing UIs.
     */
    fun startIncrementalSync() {
        if (!_isSyncing.compareAndSet(expect = false, update = true)) return

        _scanPhase.value = ScanPhase.Running
        repositoryScope.launch {
            try {
                _scanPhase.value = when (scanner.syncRoot()) {
                    FileAccess.Ready -> ScanPhase.Completed
                    FileAccess.Partial, FileAccess.Restricted -> ScanPhase.Partial
                    FileAccess.Unavailable, FileAccess.Missing -> ScanPhase.Unavailable
                    FileAccess.Error -> ScanPhase.Failed
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _scanPhase.value = ScanPhase.Failed
            }
        }.invokeOnCompletion { failure ->
            if (failure != null) _scanPhase.value = ScanPhase.Interrupted
            _isSyncing.value = false
        }
    }

    /**
     * Targeted query for specific categories used in ViewModels.
     */
    fun getFilesByParent(path: String): Flow<List<FileItem>> {
        return fileDao.getFilesByParent(path).map { entities ->
            entities.map { it.toDomain() }
        }
    }

    fun directorySnapshot(path: String) = fileDao.directoryChanges()
        .conflate().map { fileDao.directorySnapshot(path) }.distinctUntilChanged().flowOn(Dispatchers.Default)

    fun observeDirectoryStatus(path: String) = fileDao.observeDirectory(path)

    fun observeSecondLevel(path: String): Flow<List<FileItem>> =
        fileDao.observeSecondLevel(path).map { entries -> entries.map { it.toDomain() } }

    fun observeChildDirectoryStatuses(path: String) = fileDao.observeChildDirectoryStatuses(path)

    val scanVolumes = fileDao.observeVolumes()

    fun observeFilesWithTags(path: String): Flow<List<FileWithTags>> =
        fileDao.observeFilesWithTags(path).map { rows -> rows.map { it.toDomain() } }

    fun observeSearchWithTags(query: String): Flow<List<FileWithTags>> =
        fileDao.observeSearchWithTags(query).map { rows -> rows.map { it.toDomain() } }

    val indexTotals = fileDao.observeIndexTotals().distinctUntilChanged()

    fun categoryTotals(volume: String?, recentSince: Long) = fileDao.observeCategoryTotals(
        volume?.trimEnd('/')?.plus("/") ?: "", volume?.trimEnd('/')?.plus("0"), recentSince
    ).distinctUntilChanged()

    suspend fun appSources(paths: List<String>): Map<String, AppSource> =
        paths.chunked(300).flatMap { fileDao.appSources(it) }.distinctBy { it.path }.associateBy { it.path }

    fun groups(query: ClassifyQuery) = fileDao.classifyGroups(query.groups()).distinctUntilChanged()

    suspend fun position(query: ClassifyQuery, key: String) = fileDao.classifyPosition(query.position(key))

    fun window(query: ClassifyQuery, offset: Int) = fileDao.classifyWindow(query.window(offset, 300))
        .map { rows -> rows.map { it.toDomain() } }.distinctUntilChanged().flowOn(Dispatchers.Default)

    fun classifyPage(volume: String?, category: String?, subcategory: String?, recentSince: Long,
        search: String, sort: String, limit: Int, offset: Int = 0): Flow<List<FileItem>> =
        fileDao.observeClassifyPage(volume?.trimEnd('/')?.plus("/") ?: "", volume?.trimEnd('/')?.plus("0"),
            category?.takeUnless { it == "LargeFiles" || it == "RecentFiles" },
            subcategory?.takeUnless { it.endsWith("_all") }, recentSince.takeIf { category == "RecentFiles" },
            category == "LargeFiles", search, sort, limit, offset)
            .distinctUntilChanged().map { rows -> rows.map { it.toDomain() } }.flowOn(Dispatchers.Default)

    fun organizePage(scope: StorageScope, search: String, include: Set<Long>, exclude: Set<Long>,
        untagged: Boolean, limit: Int, offset: Int): Flow<List<FileWithTags>> {
        val rows = when (scope) {
            is StorageScope.Folder -> fileDao.folderPage(scope.path, limit, offset)
            else -> fileDao.observeOrganizePage(null, search, include, exclude, include.size,
                untagged, limit, scope.root, offset)
        }
        return rows.distinctUntilChanged().map { page -> page.map { it.toDomain() } }.flowOn(Dispatchers.Default)
    }

    /**
     * Lists files directly from the OS file system in real-time.
     *
     * @param path The directory path to list.
     * @return List of [FileItem] entries in the directory.
     */
    fun getRealTimeFiles(path: String): List<FileItem> {
        return try {
            fileProvider.listFiles(path)
        } catch (e: Exception) {
            emptyList()
        }
    }

    /**
     * Global search across all indexed files.
     */
    fun searchFiles(query: String): Flow<List<FileItem>> {
        return fileDao.searchFiles(query).map { entities ->
            entities.map { it.toDomain() }
        }
    }

    /**
     * Returns the base path currently being scanned.
     */
    fun getScannedPath(): String {
        return fileProvider.getRootPath()
    }

    /**
     * Returns metrics and location information for the primary detected storage.
     */
    fun getStorageLocationInfo(): StorageLocationInfo {
        return fileProvider.getStorageLocationInfo()
    }

    /**
     * Returns metrics and location information for all detected accessible storage volumes.
     */
    fun getStorageLocations(): List<StorageLocationInfo> {
        return fileProvider.getStorageLocations()
    }

    /**
     * Lists files from the OS in real-time and enriches them with tag data from the DB.
     * @param path The directory path to list.
     */
    fun getRealTimeFilesWithTags(path: String): Flow<List<FileWithTags>> = flow {
        val realFiles = fileProvider.listFiles(path)
        val tagsByPath = realFiles.map { it.path }
            .chunked(TAG_PATH_BATCH_SIZE)
            .flatMap { paths -> fileDao.getTagsForPaths(paths) }
            .groupBy({ it.path }, { it.tag.toDomain() })
        emit(realFiles.map { file -> FileWithTags(file, tagsByPath[file.path].orEmpty()) })
    }.flowOn(Dispatchers.IO)

    // --- Tag Operations ---

    /**
     * Returns a flow of all available tags.
     */
    fun getAllTags(): Flow<List<Tag>> = fileDao.getAllTags().map { entities ->
        entities.map { it.toDomain() }
    }

    /**
     * Adds a new tag with the given name and color.
     */
    suspend fun addTag(name: String, colorHex: String) {
        if (privacy?.filesProtected() == true) return
        fileDao.insertTag(com.example.androidmaiden.data.local.Tag(name = name, colorHex = colorHex))
    }

    /**
     * Updates an existing tag.
     */
    suspend fun updateTag(tag: Tag) {
        if (privacy?.filesProtected() == true) return
        fileDao.insertTag(com.example.androidmaiden.data.local.Tag.fromDomain(tag))
    }

    /**
     * Removes a tag.
     */
    suspend fun removeTag(tag: Tag) {
        if (privacy?.filesProtected() == true) return
        fileDao.deleteTag(com.example.androidmaiden.data.local.Tag.fromDomain(tag))
    }

    /**
     * Returns a flow of a file and its associated tags.
     */
    fun getFileWithTags(path: String): Flow<FileWithTags?> = fileDao.getFileWithTags(path).map { 
        it?.toDomain()
    }

    /**
     * Returns a flow of a tag and all files associated with it.
     */
    fun getTagWithFiles(tagId: Long): Flow<List<FileItem>> = fileDao.getTagWithFiles(tagId).map { 
        it?.files?.map { entity -> entity.toDomain() } ?: emptyList()
    }

    /**
     * Associates a tag with a file.
     */
    suspend fun addTagToFile(path: String, tagId: Long) {
        if (privacy?.filesProtected() == true) return
        fileDao.insertFileTagXRef(FileTagXRef(path, tagId))
    }

    /**
     * Removes the association between a tag and a file.
     */
    suspend fun removeTagFromFile(path: String, tagId: Long) {
        if (privacy?.filesProtected() == true) return
        fileDao.deleteFileTagXRef(FileTagXRef(path, tagId))
    }
}
