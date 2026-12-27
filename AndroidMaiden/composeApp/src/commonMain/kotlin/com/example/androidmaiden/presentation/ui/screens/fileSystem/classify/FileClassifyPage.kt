package com.example.androidmaiden.presentation.ui.screens.fileSystem.classify

import com.example.androidmaiden.data.repository.ScanPhase
import com.example.androidmaiden.presentation.ui.components.LocalNavigation
import androidx.compose.runtime.*
import com.example.androidmaiden.presentation.ui.screens.fileSystem.classify.components.LocalFileHeaderPosition
import com.example.androidmaiden.presentation.ui.screens.settings.SettingsViewModel
import androidx.compose.runtime.saveable.rememberSaveable
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.catch
import com.example.androidmaiden.platform.stringResource
import com.example.androidmaiden.domain.model.FileItem
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import com.example.androidmaiden.data.repository.SuggestionScope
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
@OptIn(FlowPreview::class)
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

    androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
        vm.resumeBrowsing()
    }
    val volumeError by vm.volumeError.collectAsState()
    val phase by vm.repository.scanPhase.collectAsState()
    val storageLocations by vm.storageLocations.collectAsState()
    val selectedStoragePath by vm.selectedStoragePath.collectAsState()

    // Local UI state
    var isSearchActive by remember { mutableStateOf(false) }

    val nav = LocalNavigation.current
    val workspace = LocalFileWorkspace.current
    val access = LocalRequestFileAccess.current
    val openRules = LocalOpenOrganizationRules.current
    val scope = rememberCoroutineScope()
    val volumes by vm.repository.scanVolumes.collectAsState(initial = emptyList())
    val scan = volumes.firstOrNull { it.path == (selectedStoragePath ?: vm.repository.getScannedPath()) }
    var restoredCategory by remember { mutableStateOf<String?>(null) }

    fun save(key: String, value: String) { scope.launch { workspace?.saveSetting(key, value) } }

    LaunchedEffect(workspace) {
        val settings = workspace?.settings?.first().orEmpty()
        vm.selectStorageLocation(settings["classify_volume"]?.takeIf { it.isNotEmpty() })
        ViewMode.entries.firstOrNull { it.name == settings["classify_view"] }?.let(vm::setViewMode)
        restoredCategory = nav?.shortcut?.category ?: settings["classify_category"]?.takeIf { it.isNotEmpty() }
        if (vm.repository.scanVolumes.first().isEmpty()) vm.startSync()
    }

    val settledSearch by remember(vm) { snapshotFlow { searchQuery }.debounce(250) }.collectAsState("")
    val searchPageSize = BrowsePageSize
    var searchOffset by key(settledSearch, selectedStoragePath) { rememberSaveable { mutableIntStateOf(0) } }
    var searchRetry by remember(settledSearch, selectedStoragePath) { mutableIntStateOf(0) }
    var searchFailure by remember(settledSearch, selectedStoragePath, searchRetry) { mutableStateOf(false) }
    val searchResults = if (isSearchActive && settledSearch.length >= 2) {
        key(settledSearch, selectedStoragePath) {
            val rows by remember(vm, searchOffset, searchRetry) {
                vm.page(selectedStoragePath, null, null, settledSearch, "NAME", searchPageSize + 1, searchOffset)
                    .catch { searchFailure = true }
            }.collectAsState(emptyList())
            rows
        }
    } else emptyList()
    val windowSizeClass = LocalWindowSizeClass.current

    val controls by koinViewModel<SettingsViewModel>().controlAppearanceConfig.collectAsState()
    CompositionLocalProvider(LocalFileHeaderPosition provides controls.fileHeaderPosition) {
        Box(Modifier.fillMaxSize()) {
            FileClassifyCoordinator(
                windowSizeClass = windowSizeClass,
                categories = categories,
                isSyncing = isSyncing,
                viewMode = viewMode,
                selectedCategory = categories.firstOrNull { it.type == (restoredCategory ?: selectedCategory?.type) },
                searchQuery = searchQuery,
                searchResults = searchResults.take(searchPageSize),
                isSearchActive = isSearchActive,
                storageLocations = storageLocations,
                selectedStoragePath = selectedStoragePath,
                storageLocationInfo = storageLocations.firstOrNull(),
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
                    nav?.record(it.type)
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
                categoryContent = { category ->
                    key(category.type, selectedStoragePath) {
                        if (category.type == "Apps") {
                            AppFilesPage(selectedStoragePath) {
                                restoredCategory = null
                                vm.selectCategory(null)
                                save("classify_category", "")
                            }
                        } else {
                            ClassifiedFiles(vm, category, selectedStoragePath,
                                onBack = {
                                    restoredCategory = null
                                    vm.selectCategory(null)
                                    save("classify_category", "")
                                },
                                suggestions = openRules?.let { open -> { query ->
                                    open(SuggestionScope(query), false)
                                } }
                            )
                        }
                    }
                },
                onMoreSearchResults = if (searchResults.size > searchPageSize) ({ searchOffset += searchPageSize }) else null,
                onPreviousSearchResults = if (searchOffset > 0) ({ searchOffset -= searchPageSize }) else null,
                statusContent = {
                    val status = when {
                        volumeError || phase == ScanPhase.Failed -> "Error"
                        phase == ScanPhase.Interrupted -> "Interrupted"
                        phase == ScanPhase.Unavailable -> "Unavailable"
                        else -> scan?.state
                    }
                    FileContentStatus(fileContentState(status, categories.sumOf { it.count ?: 0 }, isSyncing),
                        status, scan?.lastSuccessfulAt, requestAccess = access,
                        attemptAt = scan?.finishedAt, scope = scan?.path)
                    if (searchFailure) {
                        TextButton({ searchRetry++ }) { Text(stringResource("catalog_retry")) }
                    } else if (openRules != null && isSearchActive && settledSearch == searchQuery && settledSearch.length >= 2) {
                        TextButton(onClick = { openRules(SuggestionScope(selectedStoragePath, search = settledSearch), false) }) {
                            Text("Suggestions")
                        }
                    }
                }
            )
        }
    }
}
