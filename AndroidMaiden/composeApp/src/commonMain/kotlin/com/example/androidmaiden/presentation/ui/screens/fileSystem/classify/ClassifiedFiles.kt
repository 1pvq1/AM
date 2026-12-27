package com.example.androidmaiden.presentation.ui.screens.fileSystem.classify

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.example.androidmaiden.data.local.ClassifyQuery
import com.example.androidmaiden.data.local.FileBucket
import com.example.androidmaiden.data.local.AppSource
import com.example.androidmaiden.data.local.FileOrder
import com.example.androidmaiden.presentation.ui.features.fileSys.ViewMode
import com.example.androidmaiden.domain.model.FileItem
import com.example.androidmaiden.domain.model.Tag
import com.example.androidmaiden.presentation.ui.screens.fileSystem.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.catch

internal data class BrowseWindow(
    val query: ClassifyQuery,
    val groups: List<FileBucket>,
    val offset: Int,
    val initial: Int,
    val tags: List<Tag>,
    val onQuery: (ClassifyQuery) -> Unit,
    val onVisible: (Int) -> Unit,
    val onRest: (String) -> Unit,
    val mode: ViewMode = ViewMode.LIST,
    val columns: Int = 3,
    val onLayout: (ViewMode, Int) -> Unit = { _, _ -> },
    val sources: Map<String, AppSource> = emptyMap()
)

private fun ClassifyQuery.encode() = listOf(order.name, descending, subtype.orEmpty(), tag ?: "", large,
    recentSince != null, fileType.orEmpty()).joinToString("|")

internal fun restoreQuery(category: String, volume: String?, saved: String?, recentSince: Long): ClassifyQuery {
    val parts = saved.orEmpty().split('|')
    val order = FileOrder.entries.find { it.name == parts.first() } ?: ClassifyQuery.defaultOrder(category)
    return ClassifyQuery(
        category, volume, parts.getOrNull(2)?.ifEmpty { null }, parts.getOrNull(3)?.toLongOrNull(),
        recentSince.takeIf { category == "RecentFiles" || parts.getOrNull(5).toBoolean() },
        parts.getOrNull(4).toBoolean(), order,
        parts.getOrNull(1)?.toBooleanStrictOrNull() ?: (order != FileOrder.NAME),
        parts.getOrNull(6)?.ifEmpty { null }
    )
}

// Keep a page on either side so crossing a boundary never unloads the visible row.
internal fun windowStart(ordinal: Int) = ((ordinal / 100 - 1) * 100).coerceAtLeast(0)

@Composable
internal fun ClassifiedFiles(
    vm: PersistentFileViewModel,
    category: FileCategory,
    volume: String?,
    onBack: () -> Unit,
    suggestions: ((ClassifyQuery) -> Unit)?
) {
    val workspace = LocalFileWorkspace.current
    var mode by remember { mutableStateOf(if (category.type in listOf("Images", "Videos", "APKs")) ViewMode.GRID else ViewMode.LIST) }
    var columns by remember { mutableIntStateOf(3) }
    val id = "browse_${category.type}_${volume.orEmpty()}"
    val repo = vm.repository
    val cutoff by vm.recentSince.collectAsState()
    var query by remember { mutableStateOf<ClassifyQuery?>(null) }
    var initial by remember { mutableIntStateOf(0) }
    var error by remember { mutableStateOf(false) }
    var retry by remember { mutableIntStateOf(0) }
    LaunchedEffect(retry) {
        try {
            val settings = workspace?.settings?.first().orEmpty()
            val layout = settings["layout_$id"].orEmpty().split('|')
            mode = ViewMode.entries.find { it != ViewMode.TREE && it.name == layout.first() } ?: mode
            columns = layout.getOrNull(1)?.toIntOrNull()?.coerceIn(2, 4) ?: 3
            val restored = restoreQuery(category.type, volume, settings[id], cutoff)
            initial = settings["position_$id"]?.takeIf { it.isNotEmpty() }?.let { repo.position(restored, it) } ?: 0
            query = restored
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            error = true
        }
    }
    val current = query?.let { if (it.recentSince == null) it else it.copy(recentSince = cutoff) }
    if (error || current == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            if (error) Column {
                Text("Could not load files")
                TextButton(onClick = { query = null; error = false; retry++ }) { Text("Retry") }
                TextButton(onClick = onBack) { Text("Back") }
            } else CircularProgressIndicator()
        }
        return
    }
    val tags by remember(repo) { repo.getAllTags().catch { error = true } }.collectAsState(emptyList())
    var groups by remember(query) { mutableStateOf<List<FileBucket>?>(null) }
    var offset by remember(query) { mutableIntStateOf(windowStart(initial)) }
    var page by remember(query) { mutableStateOf(0 to emptyList<FileItem>()) }
    LaunchedEffect(current) {
        try {
            repo.groups(current).collect { groups = it }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            error = true
        }
    }
    LaunchedEffect(current, offset) {
        try {
            repo.window(current, offset).collect { page = offset to it }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            error = true
        }
    }
    val buckets = groups
    if (buckets == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        return
    }
    val sources by produceState<Map<String, AppSource>>(emptyMap(), page, current) {
        value = emptyMap()
        if (category.type == "Other") {
            value = try {
                repo.appSources(page.second.map { it.path })
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                emptyMap() // Directory evidence still works without a cached association.
            }
        }
    }
    val window = BrowseWindow(current, buckets, page.first, initial, tags, { next ->
        if (next != current) {
            initial = 0
            query = next
            vm.saveBrowsing(workspace, id, next.encode(), clearPosition = true)
        }
    }, { offset = windowStart(it) }, { path ->
        vm.saveBrowsing(workspace, "position_$id", path)
    }, mode, columns, { view, count ->
        mode = view
        columns = count
        vm.saveBrowsing(workspace, "layout_$id", "${view.name}|$count")
    }, sources)
    FilesListPage(category.name, page.second, onBack, category.subcategories,
        selectedSubcategoryId = current.subtype,
        onSelectSubcategory = { window.onQuery(current.copy(subtype = it)) },
        window = window, recentSince = cutoff,
        onSuggestions = suggestions?.let { show -> { show(current) } })
}
