package com.example.androidmaiden.presentation.ui.screens.fileSystem.classify.cells

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.androidmaiden.data.local.FileBucket
import com.example.androidmaiden.data.local.FileOrder
import com.example.androidmaiden.domain.model.FileItem
import com.example.androidmaiden.presentation.privacy.LocalPrivacy
import com.example.androidmaiden.presentation.ui.components.*
import com.example.androidmaiden.presentation.ui.features.fileSys.ViewMode
import com.example.androidmaiden.presentation.ui.screens.fileSystem.classify.BrowseWindow
import com.example.androidmaiden.presentation.ui.theme.core.AppSpacing
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

internal data class Section(val bucket: FileBucket, val start: Int, val header: Int)

internal fun sections(groups: List<FileBucket>): List<Section> {
    var start = 0
    return groups.mapIndexed { i, bucket ->
        Section(bucket, start, start + i).also { start += bucket.total }
    }
}

internal fun sizeBucketLabel(key: String) = when (key) {
    "3" -> "≥ 1 GiB"
    "2" -> "500 MiB – <1 GiB"
    "1" -> "100 – <500 MiB"
    else -> "< 100 MiB"
}

private fun Section.anchor(order: FileOrder, protected: Boolean): IndexAnchor<Int> {
    val key = bucket.label
    val label = when (order) {
        FileOrder.NAME -> if (protected) "Files" else key
        FileOrder.DATE -> key
        FileOrder.SIZE -> sizeBucketLabel(key)
    }
    val short = when (order) {
        FileOrder.SIZE -> listOf("<100", "100", "500", "1G")[key.toInt()]
        FileOrder.DATE -> key.takeLast(2)
        FileOrder.NAME -> label
    }
    return IndexAnchor(key, short, label, header)
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun FileCellFactory(
    viewMode: ViewMode,
    categoryType: String,
    files: List<FileItem>,
    gridColumns: Int,
    window: BrowseWindow?,
    onFileClick: (FileItem) -> Unit,
    onFileLongClick: (FileItem) -> Unit,
    scrollState: LazyGridState? = null
) {
    val grid = viewMode == ViewMode.GRID
    val groups = window?.groups ?: listOf(FileBucket("Files", files.size))
    val sections = remember(groups) { sections(groups) }
    if (sections.isEmpty()) return
    val hidden = LocalPrivacy.current.hideNames
    val order = window?.query?.order ?: FileOrder.NAME
    val anchors = remember(sections, order, hidden) { sections.map { it.anchor(order, hidden) } }
    val initial = window?.initial ?: 0
    val first = remember(sections, initial) { sections.last { it.start <= initial } }
    val state = scrollState ?: rememberLazyGridState(if (initial == first.start) first.header else initial + first.header - first.start + 1)
    val active by remember(sections, state) {
        derivedStateOf { sections.indexOfLast { it.header <= state.firstVisibleItemIndex }.coerceAtLeast(0) }
    }
    val top by remember(sections, state) {
        derivedStateOf { maxOf(sections[active].start, state.firstVisibleItemIndex - active - 1) }
    }
    val offset = window?.offset ?: 0
    val path = files.getOrNull(top - offset)?.path
    LaunchedEffect(top) { window?.onVisible?.invoke(top) }
    LaunchedEffect(path, state.isScrollInProgress) {
        if (path != null && !state.isScrollInProgress) window?.onRest?.invoke(path)
    }
    val scope = rememberCoroutineScope()
    var pending by remember { mutableStateOf<Job?>(null) }
    val gap = if (grid) AppSpacing.small else 0.dp
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(if (grid) gridColumns else 1),
            state = state,
            contentPadding = PaddingValues(bottom = AppSpacing.large),
            horizontalArrangement = Arrangement.spacedBy(gap),
        ) {
            sections.forEachIndexed { i, section ->
                stickyHeader(key = section.bucket.label) {
                    StickySectionHeader(anchors[i].fullLabel, section.bucket.total)
                }
                items(section.bucket.total) { local ->
                    val file = files.getOrNull(section.start + local - offset)
                    if (file == null) {
                        Surface(Modifier.fillMaxWidth().then(
                            if (grid) Modifier.aspectRatio(1f) else Modifier.height(72.dp)
                        ), color = MaterialTheme.colorScheme.surfaceContainerLow) {}
                    } else key(file.path) {
                        val modifier = Modifier.padding(vertical = gap / 2).combinedClickable(
                            onClick = { onFileClick(file) }, onLongClick = { onFileLongClick(file) }
                        )
                        when (categoryType) {
                            "Other" -> UnknownFileCell(file, window?.sources?.get(file.path), grid, modifier)
                            "Images", "Thumbnails" -> ImagesCell(file, viewMode, modifier, thumbnail = categoryType == "Thumbnails")
                            "Videos" -> VideosCell(file, viewMode, modifier)
                            "Audio" -> AudioCell(file, viewMode, modifier)
                            "APKs" -> APKCell(file, viewMode, modifier)
                            "Documents" -> if (grid) GenericItemCell(file, viewMode, modifier) else DocumentsCell(file, viewMode, modifier)
                            "Archives" -> if (grid) GenericItemCell(file, viewMode, modifier) else ArchiveCell(file, viewMode, modifier)
                            else -> GenericItemCell(file, viewMode, modifier)
                        }
                    }
                }
            }
        }
        if (!(hidden && order == FileOrder.NAME)) {
            EdgeIndex(anchors, active, state.isScrollInProgress, "Jump to group") { index ->
                pending?.cancel()
                pending = scope.launch { state.scrollToItem(index) }
            }
        }
    }
}
