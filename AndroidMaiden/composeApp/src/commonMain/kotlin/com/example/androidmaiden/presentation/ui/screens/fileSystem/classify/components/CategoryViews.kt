package com.example.androidmaiden.presentation.ui.screens.fileSystem.classify.components

import com.example.androidmaiden.presentation.privacy.LocalPrivacy
import com.example.androidmaiden.presentation.ui.screens.fileSystem.formatWorkspaceSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.ui.platform.LocalDensity
import com.example.androidmaiden.domain.model.FileHeaderPosition
import com.example.androidmaiden.presentation.ui.components.SectionHeader
import com.example.androidmaiden.presentation.ui.components.categoryColumns
import com.example.androidmaiden.presentation.ui.theme.core.withTabularFigures
import com.example.androidmaiden.presentation.ui.theme.core.AppSpacing
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.androidmaiden.presentation.ui.screens.fileSystem.formatFileNumber
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImagePainter
import coil3.compose.SubcomposeAsyncImage
import coil3.compose.SubcomposeAsyncImageContent
import com.example.androidmaiden.domain.model.AppThemeType
import com.example.androidmaiden.domain.model.ButtonDisplayStyle
import com.example.androidmaiden.domain.model.FileItem
import com.example.androidmaiden.domain.model.ThemeMode
import com.example.androidmaiden.presentation.ui.screens.fileSystem.FileCategory
import com.example.androidmaiden.presentation.ui.screens.fileSystem.FileCategoryDefinitions
import com.example.androidmaiden.presentation.ui.screens.fileSystem.initialCategories
import com.example.androidmaiden.presentation.ui.theme.AppTheme
import org.jetbrains.compose.ui.tooling.preview.Preview

/**
 * List layout for file categories.
 *
 * @param categories List of file categories to display.
 * @param onSelect Callback when a category is selected.
 * @param headerContent Optional header composable displayed above categories.
 */
@Composable
fun CategoryListView(
    categories: List<FileCategory>,
    onSelect: (FileCategory) -> Unit = {},
    headerContent: (@Composable () -> Unit)? = null
) {
    val commonTypes = remember(categories) {
        val commonTypesSet = FileCategoryDefinitions.categoryDefinitions.map { it.type }
        categories.filter { it.type in commonTypesSet }
    }
    val analysisTypes = remember(categories) {
        val analysisTypesSet = FileCategoryDefinitions.analysisDefinitions.map { it.type }
        categories.filter { it.type in analysisTypesSet }
    }
    val otherTypes = remember(categories) {
        val knownTypesSet = (FileCategoryDefinitions.categoryDefinitions + FileCategoryDefinitions.analysisDefinitions).map { it.type }
        categories.filter { it.type !in knownTypesSet }
    }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (headerContent != null) {
            item {
                headerContent()
                Spacer(Modifier.height(8.dp))
            }
        }

        if (commonTypes.isNotEmpty()) {
            item { CategoryHeader("Common Types") }
            items(commonTypes) { FileCategoryCard(it, onClick = { onSelect(it) }) }
        }

        if (analysisTypes.isNotEmpty()) {
            item { CategoryHeader("Size and Date") }
            items(analysisTypes) { FileCategoryCard(it, onClick = { onSelect(it) }) }
        }

        if (otherTypes.isNotEmpty()) {
            item { CategoryHeader("Other") }
            items(otherTypes) {
                FileCategoryCard(it, onClick = { onSelect(it) })
            }
        }
    }
}

/**
 * Wrapping chip grid for file categories.
 *
 * @param categories List of file categories to display.
 * @param onSelect Callback when a category is selected.
 * @param headerContent Optional header composable displayed above categories.
 */
@Composable
fun CategoryGridView(
    categories: List<FileCategory>,
    onSelect: (FileCategory) -> Unit = {},
    headerContent: (@Composable () -> Unit)? = null
) {
    val commonTypes = remember(categories) {
        val commonTypesSet = FileCategoryDefinitions.categoryDefinitions.map { it.type }
        categories.filter { it.type in commonTypesSet }
    }
    val analysisTypes = remember(categories) {
        val analysisTypesSet = FileCategoryDefinitions.analysisDefinitions.map { it.type }
        categories.filter { it.type in analysisTypesSet }
    }
    val otherTypes = remember(categories) {
        val knownTypesSet = (FileCategoryDefinitions.categoryDefinitions + FileCategoryDefinitions.analysisDefinitions).map { it.type }
        categories.filter { it.type !in knownTypesSet }
    }

    BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = AppSpacing.medium)) {
        val columns = categoryColumns(maxWidth.value, LocalDensity.current.fontScale, limit = 6)
        LazyVerticalGrid(
            columns = GridCells.Fixed(columns),
            contentPadding = PaddingValues(vertical = AppSpacing.small),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.small),
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.small)
        ) {
            if (headerContent != null) item(span = { GridItemSpan(maxLineSpan) }) { headerContent() }
            fun LazyGridScope.group(title: String, group: List<FileCategory>) {
                if (group.isEmpty()) return
                item(span = { GridItemSpan(maxLineSpan) }) { CategoryHeader(title) }
                items(group) { category -> FileCategoryChip(category) { onSelect(category) } }
            }
            group("Common Types", commonTypes)
            group("Size and Date", analysisTypes)
            group("Other", otherTypes)
        }
    }
}

