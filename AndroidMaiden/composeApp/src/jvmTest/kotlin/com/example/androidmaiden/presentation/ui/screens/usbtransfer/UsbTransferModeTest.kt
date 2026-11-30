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

    /** Supplies deterministic phone states and an interruptible pending copy. */
    private class TestGateway : UsbTransferGateway {
        private var mode = UsbTransferMode.MTP
        var adbMissing = false
        val scans = mutableListOf<UsbTransferMode>()
        val file = UsbItem("file", "file.txt", false, 4)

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
        override suspend fun children(side: UsbSide, folder: UsbItem) =
            if (side == UsbSide.MAC) listOf(file) else emptyList()
        override suspend fun createFolder(side: UsbSide, destination: UsbItem, name: String) =
            error("No folder in this fixture")
        override suspend fun copyFile(
            sourceSide: UsbSide, source: UsbItem, destination: UsbItem, name: String, onProgress: (Long, Long?) -> Unit
        ) = awaitCancellation()
    }
}
