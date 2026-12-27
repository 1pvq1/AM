package com.example.androidmaiden.presentation.ui.screens.fileSystem.classify

import com.example.androidmaiden.platform.stringResource
import com.example.androidmaiden.presentation.ui.screens.fileSystem.FileMutationActions
import com.example.androidmaiden.presentation.ui.screens.fileSystem.LocalFileActions
import com.example.androidmaiden.presentation.privacy.LocalPrivacy
import com.example.androidmaiden.presentation.privacy.ProtectionHint
import com.example.androidmaiden.presentation.ui.screens.fileSystem.formatWorkspaceSize
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import com.example.androidmaiden.presentation.ui.screens.pages.BasePage
import com.example.androidmaiden.presentation.ui.screens.pages.CompactHeader
import androidx.compose.material.icons.*
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import com.example.androidmaiden.data.local.FileOrder
import com.example.androidmaiden.data.local.ClassifyQuery
import com.example.androidmaiden.presentation.ui.theme.core.AppSpacing
import com.example.androidmaiden.presentation.ui.screens.fileSystem.LocalStageFile
import com.example.androidmaiden.presentation.ui.screens.fileSystem.FileCategoryDefinitions
import androidx.compose.ui.*
import com.example.androidmaiden.presentation.ui.theme.core.withTabularFigures
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import com.example.androidmaiden.core.util.*
import com.example.androidmaiden.domain.model.*
import com.example.androidmaiden.presentation.ui.screens.fileSystem.classify.preview.FileListPagePreviewSamples
import com.example.androidmaiden.presentation.ui.features.fileSys.*
import com.example.androidmaiden.presentation.ui.screens.fileSystem.classify.components.CategorySubcategoryTabs
import com.example.androidmaiden.presentation.ui.screens.fileSystem.classify.cells.FileCellFactory
import org.jetbrains.compose.ui.tooling.preview.*
import kotlin.time.*

/**
 * Internal state management for actions in FilesListPage.
 */
private class FileActionState {
    var file by mutableStateOf<FileItem?>(null)
    fun clear() { file = null }
}

