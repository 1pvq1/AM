package com.example.androidmaiden.presentation.ui.screens.fileSystem

import com.example.androidmaiden.presentation.privacy.LocalPrivacy
import androidx.compose.foundation.layout.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.androidmaiden.core.util.formatDateTime
import com.example.androidmaiden.data.local.FileOperationHistory
import com.example.androidmaiden.data.local.FileTrayEntry
import com.example.androidmaiden.data.repository.*
import com.example.androidmaiden.domain.model.StorageLocationInfo
import com.example.androidmaiden.domain.model.Tag
import com.example.androidmaiden.domain.service.DirectoryListing
import com.example.androidmaiden.domain.service.FileAccess
import com.example.androidmaiden.platform.rememberStoragePermissionRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.koin.compose.koinInject

internal val LocalFileWorkspace = staticCompositionLocalOf<FileWorkspaceRepository?> { null }
internal val LocalStageFile = compositionLocalOf<((String) -> Unit)?> { null }
internal val LocalRequestFileAccess = compositionLocalOf<(() -> Unit)?> { null }

internal val LocalOpenOrganizationRules = compositionLocalOf<((SuggestionScope, Boolean) -> Unit)?> { null }

private enum class WorkspaceSheet { Tray, Destination, TransferReview, Tags, History, Rules }

