package com.example.androidmaiden.presentation.ui.screens.fileSystem.analyze

import com.example.androidmaiden.presentation.privacy.LocalPrivacy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.androidmaiden.core.util.formatDateTime
import com.example.androidmaiden.data.repository.*
import com.example.androidmaiden.presentation.ui.screens.fileSystem.formatFileNumber
import com.example.androidmaiden.presentation.ui.screens.fileSystem.formatFileCount
import com.example.androidmaiden.presentation.ui.screens.fileSystem.formatWorkspaceSize
import kotlinx.coroutines.CancellationException
import com.example.androidmaiden.presentation.ui.screens.fileSystem.FilePageControls
import androidx.compose.foundation.lazy.rememberLazyListState
import kotlinx.coroutines.flow.conflate
import com.example.androidmaiden.platform.stringResource

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun AnalysisFolderSheet(
    path: String,
    diagnostics: FileDiagnosticsRepository,
    onDismiss: () -> Unit,
    onJump: (String) -> Unit,
    onStage: ((String) -> Unit)?,
    onSuggestions: (() -> Unit)? = null
) {
    var summary by remember(path) { mutableStateOf<FolderDiagnosticSummary?>(null) }
    var query by remember(path) { mutableStateOf<FolderQuery?>(null) }
    var results by remember(path) { mutableStateOf<List<FolderQueryResult>?>(null) }
    var error by remember(path) { mutableStateOf<String?>(null) }
    var offset by remember(path, query) { mutableIntStateOf(0) }
    var retry by remember(path) { mutableIntStateOf(0) }
    LaunchedEffect(path, query, offset, retry) {
        error = null
        try {
            val selected = query
            if (selected == null) diagnostics.changes.conflate().collect { summary = diagnostics.summarize(path) }
            else {
                results = null
                results = diagnostics.query(path, selected, offset)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            error = "The indexed folder could not be read"
        }
    }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        LazyColumn(
            Modifier.fillMaxWidth().heightIn(max = 560.dp),
            state = key(path, query, offset) { rememberLazyListState() },
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            item {
                Text("Folder summary", style = MaterialTheme.typography.titleLarge)
                if (onSuggestions != null) TextButton(onClick = onSuggestions) { Text("Suggestions") }
                Text(LocalPrivacy.current.path(path), style = MaterialTheme.typography.bodyMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (choice in FolderQuery.entries) {
                        FilterChip(selected = choice == query, onClick = { query = if (query == choice) null else choice },
                            label = { Text(when (choice) {
                                FolderQuery.Large -> "Large files"
                                FolderQuery.Untagged -> "Untagged"
                                FolderQuery.Duplicates -> "Duplicates"
                            }) })
                    }
                }
            }
            if (error != null) item {
                Text(LocalPrivacy.current.detail(requireNotNull(error)), color = MaterialTheme.colorScheme.error)
                TextButton({ retry++ }) { Text(stringResource("catalog_retry")) }
            }
            else if (query != null) {
                val current = if (query == FolderQuery.Duplicates) results else results?.take(100)
                when {
                    current == null -> item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
                    current.isEmpty() -> item { Text(stringResource("fm_no_matches")) }
                    else -> items(current, key = { it.entry.path }) { result ->
                        ListItem(
                            headlineContent = { Text(LocalPrivacy.current.name(result.entry.path, result.entry.name)) },
                            supportingContent = {
                                Column {
                                    Text(formatWorkspaceSize(result.entry.size), style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"))
                                    result.keeper?.let { Text("Keep ${LocalPrivacy.current.name(it)}") }
                                }
                            },
                            trailingContent = {
                                Column {
                                    TextButton(onClick = { onJump(result.entry.path.substringBeforeLast('/')) }) { Text("Open folder") }
                                    onStage?.let { stage -> TextButton(onClick = { stage(result.entry.path) }) { Text(stringResource("fm_stage_file")) } }
                                }
                            }
                        )
                    }
                }
                if (query != FolderQuery.Duplicates) item {
                    FilePageControls(
                        if (offset > 0) ({ offset -= 100 }) else null,
                        if ((results?.size ?: 0) > 100) ({ offset += 100 }) else null
                    )
                }
            } else {
                val value = summary
                if (value == null) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
                else {
                    item { FolderSummaryOverview(value) }
                    if (value.largest.isNotEmpty()) item { Text("Largest items", style = MaterialTheme.typography.titleMedium) }
                    items(value.largest, key = { it.entry.path }) { largest ->
                        val entry = largest.entry
                        ListItem(
                            headlineContent = { Text(LocalPrivacy.current.name(entry.path, entry.name, entry.isDirectory)) },
                            supportingContent = { Text(formatWorkspaceSize(largest.bytes),
                                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum")) },
                            trailingContent = {
                                if (entry.isDirectory) TextButton(onClick = { onJump(entry.path) }) { Text("Open") }
                                else onStage?.let { stage -> TextButton(onClick = { stage(entry.path) }) { Text(stringResource("fm_stage_file")) } }
                            }
                        )
                    }
                }
            }
            item {
                HorizontalDivider()
                Text("Android storage boundaries", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp))
                Text("Android protects system paths and other apps’ private folders.")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (protected in listOf("/data", "/dev", "/etc", "/storage/emulated/0/Android/data", "/storage/emulated/0/Android/obb")) {
                        AssistChip(onClick = { onJump(protected) }, label = { Text(protected.removePrefix("/storage/emulated/0")) })
                    }
                }
            }
        }
    }
}

@Composable
internal fun FolderSummaryOverview(value: FolderDiagnosticSummary) {
    val numbers = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum")
    val label = when (value.coverage) {
        "Ready" -> "Indexed contents"
        "Empty" -> "Verified empty"
        "Restricted" -> "Restricted folder"
        "Unavailable", "Missing" -> "Folder unavailable"
        "Error" -> "Listing failed"
        "Partial" -> "Partial indexed contents"
        else -> "Cached or awaiting verification"
    }
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = MaterialTheme.shapes.medium) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(label, style = MaterialTheme.typography.titleSmall)
            if (value.fileCount > 0 || value.folderCount > 0) {
                Text("${formatWorkspaceSize(value.bytes)} · ${formatFileCount(value.fileCount, "files")} · ${formatFileCount(value.folderCount, "folders")}", style = numbers)
            }
            value.latestModified?.let { Text("Latest indexed modification ${formatDateTime(it)}", style = numbers) }
            value.app?.let {
                Text("${LocalPrivacy.current.app(it.packageName, it.label ?: it.packageName)} · ${it.source}")
            }
            for ((type, bytes) in value.typeBytes) {
                val percent = if (value.bytes == 0L) 0.0 else bytes.toDouble() * 100 / value.bytes
                Text("$type · ${formatWorkspaceSize(bytes)} · ${formatFileNumber(percent, 1)}%", style = numbers)
            }
        }
    }
}
