package com.example.androidmaiden.presentation.ui.screens.settings.llm.components

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import com.example.androidmaiden.presentation.ui.theme.core.withTabularFigures
import androidx.compose.foundation.layout.*
import com.example.androidmaiden.presentation.ui.components.TooltipAction
import com.example.androidmaiden.domain.models.*
import com.example.androidmaiden.presentation.ui.screens.settings.llm.*
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.androidmaiden.presentation.ui.theme.core.AppSpacing
import com.example.androidmaiden.domain.model.*
import com.example.androidmaiden.presentation.ui.screens.settings.llm.LocalModelUiState
import org.jetbrains.compose.ui.tooling.preview.*

/**
 * UI section displaying local on-device AI models discovered on the device, custom folders, or AI Edge Gallery.
 * Prioritizes existing downloaded models to conserve bandwidth and storage space.
 *
 * @param uiState Local model state holding discovered and active models and granted folders.
 * @param onScanClick Action triggered when refreshing/scanning for models.
 * @param onSelectModel Action triggered when user selects a local model.
 * @param onImportClick Action triggered to open document picker or SAF.
 * @param onAddFolderClick Action triggered to pick a SAF directory tree (`ACTION_OPEN_DOCUMENT_TREE`).
 * @param modifier Optional layout modifier.
 */
