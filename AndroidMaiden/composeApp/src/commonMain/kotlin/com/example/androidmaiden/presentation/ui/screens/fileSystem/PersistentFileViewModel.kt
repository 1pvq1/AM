package com.example.androidmaiden.presentation.ui.screens.fileSystem

import androidx.lifecycle.viewModelScope
import com.example.androidmaiden.data.repository.FileWorkspaceRepository
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import com.example.androidmaiden.core.experimental.time.TimeProvider
import com.example.androidmaiden.core.util.FileTypeUtils
import com.example.androidmaiden.data.local.FileCategoryTotals
import com.example.androidmaiden.data.repository.FileRepository
import com.example.androidmaiden.domain.model.SubcategoryInfo
import com.example.androidmaiden.domain.model.FileItem
import com.example.androidmaiden.domain.model.StorageLocationInfo
import com.example.androidmaiden.presentation.ui.features.fileSys.ViewMode
import com.example.androidmaiden.presentation.viewmodel.BaseViewModel
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import com.example.androidmaiden.data.local.RECENT_WINDOW_MS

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
    FileCategoryDefinitions.all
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

    private val refresh = MutableStateFlow(0)
    private val _volumeError = MutableStateFlow(false)
    val volumeError = _volumeError.asStateFlow()
    val storageLocations = refresh.map {
        try {
            val locations = withContext(Dispatchers.Default) { repository.getStorageLocations() }
            _volumeError.value = false
            locations
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            _volumeError.value = true
            null
        }
    }.filterNotNull().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _selectedStoragePath = MutableStateFlow<String?>(repository.getScannedPath())

    fun resumeBrowsing() {
        refresh.update { it + 1 }
    }

    /**
     * Actively selected storage location path. Defaults to primary internal storage path when null.
     */
    val selectedStoragePath: StateFlow<String?> = _selectedStoragePath.asStateFlow()

    /**
     * Flow of calculated storage statistics.
     */
    val storageStats: StateFlow<StorageStats> = repository.indexTotals
        .map { StorageStats(it.bytes, it.files, it.folders) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), StorageStats())

    private val browsingWrites = Mutex()

    internal fun saveBrowsing(workspace: FileWorkspaceRepository?, key: String, value: String, clearPosition: Boolean = false) {
        if (workspace == null) return
        viewModelScope.launch {
            browsingWrites.withLock {
                if (clearPosition) workspace.saveSetting("position_$key", "")
                workspace.saveSetting(key, value)
            }
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    internal val recentSince = refresh.flatMapLatest {
        flow {
            while (true) {
                emit(timeProvider.nowMillis() - RECENT_WINDOW_MS)
                delay(60_000)
            }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), timeProvider.nowMillis() - RECENT_WINDOW_MS)

    @OptIn(ExperimentalCoroutinesApi::class)
    val categories: StateFlow<List<FileCategory>> = combine(selectedStoragePath, recentSince) { path, since -> path to since }
        .flatMapLatest { (path, since) -> repository.categoryTotals(path, since) }
        .map(::processTotals)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), initialCategories)

    fun page(volume: String?, category: String?, subcategory: String?, search: String, sort: String, limit: Int, offset: Int) =
        repository.classifyPage(volume, category, subcategory, recentSince.value, search, sort, limit, offset)

    private val _searchQuery = MutableStateFlow("")

    /**
     * Current search query string.
     */
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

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
    }

    /**
     * Selects an active storage location volume by its root path.
     *
     * @param path Root path of the storage volume.
     */
    fun selectStorageLocation(path: String?) {
        _selectedStoragePath.value = path ?: repository.getScannedPath()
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
        resumeBrowsing()
        repository.startIncrementalSync()
    }

    private fun processTotals(totals: List<FileCategoryTotals>): List<FileCategory> {
        val byCategory = totals.groupBy { it.category }
        return FileCategoryDefinitions.all.map { definition ->
            val category = definition.type
            val rows = byCategory[category].orEmpty()
            val count = when (category) {
                "Apps" -> null
                "LargeFiles" -> totals.sumOf { it.largeCount }
                "RecentFiles" -> totals.sumOf { it.recentCount }
                else -> rows.sumOf { it.count }
            }
            val bytes = when (category) {
                "LargeFiles" -> totals.sumOf { it.largeBytes }
                "RecentFiles" -> totals.sumOf { it.recentBytes }
                else -> rows.sumOf { it.bytes }
            }
            val subcategories = FileTypeUtils.subcategories(category).map { subcategory ->
                val detail = rows.firstOrNull { it.subcategory == subcategory.id }
                val all = subcategory.id.endsWith("_all")
                SubcategoryInfo(subcategory.id, subcategory.displayName, if (all) count ?: 0 else detail?.count ?: 0,
                    (if (all) bytes else detail?.bytes ?: 0) / (1024 * 1024))
            }
            FileCategory(definition.name, definition.icon, category, count, bytes, subcategories = subcategories)
        }
    }
}
