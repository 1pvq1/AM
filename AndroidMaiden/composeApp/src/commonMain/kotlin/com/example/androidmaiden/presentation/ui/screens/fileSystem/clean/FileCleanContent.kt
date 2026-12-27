package com.example.androidmaiden.presentation.ui.screens.fileSystem.clean

import com.example.androidmaiden.data.repository.volumeIds
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.material.icons.filled.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.ui.platform.LocalDensity
import com.example.androidmaiden.presentation.ui.theme.core.AppSpacing
import com.example.androidmaiden.data.local.CleanTotal
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.rememberLazyListState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import com.example.androidmaiden.data.local.CleanReview
import com.example.androidmaiden.presentation.ui.components.LocalNavigation
import com.example.androidmaiden.presentation.privacy.LocalPrivacy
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

private sealed interface ReviewPage {
    data object Loading : ReviewPage
    data object Failed : ReviewPage
    data class Ready(val rows: List<CleanupFinding>) : ReviewPage
}

private enum class CleanTab(val label: String) { Review("fm_review"), Bin("fm_bin"), Rules("fm_allowlist") }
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
    onStageForOrganize: ((CleanupFinding) -> Unit)?,
    onAnalyze: ((String) -> Unit)? = null,
    downloadDays: Int = 180,
    loadPage: suspend (CleanReview, CleanupReason?, String, String?, Int) -> List<CleanupFinding> = { _, _, _, _, _ -> emptyList() },
    onVerifyStorage: () -> Unit = {},
    onCancelReview: (() -> Unit)? = null,
    initialCategory: CleanupReason? = null
) {
    var tab by rememberSaveable { mutableStateOf(CleanTab.Review) }
    var failureDetails by remember { mutableStateOf(false) }
    var addProtection by remember { mutableStateOf<ProtectionTarget?>(null) }
    var ruleValue by remember { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf("") }
    val privacy = LocalPrivacy.current
    val requested = LocalNavigation.current?.reviewPath
    var exact by remember(requested) { mutableStateOf(requested) }
    var category by rememberSaveable { mutableStateOf(initialCategory) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    val review = state.review
    val detail = category != null || exact != null
    val queryKey = listOf(review?.generation, tab, category, filter, exact)
    var offset by remember(queryKey) { mutableIntStateOf(0) }
    val selectionKey = listOf(queryKey, offset, privacy.active, state.availableVolumes)
    var selected by remember(selectionKey) { mutableStateOf(setOf<String>()) }
    var selectedBin by remember(tab, bin, privacy.active, state.availableVolumes) { mutableStateOf(setOf<String>()) }
    var details by remember(selectionKey) { mutableStateOf<CleanupFinding?>(null) }
    var confirmation by remember(selectionKey, bin) { mutableStateOf<CleanConfirmation?>(null) }
    var retry by remember(queryKey, offset) { mutableIntStateOf(0) }
    val page by key(queryKey, offset, retry) {
        produceState<ReviewPage>(ReviewPage.Loading) {
            if (!detail || tab != CleanTab.Review) return@produceState
            value = try {
                if (filter.isNotBlank()) delay(200)
                if (review == null) ReviewPage.Failed
                else ReviewPage.Ready(loadPage(review, category, filter, exact, offset))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                ReviewPage.Failed
            }
        }
    }
    val loaded = (page as? ReviewPage.Ready)?.rows.orEmpty()
    val visible = loaded.take(CleanPageSize)
    fun closeDetail() {
        filter = ""
        if (searching) searching = false
        else {
            category = null
            exact = null
        }
    }
    FileBackHandler(enabled = tab == CleanTab.Review && detail) { closeDetail() }
    val metric = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum", textDirection = TextDirection.ContentOrLtr)
    val requestAccess = LocalRequestFileAccess.current
    val missingVolume = remember(review, state.availableVolumes) {
        review?.volumeIds()?.any { it !in state.availableVolumes } == true
    }
    val coverage = when {
        state.busy -> FileContentState.Scanning
        state.interrupted || state.error != null -> FileContentState.Error
        state.availableVolumes.isEmpty() && requestAccess != null -> FileContentState.PermissionLimited
        review?.status == "Unavailable" -> FileContentState.Unavailable
        missingVolume || review?.status == "Partial" -> FileContentState.Partial
        else -> FileContentState.Cached
    }
    fun actionable(item: CleanupFinding) = item.eligible && item.reviewed?.volume in state.availableVolumes &&
        (item.keeperVolume == null || item.keeperVolume in state.availableVolumes)
    val candidates = visible.filter { actionable(it) && it.file.path in selected }
    val binItems = bin.filter { it.payloadSha256 != null && it.id in selectedBin && it.volume in state.availableVolumes && it.state in setOf("Trashed", "NeedsReview") }
    Scaffold(topBar = {
        TopAppBar(title = {
            if (searching) FileSearchField(filter, stringResource("fm_filter")) { filter = it }
            else Text(stringResource("clean"))
        }, navigationIcon = {
            IconButton({ if (tab == CleanTab.Review && detail) closeDetail() else onBack() }) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, if (searching) "Close search" else "Back")
            }
        }, actions = {
            if (tab == CleanTab.Review && !searching) {
                if (category != null) IconButton({ searching = true }) { Icon(Icons.Default.Search, "Filter findings") }
                Box {
                    IconButton({ menu = true }) { Icon(Icons.Default.MoreVert, "Review options") }
                    DropdownMenu(menu, { menu = false }) {
                        DropdownMenuItem({ Text(stringResource("fm_verify")) }, { menu = false; onVerify() }, enabled = !state.busy)
                        DropdownMenuItem({ Text(stringResource("fm_rescan")) }, { menu = false; onVerifyStorage() }, enabled = !state.busy)
                    }
                }
            }
        })
    }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            PrimaryScrollableTabRow(selectedTabIndex = tab.ordinal, edgePadding = 0.dp) {
                for (section in CleanTab.entries) Tab(selected = tab == section, onClick = {
                    tab = section
                    searching = false
                    filter = ""
                }, text = { Text(stringResource(section.label), maxLines = 1) })
            }
            if (tab == CleanTab.Review) FileContentStatus(
                coverage, if (coverage == FileContentState.PermissionLimited) "Restricted" else review?.status,
                verifiedAt = review?.finishedAt, onRefresh = onRefresh, requestAccess = requestAccess,
                reason = if (missingVolume) "VolumeUnavailable" else null,
                timeLabel = stringResource("fm_reviewed")
            )
            if (privacy.active) com.example.androidmaiden.presentation.privacy.ProtectionHint()
            if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            state.checks?.let { count ->
                if (onCancelReview != null) TextButton(onCancelReview) {
                    Text(stringResource("catalog_cancel") + " · " + formatFileNumber(count),
                        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"))
                }
            }
            if (state.interrupted) Text(stringResource("fm_interrupted"), Modifier.padding(AppSpacing.medium))
            state.error?.let { Text(privacy.detail(it), Modifier.padding(AppSpacing.medium), color = MaterialTheme.colorScheme.error) }
            state.outcome?.let { result ->
                TextButton(onClick = { failureDetails = true }, enabled = result.issues.isNotEmpty()) {
                    Text("${formatFileNumber(result.succeeded)} completed · ${formatFileNumber(result.issues.size)} need attention",
                        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"))
                }
            }
            val overviewScroll = rememberLazyGridState()
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                val split = maxWidth >= 720.dp && detail && exact == null
                Row(Modifier.fillMaxSize()) {
                    if (tab == CleanTab.Review && (!detail || split)) {
                        val minWidth = if (LocalDensity.current.fontScale > 1.15f) 240.dp else 144.dp
                        LazyVerticalGrid(
                            columns = if (split) GridCells.Fixed(1) else GridCells.Adaptive(minWidth),
                            state = overviewScroll,
                            modifier = if (split) Modifier.fillMaxWidth(.38f) else Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(AppSpacing.medium),
                            horizontalArrangement = Arrangement.spacedBy(AppSpacing.small),
                            verticalArrangement = Arrangement.spacedBy(AppSpacing.small)
                        ) {
                            item(span = { GridItemSpan(maxLineSpan) }) {
                                Column {
                                    if (review != null && review.downloadDays != downloadDays)
                                        Text(stringResource("fm_renew", review.downloadDays, downloadDays), style = metric)
                                    if (review != null && review.issues > 0)
                                        Text("${formatFileNumber(review.issues)} checks incomplete · some results may be cached", style = metric)
                                    if (state.totals.isEmpty() && !state.busy)
                                        Text(if (coverage == FileContentState.Cached) "No findings in the reviewed index" else "No findings available")
                                }
                            }
                            items(state.totals, key = { it.reason }) { total ->
                                val reason = CleanupReason.valueOf(total.reason)
                                CategoryCard(total, reason, category == reason, review?.downloadDays ?: downloadDays) {
                                    filter = ""
                                    searching = false
                                    category = reason
                                }
                            }
                            if (review?.duplicates != true) item(span = { GridItemSpan(maxLineSpan) }) {
                                OutlinedButton(onClick = onVerify, enabled = !state.busy) { Text(stringResource("fm_verify")) }
                            }
                        }
                    }
                    if (tab != CleanTab.Review || detail) {
                        LazyColumn(
                            Modifier.weight(1f).fillMaxHeight(),
                            state = key(queryKey, offset) { rememberLazyListState() },
                            contentPadding = PaddingValues(AppSpacing.medium),
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            when (tab) {
                                CleanTab.Review -> {
                                    if (!split && review != null && review.downloadDays != downloadDays) item {
                                        Text(stringResource("fm_renew", review.downloadDays, downloadDays), style = metric)
                                    }
                                    if (!split && review != null && review.issues > 0) item {
                                        Text("${formatFileNumber(review.issues)} checks incomplete · some results may be cached", style = metric)
                                    }
                                    item {
                                        Text(category?.let { stringResource(categoryName(it)) } ?: privacy.name(exact.orEmpty()), style = MaterialTheme.typography.titleMedium)
                                        when (page) {
                                            ReviewPage.Failed -> TextButton({ retry++ }) { Text(stringResource("catalog_retry")) }
                                            ReviewPage.Loading -> LinearProgressIndicator(Modifier.fillMaxWidth())
                                            is ReviewPage.Ready -> if (visible.isEmpty()) Text("No matching cleanup findings")
                                        }
                                    }
                                    items(visible, key = { it.file.path }) { item ->
                                        ListItem(
                                            headlineContent = { Text(privacy.name(item.file.path, item.file.name, item.file.isDirectory)) },
                                            supportingContent = { Column {
                                                if (exact != null) Text(stringResource(categoryName(item.reason)), style = metric)
                                                if (item.appClutter) Text(item.app?.let { privacy.app(it.packageName, it.label ?: it.packageName) }
                                                    ?: item.evidence, style = metric)
                                                val modified = if (item.file.lastModified > 0) " · ${formatDateTime(item.file.lastModified)}" else ""
                                                Text(formatWorkspaceSize(item.file.size) + modified, style = metric.copy(textDirection = TextDirection.Ltr))
                                                item.protection?.let { Text(privacy.detail(it), style = metric) }
                                                if (item.reviewed?.volume !in state.availableVolumes || item.keeperVolume != null && item.keeperVolume !in state.availableVolumes) Text("Cached · refresh to verify access", style = metric)
                                            } },
                                            leadingContent = {
                                                if (actionable(item)) Checkbox(
                                                    checked = item.file.path in selected,
                                                    modifier = Modifier.semantics { contentDescription = "Select ${privacy.name(item.file.path, item.file.name, item.file.isDirectory)}" },
                                                    enabled = !state.busy && !privacy.active,
                                                    onCheckedChange = { checked ->
                                                        selected = if (checked) selected + item.file.path else selected - item.file.path
                                                    })
                                                else Icon(Icons.Default.Shield, "Review only")
                                            },
                                            trailingContent = { IconButton({ details = item }) { Icon(Icons.Default.Info, "Details") } }
                                        )
                                    }
                                    item {
                                        FilePageControls(
                                            if (offset > 0) ({ offset -= CleanPageSize }) else null,
                                            if (loaded.size > CleanPageSize) ({ offset += CleanPageSize }) else null
                                        )
                                    }
                                }
                                CleanTab.Bin -> {
                                    if (bin.isEmpty() && legacy.isEmpty()) item { Text("Recycle Bin is empty") }
                                    items(bin, key = { it.id }) { entry ->
                                        ListItem(
                                            headlineContent = { Text(privacy.name(entry.path, entry.name)) },
                                            leadingContent = { Checkbox(checked = entry.id in selectedBin,
                                                modifier = Modifier.semantics { contentDescription = "Select ${privacy.name(entry.path, entry.name)}" },
                                                enabled = !privacy.active && !state.busy && entry.payloadSha256 != null && entry.volume in state.availableVolumes &&
                                                    entry.state in setOf("Trashed", "NeedsReview"),
                                                onCheckedChange = { checked ->
                                                    selectedBin = if (checked) selectedBin + entry.id else selectedBin - entry.id
                                                }) },
                                            supportingContent = {
                                                Column {
                                                    Text("${formatWorkspaceSize(entry.bytes)} · ${formatDateTime(entry.createdAt)}",
                                                        style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"))
                                                    Text(privacy.path(entry.path, false))
                                                    if (entry.volume !in state.availableVolumes) Text("Original volume unavailable or access limited")
                                                    entry.issue?.let { Text(privacy.detail(it), color = MaterialTheme.colorScheme.error) }
                                                }
                                            }
                                        )
                                    }
                                    items(legacy, key = { "legacy:${it.originalPath}" }) { entry ->
                                        ListItem(
                                            headlineContent = { Text(privacy.name(entry.originalPath, entry.fileName)) },
                                            supportingContent = { Text("Legacy entry · original Recycle Bin location unavailable") }
                                        )
                                    }
                                }
                                CleanTab.Rules -> {
                                    item {
                                        FlowRow(horizontalArrangement = Arrangement.spacedBy(AppSpacing.small)) {
                                            OutlinedButton(onClick = { ruleValue = ""; addProtection = ProtectionTarget.Path }, enabled = !privacy.active && !state.busy) {
                                                Text("Add path")
                                            }
                                            OutlinedButton(onClick = { ruleValue = ""; addProtection = ProtectionTarget.App }, enabled = !privacy.active && !state.busy) {
                                                Text("Add app")
                                            }
                                        }
                                        if (rules.isEmpty()) Text("No allowlist rules")
                                    }
                                    items(rules, key = { it.id }) { rule ->
                                        ListItem(headlineContent = { Text(if (rule.kind == "App") privacy.app(rule.value) else privacy.path(rule.value)) }, supportingContent = { Text(rule.kind) },
                                            trailingContent = {
                                                IconButton(onClick = { onRemoveRule(rule.id) }, enabled = !privacy.active && !state.busy) {
                                                    Icon(Icons.Default.DeleteOutline, "Remove allowlist entry")
                                                }
                                            })
                                    }
                                }
                            }
                        }
                    }
                }
            }
            if ((tab == CleanTab.Review && candidates.isNotEmpty()) || (tab == CleanTab.Bin && binItems.isNotEmpty())) {
                Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                    FlowRow(Modifier.fillMaxWidth().padding(horizontal = AppSpacing.medium), horizontalArrangement = Arrangement.spacedBy(AppSpacing.small)) {
                        if (tab == CleanTab.Review) {
                            FilledTonalButton(onClick = { confirmation = CleanConfirmation(CleanAction.Stage, findings = candidates) },
                                enabled = !privacy.active && !state.busy) { Text("Review ${formatFileNumber(candidates.size)} selected") }
                        } else {
                            FilledTonalButton(onClick = { confirmation = CleanConfirmation(CleanAction.Restore, bin = binItems) },
                                enabled = !privacy.active && !state.busy) { Text("Restore") }
                            OutlinedButton(onClick = { confirmation = CleanConfirmation(CleanAction.Purge, bin = binItems) },
                                enabled = !privacy.active && !state.busy) { Text("Purge") }
                        }
                    }
                }
            }
        }
    }
    details?.let { item ->
        ModalBottomSheet(onDismissRequest = { details = null }) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = AppSpacing.large, vertical = AppSpacing.medium),
                verticalArrangement = Arrangement.spacedBy(AppSpacing.small)) {
                Text(privacy.name(item.file.path, item.file.name, item.file.isDirectory), style = MaterialTheme.typography.titleLarge)
                Text(privacy.path(item.file.path, item.file.isDirectory))
                Text(cleanupReason(item.reason))
                Text("${formatWorkspaceSize(item.file.size)} · ${formatFileNumber(item.file.size)} bytes",
                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"))
                if (item.file.lastModified > 0) Text("Modified ${formatDateTime(item.file.lastModified)}",
                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"))
                if (item.appClutter) {
                    Text("Evidence · ${item.evidence}")
                    Text(if (item.app?.installed == true) "App installation visible" else "Install status unknown")
                    if (item.reviewed == null) Text("Cached finding · current access could not be verified")
                }
                item.app?.let { Text(privacy.app(it.packageName, listOfNotNull(it.label, it.packageName).joinToString(" · "))) }
                item.keeper?.let { Text("Verified keeper · ${privacy.path(it, false)}") }
                item.protection?.let { Text(privacy.detail(it)) }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(AppSpacing.small)) {
                    TextButton(onClick = { onProtectPath(item); details = null }, enabled = !privacy.active && !state.busy) { Text("Protect path") }
                    item.app?.let { app ->
                        TextButton(onClick = { onProtectApp(app.packageName); details = null }, enabled = !privacy.active && !state.busy) { Text("Protect app") }
                    }
                    if (onAnalyze != null) {
                        TextButton(onClick = { onAnalyze(item.file.path.substringBeforeLast('/')); details = null }) { Text("Open in Analyze") }
                    }
                    if (!item.file.isDirectory && item.reviewed?.volume in state.availableVolumes && item.reviewed?.ownedCache != true && onStageForOrganize != null) {
                        TextButton(onClick = { onStageForOrganize(item); details = null }) { Text("Stage for Organize") }
                    }
                }
            }
        }
    }
    if (!privacy.active) confirmation?.takeIf {
        if (it.action == CleanAction.Stage) it.findings == candidates else it.bin == binItems
    }?.let { batch ->
        AlertDialog(
            onDismissRequest = { confirmation = null },
            title = { Text(batch.action.label) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.small)) {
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
            }, enabled = !privacy.active && !state.busy) { Text(batch.action.label) } },
            dismissButton = { TextButton(onClick = { confirmation = null }) { Text("Cancel") } }
        )
    }
    if (!privacy.active) addProtection?.let { target ->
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
                        Text(privacy.path(path, false))
                        Text(privacy.detail(why), Modifier.padding(bottom = AppSpacing.medium), color = MaterialTheme.colorScheme.error)
                    }
                }
            },
            confirmButton = { TextButton(onClick = { failureDetails = false }) { Text("Done") } })
    }
}

