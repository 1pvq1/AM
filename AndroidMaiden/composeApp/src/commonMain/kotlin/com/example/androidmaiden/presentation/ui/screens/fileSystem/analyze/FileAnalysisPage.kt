package com.example.androidmaiden.presentation.ui.screens.fileSystem.analyze

import androidx.compose.runtime.*
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Modifier
import androidx.compose.material3.*
import com.example.androidmaiden.data.repository.FileDiagnosticsRepository
import com.example.androidmaiden.data.repository.SuggestionScope
import org.koin.compose.koinInject
import com.example.androidmaiden.presentation.ui.screens.fileSystem.*
import com.example.androidmaiden.presentation.ui.adaptive.LocalWindowSizeClass
import com.example.androidmaiden.presentation.ui.features.fileSys.ViewMode
import com.example.androidmaiden.domain.filesystem.SortMode
import com.example.androidmaiden.domain.filesystem.SortOrder
import com.example.androidmaiden.presentation.ui.screens.fileSystem.FileScannerViewModel
import org.koin.compose.viewmodel.koinViewModel
import kotlin.time.ExperimentalTime

/**
 * Stateful entry point for the File System Analysis feature.
 * Connects the UI to the FileScannerViewModel and manages top-level UI interaction state.
 *
 * @param onNavigateUp Callback for navigating back to the previous screen.
 */
@ExperimentalTime
@Composable
fun FileAnalysisPage(
    onNavigateUp: () -> Unit = {},
    initialFolder: String? = null
) {
    val vm: FileScannerViewModel = koinViewModel()
    LaunchedEffect(initialFolder) { initialFolder?.let(vm::openRealFolder) }
    val diagnostics: FileDiagnosticsRepository = koinInject()
    val openRules = LocalOpenOrganizationRules.current
    var summaryPath by remember { mutableStateOf<String?>(null) }
    val stage = LocalStageFile.current
    val scanRuns by vm.scanRuns.collectAsState(initial = emptyList())

    // --- Interaction State ---
    var viewMode by remember { mutableStateOf(ViewMode.LIST) }
    var sortMode by remember { mutableStateOf(SortMode.NAME) }
    var sortOrder by remember { mutableStateOf(SortOrder.ASC) }

    // --- ViewModel & Data ---
    val useMock = vm.useMock
    val assistantFolder = com.example.androidmaiden.presentation.ui.assistant.LocalAssistantFolder.current
    SideEffect { assistantFolder?.value = vm.activeDirectory?.takeUnless { useMock } }
    val stats = vm.folderStats
    val isLoading by vm.isLoading.collectAsState()
    val loadError by vm.error.collectAsState()
    val pathStack = vm.pathStack

    val windowSizeClass = LocalWindowSizeClass.current

    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f)) {
            FileAnalysisCoordinator(
                windowSizeClass = windowSizeClass,
                root = vm.currentDirectory,
                stats = stats,
                isLoading = isLoading,
                loadError = loadError,
                pathStack = pathStack,
                useMock = useMock,
                viewMode = viewMode,
                sortMode = sortMode,
                sortOrder = sortOrder,
                hiddenFilterMode = vm.hiddenFilterMode,
                onBack = {
                    if (!vm.navigateBack()) {
                        onNavigateUp()
                    }
                },
                onNavigateTo = { vm.navigateTo(it) },
                onToggleSource = { vm.toggleSource() },
                onViewModeChange = { viewMode = it },
                onSortModeChange = { sortMode = it },
                onSortOrderChange = { sortOrder = it },
                onHiddenFilterModeChange = { vm.updateHiddenFilterMode(it) },
                onNavigateToStackIndex = { vm.navigateToStackIndex(it) },
                onShowSummary = if (useMock) null else ({ summaryPath = vm.activeDirectory }),
                statusContent = {
                    if (!useMock) {
                        val status = vm.directoryStatus
                        val path = vm.activeDirectory
                        val run = scanRuns.filter { it.scope == path }.maxByOrNull { it.startedAt }
                        val coverage = run?.state?.takeIf {
                            it in setOf("Error", "Interrupted", "Partial") &&
                                (run.finishedAt ?: 0L) >= (status?.lastAttemptAt ?: 0L)
                        } ?: status?.state
                        val state = if (run?.state == "Running") FileContentState.Scanning
                            else fileContentState(coverage, vm.currentDirectory?.children?.size ?: 0,
                                isLoading, status?.verifiedEntries)
                        FileContentStatus(state,
                            coverage, status?.lastSuccessfulAt, vm::startSync, LocalRequestFileAccess.current,
                            attemptAt = status?.lastAttemptAt ?: run?.finishedAt, scope = path,
                            reason = if (run?.state == "Interrupted") "Interrupted" else status?.reason)
                    }
                }
            )
        }
    }

    summaryPath?.let { path ->
        AnalysisFolderSheet(path, diagnostics, onDismiss = { summaryPath = null },
            onJump = { folder -> summaryPath = null; vm.jumpToPath(folder) }, onStage = stage,
            onSuggestions = openRules?.let { open -> {
                summaryPath = null
                open(SuggestionScope(path), false)
            } })
    }
}
