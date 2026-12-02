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
        viewModel::resolveConflict, viewModel::cancelCopy, viewModel::switchMode, viewModel::locateAdb,
        viewModel::setLayout, viewModel::copyDropped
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
    onCancel: () -> Unit,
    onMode: (UsbTransferMode) -> Unit,
    onLocateAdb: () -> Unit,
    onLayout: (UsbSide, UsbPaneLayout) -> Unit = { _, _ -> },
    onDrop: (UsbDragCopy, UsbSide, String?) -> Unit = { _, _, _ -> }
) {
    val drag = remember { UsbPaneDrag() }
    val canTransfer = state.canTransfer()
    LaunchedEffect(
        canTransfer, state.mode, state.device?.id,
        state.mac.folder?.id, state.android.folder?.id, state.mac.layout, state.android.layout
    ) {
        drag.cancel()
    }
    val drop: (UsbDragCopy, UsbDropTarget) -> Unit = { copy, target -> onDrop(copy, target.side, target.folderId) }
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
            UsbModeSelector(state, onMode)
            UsbConnectionControls(state, onConnect, onDisconnect, onStorage, onLocateAdb)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(enabled = state.canCopy(UsbSide.MAC), onClick = { onCopy(UsbSide.MAC) }) { Text("Copy to Android") }
                Button(enabled = state.canCopy(UsbSide.ANDROID), onClick = { onCopy(UsbSide.ANDROID) }) { Text("Copy to Mac") }
                if (state.copying) TextButton(onClick = onCancel) { Text("Cancel copy") }
            }
            if (canTransfer) {
                Text("Drag files between panes or onto a folder.", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                UsbBrowserPane(UsbSide.MAC, state.mac, state.busy, canTransfer, drag, Modifier.weight(1f),
                    onChooseFolder, onOpen, onBreadcrumb, onToggle, onLayout, state::dragCopy, drop)
                UsbBrowserPane(UsbSide.ANDROID, state.android, state.busy, canTransfer, drag, Modifier.weight(1f),
                    null, onOpen, onBreadcrumb, onToggle, onLayout, state::dragCopy, drop)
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

/** Selects one transport for both panes and locks switching while a request is active. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun UsbModeSelector(state: UsbTransferState, onMode: (UsbTransferMode) -> Unit) {
    SingleChoiceSegmentedButtonRow {
        UsbTransferMode.entries.forEachIndexed { index, mode ->
            SegmentedButton(
                selected = state.mode == mode, onClick = { onMode(mode) }, enabled = !state.busy,
                shape = SegmentedButtonDefaults.itemShape(index, UsbTransferMode.entries.size),
                label = { Text(mode.name) }
            )
        }
    }
}

/** Explains device and authorization states for the active transport. */
@Composable
private fun UsbConnectionControls(
    state: UsbTransferState,
    onConnect: (UsbDevice) -> Unit,
    onDisconnect: () -> Unit,
    onStorage: (UsbItem) -> Unit,
    onLocateAdb: () -> Unit
) {
    if (state.device == null && state.adbSetup == null) {
        val help = when {
            state.mode == UsbTransferMode.MTP ->
                "Connect an Android phone by USB, unlock it, and select File transfer in its USB notification."
            state.devices.isEmpty() ->
                "Connect an Android phone by USB and enable USB debugging in Developer options. Then refresh."
            else -> null
        }
        help?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
    }
    if (state.mode == UsbTransferMode.ADB) {
        val deviceStates = state.devices.map { it.state }
        if (UsbDeviceState.AUTHORIZE in deviceStates) {
            Text("Unlock the phone and approve its USB debugging prompt, then refresh.",
                style = MaterialTheme.typography.bodyMedium)
        }
        if (UsbDeviceState.OFFLINE in deviceStates) {
            Text("A USB phone is offline. Reconnect its cable and refresh.",
                style = MaterialTheme.typography.bodyMedium)
        }
        if (UsbDeviceState.UNAVAILABLE in deviceStates) {
            Text("A USB phone is unavailable. Check that Android is running and USB debugging is enabled.",
                style = MaterialTheme.typography.bodyMedium)
        }
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val ready = state.devices.filter { it.state == UsbDeviceState.READY }
        if (ready.isNotEmpty()) {
            UsbDropdown(state.device?.name ?: "Choose phone", ready, { it.name }, !state.busy, onConnect)
        }
        if (state.storages.isNotEmpty()) {
            UsbDropdown(state.android.path.firstOrNull()?.name ?: "Choose storage",
                state.storages, { it.name }, !state.busy, onStorage)
            TextButton(onClick = onDisconnect, enabled = !state.busy) { Text("Disconnect") }
        }
        if (state.mode == UsbTransferMode.ADB) {
            TextButton(onClick = onLocateAdb, enabled = !state.busy) { Text("Locate ADB") }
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

/** Previews a mixed List and Grid view with an established USB connection. */
@Preview(widthDp = 900, heightDp = 600)
@Composable
private fun ConnectedUsbTransferPreview() {
    MaterialTheme {
        UsbTransferContent(UsbTransferState(mac = samplePane.copy(selected = setOf("agenda")),
            android = samplePane.copy(layout = UsbPaneLayout.GRID), device = UsbDevice("phone", "Android phone")), {}, {}, {}, {}, {}, {},
            { _, _ -> }, { _, _ -> }, { _, _ -> }, {}, {}, {}, {}, {})
    }
}

/** Previews the disconnected state with the USB mode instruction. */
@Preview(widthDp = 480, heightDp = 600)
@Composable
private fun DisconnectedUsbTransferPreview() {
    MaterialTheme {
        UsbTransferContent(UsbTransferState(mac = samplePane.copy(layout = UsbPaneLayout.GRID)), {}, {}, {}, {}, {}, {},
            { _, _ -> }, { _, _ -> }, { _, _ -> }, {}, {}, {}, {}, {})
    }
}

/** Previews the USB debugging approval state while the local pane remains available. */
@Preview(widthDp = 900, heightDp = 600)
@Composable
private fun AwaitingAdbAuthorizationPreview() {
    MaterialTheme {
        UsbTransferContent(
            UsbTransferState(mac = samplePane, mode = UsbTransferMode.ADB,
                devices = listOf(UsbDevice("2", "Android phone", UsbDeviceState.AUTHORIZE))),
            {}, {}, {}, {}, {}, {}, { _, _ -> }, { _, _ -> }, { _, _ -> }, {}, {}, {}, {}, {}
        )
    }
}
