@file:OptIn(kotlin.time.ExperimentalTime::class)

package com.example.androidmaiden.presentation.ui.screens.fileSystem

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.example.androidmaiden.data.local.FileMetadata
import com.example.androidmaiden.data.local.FileOrganizationRule
import com.example.androidmaiden.data.local.FileSuggestionDraft
import com.example.androidmaiden.data.local.FileSuggestionSelection
import com.example.androidmaiden.data.repository.FolderDiagnosticSummary
import com.example.androidmaiden.data.repository.SuggestionPreview
import com.example.androidmaiden.data.repository.AppBranch
import com.example.androidmaiden.data.repository.AppDescriptor
import com.example.androidmaiden.data.repository.AppFile
import com.example.androidmaiden.data.repository.AppTree
import com.example.androidmaiden.presentation.ui.screens.fileSystem.classify.AppFilesTree
import com.example.androidmaiden.presentation.ui.screens.settings.appearance.ImmersiveDisplay
import com.example.androidmaiden.presentation.ui.screens.settings.appearance.ImmersiveDisplaySetting
import com.example.androidmaiden.domain.model.FileItem
import com.example.androidmaiden.domain.model.Screen
import com.example.androidmaiden.domain.model.StorageLocationInfo
import com.example.androidmaiden.domain.model.Tag
import com.example.androidmaiden.domain.model.ThemeMode
import com.example.androidmaiden.presentation.ui.screens.fileSystem.analyze.FolderSummaryOverview
import com.example.androidmaiden.presentation.ui.screens.fileSystem.classify.components.StorageLocationsSection
import com.example.androidmaiden.presentation.ui.screens.fileSystem.clean.FileCleanPreview
import com.example.androidmaiden.presentation.ui.screens.fileSystem.dashboard.FileFeature
import com.example.androidmaiden.presentation.ui.screens.fileSystem.dashboard.FilesContent
import com.example.androidmaiden.presentation.ui.screens.fileSystem.organize.OrganizedFileRow
import com.example.androidmaiden.presentation.ui.theme.AppTheme
import org.jetbrains.skia.EncodedImageFormat
import java.io.ByteArrayInputStream
import java.nio.file.Files
import java.nio.file.Path
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalComposeUiApi::class)
class FileManagementRenderingTest {
    @Test
    fun scalesByteValuesAtEveryDecimalBoundary() {
        assertEquals("B", fileSizeUnit(17).label)
        assertEquals("B", fileSizeUnit(999).label)
        assertEquals("KB", fileSizeUnit(1_000).label)
        assertEquals("MB", fileSizeUnit(1_000_000).label)
        assertEquals("GB", fileSizeUnit(183_143_000_000).label)
        assertEquals("TB", fileSizeUnit(1_000_000_000_000).label)
    }

