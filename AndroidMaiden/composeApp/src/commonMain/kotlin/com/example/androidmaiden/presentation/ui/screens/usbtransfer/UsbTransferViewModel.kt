package com.example.androidmaiden.presentation.ui.screens.usbtransfer

import androidx.lifecycle.*
import com.example.androidmaiden.domain.usbtransfer.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

/** The two layouts available independently in either file pane. */
enum class UsbPaneLayout { LIST, GRID }

/** Identifies items captured at the start of one in-window drag. */
internal data class UsbDragCopy(
    val side: UsbSide,
    val folderId: String,
    val deviceId: String,
    val mode: UsbTransferMode,
    val itemIds: Set<String>
)

/** A pane's open folders and selections, independent of the other side. */
data class UsbPane(
    val path: List<UsbItem> = emptyList(),
    val files: List<UsbItem> = emptyList(),
    val selected: Set<String> = emptySet(),
    val layout: UsbPaneLayout = UsbPaneLayout.LIST
) {
    val folder: UsbItem? get() = path.lastOrNull()
}

/** Actionable ADB setup states independent of the copy report. */
enum class AdbSetupState { MISSING, INCOMPATIBLE }

/** Observable connection, browsing, and copy state for USB File Transfer. */
data class UsbTransferState(
    val mac: UsbPane = UsbPane(),
    val android: UsbPane = UsbPane(),
    val devices: List<UsbDevice> = emptyList(),
    val device: UsbDevice? = null,
    val storages: List<UsbItem> = emptyList(),
    val busy: Boolean = false,
    val copying: Boolean = false,
    val conflict: UsbNameConflict? = null,
    val progress: UsbCopyProgress? = null,
    val report: UsbCopyReport? = null,
    val message: String? = null,
    val mode: UsbTransferMode = UsbTransferMode.MTP,
    val adbSetup: AdbSetupState? = null
) {
    /** Reads a pane without exposing platform storage APIs. */
    fun pane(side: UsbSide): UsbPane = if (side == UsbSide.MAC) mac else android

    /** Checks that both panes are available for a copy operation. */
    internal fun canTransfer(): Boolean = !busy && device != null && mac.folder != null && android.folder != null

    /** Checks whether the copy button has a selection it can submit. */
    fun canCopy(side: UsbSide): Boolean = canTransfer() && pane(side).selected.isNotEmpty()

    /** Captures the selection if the drag starts on it, or just the dragged item otherwise. */
    internal fun dragCopy(side: UsbSide, item: UsbItem): UsbDragCopy? {
        if (!canTransfer()) return null
        val pane = pane(side)
        if (item !in pane.files) return null
        val ids = if (item.id in pane.selected) pane.selected.toSet() else setOf(item.id)
        return UsbDragCopy(side, checkNotNull(pane.folder).id, checkNotNull(device).id, mode, ids)
    }

}

/** Coordinates browsing, USB sessions, and a single cancellable batch using the shared transfer port. */
class UsbTransferViewModel(private val gateway: UsbTransferGateway) : ViewModel() {
    private val mutable = MutableStateFlow(UsbTransferState())
    val state = mutable.asStateFlow()
    private val batch = UsbCopyBatch(gateway)
    private var operation: Job? = null
    private var leaving: Job? = null
    private var outstandingConflict: CompletableDeferred<UsbConflictChoice>? = null

    /** Opens the default Mac folder and scans for USB File transfer devices. */
    fun enter() {
        viewModelScope.launch {
            leaving?.join()
            work {
                gateway.switchMode(state.value.mode)
                refreshPanes()
            }
        }
    }

    /** Cancels the current work and releases the session when leaving the view. */
    fun leave() {
        val previous = operation
        leaving = viewModelScope.launch {
            previous?.cancelAndJoin()
            try {
                gateway.disconnect()
            } finally {
                clearPhone()
            }
        }
    }

    /** Refreshes the current folders and scans only the selected USB transport. */
    fun refresh() = work { refreshPanes() }

    /** Closes the current transport before reading devices from the requested mode. */
    fun switchMode(mode: UsbTransferMode) {
        if (state.value.mode == mode) return
        work {
            gateway.switchMode(mode)
            clearPhone()
            mutable.update { it.copy(mode = mode, devices = emptyList(), adbSetup = null, report = null) }
            refreshPhone()
        }
    }

