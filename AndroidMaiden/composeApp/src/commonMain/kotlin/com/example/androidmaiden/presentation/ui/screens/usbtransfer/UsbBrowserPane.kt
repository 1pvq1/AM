package com.example.androidmaiden.presentation.ui.screens.usbtransfer

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.material.icons.*
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.androidmaiden.domain.usbtransfer.*

/** Displays a file pane with its own layout, folder navigation, and drop targets. */
@Composable
internal fun UsbBrowserPane(
    side: UsbSide,
    pane: UsbPane,
    busy: Boolean,
    canTransfer: Boolean,
    drag: UsbPaneDrag,
    modifier: Modifier,
    onChooseFolder: (() -> Unit)?,
    onOpen: (UsbSide, UsbItem) -> Unit,
    onBreadcrumb: (UsbSide, Int) -> Unit,
    onToggle: (UsbSide, UsbItem) -> Unit,
    onLayout: (UsbSide, UsbPaneLayout) -> Unit,
    onDragStart: (UsbSide, UsbItem) -> UsbDragCopy?,
    onDrop: (UsbDragCopy, UsbDropTarget) -> Unit
) {
    val hover = drag.hover?.takeIf { it.side == side && canTransfer }
    val hoverFolder = hover?.folderId?.let { id -> pane.files.firstOrNull { it.id == id } }
    val itemCount = drag.copy?.itemIds?.size ?: 0
    Card(
        modifier.fillMaxHeight().usbDropTarget(drag, UsbDropTarget(side)),
        border = if (hover != null) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null
    ) {
        Box(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(side.label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    UsbPaneLayoutButton(side, UsbPaneLayout.LIST, pane.layout, { onLayout(side, it) })
                    UsbPaneLayoutButton(side, UsbPaneLayout.GRID, pane.layout, { onLayout(side, it) })
                    if (onChooseFolder != null) {
                        IconButton(onClick = onChooseFolder, enabled = !busy) {
                            Icon(Icons.Default.FolderOpen, "Choose Mac folder")
                        }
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

                val entry: @Composable (UsbItem) -> Unit = { item ->
                    val target = UsbDropTarget(side, item.id)
                    val itemModifier = if (item.isFolder) Modifier.usbDropTarget(drag, target) else Modifier
                    UsbFileItem(
                        item, pane.layout, item.id in pane.selected, hover == target, !busy, itemModifier,
                        onToggle = { onToggle(side, item) },
                        onOpen = { if (item.isFolder) onOpen(side, item) else onToggle(side, item) },
                        dragSource = Modifier.usbDragSource(drag, side, item, canTransfer, onDragStart, onDrop)
                    )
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
                } else {
                    key(pane.folder?.id) {
                        UsbPaneEntries(pane, Modifier.weight(1f), entry)
                    }
                }
            }
            if (hover != null) {
                val destination = hoverFolder ?: pane.folder
                if (destination != null) {
                    Surface(
                        Modifier.align(Alignment.BottomCenter).padding(12.dp),
                        shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        shadowElevation = 2.dp
                    ) {
                        val itemLabel = if (itemCount == 1) "item" else "items"
                        Text("Copy $itemCount $itemLabel to ${destination.name}", Modifier.padding(8.dp),
                            style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

/** Gives the pane-specific layout selector a visible selected state and an accessible label. */
@Composable
private fun UsbPaneLayoutButton(
    side: UsbSide, layout: UsbPaneLayout, selected: UsbPaneLayout, onLayout: (UsbPaneLayout) -> Unit
) {
    val grid = layout == UsbPaneLayout.GRID
    val label = if (grid) "grid view" else "list view"
    FilledTonalIconToggleButton(
        checked = layout == selected,
        onCheckedChange = { if (it) onLayout(layout) },
        modifier = Modifier.size(36.dp)
    ) {
        Icon(if (grid) Icons.Default.GridView else Icons.Default.ViewAgenda, "${side.label} $label", Modifier.size(19.dp))
    }
}

/** Renders the same keyed items as rows or adaptive tiles. */
@Composable
private fun UsbPaneEntries(pane: UsbPane, modifier: Modifier, entry: @Composable (UsbItem) -> Unit) {
    val listState = rememberLazyListState()
    val gridState = rememberLazyGridState()
    when (pane.layout) {
        UsbPaneLayout.LIST -> LazyColumn(modifier.fillMaxWidth(), state = listState) {
            items(pane.files, key = { it.id }) { entry(it) }
        }
        UsbPaneLayout.GRID -> LazyVerticalGrid(
            GridCells.Adaptive(106.dp), modifier.fillMaxWidth(), state = gridState,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(pane.files, key = { it.id }) { entry(it) }
        }
    }
}
