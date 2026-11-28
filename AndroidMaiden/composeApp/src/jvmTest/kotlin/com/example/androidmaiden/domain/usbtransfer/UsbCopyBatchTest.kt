package com.example.androidmaiden.domain.usbtransfer

import com.example.androidmaiden.domain.model.*
import com.example.androidmaiden.presentation.viewmodel.*
import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import kotlin.test.*

class UsbCopyBatchTest {
    /** Copies nested files and empty folders in both directions. */
    @Test
    fun copiesTreesBetweenMacAndAndroid() = runTest {
        val gateway = FakeGateway()
        val project = gateway.folder(gateway.mac, "Project")
        gateway.folder(project, "Empty")
        val notes = gateway.file(project, "Notes.txt")
        var lastProgress: UsbCopyProgress? = null
        val upload = gateway.runBatch(UsbSide.MAC, listOf(project), gateway.phone) {
            lastProgress = it
        }
        assertEquals(listOf("Project"), upload.completed)
        assertEquals(UsbCopyProgress("Project/Notes.txt", 4, 4), lastProgress)
        val remote = gateway.find(gateway.phone, "Project")
        assertTrue(gateway.find(remote, "Empty").isFolder)
        assertEquals(notes.bytes, gateway.find(remote, notes.name).bytes)

        val download = gateway.runBatch(UsbSide.ANDROID, listOf(remote), gateway.mac,
            choose = { UsbConflictChoice.KEEP_BOTH })
        assertEquals(listOf("Project"), download.completed)
        val restored = gateway.find(gateway.mac, "Project (2)")
        assertTrue(gateway.find(restored, "Empty").isFolder)
        assertEquals(notes.bytes, gateway.find(restored, notes.name).bytes)
    }

    /** Resolves existing names before modifying the destination and skips a folder as a unit. */
    @Test
    fun reviewsAllInitialConflictsBeforeWriting() = runTest {
        val gateway = FakeGateway()
        val readme = gateway.file(gateway.mac, "README.txt")
        val photos = gateway.folder(gateway.mac, "Photos")
        gateway.file(photos, "image.png")
        val original = gateway.folder(gateway.phone, "Photos")
        val conflicts = mutableListOf<String>()
        val report = gateway.runBatch(UsbSide.MAC, listOf(readme, photos), gateway.phone, choose = {
            assertTrue(gateway.writes.isEmpty())
            conflicts += it.itemName
            UsbConflictChoice.SKIP
        })
        assertEquals(listOf("Photos"), conflicts)
        assertEquals(listOf("Photos"), report.skipped)
        assertEquals(listOf("README.txt"), report.completed)
        assertTrue(gateway.children(UsbSide.ANDROID, original).isEmpty())
    }

    /** Requests another decision if a destination appears within the last write window. */
    @Test
    fun reopensReviewWhenDestinationChangesAfterCheck() = runTest {
        val gateway = FakeGateway()
        val original = gateway.file(gateway.mac, "Résumé.txt")
        gateway.beforeWrite = { folder, name -> gateway.file(folder, name) }
        val prompts = mutableListOf<UsbNameConflict>()
        val report = gateway.runBatch(UsbSide.MAC, listOf(original), gateway.phone, choose = {
            prompts += it
            UsbConflictChoice.KEEP_BOTH
        })
        assertEquals(listOf(UsbNameConflict(original.name, "Android")), prompts)
        assertEquals(listOf(original.name), report.completed)
        assertEquals(4L, gateway.find(gateway.phone, "Résumé (2).txt").bytes)
    }

    /** Stops a running batch and permits another request while preserving prior copies. */
    @Test
    fun cancellationPreservesCompletedCopiesAndAllowsRetry() = runTest {
        val gateway = FakeGateway()
        val first = gateway.file(gateway.mac, "first")
        val second = gateway.file(gateway.mac, "second")
        val transferStarted = CompletableDeferred<Unit>()
        gateway.duringFile = { item ->
            if (item == second) {
                transferStarted.complete(Unit)
                awaitCancellation()
            }
        }
        var report = UsbCopyReport()
        val job = launch {
            UsbCopyBatch(gateway).copy(UsbSide.MAC, listOf(first, second), gateway.phone,
                onConflict = { error("Unexpected conflict") }, onProgress = {}, onReport = { report = it })
        }
        transferStarted.await()
        job.cancelAndJoin()
        assertTrue(report.cancelled)
        assertEquals(listOf(first.name), report.completed)
        assertEquals(listOf(first.name), gateway.writes)
        gateway.duringFile = {}
        assertEquals(listOf(second.name),
            gateway.runBatch(UsbSide.MAC, listOf(second), gateway.phone).completed)
    }