    /** Replaces ADB only when the selected executable passes validation. */
    fun locateAdb() {
        if (state.value.mode != UsbTransferMode.ADB) return
        work {
            if (gateway.locateAdb()) {
                gateway.disconnect()
                clearPhone()
                mutable.update { it.copy(devices = emptyList(), adbSetup = null) }
                refreshPhone()
            }
        }
    }

    /** Selects a ready phone that still appears in the current device list. */
    fun connect(device: UsbDevice) = work {
        if (device in state.value.devices && device.state == UsbDeviceState.READY) openDevice(device)
    }

    /** Opens the initial Mac folder and refreshes the active phone transport. */
    private suspend fun refreshPanes() {
        if (state.value.mac.folder == null) browse(UsbSide.MAC, listOf(gateway.localRoot()))
        else reload(UsbSide.MAC)
        refreshPhone()
    }

    /** Retains a ready session or automatically opens the sole ready USB phone. */
    private suspend fun refreshPhone() {
        val devices = gateway.devices()
        mutable.update { it.copy(devices = devices, adbSetup = null) }
        val current = state.value.device
        val ready = devices.filter { it.state == UsbDeviceState.READY }
        val matching = ready.firstOrNull { it.id == current?.id }
        if (matching != null) {
            reload(UsbSide.ANDROID)
            mutable.update { it.copy(device = matching) }
        } else {
            if (current != null) {
                gateway.disconnect()
                clearPhone()
            }
            ready.singleOrNull()?.let { openDevice(it) }
        }
    }

    /** Releases the phone so another application or device can use the USB connection. */
    fun disconnect() = work {
        gateway.disconnect()
        clearPhone()
    }

    /** Selects a different storage volume on the connected phone. */
    fun selectStorage(storage: UsbItem) = work { browse(UsbSide.ANDROID, listOf(storage)) }

    /** Opens a new Mac root selected by the user. */
    fun chooseMacFolder() = work {
        gateway.chooseMacFolder()?.let { browse(UsbSide.MAC, listOf(it)) }
    }

    /** Enters a visible folder on either side. */
    fun openFolder(side: UsbSide, folder: UsbItem) = work {
        browse(side, state.value.pane(side).path + folder)
    }

    /** Returns to the chosen ancestor without reconstructing native object IDs from names. */
    fun openBreadcrumb(side: UsbSide, index: Int) = work {
        browse(side, state.value.pane(side).path.take(index + 1))
    }

    /** Adds or removes one visible item from the source selection. */
    fun toggleSelection(side: UsbSide, item: UsbItem) {
        if (state.value.busy) return
        updatePane(side) { pane ->
            val selected = pane.selected
            pane.copy(selected = if (item.id in selected) selected - item.id else selected + item.id)
        }
    }

    /** Changes only the requested pane's layout and keeps its folder and selection. */
    fun setLayout(side: UsbSide, layout: UsbPaneLayout) {
        updatePane(side) { it.copy(layout = layout) }
    }

    /** Copies the selected items into the folder currently open in the opposite pane. */
    fun copy(side: UsbSide) {
        val snapshot = state.value
        if (!snapshot.canCopy(side)) return
        val source = snapshot.pane(side)
        val destination = checkNotNull(snapshot.pane(side.opposite()).folder)
        copyItems(side, source.files.filter { it.id in source.selected }, destination)
    }

    /** Accepts only a current, opposite-pane drop and optionally targets a visible child folder. */
    internal fun copyDropped(drag: UsbDragCopy, targetSide: UsbSide, targetFolderId: String?) {
        val snapshot = state.value
        if (!snapshot.canTransfer() || targetSide != drag.side.opposite() ||
            snapshot.device?.id != drag.deviceId || snapshot.mode != drag.mode) return
        val source = snapshot.pane(drag.side)
        if (source.folder?.id != drag.folderId) return
        val items = source.files.filter { it.id in drag.itemIds }
        if (items.isEmpty() || items.size != drag.itemIds.size) return
        val target = snapshot.pane(targetSide)
        val destination = if (targetFolderId == null) target.folder else {
            target.files.firstOrNull { it.id == targetFolderId && it.isFolder }
        }
        destination?.let { copyItems(drag.side, items, it) }
    }

