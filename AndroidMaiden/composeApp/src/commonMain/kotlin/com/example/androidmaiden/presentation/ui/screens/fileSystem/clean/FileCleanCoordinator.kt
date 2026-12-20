package com.example.androidmaiden.presentation.ui.screens.fileSystem.clean

import androidx.compose.material3.Surface
import com.example.androidmaiden.data.local.CleanReview
import com.example.androidmaiden.data.local.FolderIndexEntry
import com.example.androidmaiden.data.repository.CleanupFinding
import androidx.compose.runtime.Composable
import com.example.androidmaiden.data.local.CleanTotal
import com.example.androidmaiden.data.repository.CleanupReason
import com.example.androidmaiden.domain.model.ThemeMode
import com.example.androidmaiden.presentation.ui.screens.fileSystem.CleanupUiState
import com.example.androidmaiden.presentation.ui.theme.AppTheme
import org.jetbrains.compose.ui.tooling.preview.Preview

@Preview(name = "Clean compact", widthDp = 360, heightDp = 800)
@Preview(name = "Clean wide", widthDp = 900, heightDp = 800)
@Composable
fun FileCleanPreview() = CleanSample(false)

@Composable
internal fun CleanSample(detail: Boolean) {
    AppTheme(themeMode = ThemeMode.DARK) {
        Surface {
            FileCleanContent(
                initialCategory = if (detail) CleanupReason.OlderDownload else null,
                loadPage = { _, _, _, _, _ ->
                    listOf(CleanupFinding(FolderIndexEntry("/primary/Download/Report.pdf", "Report.pdf", false,
                        180_000_000, 1_670_000_000_000, false), CleanupReason.OlderDownload))
                },
                state = CleanupUiState(review = CleanReview("all", "sample", 1_765_405_800_000,
                    "Ready", 0, 180, true, "{}"), totals = listOf(
                    CleanTotal(CleanupReason.OlderDownload.name, 1, 180_000_000),
                    CleanTotal(CleanupReason.Duplicate.name, 12, 12_000_000),
                    CleanTotal(CleanupReason.PossibleRemnant.name, 9, 4_000_000),
                    CleanTotal(CleanupReason.EmptyFile.name, 3, 0),
                    CleanTotal(CleanupReason.Empty.name, 12, 0)
                ), busy = false),
                rules = emptyList(), bin = emptyList(), legacy = emptyList(), onBack = {},
                onRefresh = {}, onVerify = {}, onStage = {}, onRestore = {}, onPurge = {},
                onProtectPath = {}, onAddPath = {}, onProtectApp = {}, onRemoveRule = {}, onStageForOrganize = null
            )
        }
    }
}