private fun cleanupReason(reason: CleanupReason) = when (reason) {
    CleanupReason.Manual -> "Moved by request"
    CleanupReason.EmptyFile -> "Zero bytes · review only"
    CleanupReason.OlderDownload -> "Download age based on modification time · review only"
    CleanupReason.PossibleRemnant -> "Older app media · install status unknown"
    CleanupReason.Duplicate -> "Verified duplicate"
    CleanupReason.Empty -> "Verified empty folder"
    CleanupReason.Temporary -> "App-owned cache older than 7 days"
    CleanupReason.ManagedDirectory -> "Managed folder · may be recreated"
    CleanupReason.Apk -> "APK installer · review only"
    CleanupReason.LargeMedia -> "Large media · review only"
    CleanupReason.PossibleAds -> "Media under an ad-related folder · review only"
    CleanupReason.Stale -> "App media unchanged for 90 days · review only"
}

private fun categoryName(reason: CleanupReason) = when (reason) {
    CleanupReason.Manual -> "fm_recycle_file"
    CleanupReason.EmptyFile -> "fm_empty_files"
    CleanupReason.Empty -> "fm_empty_folders"
    CleanupReason.ManagedDirectory -> "fm_managed"
    CleanupReason.Duplicate -> "fm_duplicates"
    CleanupReason.OlderDownload -> "settings_download_age"
    CleanupReason.PossibleRemnant -> "fm_remnants"
    CleanupReason.Temporary -> "fm_temporary"
    CleanupReason.Apk -> "fm_apk"
    CleanupReason.LargeMedia -> "fm_media"
    CleanupReason.PossibleAds -> "fm_ads"
    CleanupReason.Stale -> "fm_old_media"
}

