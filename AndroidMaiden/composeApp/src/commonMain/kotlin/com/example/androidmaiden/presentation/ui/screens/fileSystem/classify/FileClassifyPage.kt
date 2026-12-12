package com.example.androidmaiden.presentation.ui.screens.fileSystem.classify

import androidx.compose.runtime.*
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Modifier
import com.example.androidmaiden.presentation.ui.screens.fileSystem.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import com.example.androidmaiden.presentation.ui.adaptive.LocalWindowSizeClass
import com.example.androidmaiden.presentation.ui.features.fileSys.ViewMode
import com.example.androidmaiden.presentation.ui.screens.fileSystem.PersistentFileViewModel
import org.koin.compose.viewmodel.koinViewModel
import kotlin.time.ExperimentalTime

/**
 * Stateful entry point for the File Classification feature.
 * Connects the UI to the PersistentFileViewModel and manages top-level UI state.
 *
 * @param onBack Callback for navigating back to the previous screen.
 */
@ExperimentalTime
@Composable
fun FileClassifyPage(onBack: () -> Unit = {}) {
    val vm: PersistentFileViewModel = koinViewModel()

    // Observe state from the ViewModel
    val categories by vm.categories.collectAsState()
    val isSyncing by vm.isSyncing.collectAsState()
    val viewMode by vm.viewMode.collectAsState()
    val selectedCategory by vm.selectedCategory.collectAsState()
    val searchQuery by vm.searchQuery.collectAsState()
    val searchResults by vm.searchResults.collectAsState()
    val storageLocationInfo by vm.storageLocationInfo.collectAsState()
    val storageLocations by vm.storageLocations.collectAsState()
    val selectedStoragePath by vm.selectedStoragePath.collectAsState()

    // Local UI state
    var isSearchActive by remember { mutableStateOf(false) }

    val workspace = LocalFileWorkspace.current
    val access = LocalRequestFileAccess.current
    val scope = rememberCoroutineScope()
    val volumes by vm.repository.scanVolumes.collectAsState(initial = emptyList())
    val scan = volumes.firstOrNull { it.path == (selectedStoragePath ?: vm.repository.getScannedPath()) }
    var restoredCategory by remember { mutableStateOf<String?>(null) }

    fun save(key: String, value: String) { scope.launch { workspace?.saveSetting(key, value) } }

    LaunchedEffect(workspace) {
        val settings = workspace?.settings?.first().orEmpty()
        vm.selectStorageLocation(settings["classify_volume"]?.takeIf { it.isNotEmpty() })
        ViewMode.entries.firstOrNull { it.name == settings["classify_view"] }?.let(vm::setViewMode)
        restoredCategory = settings["classify_category"]?.takeIf { it.isNotEmpty() }
        if (vm.repository.scanVolumes.first().isEmpty()) vm.startSync()
    }

    val windowSizeClass = LocalWindowSizeClass.current

    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f)) {
            FileClassifyCoordinator(
                windowSizeClass = windowSizeClass,
                categories = categories,
                isSyncing = isSyncing,
                viewMode = viewMode,
                selectedCategory = categories.firstOrNull { it.type == (restoredCategory ?: selectedCategory?.type) },
                searchQuery = searchQuery,
                searchResults = searchResults,
                isSearchActive = isSearchActive,
                storageLocations = storageLocations,
                selectedStoragePath = selectedStoragePath,
                storageLocationInfo = storageLocationInfo,
                onBack = onBack,
                onSync = { vm.startSync() },
                onToggleView = {
                    val nextMode = if (viewMode == ViewMode.LIST) ViewMode.GRID else ViewMode.LIST
                    vm.setViewMode(nextMode)
                    save("classify_view", nextMode.name)
                },
                onSearchOpen = { isSearchActive = true },
                onSearchClose = {
                    isSearchActive = false
                    vm.updateSearchQuery("")
                },
                onSearchQueryChange = { vm.updateSearchQuery(it) },
                onCategorySelect = {
                    restoredCategory = it.type
                    vm.selectCategory(it)
                    save("classify_category", it.type)
                },
                onCategoryBack = {
                    restoredCategory = null
                    vm.selectCategory(null)
                    save("classify_category", "")
                },
                onStorageSelect = { storage ->
                    vm.selectStorageLocation(storage.path)
                    save("classify_volume", storage.path)
                },
                onDeleteFile = { vm.deleteFile(it.path) },
                statusContent = {
                    FileContentStatus(fileContentState(scan?.state, categories.sumOf { it.count ?: 0 }, isSyncing),
                        scan?.state, scan?.lastSuccessfulAt, requestAccess = access,
                        attemptAt = scan?.finishedAt, scope = scan?.path)
                }
            )
        }
    }
}
