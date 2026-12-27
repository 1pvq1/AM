package com.example.androidmaiden.presentation.ui.screens.fileSystem.clean

import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import com.example.androidmaiden.presentation.ui.screens.fileSystem.LocalFileWorkspace
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.example.androidmaiden.presentation.ui.screens.fileSystem.FileClearViewModel
import org.koin.compose.viewmodel.koinViewModel

@Composable
fun FileCleanPage(onBack: () -> Unit, onAnalyze: ((String) -> Unit)? = null) {
    val viewModel: FileClearViewModel = koinViewModel()
    val state by viewModel.state.collectAsState()
    val days by viewModel.downloadDays.collectAsState(180)
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.checkAccess() }
    val rules by viewModel.rules.collectAsState(emptyList())
    val bin by viewModel.bin.collectAsState(emptyList())
    val legacy by viewModel.legacy.collectAsState(emptyList())
    val workspace = LocalFileWorkspace.current
    val scope = rememberCoroutineScope()
    FileCleanContent(state, rules, bin, legacy, onBack,
        onCancelReview = viewModel::cancelReview, downloadDays = days, loadPage = viewModel::page, onVerifyStorage = viewModel::verifyStorage,
        onRefresh = { viewModel.review() },
        onVerify = { viewModel.review(checkDuplicates = true) },
        onStage = viewModel::stage,
        onRestore = viewModel::restore,
        onPurge = viewModel::purge,
        onProtectPath = viewModel::protectPath,
        onAddPath = viewModel::protectPath,
        onProtectApp = viewModel::protectApp,
        onRemoveRule = viewModel::removeRule,
        onStageForOrganize = workspace?.let { repo ->
            { item -> item.reviewed?.let { source ->
                scope.launch { repo.stage(item.file.path, source.identity) }
            } }
        }, onAnalyze = onAnalyze)

}
