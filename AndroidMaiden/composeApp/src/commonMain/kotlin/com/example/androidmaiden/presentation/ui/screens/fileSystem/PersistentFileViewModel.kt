package com.example.androidmaiden.presentation.ui.screens.fileSystem

import androidx.lifecycle.viewModelScope
import com.example.androidmaiden.core.experimental.time.TimeProvider
import com.example.androidmaiden.core.util.FileTypeUtils
import com.example.androidmaiden.core.util.FileTypeUtils.getExtensionType
import com.example.androidmaiden.data.repository.FileRepository
import com.example.androidmaiden.domain.model.FileItem
import com.example.androidmaiden.domain.model.StorageLocationInfo
import com.example.androidmaiden.presentation.ui.features.fileSys.ViewMode
import com.example.androidmaiden.presentation.viewmodel.BaseViewModel
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlin.time.Duration.Companion.days

/**
 * Data class for basic storage usage statistics.
 */
data class StorageStats(
    val totalSize: Long = 0L,
    val fileCount: Int = 0,
    val folderCount: Int = 0
)

/**
 * Initial empty categories based on definitions.
 */
val initialCategories =
    (FileCategoryDefinitions.categoryDefinitions + FileCategoryDefinitions.analysisDefinitions)
        .map { def ->
            FileCategory(name = def.name, icon = def.icon, type = def.type)
        }

/**
 * ViewModel for persistent file classification, sub-classification, and management.
 */
