package com.example.androidmaiden.presentation.ui.screens.usbtransfer

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.*
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.androidmaiden.domain.usbtransfer.*
import com.example.androidmaiden.presentation.viewmodel.*
import org.jetbrains.compose.ui.tooling.preview.*
import org.koin.compose.viewmodel.*

/** Binds the transfer workflow to its screen lifetime. */
@Composable
fun UsbTransferScreen(onBack: () -> Unit, viewModel: UsbTransferViewModel = koinViewModel()) {
    val state by viewModel.state.collectAsState()
    DisposableEffect(viewModel) {
        viewModel.enter()
        onDispose { viewModel.leave() }
    }
    UsbTransferContent(
        state, onBack, viewModel::refresh, viewModel::connect, viewModel::disconnect,
        viewModel::selectStorage, viewModel::chooseMacFolder, viewModel::openFolder,
        viewModel::openBreadcrumb, viewModel::toggleSelection, viewModel::copy,
        viewModel::resolveConflict, viewModel::cancelCopy
    )
}

/** Displays connection controls, both panes, and the progress of a user-requested copy. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun UsbTransferContent(
    state: UsbTransferState,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onConnect: (UsbDevice) -> Unit,
    onDisconnect: () -> Unit,
    onStorage: (UsbItem) -> Unit,
    onChooseFolder: () -> Unit,
    onOpen: (UsbSide, UsbItem) -> Unit,
    onBreadcrumb: (UsbSide, Int) -> Unit,
    onToggle: (UsbSide, UsbItem) -> Unit,
    onCopy: (UsbSide) -> Unit,
    onConflict: (UsbConflictChoice) -> Unit,
    onCancel: () -> Unit
) {
    Scaffold(topBar = {
        TopAppBar(
            title = { Text("USB File Transfer") },
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            actions = { TextButton(onClick = onRefresh, enabled = !state.busy) { Text("Refresh") } }
        )
    }) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            UsbConnectionControls(state, onConnect, onDisconnect, onStorage)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(enabled = state.canCopy(UsbSide.MAC), onClick = { onCopy(UsbSide.MAC) }) { Text("Copy to Android") }
                Button(enabled = state.canCopy(UsbSide.ANDROID), onClick = { onCopy(UsbSide.ANDROID) }) { Text("Copy to Mac") }
                if (state.copying) TextButton(onClick = onCancel) { Text("Cancel copy") }
            }
            if (state.busy) {
                val transfer = state.progress
                transfer?.let { Text("Copying ${it.name}", maxLines = 1) }
                val total = transfer?.totalBytes
                if (transfer != null && total != null && total > 0L) {
                    LinearProgressIndicator(
                        progress = { (transfer.bytes.toDouble() / total).toFloat().coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
            }
            state.message?.let { Text(it, color = MaterialTheme.colorScheme.error, maxLines = 3) }
            state.report?.let { CopySummary(it) }
            Row(
                Modifier.fillMaxWidth().weight(1f),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                UsbBrowserPane(UsbSide.MAC, state.mac, state.busy, Modifier.weight(1f),
                    onChooseFolder, onOpen, onBreadcrumb, onToggle)
                UsbBrowserPane(UsbSide.ANDROID, state.android, state.busy, Modifier.weight(1f),
                    null, onOpen, onBreadcrumb, onToggle)
            }
        }
    }
    state.conflict?.let { conflict ->
        AlertDialog(
            onDismissRequest = onCancel,
            title = { Text("Name already in use") },
            text = { Text("“${conflict.itemName}” already exists in ${conflict.destination}.") },
            confirmButton = { TextButton(onClick = { onConflict(UsbConflictChoice.KEEP_BOTH) }) { Text("Keep both") } },
            dismissButton = { TextButton(onClick = { onConflict(UsbConflictChoice.SKIP) }) { Text("Skip") } }
        )
    }
}

/** Explains the USB mode when empty and shows the selected phone and storage when connected. */
@Composable
private fun UsbConnectionControls(
    state: UsbTransferState,
    onConnect: (UsbDevice) -> Unit,
    onDisconnect: () -> Unit,
    onStorage: (UsbItem) -> Unit
) {
    if (state.device == null) {
        Text(
            "Connect an Android phone by USB, unlock it, and select File transfer in its USB notification.",
            style = MaterialTheme.typography.bodyMedium
        )
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (state.devices.isNotEmpty()) {
            UsbDropdown(state.device?.name ?: "Choose phone", state.devices, { it.name }, !state.busy, onConnect)
        }
        if (state.storages.isNotEmpty()) {
            UsbDropdown(state.android.path.firstOrNull()?.name ?: "Choose storage",
                state.storages, { it.name }, !state.busy, onStorage)
            TextButton(onClick = onDisconnect, enabled = !state.busy) { Text("Disconnect") }
        }
    }
}

/** Displays a compact selector for a discovered phone or storage volume. */
@Composable
private fun <T> UsbDropdown(label: String, options: List<T>, name: (T) -> String, enabled: Boolean, pick: (T) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { expanded = true }, enabled = enabled) { Text(label) }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { entry ->
                DropdownMenuItem(text = { Text(name(entry)) }, onClick = {
                    expanded = false
                    pick(entry)
                })
            }
        }
    }
}

/** Presents batch outcomes without replacing the pane selection or contents. */
@Composable
private fun CopySummary(report: UsbCopyReport) {
    val result = if (report.cancelled) "Copy cancelled" else "Copy"
    Text(
        "$result · ${report.completed.size} completed · ${report.skipped.size} skipped · ${if (report.failed == null) 0 else 1} failed",
        style = MaterialTheme.typography.bodyMedium
    )
    report.failed?.let { Text("Failed item: $it", color = MaterialTheme.colorScheme.error) }
    report.detail?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 3) }
}

private val samplePane = UsbPane(
    path = listOf(UsbItem("downloads", "Downloads", true)),
    files = listOf(UsbItem("photos", "Photos", true), UsbItem("agenda", "Agenda.pdf", false, 124000))
)

/** Previews the two-pane browser with an established USB connection. */
@Preview(widthDp = 900, heightDp = 600)
@Composable
private fun ConnectedUsbTransferPreview() {
    MaterialTheme {
        UsbTransferContent(UsbTransferState(mac = samplePane, android = samplePane,
            device = UsbDevice("phone", "Android phone")), {}, {}, {}, {}, {}, {},
            { _, _ -> }, { _, _ -> }, { _, _ -> }, {}, {}, {})
    }
}

/** Previews the disconnected state with the USB mode instruction. */
@Preview(widthDp = 480, heightDp = 600)
@Composable
private fun DisconnectedUsbTransferPreview() {
    MaterialTheme {
        UsbTransferContent(UsbTransferState(mac = samplePane), {}, {}, {}, {}, {}, {},
            { _, _ -> }, { _, _ -> }, { _, _ -> }, {}, {}, {})
    }
}
