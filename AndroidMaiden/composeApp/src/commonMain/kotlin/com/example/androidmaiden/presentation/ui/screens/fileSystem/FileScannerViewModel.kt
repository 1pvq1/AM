package com.example.androidmaiden.presentation.ui.screens.fileSystem

import androidx.compose.runtime.*
import androidx.lifecycle.viewModelScope
import com.example.androidmaiden.core.experimental.time.TimeProvider
import com.example.androidmaiden.data.repository.FileRepository
import com.example.androidmaiden.data.repository.FileWorkspaceRepository
import com.example.androidmaiden.data.local.FileScanDirectory
import com.example.androidmaiden.data.repository.SettingsRepository
import com.example.androidmaiden.domain.model.*
import com.example.androidmaiden.domain.service.AndroidFolderExplainer
import com.example.androidmaiden.core.util.FileTypeUtils
import com.example.androidmaiden.presentation.ui.screens.fileSystem.analyze.simFileNode
import com.example.androidmaiden.presentation.viewmodel.BaseViewModel
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

/**
 * Data class representing statistics for a folder's content.
 *
 * @param typeDistribution Map of file extensions/types to total bytes.
 * @param totalSize Total byte size of all files in the current folder.
 * @param fileCount Total number of files in the current folder.
 * @param folderCount Total number of sub-folders in the current folder.
 */
data class FolderAnalysisStats(
    val typeDistribution: Map<String, Long> = emptyMap(),
    val totalSize: Long = 0L,
    val fileCount: Int = 0,
    val folderCount: Int = 0
)

/**
 * Filter extension function to filter [FileSysNode] lists based on [HiddenFilterMode].
 */
fun List<FileSysNode>.filterByHiddenMode(mode: HiddenFilterMode): List<FileSysNode> {
    return when (mode) {
        HiddenFilterMode.SHOW_ALL -> this
        HiddenFilterMode.EXCLUDE_HIDDEN -> filter { !it.name.startsWith(".") }
        HiddenFilterMode.ONLY_HIDDEN -> filter { it.name.startsWith(".") }
    }
}

/**
 * ViewModel for the File System Analysis screen.
 * Handles navigation, file operations, simulated and real data mapping, content analysis, and hidden file filtering.
 */
