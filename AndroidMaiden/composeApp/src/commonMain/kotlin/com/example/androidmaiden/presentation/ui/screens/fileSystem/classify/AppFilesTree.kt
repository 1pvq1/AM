package com.example.androidmaiden.presentation.ui.screens.fileSystem.classify

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.material.icons.filled.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.Alignment
import androidx.compose.foundation.clickable
import androidx.compose.ui.window.*
import androidx.compose.animation.*
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import kotlinx.coroutines.launch
import com.example.androidmaiden.presentation.ui.screens.fileSystem.LocalFileWorkspace
import com.example.androidmaiden.presentation.ui.components.LocalNavigation
import com.example.androidmaiden.data.repository.FileRepository
import com.example.androidmaiden.presentation.privacy.LocalPrivacy
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import com.example.androidmaiden.core.util.formatDateTime
import com.example.androidmaiden.presentation.ui.screens.pages.BasePage
import com.example.androidmaiden.presentation.ui.screens.pages.CompactHeader
import kotlinx.coroutines.CancellationException
import com.example.androidmaiden.data.repository.AppFile
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextDirection
import com.example.androidmaiden.data.repository.AppFilesRepository
import com.example.androidmaiden.data.repository.AppTree
import com.example.androidmaiden.presentation.ui.screens.fileSystem.LocalRequestFileAccess
import com.example.androidmaiden.presentation.ui.screens.fileSystem.LocalStageFile
import com.example.androidmaiden.presentation.ui.screens.fileSystem.formatFileNumber
import com.example.androidmaiden.presentation.ui.screens.fileSystem.formatWorkspaceSize
import com.example.androidmaiden.presentation.ui.theme.core.AppSpacing
import kotlinx.coroutines.flow.catch
import org.koin.compose.koinInject

