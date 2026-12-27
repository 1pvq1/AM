package com.example.androidmaiden.presentation.ui.screens.fileSystem.organize

import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import kotlinx.coroutines.CancellationException
import com.example.androidmaiden.presentation.privacy.LocalPrivacy
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.example.androidmaiden.data.repository.SuggestionScope
import com.example.androidmaiden.data.local.StorageScope
import com.example.androidmaiden.presentation.ui.theme.core.AppSpacing
import com.example.androidmaiden.domain.service.FileAccess
import com.example.androidmaiden.domain.service.DirectoryIssue
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.ui.Alignment
import com.example.androidmaiden.domain.model.FileItem
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.androidmaiden.data.repository.FileRepository
import com.example.androidmaiden.domain.model.StorageLocationInfo
import com.example.androidmaiden.domain.model.Tag
import com.example.androidmaiden.platform.stringResource
import com.example.androidmaiden.presentation.ui.screens.fileSystem.*
import com.example.androidmaiden.presentation.ui.screens.fileSystem.organize.components.CreateTagDialog
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.launch
import org.koin.compose.koinInject

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class, kotlinx.coroutines.FlowPreview::class)
@Composable
fun FileOrganizePage(onBack: () -> Unit) {
    val workspace = requireNotNull(LocalFileWorkspace.current)
    val stage = LocalStageFile.current
    val openRules = LocalOpenOrganizationRules.current
    val access = LocalRequestFileAccess.current
    val repository: FileRepository = koinInject()
    val scope = rememberCoroutineScope()
    val settings by workspace.settings.collectAsState(initial = null)
    val vm = org.koin.compose.viewmodel.koinViewModel<FileOrganizeViewModel>()
    val tags by vm.allTags.collectAsState()
    val staged by workspace.tray.collectAsState(initial = emptyList())
    val stagedPaths = remember(staged) { staged.mapTo(hashSetOf()) { it.path } }
    val folder = settings?.get("organize_folder") ?: repository.getScannedPath()
    val filter = remember(settings?.get("organize_query")) { TagQuery.decode(settings?.get("organize_query")) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var allStorage by rememberSaveable { mutableStateOf(false) }
    var search by rememberSaveable { mutableStateOf("") }
    val settledSearch by remember { snapshotFlow { search.trim() }.debounce(240) }.collectAsState(initial = "")
    var selecting by rememberSaveable { mutableStateOf(false) }
    var showFilters by rememberSaveable { mutableStateOf(false) }
    var showPath by remember { mutableStateOf<String?>(null) }
    var overflow by remember { mutableStateOf(false) }
    var expandedTags by remember { mutableStateOf<List<Tag>?>(null) }
    var showTags by rememberSaveable { mutableStateOf(false) }
    var editTag by remember { mutableStateOf<Tag?>(null) }
    var editing by rememberSaveable { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf<Tag?>(null) }
    var readOnly by remember(folder) { mutableStateOf(false) }
    var volumes by remember { mutableStateOf<List<StorageLocationInfo>>(emptyList()) }
    val directory by key(folder) { repository.observeDirectoryStatus(folder).collectAsState(initial = null) }
    val scans by workspace.volumes.collectAsState(initial = emptyList())
    val volume = volumes.firstOrNull { folder == it.path || folder.startsWith(it.path + "/") }
    val root = volume?.path ?: directory?.volume ?: scans.map { it.path }
        .filter { folder == it || folder.startsWith("$it/") }.maxByOrNull { it.length } ?: folder
    val query = if (searching && search.trim().length >= 2) settledSearch else ""
    val global = filter.active || query.length >= 2
    val everywhere = allStorage && global
    LaunchedEffect(searching, filter.active) { if (!searching && !filter.active) allStorage = false }
    val scopeRoot = if (global && !everywhere) root else null
    val queryKey = OrganizeQuery(when {
        !global -> StorageScope.Folder(folder)
        everywhere -> StorageScope.All
        else -> StorageScope.Volume(root)
    }, query, filter)
    var offset by rememberSaveable(queryKey) { mutableIntStateOf(0) }
    val current by vm.state.collectAsState()
    val page = current.takeIf { it.query == queryKey } ?: OrganizePage()
    val indexed = page.rows
    LaunchedEffect(queryKey, offset) { vm.browse(queryKey, offset) }
    val listState = key(queryKey, page.offset) { rememberLazyListState() }
    var readAccess by remember(folder) { mutableStateOf<FileAccess?>(null) }
    var refreshing by remember { mutableStateOf(false) }
    fun closeSearch() {
        searching = false
        search = ""
        if (!filter.active) allStorage = false
    }
    FileBackHandler(searching) { closeSearch() }

    suspend fun updateStorage() {
        try {
            volumes = workspace.volumesNow()
            val capability = workspace.capability(folder)
            readOnly = capability.issue == DirectoryIssue.ReadOnlyMount
            readAccess = capability.read
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            readAccess = FileAccess.Error
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { scope.launch { updateStorage() } }
    LaunchedEffect(folder, settings != null) {
        if (settings != null) {
            updateStorage()
            if (readAccess == FileAccess.Ready) try {
                workspace.refreshDirectory(folder, force = false)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                readAccess = FileAccess.Error
            }
        }
    }
    fun openFolder(path: String) { scope.launch { workspace.saveSetting("organize_folder", path) } }

    Scaffold(topBar = {
        TopAppBar(
            title = {
                if (searching) FileSearchField(search, stringResource("fm_search_files")) { search = it }
                else Text(stringResource("organize"))
            },
            navigationIcon = {
                IconButton({ if (searching) closeSearch() else onBack() }) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, if (searching) "Close search" else "Back")
                }
            },
            actions = {
                StoragePicker(volumes, volume, allStorage, searching || filter.active, onAll = { allStorage = true }) {
                    allStorage = false
                    if (it.path != volume?.path) openFolder(it.path)
                }
                if (!searching) {
                    IconButton({ searching = true }) { Icon(Icons.Default.Search, "Search indexed files") }
                    Box {
                        IconButton(onClick = { overflow = true }) { Icon(Icons.Default.MoreVert, "Organize actions") }
                        DropdownMenu(overflow, onDismissRequest = { overflow = false }) {
                            openRules?.let { open ->
                                DropdownMenuItem(text = { Text("Rules") }, onClick = {
                                    overflow = false
                                    open(SuggestionScope(folder), true)
                                })
                            }
                            DropdownMenuItem(enabled = !LocalPrivacy.current.active, text = { Text("Manage tags") }, onClick = { overflow = false; showTags = true })
                        }
                    }
                }
            }
        )
    }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            val scan = scans.find { it.path == root }
            val status = when {
                readAccess == FileAccess.Error -> "Error"
                !everywhere && readAccess != null && readAccess != FileAccess.Ready -> readAccess?.name
                everywhere -> if (scans.any { it.state != "Ready" }) "Partial" else "Cached"
                global -> scan?.state ?: "Cached"
                else -> directory?.state
            }
            FileContentStatus(
                if (refreshing) FileContentState.Scanning else if (status == "Cached") FileContentState.Cached
                else fileContentState(status, indexed.size, settings == null, if (global) null else directory?.verifiedEntries),
                status, when {
                    everywhere -> null
                    global -> scan?.lastSuccessfulAt
                    else -> directory?.lastSuccessfulAt
                },
                onRefresh = {
                    scope.launch {
                        refreshing = true
                        try {
                            updateStorage()
                            when {
                                everywhere -> workspace.refreshVolumes()
                                global && readAccess == FileAccess.Ready -> workspace.refreshSubtree(root)
                                readAccess == FileAccess.Ready -> workspace.refreshDirectory(folder)
                            }
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            readAccess = FileAccess.Error
                        } finally {
                            refreshing = false
                        }
                    }
                }, requestAccess = access,
                attemptAt = if (everywhere) null else if (global) scan?.finishedAt else directory?.lastAttemptAt,
                scope = if (everywhere) null else scopeRoot ?: folder, reason = if (global) null else directory?.reason)
            LazyColumn(Modifier.fillMaxSize(), state = listState,
                contentPadding = PaddingValues(horizontal = AppSpacing.medium, vertical = 6.dp)) {
                item {
                    OrganizeToolbar(
                        folder = folder, showFolder = !global && !searching,
                        rootLabel = volume?.takeIf { it.path == folder }?.let {
                            LocalPrivacy.current.volume(it.path, it.name)
                        },
                        parent = if (folder != root) ({ openFolder(folder.substringBeforeLast('/')) }) else null,
                        showPath = { showPath = folder },
                        allStorage = allStorage, toggleScope = { allStorage = !allStorage },
                        filtered = filter.active, showFilters = { showFilters = true },
                        selecting = selecting, toggleSelect = { selecting = !selecting }
                    )
                    if (readOnly) Text("Read-only storage", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    when (page.phase) {
                        PagePhase.Loading -> LinearProgressIndicator(Modifier.fillMaxWidth())
                        PagePhase.Failed -> TextButton({ vm.browse(queryKey, offset) }) { Text(stringResource("catalog_retry")) }
                        PagePhase.Ready -> Unit
                    }
                    if (page.phase == PagePhase.Ready && global && indexed.isEmpty() && readAccess == FileAccess.Ready && !refreshing) Text(stringResource("fm_no_matches"), style = MaterialTheme.typography.bodySmall)
                }
                items(indexed.take(BrowsePageSize), key = { it.file.path }) { row ->
                    val file = row.file
                    val already = file.path in stagedPaths
                    val toggleStage: (() -> Unit)? = stage?.let { add ->
                        { if (already) scope.launch { workspace.unstage(file.path) } else add(file.path) }
                    }
                    OrganizedFileRow(
                        file = file,
                        tags = row.tags,
                        showPath = global,
                        selecting = selecting,
                        staged = already,
                        onOpen = {
                            if (file.isDirectory) {
                                closeSearch()
                                openFolder(file.path)
                            } else showPath = file.parentPath
                        },
                        onStage = toggleStage,
                        onTags = { expandedTags = row.tags }
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                }
                if (page.phase == PagePhase.Ready) item(key = "organize-pages") {
                    FilePageControls(
                        if (offset > 0) ({ offset -= BrowsePageSize }) else null,
                        if (indexed.size > BrowsePageSize) ({ offset += BrowsePageSize }) else null
                    )
                }
            }
        }
    }

    showPath?.let { path ->
        AlertDialog(onDismissRequest = { showPath = null }, title = { Text("Folder path") },
            text = {
                if (LocalPrivacy.current.active) Text(LocalPrivacy.current.path(path))
                else SelectionContainer { Text(path) }
            },
            confirmButton = { TextButton(onClick = { showPath = null }) { Text("Done") } })
    }
    expandedTags?.let { labels ->
        AlertDialog(onDismissRequest = { expandedTags = null }, title = { Text("File tags") },
            text = { LazyColumn(Modifier.heightIn(max = 280.dp)) { items(labels) { Text(LocalPrivacy.current.tag(it.id, it.name), Modifier.padding(vertical = 6.dp)) } } },
            confirmButton = { TextButton(onClick = { expandedTags = null }) { Text("Done") } })
    }
    if (showFilters) {
        TagFilterDialog(tags, filter, onDismiss = { showFilters = false }) {
            scope.launch { workspace.saveSetting("organize_query", it.encode()) }
            showFilters = false
        }
    }
    if (!LocalPrivacy.current.active && showTags) {
        AlertDialog(
            onDismissRequest = { showTags = false },
            title = { Text("Manage tags") },
            text = {
                LazyColumn(Modifier.heightIn(max = 340.dp)) {
                    items(tags, key = { it.id }) { tag ->
                        Text(LocalPrivacy.current.tag(tag.id, tag.name), style = MaterialTheme.typography.titleSmall)
                        FlowRow {
                            TextButton(onClick = { editTag = tag; editing = true }) { Text("Edit") }
                            TextButton(onClick = { confirmDelete = tag }) { Text("Delete") }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { editTag = null; editing = true }) { Text("New tag") } },
            dismissButton = { TextButton(onClick = { showTags = false }) { Text("Done") } }
        )
    }
    if (!LocalPrivacy.current.active && editing) CreateTagDialog(editTag, onDismiss = { editing = false }) { name, color ->
        val tag = editTag
        scope.launch {
            if (tag == null) repository.addTag(name.trim(), color)
            else repository.updateTag(tag.copy(name = name.trim(), colorHex = color))
        }
        editing = false
    }
    if (!LocalPrivacy.current.active) confirmDelete?.let { tag ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text("Delete ${tag.name}?") },
            text = { Text("This removes the tag from every file.") },
            confirmButton = { TextButton(onClick = {
                scope.launch { repository.removeTag(tag) }
                confirmDelete = null
            }) { Text("Delete tag") } },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text("Cancel") } }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TagFilterDialog(tags: List<Tag>, filter: TagQuery, onDismiss: () -> Unit, onApply: (TagQuery) -> Unit) {
    var current by remember { mutableStateOf(filter) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Tag filters") },
        text = {
            LazyColumn(Modifier.heightIn(max = 380.dp)) {
                item {
                    FilterChip(selected = current.untagged, onClick = {
                        current = if (current.untagged) TagQuery() else TagQuery(untagged = true)
                    }, label = { Text("Untagged") })
                }
                items(tags, key = { it.id }) { tag ->
                    Text(LocalPrivacy.current.tag(tag.id, tag.name), style = MaterialTheme.typography.titleSmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(selected = tag.id in current.includes, onClick = {
                            val includes = if (tag.id in current.includes) current.includes - tag.id else current.includes + tag.id
                            current = TagQuery(includes, current.excludes - tag.id)
                        }, label = { Text("Include") })
                        FilterChip(selected = tag.id in current.excludes, onClick = {
                            val excludes = if (tag.id in current.excludes) current.excludes - tag.id else current.excludes + tag.id
                            current = TagQuery(current.includes - tag.id, excludes)
                        }, label = { Text("Exclude") })
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onApply(current) }) { Text("Apply") } },
        dismissButton = { TextButton(onClick = { onApply(TagQuery()) }) { Text("Reset") } }
    )
}


@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun OrganizedFileRow(
    file: FileItem,
    tags: List<Tag>,
    showPath: Boolean,
    selecting: Boolean,
    staged: Boolean,
    onOpen: () -> Unit,
    onStage: (() -> Unit)?,
    onTags: () -> Unit
) {
    val icon = when {
        file.isDirectory -> Icons.Default.Folder
        file.extension.lowercase() in setOf("jpg", "jpeg", "png", "gif", "webp", "heic", "svg") -> Icons.Default.Image
        file.extension.lowercase() in setOf("mp4", "mkv", "mov", "avi") -> Icons.Default.VideoFile
        file.extension.lowercase() in setOf("mp3", "wav", "aac", "flac", "ogg") -> Icons.Default.AudioFile
        file.extension.lowercase() in setOf("zip", "7z", "tar", "gz", "rar") -> Icons.Default.FolderZip
        file.extension.equals("apk", ignoreCase = true) -> Icons.Default.Android
        else -> Icons.Default.Description
    }
    ListItem(
        headlineContent = { Text(LocalPrivacy.current.name(file.path, file.name, file.isDirectory)) },
        leadingContent = {
            Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.surfaceContainerHighest) {
                Icon(icon, null, Modifier.padding(AppSpacing.small).size(20.dp), tint = MaterialTheme.colorScheme.primary)
            }
        },
        supportingContent = {
            Column {
                val size = if (file.isDirectory) "Folder" else formatWorkspaceSize(file.size)
                val parent = if (showPath) LocalPrivacy.current.path(file.parentPath).substringAfterLast('/').trim() else ""
                Text(if (parent.isBlank()) size else "$parent · $size",
                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"))
                if (tags.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalArrangement = Arrangement.spacedBy(AppSpacing.tiny), modifier = Modifier.padding(top = AppSpacing.tiny)) {
                    for (tag in tags.take(2)) {
                        Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.secondaryContainer) {
                            Text(LocalPrivacy.current.tag(tag.id, tag.name), Modifier.padding(horizontal = AppSpacing.small, vertical = 3.dp),
                                style = MaterialTheme.typography.labelSmall)
                        }
                    }
                    if (tags.size > 2) {
                        Surface(onClick = onTags, shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                            Text("\u2066+${formatFileNumber(tags.size - 2)}\u2069", Modifier.padding(horizontal = AppSpacing.small, vertical = 5.dp),
                                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"))
                        }
                    }
                }
            }
        },
        trailingContent = if (file.isDirectory || onStage == null) null else {
            {
                if (selecting) Checkbox(checked = staged, onCheckedChange = { onStage() })
                else TextButton(enabled = !staged, onClick = onStage) { Text(if (staged) "Staged" else stringResource("fm_stage_file")) }
            }
        },
        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = when {
            file.isDirectory -> Modifier.clickable(onClick = onOpen)
            selecting && onStage != null -> Modifier.clickable(onClick = onStage)
            showPath -> Modifier.clickable(onClickLabel = "Show folder path", onClick = onOpen)
            else -> Modifier
        }
    )
}

@Composable
internal fun StoragePicker(
    volumes: List<StorageLocationInfo>,
    selected: StorageLocationInfo?,
    all: Boolean,
    canSearchAll: Boolean,
    onAll: () -> Unit,
    onSelect: (StorageLocationInfo) -> Unit
) {
    var open by remember { mutableStateOf(false) }
    val privacy = LocalPrivacy.current
    val label = if (all) stringResource("fm_all_storage") else selected?.let { privacy.volume(it.path, it.name) } ?: "Storage unavailable"
    fun icon(location: StorageLocationInfo?) = when {
        location == null -> Icons.Default.Storage
        location.isExternalRemovable -> Icons.Default.SdCard
        else -> Icons.Default.PhoneAndroid
    }
    Box {
        IconButton({ open = true }) {
            Icon(if (all) Icons.Default.Devices else icon(selected), "Choose storage · $label")
        }
        DropdownMenu(open, { open = false }) {
            if (canSearchAll) DropdownMenuItem({ Text(stringResource("fm_all_storage")) },
                { open = false; onAll() }, leadingIcon = { Icon(Icons.Default.Devices, null) })
            if (volumes.isEmpty()) Text("Storage unavailable", Modifier.padding(AppSpacing.medium))
            for (volume in volumes) DropdownMenuItem({ Text(privacy.volume(volume.path, volume.name)) },
                { open = false; onSelect(volume) }, leadingIcon = { Icon(icon(volume), null) })
        }
    }
}

@Composable
internal fun OrganizeToolbar(
    folder: String,
    showFolder: Boolean,
    parent: (() -> Unit)?,
    showPath: () -> Unit,
    allStorage: Boolean,
    toggleScope: () -> Unit,
    filtered: Boolean,
    showFilters: () -> Unit,
    selecting: Boolean,
    toggleSelect: () -> Unit,
    rootLabel: String? = null
) {
    val path = LocalPrivacy.current.path(folder)
    val folderLabel = rootLabel ?: path.substringAfterLast('/').trim().ifBlank { "Storage" }
    val selectLabel = stringResource(if (selecting) "fm_done" else "fm_select")
    val tagsLabel = stringResource("fm_tag_filters")
    val scopeLabel = stringResource("fm_all_storage")
    val measure = rememberTextMeasurer()
    val style = MaterialTheme.typography.labelMedium
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val textWidth = listOf(folderLabel, tagsLabel, selectLabel).sumOf { measure.measure(it, style).size.width }
        val padding = if (parent != null) 190.dp else 136.dp
        val fits = textWidth + with(LocalDensity.current) { padding.roundToPx() } <= constraints.maxWidth
        Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.tiny)) {
            if (showFolder) {
                if (parent != null) IconButton(parent) { Icon(Icons.Default.ArrowUpward, "Parent folder") }
                if (fits) AssistChip(showPath, label = { Text(folderLabel, style = style) },
                    leadingIcon = { Icon(Icons.Default.FolderOpen, null, Modifier.size(18.dp)) })
                else IconButton(showPath) { Icon(Icons.Default.FolderOpen, "Folder path · $path") }
            } else {
                FilterChip(allStorage, toggleScope, label = { Text(scopeLabel, style = style) })
            }
            FilterChip(filtered, showFilters, label = { Text(tagsLabel, style = style) })
            FilterChip(selecting, toggleSelect, label = { Text(selectLabel, style = style) })
        }
    }
}