    /** Runs the same conflict review and batch reporting for buttons and drag-and-drop. */
    private fun copyItems(side: UsbSide, items: List<UsbItem>, destination: UsbItem) {
        work(copying = true) {
            mutable.update { it.copy(report = null) }
            batch.copy(
                side, items, destination,
                onConflict = ::review,
                onProgress = { progress -> mutable.update { it.copy(progress = progress) } },
                onReport = { report -> mutable.update { it.copy(report = report) } }
            )
            reload(side.opposite())
        }
    }

    /** Supplies the user's choice for the pending collision. */
    fun resolveConflict(choice: UsbConflictChoice) {
        outstandingConflict?.complete(choice)
    }

    /** Requests cancellation of an in-flight batch or conflict review. */
    fun cancelCopy() {
        if (state.value.copying) operation?.cancel()
    }

    /** Serializes view actions and leaves failures visible in the transfer screen. */
    private fun work(copying: Boolean = false, block: suspend () -> Unit) {
        if (state.value.busy || leaving?.isActive == true) return
        mutable.update { it.copy(busy = true, copying = copying, message = null) }
        operation = viewModelScope.launch {
            try {
                block()
            } catch (cancelled: CancellationException) {
                if (copying && leaving?.isActive != true) {
                    withContext(NonCancellable) {
                        try {
                            reload(UsbSide.MAC)
                            reload(UsbSide.ANDROID)
                        } catch (_: UsbSessionLost) {
                            clearPhone()
                        } catch (error: Exception) {
                            mutable.update { it.copy(message = error.message) }
                        }
                    }
                }
                throw cancelled
            } catch (error: AdbSetupRequired) {
                clearPhone()
                mutable.update {
                    val setup = if (error.missingExecutable) AdbSetupState.MISSING else AdbSetupState.INCOMPATIBLE
                    it.copy(adbSetup = setup, devices = emptyList(), message = error.message)
                }
            } catch (error: Exception) {
                if (error is UsbSessionLost) {
                    clearPhone()
                    mutable.update { it.copy(devices = emptyList()) }
                }
                mutable.update { it.copy(message = error.message ?: "USB operation failed.") }
            } finally {
                mutable.update { it.copy(busy = false, copying = false, progress = null, conflict = null) }
            }
        }
    }

    /** Resolves all initial conflicts before the transfer planner writes any data. */
    private suspend fun review(conflict: UsbNameConflict): UsbConflictChoice {
        val choice = CompletableDeferred<UsbConflictChoice>()
        outstandingConflict = choice
        mutable.update { it.copy(conflict = conflict) }
        return try {
            choice.await()
        } finally {
            outstandingConflict = null
            mutable.update { it.copy(conflict = null) }
        }
    }

    /** Replaces the selected USB session and opens its first available storage volume. */
    private suspend fun openDevice(device: UsbDevice) {
        clearPhone()
        val storages = gateway.connect(device)
        check(storages.isNotEmpty()) { "The phone has no available shared storage. Unlock it and refresh." }
        browse(UsbSide.ANDROID, listOf(storages.first()))
        mutable.update { it.copy(device = device, storages = storages) }
    }

    /** Clears stale Android paths without losing the Mac folder or the batch report. */
    private fun clearPhone() {
        mutable.update { it.copy(device = null, storages = emptyList(), android = UsbPane(layout = it.android.layout)) }
    }

    /** Reads a folder before replacing the visible path. */
    private suspend fun browse(side: UsbSide, path: List<UsbItem>) {
        val files = gateway.children(side, path.last())
        val ordered = files.sortedWith(compareByDescending<UsbItem> { it.isFolder }.thenBy { it.name.lowercase() })
        updatePane(side) { pane ->
            val selected = if (pane.folder?.id == path.last().id) {
                files.mapNotNullTo(mutableSetOf()) { it.id.takeIf(pane.selected::contains) }
            } else emptySet()
            pane.copy(path = path, files = ordered, selected = selected)
        }
    }

    /** Refreshes the currently selected directory on one side. */
    private suspend fun reload(side: UsbSide) {
        val path = state.value.pane(side).path
        if (path.isNotEmpty()) browse(side, path)
    }

    /** Publishes a pane update atomically with the rest of the transfer state. */
    private fun updatePane(side: UsbSide, change: (UsbPane) -> UsbPane) {
        mutable.update { if (side == UsbSide.MAC) it.copy(mac = change(it.mac)) else it.copy(android = change(it.android)) }
    }
}
