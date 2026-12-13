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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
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
    modifier: Modifier = Modifier
) {
    val enabled = !uiState.isScanning && !uiState.runtimeBusy
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                itemVerticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.SmartToy,
                        contentDescription = "Local Models",
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "On-Device AI Models",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    IconButton(onClick = onAddFolderClick, enabled = enabled) {
                        Icon(
                            imageVector = Icons.Default.CreateNewFolder,
                            contentDescription = "Add Model Folder",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                    if (uiState.canImportFile) IconButton(onClick = onImportClick, enabled = enabled) {
                        Icon(
                            imageVector = Icons.Default.FolderOpen,
                            contentDescription = "Import Model File",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                    IconButton(onClick = onScanClick, enabled = enabled) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = "Scan Models",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }

            Text(
                text = if (uiState.hasDesktopRuntime) {
                    "Select a .litertlm file from AI Edge Gallery or an added folder for on-device chat."
                } else {
                    "Scans downloaded models (.task, .bin, .tflite, .gguf, .onnx) from public storage, AI Edge Gallery, and user-added folder trees."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (uiState.grantedFolders.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "Granted Folders (${uiState.grantedFolders.size})",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.secondary
                    )
                    uiState.grantedFolders.forEach { folderUri ->
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.surface
                        ) {
                            Row(
                                modifier = Modifier.padding(8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (uiState.hasDesktopRuntime) folderUri else folderUri.substringAfterLast('%').take(40),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.outline,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }

            if (uiState.isScanning) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(24.dp))
                    Spacer(modifier = Modifier.width(8.dp))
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

            if (uiState.availableModels.isEmpty() && !uiState.isScanning) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "No on-device models found. Tap 'Add Folder' or 'Import File' to load models.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.outline
                    )
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    uiState.availableModels.forEach { model ->
                        val isSelected = uiState.activeModel?.id == model.id
                        LocalModelItemRow(
                            model = model,
                            isSelected = isSelected,
                            enabled = enabled && model.isAvailable,
                            onClick = { onSelectModel(model.id) }
                        )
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
private fun LocalModelItemRow(
    model: LocalAiModel,
    isSelected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val path = model.path.ifBlank { model.uriString }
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
        color = if (isSelected) colors.primaryContainer else colors.surface
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(
                Modifier.weight(1f).selectable(isSelected, enabled = enabled, role = Role.RadioButton, onClick = onClick)
                    .padding(start = 12.dp, top = 12.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(model.name, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                    RadioButton(selected = isSelected, onClick = null, enabled = enabled)
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                    listOf(model.format.name, model.sourceTag).forEach { label ->
                        Surface(shape = MaterialTheme.shapes.small, color = colors.secondaryContainer) {
                            Text(label, Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                style = MaterialTheme.typography.labelSmall)
                        }
                    }
                    Text(model.getFormattedSize(), style = MaterialTheme.typography.labelMedium.withTabularFigures())
                }
                Text(path, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
                if (!model.isAvailable) Text("File unavailable", color = colors.error)
            }
            IconButton(onClick = { inspect = true }, enabled = path.isNotBlank()) {
                Icon(Icons.Default.Info, "Inspect path for ${model.name}")
            }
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
