package com.example.androidmaiden.presentation.ui.screens.fileSystem.dashboard

import com.example.androidmaiden.data.repository.ScanPhase
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.runtime.*
import com.example.androidmaiden.presentation.ui.screens.fileSystem.*
import com.example.androidmaiden.domain.model.Screen
import com.example.androidmaiden.platform.stringResource
import com.example.androidmaiden.presentation.ui.adaptive.LocalWindowSizeClass
import com.example.androidmaiden.presentation.ui.screens.fileSystem.PersistentFileViewModel
import org.koin.compose.viewmodel.koinViewModel

/**
 * Stateful entry point for the File System Dashboard.
 * Connects to the PersistentFileViewModel to provide storage statistics and features.
 *
 * @param onNavigate Callback for navigating to different features.
 */
@Composable
fun FilesPage(onNavigate: (Screen) -> Unit) {
    val vm: PersistentFileViewModel = koinViewModel()
    val storageStats by vm.storageStats.collectAsState()
    
    val features = listOf(
        FileFeature(stringResource(id = "analyze"), stringResource(id = "analyze_description"), Icons.Default.Analytics, Screen.FileAnalysis),
        FileFeature(stringResource(id = "classify"), stringResource(id = "classify_description"), Icons.Default.Style, Screen.FileClassify),
        FileFeature(stringResource(id = "organize"), stringResource(id = "organize_description"), Icons.Default.CreateNewFolder, Screen.FileOrganize),
        FileFeature(stringResource(id = "clean"), stringResource(id = "clean_description"), Icons.Default.CleaningServices, Screen.FileClean)
    )


    val windowSizeClass = LocalWindowSizeClass.current

    val volumes by vm.repository.scanVolumes.collectAsState(initial = emptyList())
    val syncing by vm.isSyncing.collectAsState()
    val phase by vm.repository.scanPhase.collectAsState()
    val status = when {
        phase == ScanPhase.Failed -> "Error"
        phase == ScanPhase.Interrupted -> "Interrupted"
        phase == ScanPhase.Unavailable -> "Unavailable"
        volumes.isEmpty() -> null
        volumes.size == 1 -> volumes.single().state
        volumes.any { it.state != "Ready" } -> "Partial"
        else -> "Ready"
    }
    val requestAccess = LocalRequestFileAccess.current
    FilesAdaptiveCoordinator(
        windowSizeClass = windowSizeClass,
        features = features,
        storageStats = storageStats,
        onNavigate = onNavigate,
        statusContent = {
            FileContentStatus(
                fileContentState(status, storageStats.fileCount, syncing),
                status, volumes.map { it.lastSuccessfulAt ?: 0L }.minOrNull()?.takeIf { it > 0 }, vm::startSync, requestAccess,
                attemptAt = volumes.mapNotNull { it.finishedAt }.maxOrNull(), scope = null
            )
        }
    )
}
