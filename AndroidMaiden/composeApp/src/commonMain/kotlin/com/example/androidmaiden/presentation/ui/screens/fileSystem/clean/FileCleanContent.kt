package com.example.androidmaiden.presentation.ui.screens.fileSystem.clean

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.androidmaiden.core.util.formatDateTime
import com.example.androidmaiden.data.local.CleanupRule
import com.example.androidmaiden.data.local.RecycleEntry
import com.example.androidmaiden.data.local.TrashEntry
import com.example.androidmaiden.data.repository.CleanupFinding
import com.example.androidmaiden.data.repository.CleanupReason
import com.example.androidmaiden.presentation.ui.screens.fileSystem.*
import com.example.androidmaiden.platform.stringResource

private enum class CleanTab(val label: String) { Review("Review"), Bin("Recycle Bin"), Rules("Allowlist") }
private enum class ProtectionTarget { Path, App }
private enum class CleanAction(val label: String) { Stage("Move to Recycle Bin"), Restore("Restore"), Purge("Permanently purge") }
private data class CleanConfirmation(
    val action: CleanAction,
    val findings: List<CleanupFinding> = emptyList(),
    val bin: List<RecycleEntry> = emptyList()
) {
    val count get() = findings.size + bin.size
    val bytes get() = findings.sumOf { it.file.size } + bin.sumOf { it.bytes }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun FileCleanContent(
    state: CleanupUiState,
    rules: List<CleanupRule>,
    bin: List<RecycleEntry>,
    legacy: List<TrashEntry>,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onVerify: () -> Unit,
    onStage: (List<CleanupFinding>) -> Unit,
    onRestore: (Set<String>) -> Unit,
    onPurge: (Set<String>) -> Unit,
    onProtectPath: (CleanupFinding) -> Unit,
    onAddPath: (String) -> Unit,
    onProtectApp: (String) -> Unit,
    onRemoveRule: (String) -> Unit,
    onStageForOrganize: ((String) -> Unit)?
) {
    var tab by rememberSaveable { mutableStateOf(CleanTab.Review) }
    var selected by remember { mutableStateOf(setOf<String>()) }
    var selectedBin by remember { mutableStateOf(setOf<String>()) }
    var details by remember { mutableStateOf<CleanupFinding?>(null) }
    var confirmation by remember { mutableStateOf<CleanConfirmation?>(null) }
    var failureDetails by remember { mutableStateOf(false) }
    var addProtection by remember { mutableStateOf<ProtectionTarget?>(null) }
    var ruleValue by remember { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf("") }
    val requestAccess = LocalRequestFileAccess.current
    val coverage = when {
        state.busy -> FileContentState.Scanning
        state.error != null -> FileContentState.Error
        state.availableVolumes.isEmpty() && requestAccess != null -> FileContentState.PermissionLimited
        else -> FileContentState.Populated
    }
    val candidates = state.findings.filter { it.eligible && it.file.path in selected }
    val binItems = bin.filter { it.payloadSha256 != null && it.id in selectedBin && it.volume in state.availableVolumes && it.state in setOf("Trashed", "NeedsReview") }
    Scaffold(topBar = {
        TopAppBar(title = { Text(stringResource("clean")) },
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } })
    }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            FileContentStatus(
                coverage, if (coverage == FileContentState.PermissionLimited) "Restricted" else null,
                verifiedAt = null, onRefresh = onRefresh, requestAccess = requestAccess
            )
            PrimaryTabRow(selectedTabIndex = tab.ordinal) {
                for (page in CleanTab.entries) Tab(selected = tab == page, onClick = { tab = page }, text = { Text(page.label) })
            }
            if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            state.error?.let { Text(it, Modifier.padding(12.dp), color = MaterialTheme.colorScheme.error) }
            state.outcome?.let { result ->
                TextButton(onClick = { failureDetails = true }, enabled = result.issues.isNotEmpty()) {
                    Text("${formatFileNumber(result.succeeded)} completed · ${formatFileNumber(result.issues.size)} need attention",
                        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"))
                }
            }
            LazyColumn(
                Modifier.weight(1f),
                contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                when (tab) {
                    CleanTab.Review -> {
                        item {
                            OutlinedButton(onClick = onVerify, enabled = !state.busy) { Text("Verify duplicates") }
                            OutlinedTextField(filter, { filter = it }, Modifier.fillMaxWidth(),
                                label = { Text("Filter findings") }, singleLine = true)
                            if (state.findings.isEmpty() && !state.busy) Text("No cleanup findings")
                        }
                        items(state.findings.filter { it.file.path.contains(filter.trim(), ignoreCase = true) }, key = { it.file.path }) { item ->
                            ListItem(
                                headlineContent = { Text(item.file.name) },
                                supportingContent = { Column {
                                    Text(cleanupReason(item.reason))
                                    Text(item.protection ?: formatWorkspaceSize(item.file.size),
                                        style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"))
                                } },
                                leadingContent = {
                                    if (item.eligible) Checkbox(
                                        checked = item.file.path in selected,
                                        modifier = Modifier.semantics { contentDescription = "Select ${item.file.name}" },
                                        enabled = !state.busy,
                                        onCheckedChange = { checked ->
                                            selected = if (checked) selected + item.file.path else selected - item.file.path
                                        })
                                    else Icon(Icons.Default.Shield, null)
                                },
                                trailingContent = { TextButton(onClick = { details = item }) { Text("Details") } }
                            )
                        }
                    }
                    CleanTab.Bin -> {
                        if (bin.isEmpty() && legacy.isEmpty()) item { Text("Recycle Bin is empty") }
                        items(bin, key = { it.id }) { entry ->
                            ListItem(
                                headlineContent = { Text(entry.name) },
                                leadingContent = { Checkbox(checked = entry.id in selectedBin,
                                    modifier = Modifier.semantics { contentDescription = "Select ${entry.name}" },
                                    enabled = !state.busy && entry.payloadSha256 != null && entry.volume in state.availableVolumes &&
                                        entry.state in setOf("Trashed", "NeedsReview"),
                                    onCheckedChange = { checked ->
                                        selectedBin = if (checked) selectedBin + entry.id else selectedBin - entry.id
                                    }) },
                                supportingContent = {
                                    Column {
                                        Text("${formatWorkspaceSize(entry.bytes)} · ${formatDateTime(entry.createdAt)}",
                                            style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"))
                                        Text(entry.path)
                                        if (entry.volume !in state.availableVolumes) Text("Original volume unavailable or access limited")
                                        entry.issue?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                                    }
                                }
                            )
                        }
                        items(legacy, key = { "legacy:${it.originalPath}" }) { entry ->
                            ListItem(
                                headlineContent = { Text(entry.fileName) },
                                supportingContent = { Text("Legacy entry · original Recycle Bin location unavailable") }
                            )
                        }
                    }
                    CleanTab.Rules -> {
                        item {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(onClick = { ruleValue = ""; addProtection = ProtectionTarget.Path }, enabled = !state.busy) {
                                    Text("Add path")
                                }
                                OutlinedButton(onClick = { ruleValue = ""; addProtection = ProtectionTarget.App }, enabled = !state.busy) {
                                    Text("Add app")
                                }
                            }
                            if (rules.isEmpty()) Text("No allowlist rules")
                        }
                        items(rules, key = { it.id }) { rule ->
                            ListItem(headlineContent = { Text(rule.value) }, supportingContent = { Text(rule.kind) },
                                trailingContent = {
                                    IconButton(onClick = { onRemoveRule(rule.id) }, enabled = !state.busy) {
                                        Icon(Icons.Default.DeleteOutline, "Remove allowlist entry")
                                    }
                                })
                        }
                    }
                }
            }
            if ((tab == CleanTab.Review && candidates.isNotEmpty()) || (tab == CleanTab.Bin && binItems.isNotEmpty())) {
                Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                    FlowRow(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (tab == CleanTab.Review) {
                            FilledTonalButton(onClick = { confirmation = CleanConfirmation(CleanAction.Stage, findings = candidates) },
                                enabled = !state.busy) { Text("Review ${formatFileNumber(candidates.size)} selected") }
                        } else {
                            FilledTonalButton(onClick = { confirmation = CleanConfirmation(CleanAction.Restore, bin = binItems) },
                                enabled = !state.busy) { Text("Restore") }
                            OutlinedButton(onClick = { confirmation = CleanConfirmation(CleanAction.Purge, bin = binItems) },
                                enabled = !state.busy) { Text("Purge") }
                        }
                    }
                }
            }
        }
    }
    details?.let { item ->
        ModalBottomSheet(onDismissRequest = { details = null }) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(item.file.name, style = MaterialTheme.typography.titleLarge)
                Text(item.file.path)
                Text(cleanupReason(item.reason))
                Text("${formatWorkspaceSize(item.file.size)} · ${formatFileNumber(item.file.size)} bytes",
                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"))
                item.app?.let { Text("${it.label ?: it.packageName} · ${it.source}") }
                item.keeper?.let { Text("Verified keeper: $it") }
                item.protection?.let { Text(it) }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { onProtectPath(item); details = null }, enabled = !state.busy) { Text("Protect path") }
                    item.app?.let { app ->
                        TextButton(onClick = { onProtectApp(app.packageName); details = null }, enabled = !state.busy) { Text("Protect app") }
                    }
                    if (!item.file.isDirectory && item.reviewed?.ownedCache != true && onStageForOrganize != null) {
                        TextButton(onClick = { onStageForOrganize(item.file.path); details = null }) { Text("Stage for Organize") }
                    }
                }
            }
        }
    }
    confirmation?.let { batch ->
        AlertDialog(
            onDismissRequest = { confirmation = null },
            title = { Text(batch.action.label) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("${formatFileNumber(batch.count)} selected · ${formatWorkspaceSize(batch.bytes)} · ${formatFileNumber(batch.bytes)} bytes",
                        style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"))
                    Text(when (batch.action) {
                        CleanAction.Stage -> "Items stay on their original volume. Space is released when you purge them."
                        CleanAction.Restore -> "Items return to their original paths if those paths are vacant."
                        CleanAction.Purge -> "Purged items cannot be restored."
                    })
                }
            },
            confirmButton = { TextButton(onClick = {
                val ids = batch.bin.mapTo(hashSetOf()) { it.id }
                when (batch.action) {
                    CleanAction.Stage -> { onStage(batch.findings); selected = emptySet() }
                    CleanAction.Restore -> { onRestore(ids); selectedBin = emptySet() }
                    CleanAction.Purge -> { onPurge(ids); selectedBin = emptySet() }
                }
                confirmation = null
            }, enabled = !state.busy) { Text(batch.action.label) } },
            dismissButton = { TextButton(onClick = { confirmation = null }) { Text("Cancel") } }
        )
    }
    addProtection?.let { target ->
        val isPath = target == ProtectionTarget.Path
        AlertDialog(
            onDismissRequest = { addProtection = null },
            title = { Text(if (isPath) "Protect a path" else "Protect an app") },
            text = {
                OutlinedTextField(ruleValue, { ruleValue = it },
                    label = { Text(if (isPath) "Absolute file or folder path" else "Android package name") })
            },
            confirmButton = {
                TextButton(onClick = {
                    if (isPath) onAddPath(ruleValue) else onProtectApp(ruleValue)
                    addProtection = null
                }, enabled = ruleValue.isNotBlank() && !state.busy) { Text("Protect") }
            },
            dismissButton = { TextButton(onClick = { addProtection = null }) { Text("Cancel") } }
        )
    }
    if (failureDetails) {
        AlertDialog(onDismissRequest = { failureDetails = false }, title = { Text("Operation details") },
            text = {
                LazyColumn(Modifier.heightIn(max = 280.dp)) {
                    for ((path, why) in state.outcome?.issues.orEmpty()) item {
                        Text(path)
                        Text(why, Modifier.padding(bottom = 12.dp), color = MaterialTheme.colorScheme.error)
                    }
                }
            },
            confirmButton = { TextButton(onClick = { failureDetails = false }) { Text("Done") } })
    }
}

private fun cleanupReason(reason: CleanupReason) = when (reason) {
    CleanupReason.Duplicate -> "Verified duplicate"
    CleanupReason.Empty -> "Verified empty folder"
    CleanupReason.Temporary -> "App-owned cache older than 7 days"
    CleanupReason.ManagedDirectory -> "Managed folder · may be recreated"
    CleanupReason.Apk -> "APK installer · review only"
    CleanupReason.LargeMedia -> "Large media · review only"
    CleanupReason.PossibleAds -> "Media under an ad-related folder · review only"
    CleanupReason.Stale -> "App media unchanged for 90 days · review only"
}