class PersistentFileViewModel(
    val repository: FileRepository,
    private val timeProvider: TimeProvider
) : BaseViewModel() {

    /**
     * Flow of the repository's sync status.
     */
    val isSyncing: StateFlow<Boolean> = repository.isSyncing

    /**
     * Flow of detected storage location metrics (Internal Storage vs External SD Card).
     */
    val storageLocationInfo: StateFlow<StorageLocationInfo> = flow {
        emit(repository.getStorageLocationInfo())
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = repository.getStorageLocationInfo()
    )

    /**
     * Flow of all detected storage locations (Internal Storage, External SD Card, USB, etc.).
     */
    val storageLocations: StateFlow<List<StorageLocationInfo>> = flow {
        emit(repository.getStorageLocations())
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = repository.getStorageLocations()
    )

    private val _selectedStoragePath = MutableStateFlow<String?>(null)

    /**
     * Actively selected storage location path. Defaults to primary internal storage path when null.
     */
    val selectedStoragePath: StateFlow<String?> = _selectedStoragePath.asStateFlow()

    /**
     * Flow of calculated storage statistics.
     */
    val storageStats: StateFlow<StorageStats> = repository.allFiles
        .map { list ->
            StorageStats(
                totalSize = list.sumOf { it.size },
                fileCount = list.count { !it.isDirectory },
                folderCount = list.count { it.isDirectory }
            )
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = StorageStats()
        )

    /**
     * Flow of processed file categories with file lists, counts, and smart subcategory breakdowns.
     */
    val categories: StateFlow<List<FileCategory>> = combine(repository.allFiles, selectedStoragePath) { files, path ->
        if (path == null) files else files.filter { it.path == path || it.path.startsWith(path.trimEnd('/') + "/") }
    }.conflate()
        .map { metadataList ->
            if (metadataList.isEmpty()) {
                initialCategories 
            } else {
                processMetadata(metadataList)
            }
        }
        .flowOn(Dispatchers.Default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = initialCategories 
        )

    private val _searchQuery = MutableStateFlow("")

    /**
     * Current search query string.
     */
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    /**
     * Flow of search results from the repository.
     */
    @OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
    val searchResults: StateFlow<List<FileItem>> = _searchQuery
        .debounce(300)
        .flatMapLatest { query ->
            if (query.length < 2) flowOf(emptyList())
            else repository.searchFiles(query)
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    /**
     * Flow of the current base path being scanned.
     */
    val currentScannedPath: StateFlow<String?> = flow {
        emit(repository.getScannedPath())
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    private val _selectedCategory = MutableStateFlow<FileCategory?>(null)

    /**
     * The currently selected file category for detailed view.
     */
    val selectedCategory: StateFlow<FileCategory?> = _selectedCategory.asStateFlow()

    private val _selectedSubcategoryId = MutableStateFlow<String?>(null)

    /**
     * Active subcategory filter ID (e.g., "audio_music", "doc_pdf").
     */
    val selectedSubcategoryId: StateFlow<String?> = _selectedSubcategoryId.asStateFlow()

    /**
     * Flow of files in the selected category filtered by the active subcategory.
     */
    val filteredCategoryFiles: StateFlow<List<FileItem>> = combine(selectedCategory, selectedSubcategoryId) { category, subId ->
        if (category == null) emptyList()
        else FileTypeUtils.filterFilesBySubcategory(category.type, subId, category.files)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    private val _viewMode = MutableStateFlow(ViewMode.GRID)

    /**
     * The current view mode (List or Grid). Default is Grid view mode.
     */
    val viewMode: StateFlow<ViewMode> = _viewMode.asStateFlow()

    /**
     * Selects a category to display and resets any active subcategory filter.
     */
    fun selectCategory(category: FileCategory?) {
        _selectedCategory.value = category
        _selectedSubcategoryId.value = null
    }

    /**
     * Selects an active storage location volume by its root path.
     *
     * @param path Root path of the storage volume.
     */
    fun selectStorageLocation(path: String?) {
        _selectedStoragePath.value = path
    }

    /**
     * Selects an active subcategory filter ID for the current category.
     */
    fun selectSubcategory(subcategoryId: String?) {
        _selectedSubcategoryId.value = subcategoryId
    }

    /**
     * Sets the UI view mode.
     */
    fun setViewMode(mode: ViewMode) {
        _viewMode.value = mode
    }

    /**
     * Updates the global search query.
     */
    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    /**
     * Triggers an incremental sync via the repository.
     */
    fun startSync() {
        repository.startIncrementalSync()
    }

    /**
     * Deletes a file by its path.
     */
    fun deleteFile(path: String) {
        viewModelScope.launch {
            repository.deleteFile(path)
        }
    }

    /**
     * Renames a file.
     */
    fun renameFile(oldPath: String, newName: String) {
        viewModelScope.launch {
            repository.renameFile(oldPath, newName)
        }
    }

    /**
     * Processes raw metadata into categorized lists with calculated subcategories.
     */
    private fun processMetadata(list: List<FileItem>): List<FileCategory> {
        val allFilesOnly = list.filter { !it.isDirectory }
        val groups = allFilesOnly.groupBy { getExtensionType(it.name) }

        val classificationCategories = FileCategoryDefinitions.categoryDefinitions.map { def ->
            val items = groups[def.type] ?: emptyList()
            val subcategories = FileTypeUtils.calculateSubcategoriesForCategory(def.type, items)
            FileCategory(
                name = def.name,
                icon = def.icon,
                type = def.type,
                count = items.size,
                totalSizeBytes = items.sumOf { it.size },
                files = items,
                subcategories = subcategories
            )
        }

        val nowMillis = timeProvider.nowMillis()
        val sevenDaysAgo = nowMillis - 7.days.inWholeMilliseconds
        val largeFileThreshold = 50 * 1024 * 1024L

        val analysisCategories = FileCategoryDefinitions.analysisDefinitions.map { def ->
            val filteredFiles = when (def.type) {
                "LargeFiles" -> allFilesOnly.filter { it.size > largeFileThreshold }
                "RecentFiles" -> allFilesOnly.filter { it.lastModified > sevenDaysAgo }
                "Other" -> groups["Other"] ?: emptyList()
                else -> emptyList()
            }

            FileCategory(
                name = def.name,
                icon = def.icon,
                type = def.type,
                count = filteredFiles.size,
                totalSizeBytes = filteredFiles.sumOf { it.size },
                files = filteredFiles,
                subcategories = emptyList()
            )
        }

        return classificationCategories + analysisCategories
    }
}
