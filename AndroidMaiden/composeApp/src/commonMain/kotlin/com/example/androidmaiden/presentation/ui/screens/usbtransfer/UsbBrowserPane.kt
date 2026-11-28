package com.example.androidmaiden.presentation.ui.screens.usbtransfer

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material.icons.*
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.androidmaiden.domain.usbtransfer.*
import com.example.androidmaiden.presentation.ui.screens.hardware.asMemory
import com.example.androidmaiden.presentation.viewmodel.*

/** Displays one side of the transfer browser with breadcrumbs and explicit item selection. */
@Composable
internal fun UsbBrowserPane(
    side: UsbSide,
    pane: UsbPane,
    busy: Boolean,
    modifier: Modifier,
    onChooseFolder: (() -> Unit)?,
    onOpen: (UsbSide, UsbItem) -> Unit,
    onBreadcrumb: (UsbSide, Int) -> Unit,
    onToggle: (UsbSide, UsbItem) -> Unit
) {
    Card(modifier.fillMaxHeight()) {
        Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(side.label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                if (onChooseFolder != null) {
                    IconButton(onClick = onChooseFolder, enabled = !busy) { Icon(Icons.Default.FolderOpen, "Choose Mac folder") }
                }
            }
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically
            ) {
                pane.path.forEachIndexed { index, folder ->
                    if (index != 0) Text("/")
                    TextButton(onClick = { onBreadcrumb(side, index) }, enabled = !busy && index < pane.path.lastIndex) {
                        Text(folder.name, maxLines = 1)
                    }
                }
            }
            if (pane.selected.isNotEmpty()) {
                Text("${pane.selected.size} selected", style = MaterialTheme.typography.labelMedium)
            }
            if (pane.files.isEmpty()) {
                Text(
                    when {
                        pane.folder != null -> "This folder is empty."
                        side == UsbSide.ANDROID -> "Waiting for Android storage."
                        else -> "Choose a Mac folder."
                    },
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            LazyColumn(Modifier.weight(1f)) {
                items(pane.files, key = { it.id }) { item ->
                    UsbFileRow(item, item.id in pane.selected, !busy,
                        onToggle = { onToggle(side, item) },
                        onOpen = { if (item.isFolder) onOpen(side, item) else onToggle(side, item) })
                }
            }
        }
    }
}

/** Keeps folder navigation separate from checking the folder for transfer. */
@Composable
private fun UsbFileRow(item: UsbItem, selected: Boolean, enabled: Boolean, onToggle: () -> Unit, onOpen: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 44.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(checked = selected, onCheckedChange = { onToggle() }, enabled = enabled)
        Row(
            Modifier.weight(1f).clickable(enabled = enabled, onClick = onOpen).padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(if (item.isFolder) Icons.Default.Folder else Icons.Default.InsertDriveFile, null, Modifier.size(20.dp))
            Column {
                Text(item.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (item.bytes != null) Text(item.bytes.asMemory(), style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}
