package com.example.androidmaiden.presentation.ui.screens.fileSystem

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import com.example.androidmaiden.data.repository.FileClearRepository
import com.example.androidmaiden.domain.service.FileIdentity
import com.example.androidmaiden.platform.stringResource
import com.example.androidmaiden.presentation.privacy.LocalPrivacy
import kotlinx.coroutines.CancellationException
import org.koin.compose.koinInject

private enum class FileCommand(val label: String) {
    Rename("fm_rename_file"), Recycle("fm_recycle_file")
}

@Composable
internal fun FileMutationActions(path: String, size: Long?, modified: Long?, dismiss: () -> Unit) {
    val workspace = LocalFileWorkspace.current ?: return
    if (LocalPrivacy.current.active) return
    val cleanup = koinInject<FileClearRepository>()
    var command by remember(path) { mutableStateOf<FileCommand?>(null) }
    FileCommandRows { recycle -> command = if (recycle) FileCommand.Recycle else FileCommand.Rename }
    val action = command ?: return
    var source by remember(path) { mutableStateOf<FileIdentity?>(null) }
    var failed by remember(path) { mutableStateOf(false) }
    var name by remember(path) { mutableStateOf(path.substringAfterLast('/')) }
    LaunchedEffect(path) {
        try {
            val live = workspace.reviewFile(path)
            check(live.file.size == size && live.file.lastModified == modified)
            source = live
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            failed = true
        }
    }
    val ready = source
    val rename = action == FileCommand.Rename
    AlertDialog(
        onDismissRequest = { command = null },
        title = { Text(stringResource(action.label)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                when {
                    failed -> Text(stringResource("fm_changed"))
                    ready == null -> LinearProgressIndicator()
                    else -> {
                        Text("\u2066" + ready.file.path + "\u2069")
                        Text("1 · " + formatWorkspaceSize(ready.file.size) + " (" + formatFileNumber(ready.file.size) + " B)",
                            style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"))
                        if (rename) OutlinedTextField(name, { name = it }, singleLine = true)
                        else Text(stringResource("fm_bin_space"))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = ready != null && (!rename || name.isNotBlank() && name != ready.file.name),
                onClick = {
                    if (ready != null) {
                        if (rename) workspace.rename(ready, name) else workspace.recycle(ready, cleanup)
                        dismiss()
                    }
                }) { Text(stringResource(action.label)) }
        },
        dismissButton = { TextButton({ command = null }) { Text(stringResource("catalog_cancel")) } }
    )
}

@Composable
internal fun FileCommandRows(select: (recycle: Boolean) -> Unit) {
    if (LocalPrivacy.current.active) return
    for (option in FileCommand.entries) {
        ListItem(headlineContent = { Text(stringResource(option.label)) },
            modifier = Modifier.clickable { select(option == FileCommand.Recycle) })
    }
}