private sealed interface TreeState {
    val tree: AppTree?
    data class Loading(override val tree: AppTree? = null) : TreeState
    data class Failed(override val tree: AppTree?) : TreeState
    data class Loaded(override val tree: AppTree) : TreeState
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AppFilesPage(volume: String?, onBack: () -> Unit) = key(volume) {
    val repository = koinInject<AppFilesRepository>()
    var retry by remember { mutableIntStateOf(0) }
    var state by remember { mutableStateOf<TreeState>(TreeState.Loading()) }
    LaunchedEffect(retry) {
        try {
            val cache = state.tree ?: repository.cached(volume)
            state = TreeState.Loading(cache)
            val tree = if (retry == 0 && cache != null) cache else repository.refresh(volume)
            state = TreeState.Loaded(tree)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            state = TreeState.Failed(state.tree)
        }
    }
    val workspace = LocalFileWorkspace.current
    val prefs = workspace?.settings?.collectAsState(initial = emptyMap())?.value.orEmpty()
    val scope = rememberCoroutineScope()
    var grid by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(prefs["apps_layout"]) {
        prefs["apps_layout"]?.let { grid = it == "grid" }
    }
    BasePage("Apps", header = {
        AppsHeader(grid, state is TreeState.Loading, onBack, onToggle = {
            grid = !grid
            val layout = if (grid) "grid" else "list"
            scope.launch { workspace?.saveSetting("apps_layout", layout) }
        }, onRefresh = { retry++ })
    }) { padding ->
        Column(Modifier.padding(padding)) {
            when (state) {
                is TreeState.Loading -> LinearProgressIndicator(Modifier.fillMaxWidth())
                is TreeState.Failed -> Text("Could not load app files. Try Reload.", Modifier.padding(AppSpacing.large))
                is TreeState.Loaded -> Unit
            }
            state.tree?.let { AppFilesTree(it, repository = repository, volume = volume, grid = grid, savedFilter = prefs["apps_filter"]) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AppsHeader(grid: Boolean, loading: Boolean, onBack: () -> Unit, onToggle: () -> Unit, onRefresh: () -> Unit) {
    CompactHeader("Apps", Icons.Default.Apps, onBack) {
        IconButton(onToggle) {
            if (grid) Icon(Icons.AutoMirrored.Filled.ViewList, "List view")
            else Icon(Icons.Default.GridView, "Grid view")
        }
        IconButton(onRefresh, enabled = !loading) {
            Icon(Icons.Default.Refresh, "Reload app files")
        }
    }
}

@Composable
internal fun AppFilesTree(
    tree: AppTree,
    initiallyExpanded: String? = null,
    repository: AppFilesRepository? = null,
    volume: String? = null,
    grid: Boolean = false,
    savedFilter: String? = null
) {
    val stage = LocalStageFile.current
    val access = LocalRequestFileAccess.current
    var expanded by rememberSaveable(grid) { mutableStateOf(initiallyExpanded) }
    val workspace = LocalFileWorkspace.current
    val scope = rememberCoroutineScope()
    var filter by rememberSaveable { mutableStateOf(AppKind.All) }
    LaunchedEffect(savedFilter) {
        AppKind.entries.firstOrNull { it.name == savedFilter }?.let { filter = it }
    }
    val kinds = packageKinds(remember(tree) { tree.branches.map { it.packageName } }, tree.scannedAt)
    val groups = remember(tree, kinds, filter) {
        tree.branches.filter { filter == AppKind.All || kinds?.get(it.packageName) == filter }
            .groupBy { it.app.category }
    }
    var drawer by rememberSaveable { mutableStateOf<String?>(null) }
    val active = drawer ?: expanded
    var failed by remember(active, tree.scannedAt) { mutableStateOf(false) }
    val metrics = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum", textDirection = TextDirection.ContentOrLtr)
    val members by key(active, tree.scannedAt, volume) {
        produceState<List<AppFile>?>(null) {
            val pkg = active ?: return@produceState
            repository?.members(volume, pkg)?.catch { failed = true; emit(emptyList()) }?.collect { value = it }
        }
    }
    val branchInDrawer = tree.branches.find { it.packageName == drawer }
    if (branchInDrawer != null) {
        val files = if (repository == null) branchInDrawer.files else members
        val privacy = LocalPrivacy.current
        AppFileDrawer(privacy.app(branchInDrawer.packageName, branchInDrawer.app.name), files, failed,
            onClose = { drawer = null })
    }
    Column(Modifier.padding(horizontal = AppSpacing.medium)) {
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.tiny)
        ) {
            for (kind in listOf(AppKind.All, AppKind.User, AppKind.System)) {
                FilterChip(filter == kind, {
                    filter = kind
                    scope.launch { workspace?.saveSetting("apps_filter", kind.name) }
                }, { Text(kind.label, style = MaterialTheme.typography.labelMedium, maxLines = 1) })
            }
            if (kinds == null) CircularProgressIndicator(Modifier.padding(AppSpacing.small).size(20.dp))
            else if (kinds.containsValue(AppKind.Unknown)) {
                var explain by remember { mutableStateOf(false) }
                val hint = "Unknown install status appears only in All."
                Box {
                    IconButton({ explain = true }) {
                        Icon(Icons.Default.Info, hint, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    DropdownMenu(explain, { explain = false }) {
                        Text(hint, Modifier.widthIn(max = 280.dp).padding(AppSpacing.medium), style = metrics)
                    }
                }
            }
        }
        LazyVerticalGrid(if (grid) GridCells.Adaptive(148.dp) else GridCells.Fixed(1),
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (tree.scannedAt > 0) item(span = { GridItemSpan(maxLineSpan) }) {
                Text("Last scan · ${formatDateTime(tree.scannedAt)}", Modifier.padding(vertical = AppSpacing.small),
                    style = metrics, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (tree.partial || groups.isEmpty() && kinds != null) item(span = { GridItemSpan(maxLineSpan) }) {
                Text(if (groups.isEmpty() && filter != AppKind.All) "No matching apps with associated files."
                    else if (groups.isEmpty()) "No indexed files could be linked to apps. Refresh Classify to update the index."
                    else "Some app information is unavailable.", Modifier.padding(vertical = AppSpacing.small))
                if (access != null && tree.partial) TextButton(onClick = access) { Text("Storage access") }
            }
            for ((category, branches) in groups) {
                item(key = "category:$category", span = { GridItemSpan(maxLineSpan) }) {
                    Text(category, Modifier.padding(vertical = AppSpacing.medium),
                        style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                }
                for (branch in branches) {
                    val open = !grid && drawer == null && expanded == branch.packageName
                    item(key = branch.packageName) {
                        Surface(
                            onClick = {
                                if (grid) drawer = branch.packageName
                                else expanded = if (open) null else branch.packageName
                            },
                            shape = MaterialTheme.shapes.medium,
                            color = if (open) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier.fillMaxWidth().padding(vertical = AppSpacing.tiny)
                        ) {
                            if (grid) Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                AppIdentity(branch.packageName, tree.scannedAt, kinds.orEmpty())
                                Text(LocalPrivacy.current.app(branch.packageName, branch.app.name), style = MaterialTheme.typography.titleSmall)
                                val count = if (branch.count == 1) "1 file" else "${formatFileNumber(branch.count)} files"
                                Text("$count · ${formatWorkspaceSize(branch.bytes)}", style = metrics)
                                kinds?.get(branch.packageName)?.let { Text(it.label, style = metrics) }
                            } else ListItem(
                                colors = ListItemDefaults.colors(containerColor = androidx.compose.ui.graphics.Color.Transparent),
                                leadingContent = { AppIdentity(branch.packageName, tree.scannedAt, kinds.orEmpty()) },
                                headlineContent = { Text(LocalPrivacy.current.app(branch.packageName, branch.app.name)) },
                                supportingContent = {
                                    Column {
                                        if (!LocalPrivacy.current.hideIdentities && branch.app.name != branch.packageName) Text(branch.packageName, style = metrics)
                                        val count = if (branch.count == 1) "1 file" else "${formatFileNumber(branch.count)} files"
                                        Text("$count · ${formatWorkspaceSize(branch.bytes)}", style = metrics)
                                        kinds?.get(branch.packageName)?.let { Text(it.label, style = metrics) }
                                        Text(if (open) "Collapse files" else "Expand files", style = metrics, color = MaterialTheme.colorScheme.primary)
                                    }
                                },
                                trailingContent = {
                                    IconButton({ drawer = branch.packageName }) {
                                        Icon(Icons.Default.FolderOpen, "Inspect associated files")
                                    }
                                }
                            )
                        }
                    }
                    val entries = if (repository == null) branch.files else members
                    if (open && entries == null) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
                    if (open && entries?.isEmpty() == true) item {
                        Text(if (failed) "Files unavailable. Try Reload." else "No linked files remain.", Modifier.padding(AppSpacing.medium))
                    }
                    if (open) items(entries.orEmpty(), key = { "${branch.packageName}:${it.path}" }) { file ->
                        ListItem(
                            modifier = Modifier.padding(start = AppSpacing.large),
                            headlineContent = { Text(LocalPrivacy.current.name(file.path)) },
                            supportingContent = {
                                Column {
                                    Text(LocalPrivacy.current.path(file.path.substringBeforeLast('/')), style = metrics.copy(textDirection = TextDirection.Ltr))
                                    Text("${file.evidence} · ${formatWorkspaceSize(file.size)}", style = metrics)
                                }
                            },
                            trailingContent = stage?.let { add -> { TextButton(onClick = { add(file.path) }) { Text("Stage") } } }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AppFileDrawer(title: String, files: List<AppFile>?, failed: Boolean, onClose: () -> Unit) {
    val direction = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1 else 1
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { visible = true }
    Dialog(onClose, DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize()) {
            Box(Modifier.matchParentSize().clickable(onClickLabel = "Close files", onClick = onClose))
            AnimatedVisibility(visible, Modifier.align(Alignment.CenterEnd),
                enter = slideInHorizontally { it * direction }) {
                AppFilePanel(title, files, failed, onClose)
            }
        }
    }
}

@Composable
internal fun AppFilePanel(title: String, files: List<AppFile>?, failed: Boolean, onClose: () -> Unit) {
    val privacy = LocalPrivacy.current
    val stage = LocalStageFile.current
    val navigation = LocalNavigation.current
    Surface(Modifier.widthIn(max = 440.dp).fillMaxWidth(.94f).fillMaxHeight(),
        color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.safeDrawingPadding().padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                IconButton(onClose) { Icon(Icons.Default.Close, "Close files") }
            }
            when {
                failed -> Text("Files unavailable. Close and reload Apps.")
                files == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
                files.isEmpty() -> Text("No linked files remain.")
                else -> LazyColumn {
                    items(files, key = { it.path }) { file ->
                        HorizontalDivider()
                        Text(privacy.name(file.path), Modifier.padding(top = 12.dp), style = MaterialTheme.typography.titleSmall)
                        Text(privacy.path(file.path.substringBeforeLast('/')),
                            style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Ltr))
                        Text("${file.evidence} · ${formatWorkspaceSize(file.size)}",
                            style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"))
                        FlowRow {
                            if (stage != null) TextButton({ stage(file.path) }) { Text("Stage") }
                            if (navigation != null) {
                                if (!privacy.active) FileTagMenu(file.path)
                                TextButton({ onClose(); navigation.reviewFor(file.path) }) { Text("Review in Clean") }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FileTagMenu(path: String) {
    var open by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    Box {
        TextButton({ open = true }) { Text("Add tag") }
        if (open) {
            val repo = koinInject<FileRepository>()
            val tags by remember(repo) { repo.getAllTags().catch { failed = true } }.collectAsState(emptyList())
            DropdownMenu(true, { open = false }) {
                if (tags.isEmpty()) Text("Create tags in Organize", Modifier.padding(12.dp))
                for (tag in tags) DropdownMenuItem({ Text(tag.name) }, {
                    open = false
                    scope.launch {
                        try {
                            repo.addTagToFile(path, tag.id)
                            failed = false
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            failed = true
                        }
                    }
                })
            }
        }
    }
    if (failed) Text("Tag unavailable")
}