class FileScannerViewModel(
    val repository: FileRepository,
    private val timeProvider: TimeProvider,
    private val settingsRepository: SettingsRepository? = null,
    private val workspace: FileWorkspaceRepository? = null
) : BaseViewModel() {

    private val defaultRoot: String get() = repository.getScannedPath()
    private val mockRootPath = "/"

    /**
     * The current directory node being displayed.
     */
    var currentDirectory by mutableStateOf<FileSysNode?>(null)
        private set

    /**
     * Current system hidden files filter mode (Show All, Exclude Hidden, or Hidden Only).
     */
    var hiddenFilterMode by mutableStateOf(HiddenFilterMode.SHOW_ALL)
        private set

    /**
     * Statistics for the current directory's content.
     */
    var folderStats by mutableStateOf(FolderAnalysisStats())
        private set

    /**
     * Whether to use mock data for demonstration purposes.
     */
    var useMock by mutableStateOf(true)
        private set

    /**
     * The navigation stack of paths to support "back" functionality and breadcrumbs.
     */
    private val _pathStack = mutableStateListOf<String>()
    val pathStack: List<String> get() = _pathStack

    /**
     * Observes real data from the repository for the current path.
     */
    private var directoryJob: Job? = null

    var directoryStatus by mutableStateOf<FileScanDirectory?>(null)
        private set

    private var initialized = false
    private var scopeRefresh: Job? = null
    val scanRuns = workspace?.scanRuns ?: flowOf(emptyList())

    var activeDirectory by mutableStateOf<String?>(null)
        private set

    private fun saveWorkspace(path: String) {
        if (!initialized) return
        val storage = workspace ?: return
        val simulated = useMock
        val pendingPath = if (simulated) null else path
        viewModelScope.launch {
            storage.saveSetting("analyze_simulated", simulated.toString())
            pendingPath?.let { storage.saveSetting("analyze_folder", it) }
        }
    }

    init {
        viewModelScope.launch {
            val saved = workspace?.settings?.first()
            if (initialized) return@launch
            useMock = saved?.get("analyze_simulated") != "false"
            val path = if (useMock) mockRootPath else saved?.get("analyze_folder") ?: defaultRoot
            if (!useMock && path.startsWith(defaultRoot.trimEnd('/') + "/")) {
                var ancestor = defaultRoot
                for (segment in path.removePrefix(defaultRoot).trimStart('/').split('/')) {
                    ancestor = "$ancestor/$segment"
                    _pathStack.add(ancestor)
                }
            }
            loadDirectory(path)
            initialized = true
        }

        settingsRepository?.let { settings ->
            viewModelScope.launch {
                settings.controlAppearanceConfig.collect { config ->
                    updateHiddenFilterMode(config.hiddenFilterMode)
                }
            }
        }
    }

    /**
     * Updates the hidden files filter mode and recalculates stats.
     */
    fun updateHiddenFilterMode(mode: HiddenFilterMode) {
        hiddenFilterMode = mode
        currentDirectory?.let { dir ->
            val filteredChildren = dir.children.filterByHiddenMode(mode)
            calculateStats(filteredChildren)
        }
    }

    /**
     * Triggers a manual sync of the real file system.
     */
    fun startSync() {
        val path = activeDirectory ?: return
        if (useMock || scopeRefresh?.isActive == true) return
        val storage = workspace ?: return
        scopeRefresh = viewModelScope.launch { storage.refreshSubtree(path) }
    }

    /**
     * Toggles between mock data and real device data from the Room database.
     */
    fun toggleSource() {
        useMock = !useMock
        _pathStack.clear()
        loadDirectory(if (useMock) mockRootPath else defaultRoot)
    }

    /**
     * Navigates into a sub-folder.
     * Prevents duplicate path stacking and ensures navigation only happens for folders.
     *
     * @param node The folder node to enter.
     */
    fun navigateTo(node: FileSysNode) {
        if (node.isFolder) {
            val targetPath = node.path ?: node.name
            if (_pathStack.lastOrNull() != targetPath) {
                _pathStack.add(targetPath)
                loadDirectory(targetPath)
            }
        }
    }

    /**
     * Navigates to a specific folder in the path stack (Breadcrumb segment click).
     *
     * @param index The index in the path stack to jump to, or -1 for root.
     */
    fun navigateToStackIndex(index: Int) {
        if (index >= 0 && index < _pathStack.size) {
            val targetPath = _pathStack[index]
            while (_pathStack.size > index + 1) {
                _pathStack.removeAt(_pathStack.size - 1)
            }
            loadDirectory(targetPath)
        } else if (index == -1) {
            _pathStack.clear()
            loadDirectory(if (useMock) mockRootPath else defaultRoot)
        }
    }

    /**
     * Navigates back to the parent directory.
     *
     * @return True if back navigation was handled within the stack, false if at root.
     */
    fun navigateBack(): Boolean {
        if (_pathStack.isNotEmpty()) {
            _pathStack.removeAt(_pathStack.size - 1)
            val parentPath = if (_pathStack.isEmpty()) {
                if (useMock) mockRootPath else defaultRoot
            } else {
                _pathStack.last()
            }
            loadDirectory(parentPath)
            return true
        }
        return false
    }

    /**
     * Loads a directory by path and triggers analysis.
     *
     * @param path The absolute path or simulated path to load.
     */
    fun openRealFolder(path: String) {
        initialized = true
        useMock = false
        jumpToPath(path)
    }

    fun jumpToPath(path: String) {
        val target = path.trimEnd('/').ifEmpty { "/" }
        _pathStack.clear()
        val prefix = defaultRoot.trimEnd('/') + "/"
        if (target.startsWith(prefix)) {
            var parent = defaultRoot
            for (part in target.removePrefix(prefix).split('/')) {
                parent = "$parent/$part"
                _pathStack.add(parent)
            }
        } else if (target != defaultRoot) {
            _pathStack.add(target)
        }
        loadDirectory(target)
    }

    fun loadDirectory(path: String = defaultRoot) {
        activeDirectory = path
        _isLoading.value = true
        _error.value = null
        directoryJob?.cancel()
        directoryStatus = null
        currentDirectory = null
        saveWorkspace(path)
        directoryJob = if (useMock) loadMockDirectory(path) else loadRealDirectory(path)
    }

    /**
     * Loads mock directory data by searching for the target path in the simulated tree hierarchy.
     *
     * @param path The path to resolve in the mock file system.
     */
    private fun loadMockDirectory(path: String) =
        viewModelScope.launch(Dispatchers.Default) {
            try {
                val fullTree = simFileNode()
                val targetNode = if (path == mockRootPath || path.isBlank()) {
                    fullTree
                } else {
                    findMockNode(fullTree, path) ?: fullTree
                }

                withContext(Dispatchers.Main) {
                    currentDirectory = targetNode
                    calculateStats(targetNode.children.filterByHiddenMode(hiddenFilterMode))
                }
            } catch (e: Exception) {
                _error.value = "Mock data error: ${e.message}"
            } finally {
                withContext(Dispatchers.Main) {
                    _isLoading.value = false
                }
            }
        }

    /**
     * Recursively searches for a node matching the target path in a simulated tree hierarchy.
     *
     * @param root The current root node to search within.
     * @param targetPath The target path string to find.
     * @return The matching [FileSysNode], or null if not found.
     */
    private fun findMockNode(root: FileSysNode, targetPath: String): FileSysNode? {
        if (root.path == targetPath || root.name == targetPath) {
            return root
        }
        for (child in root.children) {
            val found = findMockNode(child, targetPath)
            if (found != null) {
                return found
            }
        }
        return null
    }

    private fun loadRealDirectory(path: String) = viewModelScope.launch {
        launch { workspace?.refreshDirectory(path, force = false) }
        combine(
            repository.getFilesByParent(path).distinctUntilChanged(),
            repository.observeSecondLevel(path).distinctUntilChanged(),
            repository.observeChildDirectoryStatuses(path).distinctUntilChanged(),
            repository.observeDirectoryStatus(path).distinctUntilChanged()
        ) { files, nested, statuses, status ->
            status to mapMetadataToNode(path, files, nested, statuses)
        }.flowOn(Dispatchers.Default).catch {
            _error.value = "Could not load the file index"
            _isLoading.value = false
        }.collect { (status, node) ->
            directoryStatus = status
            currentDirectory = node
            calculateStats(node.children.filterByHiddenMode(hiddenFilterMode))
            _isLoading.value = false
        }
    }

    /**
     * Calculates size distribution and file/folder counts for the given nodes.
     *
     * @param nodes The child nodes to aggregate stats for.
     */
    private fun calculateStats(nodes: List<FileSysNode>) {
        val distribution = mutableMapOf<String, Long>()
        var totalSize = 0L
        var fileCount = 0
        var folderCount = 0

        nodes.forEach { node ->
            if (node.isFolder) {
                folderCount++
            } else {
                fileCount++
                val size = node.size ?: 0L
                totalSize += size
                val type = FileTypeUtils.getExtensionType(node.name)
                distribution[type] = distribution.getOrPut(type) { 0L } + size
            }
        }
        folderStats = FolderAnalysisStats(distribution, totalSize, fileCount, folderCount)
    }

    /**
     * Deletes a file or folder in real data mode.
     *
     * @param node The node to delete.
     */
    fun deleteNode(node: FileSysNode) {
        if (useMock) return
        viewModelScope.launch {
            node.path?.let { path ->
                repository.deleteFile(path)
            }
        }
    }

    /**
     * Renames a file or folder in real data mode.
     *
     * @param node The node to rename.
     * @param newName The new name for the file or folder.
     */
    fun renameNode(node: FileSysNode, newName: String) {
        if (useMock) return
        viewModelScope.launch {
            node.path?.let { path ->
                repository.renameFile(path, newName)
            }
        }
    }

    /**
     * Maps database metadata or real-time items to [FileSysNode] instances enriched with Android architectural explanations
     * and sub-folder child nodes for accurate counting.
     *
     * @param path The parent directory path.
     * @param metadataList The list of child metadata or real-time items.
     * @return The parent [FileSysNode] containing child nodes with populated sub-children.
     */
    private fun mapMetadataToNode(
        path: String,
        metadata: List<FileItem>,
        nested: List<FileItem>,
        statuses: List<FileScanDirectory>
    ): FileSysNode {
        val nestedByParent = nested.groupBy { it.parentPath }
        val statusesByPath = statuses.associateBy { it.path }
        fun toNode(file: FileItem, children: List<FileSysNode> = emptyList()) =
            FileSysNode(
                name = file.name,
                size = if (file.isDirectory) null else file.size,
                lastModified = file.lastModified,
                nodeType = if (file.isDirectory) NodeType.FOLDER else NodeType.FILE,
                path = file.path,
                dataSource = DataSource.REAL,
                description = if (file.isDirectory) AndroidFolderExplainer.explainFolder(file.path, file.name) else "",
                children = children,
                listingStatus = statusesByPath[file.path]?.let {
                    when {
                        it.state == "Ready" && it.verifiedEntries == 0 -> "Empty"
                        it.state == "Ready" && it.lastAttemptAt == null -> "Cached"
                        else -> it.state
                    }
                }
            )

        val children = metadata.map { item ->
            toNode(item, nestedByParent[item.path].orEmpty().map { toNode(it) })
        }
        val title = if (path == defaultRoot) "Internal Storage" else path.substringAfterLast('/')
        return FileSysNode(title, nodeType = NodeType.FOLDER, dataSource = DataSource.REAL,
            children = children, path = path,
            description = AndroidFolderExplainer.explainFolder(path, title))
    }
}