    /** Surfaces a disconnected upload's cleanup detail and allows the item to be retried. */
    @Test
    fun reportsDisconnectionAndPreservesEarlierItems() = runTest {
        val gateway = FakeGateway()
        val first = gateway.file(gateway.mac, "first")
        val second = gateway.file(gateway.mac, "second")
        gateway.duringFile = { item ->
            if (item == second) throw UsbSessionLost("A partial copy named “second” may remain on the phone.")
        }
        var report = UsbCopyReport()
        assertFailsWith<UsbSessionLost> {
            UsbCopyBatch(gateway).copy(UsbSide.MAC, listOf(first, second), gateway.phone,
                onConflict = { error("Unexpected conflict") }, onProgress = {}, onReport = { report = it })
        }
        assertEquals(listOf(first.name), report.completed)
        assertEquals(second.name, report.failed)
        assertContains(report.detail.orEmpty(), "partial copy named “second”")
        gateway.duringFile = {}
        assertEquals(listOf(second.name),
            gateway.runBatch(UsbSide.MAC, listOf(second), gateway.phone).completed)
    }

    /** Covers both desktop navigation guards and the existing Android file-management entry. */
    @Test
    fun platformRoutesRespectHostCapabilities() {
        val desktop = NavigationViewModel(PlatformCapabilities(usbFileTransfer = true))
        val android = NavigationViewModel(PlatformCapabilities(deviceFileManagement = true))
        for (screen in listOf(Screen.Files, Screen.FileAnalysis, Screen.FileClassify, Screen.FileOrganize, Screen.FileClean)) {
            desktop.navigateTo(screen)
            assertEquals(Screen.Skills, desktop.currentScreen.value)
            android.navigateTo(screen)
            assertEquals(screen, android.currentScreen.value)
        }
        desktop.navigateTo(Screen.UsbFileTransfer)
        assertEquals(Screen.UsbFileTransfer, desktop.currentScreen.value)
        android.navigateTo(Screen.UsbFileTransfer)
        assertEquals(Screen.Skills, android.currentScreen.value)
    }

    /** Provides interchangeable Mac and Android folders with injectable write races and failures. */
    private class FakeGateway : UsbTransferGateway {
        val mac = UsbItem("mac", "Mac", true)
        val phone = UsbItem("phone", "Android", true)
        private val directories = mutableMapOf(mac.id to mutableListOf<UsbItem>(), phone.id to mutableListOf())
        private var nextId = 0
        val writes = mutableListOf<String>()
        var beforeWrite: ((UsbItem, String) -> Unit)? = null
        var duringFile: suspend (UsbItem) -> Unit = {}

        /** Runs a batch and returns its final reported outcome. */
        suspend fun runBatch(
            side: UsbSide,
            items: List<UsbItem>,
            target: UsbItem,
            choose: suspend (UsbNameConflict) -> UsbConflictChoice = { error("Unexpected conflict") },
            progress: (UsbCopyProgress) -> Unit = {}
        ): UsbCopyReport {
            var report = UsbCopyReport()
            UsbCopyBatch(this).copy(side, items, target, choose, progress) { report = it }
            return report
        }

        /** Creates a fixture directory without recording a copy. */
        fun folder(parent: UsbItem, name: String): UsbItem = add(parent, name, true)

        /** Creates a fixture file without recording a copy. */
        fun file(parent: UsbItem, name: String): UsbItem = add(parent, name, false)

        /** Finds an entry by its display name in the fixture tree. */
        fun find(parent: UsbItem, name: String): UsbItem = directories.getValue(parent.id).single { it.name == name }

        override suspend fun localRoot(): UsbItem = mac
        override suspend fun chooseMacFolder(): UsbItem = mac
        override suspend fun devices(): List<UsbDevice> = listOf(UsbDevice("test", "Test phone"))
        override suspend fun connect(device: UsbDevice): List<UsbItem> = listOf(phone)
        override suspend fun disconnect() = Unit
        override suspend fun children(side: UsbSide, folder: UsbItem): List<UsbItem> =
            directories.getValue(folder.id).toList()

        override suspend fun createFolder(side: UsbSide, destination: UsbItem, name: String): UsbItem {
            checkAvailable(destination, name)
            writes += name
            return folder(destination, name)
        }

        override suspend fun copyFile(
            sourceSide: UsbSide,
            source: UsbItem,
            destination: UsbItem,
            name: String,
            onProgress: (Long, Long?) -> Unit
        ) {
            checkAvailable(destination, name)
            duringFile(source)
            file(destination, name)
            writes += name
            onProgress(4, 4)
        }

        /** Injects a concurrent writer just before the exclusive destination check. */
        private fun checkAvailable(parent: UsbItem, name: String) {
            val writer = beforeWrite
            beforeWrite = null
            writer?.invoke(parent, name)
            if (directories.getValue(parent.id).any { it.name == name }) throw UsbDestinationChanged()
        }

        /** Adds one fixture entry with a stable handle. */
        private fun add(parent: UsbItem, name: String, isFolder: Boolean): UsbItem {
            val item = UsbItem("item-${++nextId}", name, isFolder, if (isFolder) null else 4)
            directories.getValue(parent.id).add(item)
            if (isFolder) directories[item.id] = mutableListOf()
            return item
        }
    }
}