@Composable
private fun describeBatch(count: Int, bytes: Long) =
    "${if (count == 1) "1 file" else "$count files"} · ${formatWorkspaceSize(bytes)}"

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun FileWorkspaceHost(content: @Composable () -> Unit) {
    val workspace: FileWorkspaceRepository = koinInject()
    val rules: FileOrganizationRepository = koinInject()
    val repository: FileRepository = koinInject()
    val scope = rememberCoroutineScope()
    val tray by workspace.tray.collectAsState(initial = emptyList())
    val settings by workspace.settings.collectAsState(initial = emptyMap())
    val history by workspace.history.collectAsState(initial = emptyList())
    val tags by remember(repository) { repository.getAllTags() }.collectAsState(initial = emptyList())
    val busy by workspace.busy.collectAsState()
    val privacy = LocalPrivacy.current
    val notice by workspace.notice.collectAsState()
    val requestAccess = rememberStoragePermissionRequest(repository::startIncrementalSync)
    val snackbar = remember { SnackbarHostState() }
    var sheet by rememberSaveable { mutableStateOf<WorkspaceSheet?>(null) }
    var ruleScope by remember { mutableStateOf(SuggestionScope()) }
    var manageRules by remember { mutableStateOf(false) }
    var kind by rememberSaveable { mutableStateOf(FileOperationKind.Move) }
    var review by remember { mutableStateOf<TransferReview?>(null) }
    var approval by remember { mutableStateOf<String?>(null) }

    fun openTray() {
        sheet = WorkspaceSheet.Tray
        scope.launch { workspace.saveSetting("tray_collapsed", "false") }
    }

    fun closeSheet() {
        scope.launch { workspace.saveSetting("tray_collapsed", "true") }
        sheet = null
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { scope.launch { workspace.checkStorageAccess() } }

    LaunchedEffect(Unit) {
        val saved = workspace.settings.first()
        if (saved["tray_collapsed"] == "false" && workspace.tray.first().isNotEmpty()) sheet = WorkspaceSheet.Tray
    }
    LaunchedEffect(privacy.active) {
        if (privacy.active) {
            approval = null
            review = null
            if (sheet !in setOf(WorkspaceSheet.Tray, WorkspaceSheet.History, WorkspaceSheet.Rules)) sheet = null
        }
    }
    LaunchedEffect(notice, privacy) {
        notice?.let { snackbar.showSnackbar(privacy.detail(it)); workspace.clearNotice() }
    }

    CompositionLocalProvider(
        LocalFileWorkspace provides workspace,
        LocalStageFile provides { path -> scope.launch { workspace.stage(path) }; Unit },
        LocalRequestFileAccess provides requestAccess,
        LocalOpenOrganizationRules provides { selectedScope, manage ->
            ruleScope = selectedScope
            manageRules = manage
            sheet = WorkspaceSheet.Rules
        }
    ) {
        Box(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f)) { content() }
                Surface(tonalElevation = 4.dp, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                    FlowRow(Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween) {
                        TextButton(onClick = ::openTray) {
                            Text(
                                if (tray.isEmpty()) "Staging Tray" else "${tray.size} staged · ${formatWorkspaceSize(tray.sumOf { it.size })}",
                                style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum")
                            )
                        }
                        TextButton(onClick = { sheet = WorkspaceSheet.History }) { Text("History") }
                    }
                }
            }
            SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(bottom = 52.dp))
        }

        sheet?.takeIf { !privacy.active || it in setOf(WorkspaceSheet.Tray, WorkspaceSheet.History, WorkspaceSheet.Rules) }?.let { current ->
            ModalBottomSheet(onDismissRequest = ::closeSheet) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).heightIn(max = 560.dp)) {
                    when (current) {
                        WorkspaceSheet.Rules -> key(privacy.active) {
                            FileOrganizationPanel(rules, workspace, ruleScope, manageRules, tags, busy,
                                settings["last_destination"], requestAccess) { sheet = WorkspaceSheet.History }
                        }
                        WorkspaceSheet.Tray -> {
                            TrayContents(tray, busy, onRemove = { path -> scope.launch { workspace.unstage(path) } },
                                onTransfer = { selected -> kind = selected; sheet = WorkspaceSheet.Destination },
                                onTags = { sheet = WorkspaceSheet.Tags })
                        }
                        WorkspaceSheet.Destination -> {
                            DestinationPicker(workspace, settings["last_destination"], kind, requestAccess) { folder ->
                                scope.launch {
                                    try {
                                        review = workspace.review(folder)
                                        workspace.saveSetting("last_destination", folder)
                                        sheet = WorkspaceSheet.TransferReview
                                    } catch (error: CancellationException) {
                                        throw error
                                    } catch (_: Exception) {
                                        snackbar.showSnackbar("Destination is unavailable")
                                    }
                                }
                            }
                        }
                        WorkspaceSheet.TransferReview -> review?.let { currentReview ->
                            TransferConfirmation(currentReview, kind, busy) { decisions ->
                                workspace.transfer(kind, currentReview, decisions)
                                sheet = WorkspaceSheet.History
                            }
                        }
                        WorkspaceSheet.Tags -> TagBatchPicker(tags, busy) { add, remove ->
                            workspace.changeTags(add, remove)
                            sheet = WorkspaceSheet.History
                        }
                        WorkspaceSheet.History -> HistoryContents(history, busy || privacy.active, workspace::undo, workspace::restoreBackup) {
                            approval = it
                        }
                    }
                }
            }
        }
        if (!privacy.active) approval?.let { id ->
            AlertDialog(
                onDismissRequest = { approval = null },
                title = { Text("Discard recovery backup?") },
                text = { Text("The replaced file will no longer be available for recovery.") },
                confirmButton = { TextButton(onClick = { workspace.discardBackup(id); approval = null }) { Text("Discard") } },
                dismissButton = { TextButton(onClick = { approval = null }) { Text("Cancel") } }
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TrayContents(
    tray: List<FileTrayEntry>,
    busy: Boolean,
    onRemove: (String) -> Unit,
    onTransfer: (FileOperationKind) -> Unit,
    onTags: () -> Unit
) {
    Text("Staging Tray", style = MaterialTheme.typography.titleLarge)
    if (tray.isEmpty()) {
        Text("Stage files from Analyze, Classify, or Organize.", Modifier.padding(vertical = 16.dp))
        return
    }
    Text(describeBatch(tray.size, tray.sumOf { it.size }),
        style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"))
    if (LocalPrivacy.current.active) com.example.androidmaiden.presentation.privacy.ProtectionHint() else FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        TextButton(onClick = { onTransfer(FileOperationKind.Move) }, enabled = !busy) { Text("Move") }
        TextButton(onClick = { onTransfer(FileOperationKind.Copy) }, enabled = !busy) { Text("Copy") }
        TextButton(onClick = onTags, enabled = !busy) { Text("Tags") }
    }
    LazyColumn {
        items(tray, key = { it.path }) { item ->
            ListItem(
                headlineContent = { Text(LocalPrivacy.current.name(item.path, item.name)) },
                supportingContent = { Text(item.issue?.let { LocalPrivacy.current.detail(it) } ?: LocalPrivacy.current.path(item.path, false)) },
                trailingContent = { TextButton(onClick = { onRemove(item.path) }, enabled = !busy) { Text("Remove") } }
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DestinationPicker(
    workspace: FileWorkspaceRepository,
    initialFolder: String?,
    kind: FileOperationKind,
    requestAccess: () -> Unit,
    chooseLabel: String? = null,
    onChoose: (String) -> Unit
) {
    var folder by rememberSaveable { mutableStateOf(initialFolder) }
    var volumes by remember { mutableStateOf<List<StorageLocationInfo>>(emptyList()) }
    var listing by remember { mutableStateOf<DirectoryListing?>(null) }
    var capability by remember { mutableStateOf<com.example.androidmaiden.domain.service.StorageCapability?>(null) }
    val scanVolumes by workspace.volumes.collectAsState(initial = emptyList())
    LaunchedEffect(folder, scanVolumes) {
        listing = null
        capability = null
        volumes = workspace.volumesNow()
        listing = folder?.let { workspace.browse(it) }
        capability = folder?.let { workspace.capability(it) }
    }
    Text("Choose destination", style = MaterialTheme.typography.titleLarge)
    FlowRow {
        for (volume in volumes) TextButton(onClick = { folder = volume.path }) { Text(LocalPrivacy.current.volume(volume.path, volume.name)) }
    }
    val selected = folder ?: return
    Text(LocalPrivacy.current.path(selected))
    val root = volumes.firstOrNull { selected == it.path || selected.startsWith(it.path + "/") }
    TextButton(onClick = { folder = selected.substringBeforeLast('/') },
        enabled = root != null && selected != root.path) { Text("Parent folder") }
    val result = listing ?: return
    if (result.access != FileAccess.Ready) {
        FileContentStatus(FileContentState.PermissionLimited, result.access.name, null, requestAccess = requestAccess)
    } else if (capability?.write != FileAccess.Ready) {
        FileContentStatus(FileContentState.PermissionLimited, capability?.write?.name, null,
            requestAccess = requestAccess, scope = selected, reason = capability?.issue?.name)
    } else {
        Button(onClick = { onChoose(selected) }) { Text(chooseLabel ?: if (kind == FileOperationKind.Move) "Move here" else "Copy here") }
    }
    LazyColumn {
        items(result.entries.filter { it.isDirectory }.sortedBy { it.name.lowercase() }, key = { it.path }) { directory ->
            TextButton(onClick = { folder = directory.path }) { Text(LocalPrivacy.current.name(directory.path, directory.name, true)) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TransferConfirmation(
    review: TransferReview,
    kind: FileOperationKind,
    busy: Boolean,
    onConfirm: (Map<String, FileConflictDecision>) -> Unit
) {
    val decisions = remember(review) { mutableStateMapOf<String, FileConflictDecision>() }
    Text("Review ${kind.name.lowercase()}", style = MaterialTheme.typography.titleLarge)
    Text(describeBatch(review.entries.size, review.entries.sumOf { it.size }) + " · ${formatFileNumber(review.entries.sumOf { it.size })} bytes",
        style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"))
    Text(LocalPrivacy.current.path(review.folder))
    Button(onClick = { onConfirm(decisions.toMap()) }, enabled = !busy) { Text("Confirm ${kind.name.lowercase()}") }
    LazyColumn {
        items(review.conflicts, key = { it.source }) { conflict ->
            Text(LocalPrivacy.current.name(conflict.destination), style = MaterialTheme.typography.titleSmall)
            conflict.issue?.let {
                Text(LocalPrivacy.current.detail(it), color = MaterialTheme.colorScheme.error)
                return@items
            }
            val selected = decisions[conflict.source]?.policy ?: FileConflictPolicy.Skip
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (policy in FileConflictPolicy.entries) {
                    FilterChip(selected = selected == policy,
                        enabled = policy != FileConflictPolicy.Overwrite || conflict.stamp != null,
                        onClick = { decisions[conflict.source] = FileConflictDecision(policy, conflict.stamp) },
                        label = { Text(if (policy == FileConflictPolicy.KeepBoth) "Keep both" else policy.name) })
                }
            }
            if (selected == FileConflictPolicy.Overwrite) Text("Keep the replaced file in recovery history.")
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TagBatchPicker(tags: List<Tag>, busy: Boolean, onApply: (Set<Long>, Set<Long>) -> Unit) {
    val changes = remember { mutableStateMapOf<Long, Boolean>() }
    Text("Batch tags", style = MaterialTheme.typography.titleLarge)
    if (tags.isEmpty()) Text("Create tags in Organize.")
    Button(enabled = changes.isNotEmpty() && !busy,
        onClick = { onApply(changes.filterValues { it }.keys, changes.filterValues { !it }.keys) }) {
        Text("Apply tag changes")
    }
    LazyColumn {
        items(tags, key = { it.id }) { tag ->
            Text(LocalPrivacy.current.tag(tag.id, tag.name))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(selected = changes[tag.id] == true, onClick = {
                    if (changes[tag.id] == true) changes.remove(tag.id) else changes[tag.id] = true
                }, label = { Text("Add") })
                FilterChip(selected = changes[tag.id] == false, onClick = {
                    if (changes[tag.id] == false) changes.remove(tag.id) else changes[tag.id] = false
                }, label = { Text("Remove") })
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HistoryContents(
    history: List<FileOperationHistory>,
    busy: Boolean,
    onUndo: (String) -> Unit,
    onRecover: (String) -> Unit,
    onDiscard: (String) -> Unit
) {
    Text("Operation History", style = MaterialTheme.typography.titleLarge)
    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
    if (history.isEmpty() && !busy) Text("No batch operations yet.")
    LazyColumn {
        for (batch in history) {
            item(key = batch.operation.id) {
                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(listOfNotNull(batch.operation.kind, batch.operation.ruleName?.let { LocalPrivacy.current.detail(it) }, formatDateTime(batch.operation.startedAt)).joinToString(" · "),
                        style = MaterialTheme.typography.titleSmall)
                    if (batch.items.any { it.state == "Succeeded" || it.state == "UndoConflict" }) {
                        TextButton(onClick = { onUndo(batch.operation.id) }, enabled = !busy) { Text("Undo") }
                    }
                }
            }
            items(batch.items, key = { it.id }) { entry ->
                ListItem(
                    headlineContent = { Text(LocalPrivacy.current.name(entry.source)) },
                    supportingContent = {
                        Column {
                            Text(if (entry.state == "NeedsReview") "Needs review" else entry.state)
                            entry.destination?.let { Text(LocalPrivacy.current.path(it, false)) }
                            entry.issue?.let { Text(LocalPrivacy.current.detail(it)) }
                            if (entry.backupStamp != null) {
                                if (entry.state == "NeedsReview") {
                                    TextButton(onClick = { onRecover(entry.id) }, enabled = !busy) { Text("Restore backup") }
                                } else if (entry.state in setOf("Succeeded", "Undone", "Recovered", "UndoConflict")) {
                                    TextButton(onClick = { onDiscard(entry.id) }, enabled = !busy) { Text("Discard backup") }
                                }
                            }
                        }
                    }
                )
            }
        }
    }
}