private fun categoryIcon(reason: CleanupReason) = when (reason) {
    CleanupReason.EmptyFile -> Icons.Default.Description
    CleanupReason.Empty, CleanupReason.ManagedDirectory -> Icons.Default.Folder
    CleanupReason.Duplicate -> Icons.Default.ContentCopy
    CleanupReason.OlderDownload -> Icons.Default.Download
    CleanupReason.Temporary -> Icons.Default.Timer
    CleanupReason.LargeMedia -> Icons.Default.Collections
    else -> Icons.Default.Apps
}

@Composable
private fun CategoryCard(total: CleanTotal, reason: CleanupReason, selected: Boolean, days: Int, open: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val metric = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum", textDirection = TextDirection.ContentOrLtr)
    Surface(onClick = open, shape = MaterialTheme.shapes.medium,
        color = if (selected) colors.secondaryContainer else colors.surfaceContainerHigh) {
        Column(Modifier.padding(AppSpacing.medium), verticalArrangement = Arrangement.spacedBy(AppSpacing.tiny)) {
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(AppSpacing.small)) {
                Icon(categoryIcon(reason), null, tint = colors.primary, modifier = Modifier.size(20.dp))
                Text(formatFileNumber(total.count), style = metric, color = colors.primary)
            }
            Text(stringResource(categoryName(reason)), style = MaterialTheme.typography.titleSmall)
            val age = if (reason == CleanupReason.OlderDownload) " · " + stringResource("fm_days", days) else ""
            Text(formatWorkspaceSize(total.bytes) + age, style = metric, color = colors.onSurfaceVariant)
        }
    }
}