    @Test
    fun rendersSharedFileSurfacesAtCompactAndWideWidths() {
        val report = Path.of("build", "reports", "file-management")
        Files.createDirectories(report)
        val screens: List<Pair<String, @Composable (Boolean) -> Unit>> = listOf(
            "dashboard" to { wide ->
                FilesContent(if (wide) 2 else 1,
                    listOf(FileFeature("Organize", "Browse indexed folders", Icons.Default.Folder, Screen.FileOrganize)),
                    StorageStats(183_143_000_000, 21_993, 964), onNavigate = {},
                    statusContent = {
                        FileContentStatus(FileContentState.Partial, "Partial", 1_765_405_800_000, onRefresh = {})
                    })
            },
            "organize" to {
                Column(Modifier.fillMaxWidth()) {
                    FileContentStatus(FileContentState.Partial, "Partial", 1_765_405_800_000, onRefresh = {})
                    OrganizedFileRow(FileItem("/storage/Download/A-long-fixture-document-name.pdf",
                        "A-long-fixture-document-name.pdf", false, 1, 17_000_000, "/storage/Download"),
                        listOf(Tag(1, "Invoices", "#ffffff"), Tag(2, "2026", "#ffffff"), Tag(3, "Review", "#ffffff")),
                        showPath = false, selecting = false, staged = false, onOpen = {}, onStage = {}, onTags = {})
                }
            },
            "analysis" to {
                FolderSummaryOverview(FolderDiagnosticSummary("/storage/Download", 328, 8, 183_143_000_000,
                    mapOf("Video" to 183_143_000_000), 1_765_405_800_000, emptyList(), null, "Partial"))
            },
            "classify" to { wide ->
                StorageLocationsSection(
                    listOf(StorageLocationInfo("Primary Internal Storage", "/storage", totalBytes = 219_500_000_000,
                        usedBytes = 183_143_000_000, freeBytes = 36_357_000_000),
                        StorageLocationInfo("External SD Card Storage", "/sd", true, 128_000_000_000)),
                    selectedPath = "/storage", isCompactWidth = !wide, onStorageSelect = {}
                )
            },
            "app-files" to {
                CompositionLocalProvider(LocalStageFile provides {}) {
                    AppFilesTree(AppTree(listOf(
                        AppBranch("org.example.gallery", AppDescriptor("Example Gallery", "Photography"), listOf(
                            AppFile("/storage/emulated/0/Android/media/org.example.gallery/Long image name.jpg", 1345, "Android media folder"),
                            AppFile("/storage/emulated/0/Download/Export.jpg", 123456, "MediaStore contributor")
                        )),
                        AppBranch("org.sample.music", AppDescriptor("Music", "Audio"), listOf(
                            AppFile("/storage/emulated/0/Music/sample.wav", 32000, "MediaStore contributor")
                        ))
                    ), false), "org.example.gallery")
                }
            },
            "clean" to { FileCleanPreview() },
            "rules" to {
                OrganizationRuleRow(FileOrganizationRule("rule", "Archive large work files",
                    "/storage/emulated/0/Example Folder/Long source path", "Documents", 10_000_000, 30, 1),
                    busy = false, onPreview = {}, onEdit = {})
            },
            "suggestions" to {
                val folder = "/storage/emulated/0/Download"
                val path = "$folder/Receipt with a very long descriptive file name.pdf"
                SuggestionResults(SuggestionPreview(
                    FileSuggestionDraft(ruleId = "receipts", revision = 1, scope = folder, category = "Documents",
                        subcategory = null, search = "", evaluatedAt = 42, token = "preview"),
                    FileOrganizationRule("receipts", "Monthly receipts", folder, "Documents", 1_000, 30, 1),
                    listOf(FileMetadata(path, path.substringAfterLast('/'), false, 13, 29145, folder)),
                    listOf(FileSuggestionSelection(path = path, name = path.substringAfterLast('/'), bytes = 29145, stamp = "stamp")),
                    mapOf("$folder/changed.pdf" to "File changed since selection"),
                    path
                ), busy = false, hasPrevious = true, onPrevious = {}, onNext = {}, onSelect = { _, _ -> },
                    onRemove = {}, onStage = {}, onTags = {}, onMove = {})
            },
            "immersive-display" to { ImmersiveDisplaySetting(ImmersiveDisplay(true) {}) }
        )
        for ((width, scale, direction) in listOf(
            Triple(360, 1f, LayoutDirection.Ltr),
            Triple(360, 1.3f, LayoutDirection.Rtl),
            Triple(900, 1f, LayoutDirection.Ltr)
        )) {
            for ((name, content) in screens) {
                val scene = ImageComposeScene(width, 760, density = Density(1f, scale)) {
                    CompositionLocalProvider(LocalLayoutDirection provides direction) {
                        AppTheme(themeMode = ThemeMode.DARK) {
                            Surface(Modifier.fillMaxSize()) { content(width > 360) }
                        }
                    }
                }
                try {
                    scene.render().close()
                    val png = scene.render().use { image ->
                        requireNotNull(image.encodeToData(EncodedImageFormat.PNG)).use { it.bytes }
                    }
                    val decoded = ImageIO.read(ByteArrayInputStream(png))
                    assertEquals(width, decoded.width)
                    assertTrue(decoded.getRGB(0, 0, width, 760, null, 0, width).toSet().size > 10, name)
                    Files.write(report.resolve("$name-$width-$scale-${direction.name.lowercase()}.png"), png)
                } finally {
                    scene.close()
                }
            }
        }
    }
}