@Composable
fun LocalModelPickerSection(
    uiState: LocalModelUiState,
    onScanClick: () -> Unit,
    onSelectModel: (String) -> Unit,
    onImportClick: () -> Unit,
    onAddFolderClick: () -> Unit,
    modifier: Modifier = Modifier,
    library: ModelLibrary? = null,
    openCatalog: (() -> Unit)? = null
) {
    val enabled = !uiState.isScanning && !uiState.runtimeBusy
    val checks = library?.integrity?.collectAsState()?.value.orEmpty()
    val jobs = library?.jobs?.collectAsState()?.value.orEmpty()
    val pending = library?.review?.collectAsState()?.value
    val catalog = library?.catalog?.collectAsState()?.value
    val managed = remember(jobs) {
        jobs.filter { it.installedAt != null && it.phase != Transfer.Cancelled }.associateBy { it.installedAt }
    }
    Surface(modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.padding(AppSpacing.large), verticalArrangement = Arrangement.spacedBy(AppSpacing.small)) {
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                itemVerticalAlignment = Alignment.CenterVertically) {
                Text("On-device AI models", style = MaterialTheme.typography.titleMedium)
                Row {
                    if (uiState.canImportFile) ModelAction("Import model", Icons.Default.Add, enabled, onImportClick)
                    ModelAction("Open model folder", Icons.Default.FolderOpen, enabled, onAddFolderClick)
                    ModelAction("Refresh models", Icons.Default.Refresh, enabled, onScanClick)
                    if (openCatalog != null) ModelAction("Catalog and downloads", Icons.Default.Download, true, openCatalog)
                }
            }
            if (catalog?.busy == true) LinearProgressIndicator(Modifier.fillMaxWidth())
            catalog?.notice?.let { Text(it, style = MaterialTheme.typography.bodySmall.withTabularFigures()) }
            uiState.grantedFolders.forEach { path ->
                TooltipAction(path) {
                    Text(path, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (uiState.isScanning) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = AppSpacing.small),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(AppSpacing.section))
                    Spacer(modifier = Modifier.width(AppSpacing.small))
                    Text(text = "Scanning model storage...", style = MaterialTheme.typography.bodySmall)
                }
            }

            listOfNotNull(uiState.errorMessage, uiState.discoveryIssue).distinct().forEach { issue ->
                Text(
                    text = issue,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            if (uiState.availableModels.isEmpty() && !uiState.isScanning && uiState.discoveryIssue == null &&
                uiState.errorMessage == null && catalog?.busy != true
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = AppSpacing.medium),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "No on-device models found. Open a model folder or use the catalog above.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.outline
                    )
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.small)) {
                    uiState.availableModels.forEach { model ->
                        val job = managed[model.path]
                        val state = job?.integrity ?: checks[model.id] ?: ModelIntegrity.Unverified
                        val isSelected = uiState.activeModel?.id == model.id
                        LocalModelItemRow(
                            model = model,
                            isSelected = isSelected,
                            enabled = enabled && model.isAvailable && state != ModelIntegrity.Corrupted &&
                                (job == null || state == ModelIntegrity.Verified),
                            onClick = { onSelectModel(model.id) }
                        ) {
                            if (library == null || !model.isAvailable) return@LocalModelItemRow
                            val review = pending?.takeIf { it.model.id == model.id }
                            Column {
                                InstalledVersion(model, library)
                                if (!model.path.startsWith("content:")) {
                                    Fingerprint(model.id, review, catalog?.busy == true, { library.review(model) }, state) {
                                        library.trust(it)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Composable row representing an individual local AI model item with source badge, format badge, and selection state.
 *
 * @param model Model metadata.
 * @param isSelected True if currently active.
 * @param onClick Selection handler.
 */
@Composable
internal fun LocalModelItemRow(
    model: LocalAiModel,
    isSelected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    fingerprint: @Composable () -> Unit
) {
    val path = model.displayPath.ifBlank { model.path.ifBlank { model.uriString } }
    var inspect by remember(model.id, path) { mutableStateOf(false) }
    if (inspect) {
        val clipboard = LocalClipboardManager.current
        AlertDialog(
            onDismissRequest = { inspect = false },
            title = { Text(model.name) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    SelectionContainer { Text(path) }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    clipboard.setText(AnnotatedString(path))
                    inspect = false
                }) { Text("Copy path") }
            },
            dismissButton = { TextButton(onClick = { inspect = false }) { Text("Close") } }
        )
    }
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = if (isSelected) colors.primaryContainer else colors.surfaceContainer
    ) {
        Column {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(
                    Modifier.weight(1f).selectable(isSelected, enabled = enabled, role = Role.RadioButton, onClick = onClick)
                        .padding(start = AppSpacing.medium, top = AppSpacing.medium, bottom = AppSpacing.medium),
                    verticalArrangement = Arrangement.spacedBy(AppSpacing.medium / 2)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(model.name, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall,
                            maxLines = 2, overflow = TextOverflow.Ellipsis)
                        RadioButton(selected = isSelected, onClick = null, enabled = enabled)
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(AppSpacing.medium / 2),
                        verticalArrangement = Arrangement.spacedBy(AppSpacing.tiny), itemVerticalAlignment = Alignment.CenterVertically) {
                        listOf(model.format.name, model.sourceTag).forEach { label ->
                            Surface(shape = MaterialTheme.shapes.small, color = colors.secondaryContainer) {
                                Text(label, Modifier.padding(horizontal = AppSpacing.medium / 2, vertical = AppSpacing.tiny / 2),
                                    style = MaterialTheme.typography.labelSmall)
                            }
                        }
                        Text(model.getFormattedSize(), style = MaterialTheme.typography.labelMedium.withTabularFigures())
                    }
                    TooltipAction(path) { Text(path, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall) }
                    if (!model.isAvailable) Text("File unavailable", color = colors.error)
                }
                IconButton(onClick = { inspect = true }, enabled = path.isNotBlank()) {
                    Icon(Icons.Default.Info, "Inspect path for ${model.name}")
                }
            }
            Box(Modifier.padding(horizontal = AppSpacing.medium)) { fingerprint() }
        }
    }
}

/** Previews the selected Gallery model and registration feedback. */
@Preview
@Composable
private fun LocalModelPickerPreview() {
    val model = LocalAiModel(
        id = "gemma-v2", name = "gemma-4-E4B-it", path = "/Models/v2/gemma-4-E4B-it.litertlm",
        format = ModelFileFormat.LITERT_LM, sizeBytes = 3659530240L, sourceTag = "AI Edge Gallery"
    )
    MaterialTheme {
        LocalModelPickerSection(
            uiState = LocalModelUiState(
                availableModels = listOf(model), activeModel = model,
                hasDesktopRuntime = true, canImportFile = true,
                discoveryIssue = "Model folder unavailable. Check access and rescan."
            ),
            onScanClick = {}, onSelectModel = {}, onImportClick = {}, onAddFolderClick = {}
        )
    }
}


@Composable
private fun ModelAction(label: String, icon: ImageVector, enabled: Boolean, action: () -> Unit) {
    TooltipAction(label) { IconButton(action, enabled = enabled) { Icon(icon, label) } }
}

@Composable
internal fun Fingerprint(
    id: String, review: Review?, busy: Boolean, check: () -> Unit,
    state: ModelIntegrity = ModelIntegrity.Unverified, trust: (Review) -> Unit
) {
    var open by remember(id, review) { mutableStateOf(review != null) }
    val requester = remember { BringIntoViewRequester() }
    val checking = state == ModelIntegrity.Checking
    val status = when {
        checking -> state
        review?.changed == true -> ModelIntegrity.Changed
        review != null -> ModelIntegrity.AwaitingTrust
        else -> state
    }
    Column(Modifier.bringIntoViewRequester(requester).padding(bottom = AppSpacing.small)) {
        FlowRow(verticalArrangement = Arrangement.Center, itemVerticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.small)) {
            IntegrityLabel(status)
            if (!checking && state != ModelIntegrity.Removed) {
                TextButton(check, enabled = !busy) {
                    Text(if (state == ModelIntegrity.Unverified && review == null) "Check SHA-256" else "Check again")
                }
            }
            if (review != null && !checking) {
                TextButton({ open = !open }) { Text(if (open) "Hide fingerprint" else "Review fingerprint") }
            }
        }
        if (checking) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (open && review != null && !checking) {
            LaunchedEffect(review) { requester.bringIntoView() }
            review.previous?.let {
                Text("Previously trusted", style = MaterialTheme.typography.labelMedium)
                DigestText(it)
            }
            Text("Compare the current SHA-256 with the publisher before trusting this file.")
            DigestText(review.digest)
            Button({ trust(review) }, enabled = !busy) {
                Text(if (review.changed) "Trust changed fingerprint" else "Trust this fingerprint")
            }
        }
    }
}
