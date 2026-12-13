package com.example.androidmaiden.presentation.ui.screens.fileSystem.clean

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.example.androidmaiden.presentation.ui.screens.fileSystem.FileClearViewModel
import com.example.androidmaiden.presentation.ui.screens.fileSystem.LocalStageFile
import org.koin.compose.viewmodel.koinViewModel

@Composable
fun FileCleanPage(onBack: () -> Unit, onAnalyze: ((String) -> Unit)? = null) {
    val viewModel: FileClearViewModel = koinViewModel()
    val state by viewModel.state.collectAsState()
    val rules by viewModel.rules.collectAsState(emptyList())
    val bin by viewModel.bin.collectAsState(emptyList())
    val legacy by viewModel.legacy.collectAsState(emptyList())
    FileCleanContent(state, rules, bin, legacy, onBack,
        onRefresh = { viewModel.review() },
        onVerify = { viewModel.review(checkDuplicates = true) },
        onStage = viewModel::stage,
        onRestore = viewModel::restore,
        onPurge = viewModel::purge,
        onProtectPath = viewModel::protectPath,
        onAddPath = viewModel::protectPath,
        onProtectApp = viewModel::protectApp,
        onRemoveRule = viewModel::removeRule,
        onStageForOrganize = LocalStageFile.current, onAnalyze = onAnalyze)
}
