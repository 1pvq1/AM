package com.example.androidmaiden.presentation.ui.screens.usbtransfer

import com.example.androidmaiden.domain.usbtransfer.*
import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import kotlin.test.*

@OptIn(ExperimentalCoroutinesApi::class)
class UsbTransferModeTest {
    /** MTP is usable without ADB and switching transports preserves the chosen Mac folder. */
    @Test
    fun defaultsToMtpAndRecoversFromMissingAdb() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val gateway = TestGateway()
            val model = UsbTransferViewModel(gateway)
            model.enter()
            advanceUntilIdle()
            assertEquals(listOf(UsbTransferMode.MTP), gateway.scans)
            assertEquals("mtp", model.state.value.device?.id)
            val mac = model.state.value.mac
            gateway.adbMissing = true
            model.switchMode(UsbTransferMode.ADB)
            advanceUntilIdle()
            assertEquals(mac, model.state.value.mac)
            assertEquals(AdbSetupState.MISSING, model.state.value.adbSetup)
            assertNull(model.state.value.device)
            assertTrue(model.state.value.android.path.isEmpty())
            model.switchMode(UsbTransferMode.MTP)
            advanceUntilIdle()
            assertEquals("mtp", model.state.value.device?.id)
            assertNull(model.state.value.adbSetup)
        } finally {
            Dispatchers.resetMain()
        }
    }

    /** Keeps multiple ready devices selectable and prevents mode switches while a batch is running. */
    @Test
    fun multiplePhonesAndBatchLock() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val gateway = TestGateway()
            val model = UsbTransferViewModel(gateway)
            model.enter()
            advanceUntilIdle()
            model.switchMode(UsbTransferMode.ADB)
            advanceUntilIdle()
            val devices = model.state.value.devices
            assertNull(model.state.value.device)
            assertEquals(3, devices.size)
            model.connect(devices.last())
            advanceUntilIdle()
            assertNull(model.state.value.device)
            model.connect(devices.first())
            advanceUntilIdle()
            assertEquals(devices.first(), model.state.value.device)
            model.toggleSelection(UsbSide.MAC, gateway.file)
            model.copy(UsbSide.MAC)
            runCurrent()
            assertTrue(model.state.value.copying)
            model.switchMode(UsbTransferMode.MTP)
            runCurrent()
            assertEquals(UsbTransferMode.ADB, model.state.value.mode)
            model.cancelCopy()
            advanceUntilIdle()
            assertTrue(model.state.value.report?.cancelled == true)
            model.switchMode(UsbTransferMode.MTP)
            advanceUntilIdle()
            assertEquals(UsbTransferMode.MTP, model.state.value.mode)
        } finally {
            Dispatchers.resetMain()
        }
    }

    /** Layout toggles preserve selection and are independent across browser panes. */
    @Test
    fun layoutsStayIndependentAcrossRefreshesAndTransportChanges() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val gateway = TestGateway()
            val model = UsbTransferViewModel(gateway)
            model.enter()
            advanceUntilIdle()
            model.toggleSelection(UsbSide.MAC, gateway.file)
            model.setLayout(UsbSide.MAC, UsbPaneLayout.GRID)
            assertEquals(UsbPaneLayout.LIST, model.state.value.android.layout)
            assertEquals(setOf(gateway.file.id), model.state.value.mac.selected)
            model.refresh()
            advanceUntilIdle()
            assertEquals(UsbPaneLayout.GRID, model.state.value.mac.layout)
            assertEquals(setOf(gateway.file.id), model.state.value.mac.selected)
            model.setLayout(UsbSide.ANDROID, UsbPaneLayout.GRID)
            model.switchMode(UsbTransferMode.ADB)
            advanceUntilIdle()
            assertEquals(UsbPaneLayout.GRID, model.state.value.android.layout)
            assertEquals(setOf(gateway.file.id), model.state.value.mac.selected)
        } finally {
            Dispatchers.resetMain()
        }
    }

    /** Routes selected files to a dropped-on folder and handles reverse single-file drops. */
    @Test
    fun dropsUseTheExistingBatchInBothDirections() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val gateway = TestGateway()
            gateway.pauseCopies = false
            val model = UsbTransferViewModel(gateway)
            model.enter()
            advanceUntilIdle()
            model.toggleSelection(UsbSide.MAC, gateway.file)
            model.toggleSelection(UsbSide.MAC, gateway.extraFile)
            val selection = checkNotNull(model.state.value.dragCopy(UsbSide.MAC, gateway.file))
            assertEquals(setOf(gateway.file.id, gateway.extraFile.id), selection.itemIds)
            model.copyDropped(selection, UsbSide.MAC, null)
            model.copyDropped(selection, UsbSide.ANDROID, "missing")
            assertTrue(gateway.copies.isEmpty())

            model.copyDropped(selection, UsbSide.ANDROID, gateway.androidFolder.id)
            advanceUntilIdle()
            assertEquals(setOf(gateway.file.name, gateway.extraFile.name),
                model.state.value.report?.completed?.toSet())
            assertEquals(listOf(gateway.androidFolder.id, gateway.androidFolder.id),
                gateway.copies.map { it.second })

            val single = checkNotNull(model.state.value.dragCopy(UsbSide.ANDROID, gateway.androidFile))
            assertTrue(model.state.value.android.selected.isEmpty())
            model.copyDropped(single, UsbSide.MAC, null)
            advanceUntilIdle()
            assertEquals(Triple(UsbSide.ANDROID, "mac", gateway.androidFile.name), gateway.copies.last())
            assertTrue(model.state.value.android.selected.isEmpty())

            model.disconnect()
            advanceUntilIdle()
            model.copyDropped(single, UsbSide.MAC, null)
            assertEquals(3, gateway.copies.size)
        } finally {
            Dispatchers.resetMain()
        }
    }

    /** Supplies deterministic phone states and an interruptible pending copy. */
    private class TestGateway : UsbTransferGateway {
        private var mode = UsbTransferMode.MTP
        var adbMissing = false
        val scans = mutableListOf<UsbTransferMode>()
        val file = UsbItem("file", "file.txt", false, 4)
        val extraFile = UsbItem("extra-file", "extra.txt", false, 7)
        val androidFile = UsbItem("android-file", "phone.txt", false, 4)
        val androidFolder = UsbItem("android-folder", "Photos", true)
        val copies = mutableListOf<Triple<UsbSide, String, String>>()
        var pauseCopies = true

        override suspend fun switchMode(mode: UsbTransferMode) { this.mode = mode }
        override suspend fun localRoot() = UsbItem("mac", "Mac", true)
        override suspend fun chooseMacFolder(): UsbItem? = null
        override suspend fun devices(): List<UsbDevice> {
            scans += mode
            if (mode == UsbTransferMode.MTP) return listOf(UsbDevice("mtp", "MTP phone"))
            if (adbMissing) throw AdbSetupRequired(true, "ADB missing")
            return listOf(UsbDevice("1", "One"), UsbDevice("2", "Two"),
                UsbDevice("3", "Three", UsbDeviceState.AUTHORIZE))
        }
        override suspend fun connect(device: UsbDevice) = listOf(UsbItem(device.id, "Storage", true))
        override suspend fun disconnect() = Unit
        override suspend fun children(side: UsbSide, folder: UsbItem) = when {
            side == UsbSide.MAC -> listOf(file, extraFile)
            folder.id == androidFolder.id -> emptyList()
            else -> listOf(androidFolder, androidFile)
        }
        override suspend fun createFolder(side: UsbSide, destination: UsbItem, name: String) =
            error("No folder in this fixture")
        override suspend fun copyFile(
            sourceSide: UsbSide, source: UsbItem, destination: UsbItem, name: String, onProgress: (Long, Long?) -> Unit
        ) {
            if (pauseCopies) awaitCancellation()
            copies += Triple(sourceSide, destination.id, name)
            onProgress(4, 4)
        }
    }
}
