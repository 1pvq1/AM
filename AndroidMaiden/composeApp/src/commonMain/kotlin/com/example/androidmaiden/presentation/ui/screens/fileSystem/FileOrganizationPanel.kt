package com.example.androidmaiden.presentation.ui.screens.fileSystem

import com.example.androidmaiden.presentation.privacy.LocalPrivacy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import com.example.androidmaiden.core.util.FileTypeUtils
import com.example.androidmaiden.data.local.FileMetadata
import com.example.androidmaiden.data.local.FileOrganizationRule
import com.example.androidmaiden.data.repository.*
import com.example.androidmaiden.domain.model.Tag
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private enum class OrganizationPanel { Rules, Edit, Preview, Tags, Destination, MoveReview }

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FileOrganizationPanel(
    repository: FileOrganizationRepository,
    workspace: FileWorkspaceRepository,
    initialScope: SuggestionScope,
    manage: Boolean,
    tags: List<Tag>,
    busy: Boolean,
    destination: String?,
    requestAccess: () -> Unit,
    onHistory: () -> Unit
) {
    val rules by repository.rules.collectAsState(emptyList())
    val draft by repository.draft.collectAsState(null)
    val coroutineScope = rememberCoroutineScope()
    var panel by remember { mutableStateOf(OrganizationPanel.Rules) }
    var editing by remember { mutableStateOf<FileOrganizationRule?>(null) }
    var preview by remember { mutableStateOf<SuggestionPreview?>(null) }
    var transfer by remember { mutableStateOf<TransferReview?>(null) }
    var cursors by remember { mutableStateOf(listOf("")) }
    var working by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var confirmStage by remember { mutableStateOf(false) }

    fun work(block: suspend () -> Unit) {
        if (working) return
        working = true
        error = null
        coroutineScope.launch {
            try {
                block()
            } catch (failure: CancellationException) {
                throw failure
            } catch (failure: Exception) {
                error = failure.message ?: "File review failed"
            } finally {
                working = false
            }
        }
    }

    suspend fun openPreview() {
        val updated = repository.preview()
        cursors = listOf("")
        preview = updated
        panel = OrganizationPanel.Preview
    }

    val protected = LocalPrivacy.current.active
    fun edit(rule: FileOrganizationRule) {
        if (protected) return
        editing = rule
        panel = OrganizationPanel.Edit
    }

    fun apply(action: OrganizationAction) {
        preview?.let { repository.apply(it, action) }
        onHistory()
    }

    error?.let { Text(LocalPrivacy.current.detail(it), color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(vertical = 6.dp)) }
    if (protected) com.example.androidmaiden.presentation.privacy.ProtectionHint()
    if (working) LinearProgressIndicator(Modifier.fillMaxWidth())
    if (panel != OrganizationPanel.Rules) {
        TextButton(onClick = {
            panel = if (panel == OrganizationPanel.Preview || panel == OrganizationPanel.Edit) {
                OrganizationPanel.Rules
            } else OrganizationPanel.Preview
            error = null
        }, enabled = !working) { Text(if (panel == OrganizationPanel.Preview || panel == OrganizationPanel.Edit) "Rules" else "Back to selection") }
    }

    when (panel) {
        OrganizationPanel.Rules -> {
            Text(if (manage) "Organization rules" else "Suggestions", style = MaterialTheme.typography.titleLarge)
            initialScope.folder?.let { Text(displayFilePath(LocalPrivacy.current.path(it)), style = MaterialTheme.typography.bodySmall) }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (draft != null) TextButton(onClick = { work { openPreview() } }, enabled = !working) {
                    Text("Resume review")
                }
                if (!protected) TextButton(onClick = { edit(FileOrganizationRepository.newRule()) }, enabled = !working) { Text("New rule") }
            }
            LazyColumn {
                if (!protected) item {
                    Text("Presets", style = MaterialTheme.typography.titleSmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AssistChip(onClick = {
                            work {
                                val root = workspace.volumesNow().firstOrNull { !it.isExternalRemovable }?.path
                                checkNotNull(root) { "Primary storage is unavailable" }
                                edit(FileOrganizationRepository.newRule().copy(
                                    name = "Older Downloads", folder = root.trimEnd('/') + "/Download", minimumDays = 30
                                ))
                            }
                        }, label = { Text("Older Downloads") })
                        AssistChip(onClick = { edit(FileOrganizationRepository.newRule().copy(
                            name = "Large Videos", category = "Videos", minimumBytes = 100_000_000
                        )) }, label = { Text("Large Videos") })
                    }
                }
                items(rules, key = { it.id }) { rule ->
                    OrganizationRuleRow(rule, working, onPreview = {
                        work {
                            repository.start(rule.id, initialScope)
                            openPreview()
                        }
                    }, onEdit = { edit(rule) })
                }
            }
        }
        OrganizationPanel.Edit -> editing?.let { rule ->
            RuleEditor(rule, initialScope.folder, working, onSave = { updated ->
                work {
                    repository.saveRule(updated)
                    panel = OrganizationPanel.Rules
                }
            }, onDelete = { work { repository.deleteRule(rule.id); panel = OrganizationPanel.Rules } })
        }
        OrganizationPanel.Preview -> preview?.let { current ->
            SuggestionResults(
                preview = current,
                busy = working || busy,
                hasPrevious = cursors.size > 1,
                onPrevious = { work {
                    val previous = cursors.dropLast(1)
                    preview = repository.preview(previous.last(), verifySelection = false).copy(exclusions = current.exclusions)
                    cursors = previous
                } },
                onNext = { work {
                    current.nextPage?.let { next ->
                        preview = repository.preview(next, verifySelection = false).copy(exclusions = current.exclusions)
                        cursors = cursors + next
                    }
                } },
                onSelect = { file, selected -> work {
                    repository.select(current, file, selected)
                    preview = repository.preview(cursors.last())
                } },
                onRemove = { path -> work {
                    repository.removeSelection(current.draft, path)
                    preview = repository.preview(cursors.last())
                } },
                onStage = { confirmStage = true },
                onTags = { panel = OrganizationPanel.Tags },
                onMove = { panel = OrganizationPanel.Destination }
            )
        }
        OrganizationPanel.Tags -> {
            preview?.let { SelectionMetrics(it) }
            TagBatchPicker(tags, busy) { add, remove -> apply(OrganizationAction.Tags(add, remove)) }
        }
        OrganizationPanel.Destination -> DestinationPicker(workspace, destination, FileOperationKind.Move, requestAccess,
            chooseLabel = "Review destination") { folder ->
            work {
                transfer = repository.reviewMove(checkNotNull(preview), folder)
                workspace.saveSetting("last_destination", folder)
                panel = OrganizationPanel.MoveReview
            }
        }
        OrganizationPanel.MoveReview -> transfer?.let { review ->
            TransferConfirmation(review, FileOperationKind.Move, busy) { decisions ->
                apply(OrganizationAction.Move(review, decisions))
            }
        }
    }

    if (confirmStage) AlertDialog(
        onDismissRequest = { confirmStage = false },
        title = { Text("Stage selected files?") },
        text = { preview?.let { SelectionMetrics(it) } },
        confirmButton = {
            TextButton(onClick = { confirmStage = false; apply(OrganizationAction.Stage) }, enabled = !busy) { Text("Stage files") }
        },
        dismissButton = { TextButton(onClick = { confirmStage = false }) { Text("Cancel") } }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun OrganizationRuleRow(rule: FileOrganizationRule, busy: Boolean, onPreview: () -> Unit, onEdit: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(LocalPrivacy.current.rule(rule.id, rule.name), style = MaterialTheme.typography.titleMedium)
            Text(ruleConditions(rule),
                style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.ContentOrLtr))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(onClick = onPreview, enabled = !busy) { Text("Preview") }
                TextButton(onClick = onEdit, enabled = !busy && !LocalPrivacy.current.active) { Text("Edit") }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RuleEditor(
    rule: FileOrganizationRule,
    scopeFolder: String?,
    working: Boolean,
    onSave: (FileOrganizationRule) -> Unit,
    onDelete: () -> Unit
) {
    var name by remember(rule) { mutableStateOf(rule.name) }
    var folder by remember(rule) { mutableStateOf(rule.folder.orEmpty()) }
    var category by remember(rule) { mutableStateOf(rule.category) }
    var size by remember(rule) { mutableStateOf(rule.minimumBytes?.toString().orEmpty()) }
    var days by remember(rule) { mutableStateOf(rule.minimumDays?.toString().orEmpty()) }
    var delete by remember { mutableStateOf(false) }
    val sizeValid = size.isEmpty() || size.toLongOrNull()?.let { it >= 0 } == true
    val daysValid = days.isEmpty() || days.toIntOrNull()?.let { it in 0..365_000 } == true
    val folderValid = folder.isBlank() || folder.trim().startsWith("/")
    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Edit rule", style = MaterialTheme.typography.titleLarge)
        OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text("Rule name") }, singleLine = true)
        OutlinedTextField(folder, { folder = it }, Modifier.fillMaxWidth(), label = { Text("Source folder (optional)") },
            isError = !folderValid)
        scopeFolder?.let { TextButton(onClick = { folder = it }) { Text("Use current folder") } }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(category == null, { category = null }, label = { Text("Any type") })
            for (type in FileTypeUtils.categories) FilterChip(category == type, { category = type }, label = { Text(type) })
        }
        OutlinedTextField(size, { size = it }, Modifier.fillMaxWidth(), label = { Text("Minimum bytes") },
            singleLine = true, isError = !sizeValid, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
        OutlinedTextField(days, { days = it }, Modifier.fillMaxWidth(), label = { Text("Minimum age in days") },
            singleLine = true, isError = !daysValid, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Button(enabled = !working && name.isNotBlank() && sizeValid && daysValid && folderValid, onClick = {
                onSave(rule.copy(name = name, folder = folder.trim().ifEmpty { null }, category = category,
                    minimumBytes = size.toLongOrNull(), minimumDays = days.toIntOrNull()))
            }) { Text("Save rule") }
            if (rule.revision > 0) TextButton(onClick = { delete = true }, enabled = !working) { Text("Delete rule") }
        }
    }
    if (delete) AlertDialog(onDismissRequest = { delete = false },
        title = { Text("Delete this rule?") }, text = { Text(rule.name) },
        confirmButton = { TextButton(onClick = { delete = false; onDelete() }) { Text("Delete") } },
        dismissButton = { TextButton(onClick = { delete = false }) { Text("Cancel") } })
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SuggestionResults(
    preview: SuggestionPreview,
    busy: Boolean,
    hasPrevious: Boolean,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onSelect: (FileMetadata, Boolean) -> Unit,
    onRemove: (String) -> Unit,
    onStage: () -> Unit,
    onTags: () -> Unit,
    onMove: () -> Unit
) {
    val selection = remember(preview.selected) { preview.selected.mapTo(hashSetOf()) { it.path } }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(LocalPrivacy.current.rule(preview.rule.id, preview.rule.name), style = MaterialTheme.typography.titleLarge)
        Text(ruleConditions(preview.rule), style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.ContentOrLtr))
        SelectionMetrics(preview)
        val canApply = !LocalPrivacy.current.active && selection.isNotEmpty() && !busy
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilledTonalButton(onStage, enabled = canApply) { Text("Stage") }
            FilledTonalButton(onTags, enabled = canApply) { Text("Change tags") }
            FilledTonalButton(onMove, enabled = canApply) { Text("Move") }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (hasPrevious) TextButton(onPrevious, enabled = !busy) { Text("Previous matches") }
            if (preview.nextPage != null) TextButton(onNext, enabled = !busy) { Text("More matches") }
        }
        key(preview.files.firstOrNull()?.path) {
            LazyColumn {
                items(preview.exclusions.entries.toList(), key = { "excluded:${it.key}" }) { (path, reason) ->
                    ListItem(
                        headlineContent = { Text(LocalPrivacy.current.name(path)) },
                        supportingContent = { Text(LocalPrivacy.current.detail(reason), color = MaterialTheme.colorScheme.error) },
                        trailingContent = { TextButton(onClick = { onRemove(path) }, enabled = !busy) { Text("Deselect") } }
                    )
                }
                if (preview.files.isEmpty()) item { Text("No indexed files match this rule.") }
                items(preview.files, key = { it.path }) { file ->
                    val checked = file.path in selection
                    ListItem(
                        headlineContent = { Text(LocalPrivacy.current.name(file.path, file.name)) },
                        supportingContent = {
                            Column {
                                Text(formatWorkspaceSize(file.size), style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"))
                                Text(displayFilePath(LocalPrivacy.current.path(file.parentPath)), style = MaterialTheme.typography.bodySmall)
                            }
                        },
                        leadingContent = { Checkbox(checked, onCheckedChange = null, enabled = !busy) },
                        modifier = Modifier.toggleable(checked, enabled = !busy, role = Role.Checkbox) { onSelect(file, it) }
                    )
                }
            }
        }
    }
}

@Composable
private fun SelectionMetrics(preview: SuggestionPreview) {
    val bytes = preview.selected.sumOf { it.bytes }
    val style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum", textDirection = TextDirection.ContentOrLtr)
    Text("${formatFileNumber(preview.selected.size)} selected · ${formatWorkspaceSize(bytes)} · ${formatFileNumber(bytes)} bytes", style = style)
    if (preview.exclusions.isNotEmpty()) Text("${formatFileNumber(preview.exclusions.size)} need review", style = style)
}

@Composable
private fun ruleConditions(rule: FileOrganizationRule): String = listOfNotNull(
    rule.folder?.let { displayFilePath(LocalPrivacy.current.path(it)) }, rule.category, rule.minimumBytes?.let { "$it bytes or more" },
    rule.minimumDays?.let { "At least $it days old" }
).joinToString(" · ").ifEmpty { "All regular files in scope" }

private fun displayFilePath(path: String) = "\u2066$path\u2069"
