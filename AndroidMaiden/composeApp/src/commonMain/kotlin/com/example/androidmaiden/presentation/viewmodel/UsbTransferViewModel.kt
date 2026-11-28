package com.example.androidmaiden.presentation.viewmodel

import androidx.lifecycle.*
import com.example.androidmaiden.domain.usbtransfer.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

/** A pane's open folders and selections, independent of the other side. */
data class UsbPane(
    val path: List<UsbItem> = emptyList(),
    val files: List<UsbItem> = emptyList(),
    val selected: Set<String> = emptySet()
) {
    val folder: UsbItem? get() = path.lastOrNull()
}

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
    val message: String? = null
) {
    /** Reads a pane without exposing platform storage APIs. */
    fun pane(side: UsbSide): UsbPane = if (side == UsbSide.MAC) mac else android

    /** Checks that the selected source and target are ready for a user-requested copy. */
    fun canCopy(side: UsbSide): Boolean =
        !busy && device != null && pane(side).selected.isNotEmpty() && pane(side.opposite()).folder != null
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
            refresh()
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

    /** Refreshes the current folders and connects automatically when only one phone is available. */
    fun refresh() = work {
        if (state.value.mac.folder == null) browse(UsbSide.MAC, listOf(gateway.localRoot()))
        else reload(UsbSide.MAC)

        val devices = gateway.devices()
        mutable.update { it.copy(devices = devices) }
        val current = state.value.device
        if (current != null && devices.any { it.id == current.id }) {
            if (state.value.android.folder == null) openDevice(current) else reload(UsbSide.ANDROID)
        } else {
            if (current != null) {
                gateway.disconnect()
                clearPhone()
            }
            devices.singleOrNull()?.let { openDevice(it) }
        }
    }

    /** Selects the phone that owns the Android pane. */
    fun connect(device: UsbDevice) = work { openDevice(device) }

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

    /** Copies the selected items into the folder currently open in the opposite pane. */
    fun copy(side: UsbSide) {
        val snapshot = state.value
        if (!snapshot.canCopy(side)) return
        val source = snapshot.pane(side)
        val destination = checkNotNull(snapshot.pane(side.opposite()).folder)
        work(copying = true) {
            mutable.update { it.copy(report = null) }
            batch.copy(
                side, source.files.filter { it.id in source.selected }, destination,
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
        if (operation?.isActive == true || leaving?.isActive == true) return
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
            } catch (error: Exception) {
                if (error is UsbSessionLost) clearPhone()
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
        check(storages.isNotEmpty()) { "Unlock the phone and select File transfer from its USB notification." }
        browse(UsbSide.ANDROID, listOf(storages.first()))
        mutable.update { it.copy(device = device, storages = storages) }
    }

    /** Clears stale Android paths without losing the Mac folder or the batch report. */
    private fun clearPhone() {
        mutable.update { it.copy(device = null, storages = emptyList(), android = UsbPane()) }
    }

    /** Reads a folder before replacing the visible path. */
    private suspend fun browse(side: UsbSide, path: List<UsbItem>) {
        val files = gateway.children(side, path.last())
        updatePane(side) { UsbPane(path, files.sortedWith(compareByDescending<UsbItem> { it.isFolder }
            .thenBy { it.name.lowercase() })) }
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