/**
 * FilesListPage provides a detailed view of files in a specific category.
 * Supports switching between List and Grid modes, sorting, smart subcategory filtering, and basic file operations.
 *
 * @param categoryName Name of the file classification category.
 * @param files List of [FileItem] models in the category.
 * @param onBack Callback when navigating back.
 * @param subcategories List of calculated [SubcategoryInfo] filters.
 * @param selectedSubcategoryId Currently active subcategory ID.
 * @param onSelectSubcategory Callback when selecting a subcategory filter.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalTime::class, ExperimentalFoundationApi::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun FilesListPage(
    categoryName: String, 
    files: List<FileItem>, 
    onBack: () -> Unit,
    subcategories: List<SubcategoryInfo> = emptyList(),
    selectedSubcategoryId: String? = null,
    onSelectSubcategory: (String?) -> Unit = {},
    window: BrowseWindow? = null,
    recentSince: Long = 0,
    onSuggestions: (() -> Unit)? = null
) {
    val categoryType = window?.query?.category ?: remember(categoryName) {
        when {
            categoryName.contains("Images", ignoreCase = true) -> "Images"
            categoryName.contains("Videos", ignoreCase = true) -> "Videos"
            categoryName.contains("Audio", ignoreCase = true) -> "Audio"
            categoryName.contains("Documents", ignoreCase = true) -> "Documents"
            categoryName.contains("APKs", ignoreCase = true) -> "APKs"
            categoryName.contains("Archives", ignoreCase = true) -> "Archives"
            else -> "Other"
        }
    }

    val initialMode = remember(categoryType) {
        when (categoryType) {
            "Images", "Videos", "Thumbnails", "APKs" -> ViewMode.GRID
            else -> ViewMode.LIST
        }
    }

    var viewMode by rememberSaveable { mutableStateOf(window?.mode ?: initialMode) }

    
    var gridColumns by rememberSaveable { mutableIntStateOf(window?.columns ?: 3) }
    var overflow by remember { mutableStateOf(false) }
    val available = androidx.compose.ui.platform.LocalWindowInfo.current.containerSize.width
    val narrowOther = categoryType == "Other" && with(androidx.compose.ui.platform.LocalDensity.current) {
        available < (440.dp * fontScale).roundToPx()
    }

    val protected = LocalPrivacy.current.active
    var previewFile by remember { mutableStateOf<FileItem?>(null) }
    
    // Action State Object
    val actionState = remember { FileActionState() }
    val stage = LocalStageFile.current

    // Dynamic fallback calculation of subcategories if not supplied
    val activeSubcategories = remember(files, subcategories, categoryType) {
        if (window != null || subcategories.isNotEmpty()) subcategories
        else FileTypeUtils.calculateSubcategoriesForCategory(categoryType, files)
    }

    // Local subcategory selection state if controlled internally or synced externally
    var internalSubcategoryId by remember(selectedSubcategoryId) { mutableStateOf(selectedSubcategoryId) }

    val displayedFiles = remember(files, categoryType, internalSubcategoryId, window?.query) {
        if (window != null) return@remember files
        val filtered = FileTypeUtils.filterFilesBySubcategory(categoryType, internalSubcategoryId, files)
        filtered.sortedByDescending { it.lastModified }
    }

    val title = if (categoryType == "Other" && window != null) "Other" else categoryName
    val icon = FileCategoryDefinitions.all.find { it.type == categoryType }?.icon ?: Icons.Default.Folder
    val subtitle = when (categoryType) {
        "LargeFiles" -> "Over 50 MiB"
        "RecentFiles" -> "Last 7 days"
        else -> null
    }
    BasePage(title, header = {
        CompactHeader(title, icon, onBack, subtitle, secondary = {
            if (window != null) BrowseControls(window, recentSince, activeSubcategories)
            else CategorySubcategoryTabs(activeSubcategories, internalSubcategoryId, {
                internalSubcategoryId = it
                onSelectSubcategory(it)
            })
        }) {
            IconButton(onClick = {
                viewMode = if (viewMode == ViewMode.LIST) ViewMode.GRID else ViewMode.LIST
                window?.onLayout?.invoke(viewMode, gridColumns)
            }) {
                Icon(if (viewMode == ViewMode.LIST) Icons.Default.GridView else Icons.AutoMirrored.Filled.ViewList,
                    if (viewMode == ViewMode.LIST) "Grid view" else "List view")
            }
            if ((viewMode == ViewMode.GRID && !narrowOther) || onSuggestions != null) Box {
                IconButton(onClick = { overflow = true }) { Icon(Icons.Default.MoreVert, "More options") }
                DropdownMenu(expanded = overflow, onDismissRequest = { overflow = false }) {
                    if (onSuggestions != null) DropdownMenuItem(
                        text = { Text("Suggestions") }, leadingIcon = { Icon(Icons.Default.Lightbulb, null) },
                        onClick = { overflow = false; onSuggestions() }
                    )
                    if (viewMode == ViewMode.GRID && !narrowOther) for (cols in 2..4) {
                        DropdownMenuItem(text = { Text("$cols columns") },
                            leadingIcon = { RadioButton(gridColumns == cols, onClick = null) },
                            onClick = {
                                overflow = false
                                gridColumns = cols
                                window?.onLayout?.invoke(viewMode, cols)
                            })
                    }
                }
            }
        }
    }) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            if (window?.groups?.isEmpty() ?: displayedFiles.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = "No matching files",
                        color = MaterialTheme.colorScheme.outline
                    )
                }
            } else {
                key(window?.query?.let { it.copy(recentSince = it.recentSince?.let { 0L }) }) {
                    FileCellFactory(
                        window = window,
                        viewMode = viewMode,
                        categoryType = categoryType,
                        files = displayedFiles,
                        gridColumns = if (narrowOther) 2 else gridColumns,
                        onFileClick = { if (protected) actionState.file = it else previewFile = it },
                        onFileLongClick = { actionState.file = it }
                    )
                }
            }
        }
    }

    // --- Overlays ---

    // 1. Preview
    LaunchedEffect(protected) { if (protected) previewFile = null }
    if (!protected) previewFile?.let { file ->
        FilePreviewOverlay(
            file = file,
            onDismiss = { previewFile = null }
        )
    }
    
    // 2. Actions Bottom Sheet
    actionState.file?.let { file ->
        ModalBottomSheet(
            onDismissRequest = { actionState.file = null }
        ) {
            Column(modifier = Modifier.fillMaxWidth().padding(bottom = 32.dp)) {
                ListItem(
                    headlineContent = { Text(LocalPrivacy.current.name(file.path, file.name, file.isDirectory), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    supportingContent = { Text(formatWorkspaceSize(file.size)) },
                    leadingContent = {
                        Icon(
                            imageVector = if (file.isDirectory) Icons.Default.Folder else Icons.AutoMirrored.Filled.InsertDriveFile,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                )
                HorizontalDivider()
                if (stage != null && !file.isDirectory) {
                    ListItem(headlineContent = { Text(stringResource("fm_stage_file")) },
                        modifier = Modifier.clickable { stage(file.path); actionState.file = null })
                }
                val actions = LocalFileActions.current
                if (!protected && actions != null && !file.isDirectory) {
                    ListItem(headlineContent = { Text(stringResource("fm_open_with")) },
                        modifier = Modifier.clickable { actions.open(file); actionState.file = null })
                }
                if (protected) ProtectionHint()
                else if (!file.isDirectory) FileMutationActions(file.path, file.size, file.lastModified) {
                    actionState.clear()
                }
            }
        }
    }
    

}

// --- Previews ---

@Preview
@Composable
fun FilesListPageGeneralPreview() {
    FilesListPage("General", FileListPagePreviewSamples.images, {})
}

@Preview
@Composable
fun FileListPageImagesPreview() {
    FilesListPage("Images", FileListPagePreviewSamples.images, {})
}

@Preview
@Composable
fun FileListPageVideosPreview() {
    FilesListPage("Videos", FileListPagePreviewSamples.videos, {})
}

@Preview
@Composable
fun FileListPageAudioPreview() {
    FilesListPage("Audio", FileListPagePreviewSamples.audio, {})
}

@Preview
@Composable
fun FileListPageDocumentsPreview() {
    FilesListPage("Documents", FileListPagePreviewSamples.documents, {})
}

@Preview
@Composable
fun FileListPageAPKsPreview() {
    FilesListPage("APKs", FileListPagePreviewSamples.apks, {})
}

@Preview
@Composable
fun FileListPageArchivesPreview() {
    FilesListPage("Archives", FileListPagePreviewSamples.archives, {})
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BrowseControls(window: BrowseWindow, recentSince: Long, subtypes: List<SubcategoryInfo>) {
    val q = window.query
    var filters by remember { mutableStateOf(false) }
    val count = listOf(q.subtype != null, q.tag != null, q.fileType != null, q.large,
        q.recentSince != null && q.category != "RecentFiles").count { it }
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = AppSpacing.medium),
        horizontalArrangement = Arrangement.spacedBy(AppSpacing.small),
        verticalAlignment = Alignment.CenterVertically
    ) {
        FileSortMenu(FileOrder.entries, q.order, q.descending,
            label = { it.name.lowercase().replaceFirstChar { c -> c.uppercase() } },
            onOrder = { window.onQuery(q.copy(order = it, descending = it != FileOrder.NAME)) },
            onReverse = { window.onQuery(q.copy(descending = !q.descending)) })
        FilterChip(
            selected = count > 0, onClick = { filters = true },
            leadingIcon = { Icon(Icons.Default.Tune, null, Modifier.size(18.dp)) },
            label = { Text(if (count == 0) "Filters" else "Filters · $count",
                style = MaterialTheme.typography.labelLarge.withTabularFigures()) }
        )
    }
    if (filters) ModalBottomSheet(onDismissRequest = { filters = false }) {
        FileFilters(window, recentSince, subtypes, onDismiss = { filters = false })
    }
}

@Composable
internal fun FileFilters(
    window: BrowseWindow,
    recentSince: Long,
    subtypes: List<SubcategoryInfo>,
    onDismiss: () -> Unit
) {
    val privacy = LocalPrivacy.current
    val original = window.query
    var draft by remember(original) { mutableStateOf(original) }
    val defaults = ClassifyQuery(original.category, original.volume,
        recentSince = recentSince.takeIf { original.category == "RecentFiles" },
        order = original.order, descending = original.descending)
    Column(Modifier.fillMaxWidth().padding(horizontal = AppSpacing.large)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Filters", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
            TextButton(onClick = { draft = defaults }) { Text("Reset") }
        }
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
            if (draft.mixedTypes) {
                val options = FileCategoryDefinitions.categoryDefinitions + FileCategoryDefinitions.otherDefinitions
                FilterChoices("File type", options.filter { it.type != "Apps" }.map { it.type to it.name },
                    draft.fileType) { draft = draft.copy(fileType = it) }
            } else if (subtypes.isNotEmpty()) {
                FilterChoices("Subtype", subtypes.filterNot { it.id.endsWith("_all") }.map { it.id to it.displayName },
                    draft.subtype) { draft = draft.copy(subtype = it) }
            }
            Text("Quick filters", style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(AppSpacing.small)) {
                if (draft.category != "LargeFiles") FilterChip(selected = draft.large,
                    onClick = { draft = draft.copy(large = !draft.large) }, label = { Text("Over 50 MiB") })
                if (draft.category != "RecentFiles") FilterChip(selected = draft.recentSince != null,
                    onClick = { draft = draft.copy(recentSince = recentSince.takeIf { draft.recentSince == null }) },
                    label = { Text("Last 7 days") })
            }
            if (window.tags.isNotEmpty() || draft.tag != null) {
                val options = window.tags.map { it.id to privacy.tag(it.id, it.name) }
                FilterChoices("Tag", options, draft.tag) { draft = draft.copy(tag = it) }
            }
        }
        Row(Modifier.fillMaxWidth().padding(vertical = AppSpacing.small),
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.small, Alignment.End)) {
            TextButton(onClick = onDismiss) { Text("Cancel") }
            Button(onClick = { onDismiss(); window.onQuery(draft) }) { Text("Apply") }
        }
    }
}

@Composable
private fun <T> FilterChoices(
    title: String, choices: List<Pair<T, String>>, active: T?, select: (T?) -> Unit
) {
    Text(title, style = MaterialTheme.typography.titleSmall)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(AppSpacing.small)) {
        if (active != null && choices.none { it.first == active }) {
            FilterChip(selected = true, onClick = { select(null) }, label = { Text("Unavailable · Remove") })
        }
        choices.forEach { (key, label) ->
            FilterChip(selected = key == active, onClick = { select(key.takeUnless { it == active }) },
                label = { Text(label) })
        }
    }
}

@Composable
internal fun <T> FileSortMenu(
    choices: List<T>,
    current: T,
    descending: Boolean,
    label: @Composable (T) -> String,
    onOrder: (T) -> Unit,
    onReverse: () -> Unit
) {
    var menu by remember { mutableStateOf(false) }
    Box {
        AssistChip(onClick = { menu = true }, label = { Text(label(current)) }, trailingIcon = {
            Icon(if (descending) Icons.Default.ArrowDownward else Icons.Default.ArrowUpward,
                stringResource(if (descending) "sort_descending" else "sort_ascending"), Modifier.size(18.dp))
        })
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            choices.forEach { order ->
                DropdownMenuItem(text = { Text(label(order)) },
                    leadingIcon = { RadioButton(selected = order == current, onClick = null) },
                    onClick = {
                        menu = false
                        if (order != current) onOrder(order)
                    })
            }
            HorizontalDivider()
            DropdownMenuItem(text = { Text(stringResource(if (descending) "sort_ascending" else "sort_descending")) },
                onClick = { menu = false; onReverse() })
        }
    }
}
