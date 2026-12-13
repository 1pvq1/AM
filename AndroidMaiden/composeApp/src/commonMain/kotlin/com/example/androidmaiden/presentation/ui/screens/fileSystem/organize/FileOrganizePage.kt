package com.example.androidmaiden.presentation.ui.screens.fileSystem.organize

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.example.androidmaiden.data.repository.SuggestionScope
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

private data class TagQuery(
    val includes: Set<Long> = emptySet(),
    val excludes: Set<Long> = emptySet(),
    val untagged: Boolean = false
) {
    val active get() = untagged || includes.isNotEmpty() || excludes.isNotEmpty()

    fun encode() = "${includes.joinToString(",")}|${excludes.joinToString(",")}|$untagged"

    companion object {
        fun decode(value: String?): TagQuery {
            val parts = value.orEmpty().split('|')
            fun ids(index: Int) = parts.getOrNull(index).orEmpty().split(',').mapNotNull(String::toLongOrNull).toSet()
            return TagQuery(ids(0), ids(1), parts.getOrNull(2) == "true")
        }
    }
}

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
    val tags by remember(repository) { repository.getAllTags() }.collectAsState(initial = emptyList())
    val staged by workspace.tray.collectAsState(initial = emptyList())
    val stagedPaths = remember(staged) { staged.mapTo(hashSetOf()) { it.path } }
    val folder = settings?.get("organize_folder") ?: repository.getScannedPath()
    val filter = remember(settings?.get("organize_query")) { TagQuery.decode(settings?.get("organize_query")) }
    var search by rememberSaveable { mutableStateOf("") }
    val settledSearch by remember { snapshotFlow { search.trim() }.debounce(240) }.collectAsState(initial = "")
    var selecting by rememberSaveable { mutableStateOf(false) }
    var showFilters by rememberSaveable { mutableStateOf(false) }
    var showPath by rememberSaveable { mutableStateOf(false) }
    var showVolumes by remember { mutableStateOf(false) }
    var overflow by remember { mutableStateOf(false) }
    var expandedTags by remember { mutableStateOf<List<Tag>?>(null) }
    var showTags by rememberSaveable { mutableStateOf(false) }
    var editTag by remember { mutableStateOf<Tag?>(null) }
    var editing by rememberSaveable { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf<Tag?>(null) }
    var readOnly by remember(folder) { mutableStateOf(false) }
    var volumes by remember { mutableStateOf<List<StorageLocationInfo>>(emptyList()) }
    val global = filter.active || settledSearch.length >= 2
    val pageSize = 100
    var limit by key(folder, global, settledSearch, filter) { rememberSaveable { mutableIntStateOf(pageSize) } }
    val indexed by key(folder, global, settledSearch, filter) {
        remember(limit) {
            repository.organizePage(folder.takeUnless { global }, settledSearch.takeIf { global }.orEmpty(),
                filter.includes, filter.excludes, filter.untagged, limit + 1)
        }.collectAsState(initial = emptyList())
    }
    val directory by key(folder) { repository.observeDirectoryStatus(folder).collectAsState(initial = null) }
    val listState = key(folder, global, settledSearch, filter) { rememberLazyListState() }
    val volume = volumes.firstOrNull { folder == it.path || folder.startsWith(it.path + "/") }

    suspend fun updateStorage() {
        volumes = workspace.volumesNow()
        readOnly = workspace.capability(folder).issue == DirectoryIssue.ReadOnlyMount
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { scope.launch { updateStorage() } }
    LaunchedEffect(folder, settings != null) {
        if (settings != null) {
            updateStorage()
            workspace.refreshDirectory(folder, force = false)
        }
    }
    fun openFolder(path: String) { scope.launch { workspace.saveSetting("organize_folder", path) } }

    Scaffold(topBar = {
        TopAppBar(
            title = { Text(stringResource("organize")) },
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            actions = {
                Box {
                    IconButton(onClick = { overflow = true }) { Icon(Icons.Default.MoreVert, "Organize actions") }
                    DropdownMenu(overflow, onDismissRequest = { overflow = false }) {
                        openRules?.let { open ->
                            DropdownMenuItem(text = { Text("Rules") }, onClick = {
                                overflow = false
                                open(SuggestionScope(folder), true)
                            })
                        }
                        DropdownMenuItem(text = { Text("Manage tags") }, onClick = { overflow = false; showTags = true })
                    }
                }
            }
        )
    }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            FileContentStatus(fileContentState(directory?.state, indexed.size, settings == null, directory?.verifiedEntries),
                directory?.state, directory?.lastSuccessfulAt,
                onRefresh = { scope.launch { updateStorage(); workspace.refreshDirectory(folder) } }, requestAccess = access, attemptAt = directory?.lastAttemptAt,
                scope = folder, reason = directory?.reason)
            LazyColumn(Modifier.fillMaxSize(), state = listState,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)) {
                item {
                    Box {
                        OutlinedButton(onClick = { showVolumes = true }, enabled = volumes.isNotEmpty()) {
                            Icon(Icons.Default.Storage, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(volume?.name ?: "Storage volumes", Modifier.weight(1f, fill = false))
                            Icon(Icons.Default.ArrowDropDown, null)
                        }
                        DropdownMenu(showVolumes, onDismissRequest = { showVolumes = false }) {
                            for (location in volumes) {
                                DropdownMenuItem(text = { Text(location.name) }, onClick = {
                                    showVolumes = false
                                    openFolder(location.path)
                                })
                            }
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (volume != null && folder != volume.path) {
                            IconButton(onClick = { openFolder(folder.substringBeforeLast('/')) }) {
                                Icon(Icons.Default.ArrowUpward, "Parent folder")
                            }
                        }
                        TextButton(onClick = { showPath = true }, Modifier.weight(1f, fill = false)) {
                            Icon(Icons.Default.FolderOpen, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(folder.substringAfterLast('/').ifBlank { folder })
                        }
                    }
                    OutlinedTextField(search, { search = it }, Modifier.fillMaxWidth(),
                        label = { Text("Search indexed files") }, singleLine = true,
                        leadingIcon = { Icon(Icons.Default.Search, null) })
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = filter.active, onClick = { showFilters = true },
                            label = { Text("Tag filters") })
                        FilterChip(selected = selecting, onClick = { selecting = !selecting },
                            label = { Text(if (selecting) "Done selecting" else "Select") })
                    }
                    if (readOnly) Text("Read-only storage", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (global) Text("Matching indexed files", Modifier.padding(vertical = 8.dp))
                }
                items(indexed.take(limit), key = { it.file.path }) { row ->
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
                        onOpen = { openFolder(file.path) },
                        onStage = toggleStage,
                        onTags = { expandedTags = row.tags }
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                }
                if (indexed.size > limit) item(key = "more-organize-files") {
                    TextButton(onClick = { limit += pageSize }) { Text("Load more files") }
                }
            }
        }
    }

    if (showPath) {
        AlertDialog(onDismissRequest = { showPath = false }, title = { Text("Folder path") },
            text = { SelectionContainer { Text(folder) } },
            confirmButton = { TextButton(onClick = { showPath = false }) { Text("Done") } })
    }
    expandedTags?.let { labels ->
        AlertDialog(onDismissRequest = { expandedTags = null }, title = { Text("File tags") },
            text = { LazyColumn(Modifier.heightIn(max = 280.dp)) { items(labels) { Text(it.name, Modifier.padding(vertical = 6.dp)) } } },
            confirmButton = { TextButton(onClick = { expandedTags = null }) { Text("Done") } })
    }
    if (showFilters) {
        TagFilterDialog(tags, filter, onDismiss = { showFilters = false }) {
            scope.launch { workspace.saveSetting("organize_query", it.encode()) }
            showFilters = false
        }
    }
    if (showTags) {
        AlertDialog(
            onDismissRequest = { showTags = false },
            title = { Text("Manage tags") },
            text = {
                LazyColumn(Modifier.heightIn(max = 340.dp)) {
                    items(tags, key = { it.id }) { tag ->
                        Text(tag.name, style = MaterialTheme.typography.titleSmall)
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
    if (editing) CreateTagDialog(editTag, onDismiss = { editing = false }) { name, color ->
        val tag = editTag
        scope.launch {
            if (tag == null) repository.addTag(name.trim(), color)
            else repository.updateTag(tag.copy(name = name.trim(), colorHex = color))
        }
        editing = false
    }
    confirmDelete?.let { tag ->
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
                    Text(tag.name, style = MaterialTheme.typography.titleSmall)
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
        headlineContent = { Text(file.name) },
        leadingContent = {
            Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.surfaceContainerHighest) {
                Icon(icon, null, Modifier.padding(8.dp).size(20.dp), tint = MaterialTheme.colorScheme.primary)
            }
        },
        supportingContent = {
            Column {
                Text(if (file.isDirectory) "Folder" else if (showPath) file.parentPath else formatWorkspaceSize(file.size),
                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"))
                if (tags.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(top = 4.dp)) {
                    for (tag in tags.take(2)) {
                        Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.secondaryContainer) {
                            Text(tag.name, Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                style = MaterialTheme.typography.labelSmall)
                        }
                    }
                    if (tags.size > 2) {
                        Surface(onClick = onTags, shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                            Text("\u2066+${formatFileNumber(tags.size - 2)}\u2069", Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"))
                        }
                    }
                }
            }
        },
        trailingContent = if (file.isDirectory || onStage == null) null else {
            {
                if (selecting) Checkbox(checked = staged, onCheckedChange = { onStage() })
                else TextButton(enabled = !staged, onClick = onStage) { Text(if (staged) "Staged" else "Stage") }
            }
        },
        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = when {
            file.isDirectory -> Modifier.clickable(onClick = onOpen)
            selecting && onStage != null -> Modifier.clickable(onClick = onStage)
            else -> Modifier
        }
    )
}
