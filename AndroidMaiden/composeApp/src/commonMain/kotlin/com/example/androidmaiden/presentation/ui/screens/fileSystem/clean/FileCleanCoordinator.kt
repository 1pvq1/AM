package com.example.androidmaiden.presentation.ui.screens.fileSystem.clean

import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import com.example.androidmaiden.data.local.FolderIndexEntry
import com.example.androidmaiden.data.repository.CleanupFinding
import com.example.androidmaiden.data.repository.CleanupReason
import com.example.androidmaiden.domain.model.ThemeMode
import com.example.androidmaiden.presentation.ui.screens.fileSystem.CleanupUiState
import com.example.androidmaiden.presentation.ui.theme.AppTheme
import org.jetbrains.compose.ui.tooling.preview.Preview

@Preview(name = "Clean compact", widthDp = 360, heightDp = 800)
@Preview(name = "Clean wide", widthDp = 900, heightDp = 800)
@Composable
fun FileCleanPreview() {
    val item = FolderIndexEntry("/storage/Download/Installer.apk", "Installer.apk", false, 180_000_000, 0, false)
    AppTheme(themeMode = ThemeMode.DARK) {
        Surface {
            FileCleanContent(
                state = CleanupUiState(findings = listOf(CleanupFinding(item, CleanupReason.Apk)), busy = false),
                rules = emptyList(), bin = emptyList(), legacy = emptyList(), onBack = {},
                onRefresh = {}, onVerify = {}, onStage = {}, onRestore = {}, onPurge = {},
                onProtectPath = {}, onAddPath = {}, onProtectApp = {}, onRemoveRule = {}, onStageForOrganize = null
            )
        }
    }
}