@Composable
private fun FileCategoryChip(category: FileCategory, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = AppSpacing.small, vertical = AppSpacing.tiny),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.small)
        ) {
            Icon(
                imageVector = category.icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (category.type == "Other") "Other" else category.name,
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = when {
                        category.type == "Apps" -> "By app"
                        category.count == null -> "…"
                        category.count == 1 -> "1 file"
                        else -> "${formatFileNumber(category.count)} files"
                    },
                    style = MaterialTheme.typography.labelSmall.withTabularFigures(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

/**
 * A card showing a single file category with detailed metadata and sample file preview avatars.
 *
 * @param category The file category data.
 * @param onClick Callback when the card is clicked.
 */
@Composable
fun FileCategoryCard(category: FileCategory, onClick: () -> Unit) {
    val description = if (category.type == "Apps") "Browse related files" else if (category.count != null && category.totalSizeBytes != null) {
        val files = if (category.count == 1) "1 file" else "${formatFileNumber(category.count)} files"
        "$files • ${formatWorkspaceSize(category.totalSizeBytes)}"
    } else {
        "Calculating..."
    }

    val subcategorySummary = remember(category.subcategories) {
        val nonAll = category.subcategories.filter { !it.id.endsWith("_all") && it.count > 0 }
        if (nonAll.isNotEmpty()) {
            nonAll.take(3).joinToString(" • ") { "${it.displayName} (${it.count})" }
        } else null
    }

    ElevatedCard(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        elevation = CardDefaults.cardElevation(4.dp)
    ) {
        Row(
            Modifier
                .padding(16.dp)
                .fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = category.icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(40.dp)
            )
            Column(Modifier.weight(1f)) {
                Text(category.name, style = MaterialTheme.typography.titleMedium)
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum")
                )
                if (subcategorySummary != null) {
                    Text(
                        text = subcategorySummary,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 2.dp)
                    )
                }
            }
            if (category.files.isNotEmpty()) {
                CategoryItemPreviewsRow(files = category.files)
            }
            Icon(
                imageVector = Icons.Default.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.outline
            )
        }
    }
}

/**
 * Mini thumbnail avatars row displaying sample icons/artwork for files in a category (e.g., APK app icons, album covers).
 *
 * @param files List of [FileItem] metadata in the category.
 * @param modifier Optional layout modifier.
 */
@Composable
private fun CategoryItemPreviewsRow(files: List<FileItem>, modifier: Modifier = Modifier) {
    if (files.isEmpty()) return

    val sampleFiles = remember(files) { files.filter { !it.isDirectory }.take(3) }
    if (sampleFiles.isEmpty()) return

    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy((-6).dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        sampleFiles.forEach { file ->
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceVariant,
                border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.surface),
                modifier = Modifier.size(26.dp)
            ) {
                if (LocalPrivacy.current.hideMedia) {
                    Icon(Icons.AutoMirrored.Filled.InsertDriveFile, null)
                } else SubcomposeAsyncImage(
                    model = file.path,
                    contentDescription = LocalPrivacy.current.name(file.path, file.name, file.isDirectory),
                    modifier = Modifier.fillMaxSize().clip(CircleShape),
                    contentScale = ContentScale.Crop
                ) {
                    when (painter.state) {
                        is AsyncImagePainter.State.Success -> SubcomposeAsyncImageContent()
                        else -> {
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center
                            ) {
                                val ext = file.name.substringAfterLast(".").lowercase()
                                val icon = when (ext) {
                                    "apk" -> Icons.Default.Android
                                    "mp3", "flac", "wav", "m4a", "aac", "ogg" -> Icons.Default.Audiotrack
                                    "jpg", "jpeg", "png", "webp" -> Icons.Default.Image
                                    "mp4", "mkv", "mov" -> Icons.Default.Movie
                                    else -> Icons.AutoMirrored.Filled.InsertDriveFile
                                }
                                Icon(
                                    imageVector = icon,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Header for a section in the category list or grid.
 *
 * @param title The title of the section.
 */
@Composable
private fun CategoryHeader(title: String) {
    SectionHeader(title, position = LocalFileHeaderPosition.current)
}

internal val LocalFileHeaderPosition = compositionLocalOf { FileHeaderPosition.START }

/**
 * Light theme preview for the category list view.
 */
@Preview
@Composable
fun CategoryListViewLightPreview() {
    AppTheme(
        themeType = AppThemeType.DEFAULT,
        themeMode = ThemeMode.LIGHT,
        useDynamicColor = false,
        buttonDisplayStyle = ButtonDisplayStyle.ICON_AND_TEXT
    ) {
        Surface {
            CategoryListView(initialCategories) {}
        }
    }
}

/**
 * Dark theme preview for the category list view.
 */
@Preview
@Composable
fun CategoryListViewDarkPreview() {
    AppTheme(
        themeType = AppThemeType.DEFAULT,
        themeMode = ThemeMode.DARK,
        useDynamicColor = false,
        buttonDisplayStyle = ButtonDisplayStyle.ICON_AND_TEXT
    ) {
        Surface {
            CategoryListView(initialCategories) {}
        }
    }
}

/**
 * Light theme preview for the category grid view.
 */
@Preview
@Composable
fun CategoryGridViewLightPreview() {
    AppTheme(
        themeType = AppThemeType.DEFAULT,
        themeMode = ThemeMode.LIGHT,
        useDynamicColor = false,
        buttonDisplayStyle = ButtonDisplayStyle.ICON_AND_TEXT
    ) {
        Surface {
            CategoryGridView(initialCategories) {}
        }
    }
}

/**
 * Dark theme preview for the category grid view.
 */
@Preview
@Composable
fun CategoryGridViewDarkPreview() {
    AppTheme(
        themeType = AppThemeType.DEFAULT,
        themeMode = ThemeMode.DARK,
        useDynamicColor = false,
        buttonDisplayStyle = ButtonDisplayStyle.ICON_AND_TEXT
    ) {
        Surface {
            CategoryGridView(initialCategories) {}
        }
    }
}
