package com.example.androidmaiden.presentation.ui.screens.usbtransfer

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.*
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.dp
import com.example.androidmaiden.domain.usbtransfer.*
import com.example.androidmaiden.presentation.ui.screens.hardware.asMemory

/** Renders one file as an interactive list row or grid tile. */
@Composable
internal fun UsbFileItem(
    item: UsbItem, layout: UsbPaneLayout, selected: Boolean, dropHovered: Boolean, enabled: Boolean,
    modifier: Modifier, onToggle: () -> Unit, onOpen: () -> Unit, dragSource: Modifier
) {
    val color = when {
        dropHovered -> MaterialTheme.colorScheme.primaryContainer
        selected -> MaterialTheme.colorScheme.secondaryContainer
        layout == UsbPaneLayout.GRID -> MaterialTheme.colorScheme.surfaceContainerHigh
        else -> MaterialTheme.colorScheme.surfaceVariant
    }
    val selectionLabel = Modifier.semantics { contentDescription = "Select ${item.name}" }
    val itemSurface = modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).background(color)
    if (layout == UsbPaneLayout.LIST) {
        Row(itemSurface.heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = selected, onCheckedChange = { onToggle() }, enabled = enabled,
                modifier = selectionLabel)
            Row(
                Modifier.weight(1f).then(dragSource).clickable(enabled = enabled, onClick = onOpen).padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically
            ) {
                UsbItemIcon(item, Modifier.size(20.dp))
                Column { UsbItemLabel(item, centered = false) }
            }
        }
    } else {
        Box(itemSurface.heightIn(min = 108.dp)) {
            Column(
                Modifier.fillMaxWidth().height(108.dp).then(dragSource)
                    .clickable(enabled = enabled, onClick = onOpen).padding(horizontal = 6.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                UsbItemIcon(item, Modifier.size(28.dp))
                UsbItemLabel(item, centered = true)
            }
            Checkbox(
                checked = selected, onCheckedChange = { onToggle() }, enabled = enabled,
                modifier = Modifier.align(Alignment.TopEnd).size(36.dp).then(selectionLabel)
            )
        }
    }
}

/** Distinguishes folders from files using the same iconography in both layouts. */
@Composable
private fun UsbItemIcon(item: UsbItem, modifier: Modifier) {
    Icon(if (item.isFolder) Icons.Default.Folder else Icons.Default.InsertDriveFile, null, modifier)
}

/** Shows the filename and, when known, the file size. */
@Composable
private fun UsbItemLabel(item: UsbItem, centered: Boolean) {
    Text(item.name, maxLines = if (centered) 2 else 1, overflow = TextOverflow.Ellipsis,
        textAlign = if (centered) TextAlign.Center else TextAlign.Start,
        style = if (centered) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyLarge)
    if (item.bytes != null) Text(item.bytes.asMemory(), style = MaterialTheme.typography.labelSmall)
}
