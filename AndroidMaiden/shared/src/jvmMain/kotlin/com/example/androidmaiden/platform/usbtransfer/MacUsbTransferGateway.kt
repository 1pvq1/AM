package com.example.androidmaiden.platform.usbtransfer

import com.example.androidmaiden.domain.usbtransfer.*
import java.nio.file.Path
import kotlinx.coroutines.sync.*

/** Reports whether this JVM can use the bundled Apple Silicon MTP helper. */
fun supportsMacUsbTransfer(): Boolean =
    System.getProperty("os.name").startsWith("Mac", ignoreCase = true) &&
        System.getProperty("os.arch") in setOf("aarch64", "arm64")

/** File operations on the phone that are independent of the Mac filesystem. */
internal interface AndroidTransferTransport {
    suspend fun devices(): List<UsbDevice>
    suspend fun connect(device: UsbDevice): List<UsbItem>
    suspend fun disconnect()
    suspend fun children(folder: UsbItem): List<UsbItem>
    suspend fun createFolder(folder: UsbItem, name: String): UsbItem
    suspend fun upload(path: Path, folder: UsbItem, name: String, progress: (Long, Long?) -> Unit)
    suspend fun download(item: UsbItem, path: Path, progress: (Long, Long?) -> Unit)
}

/** Shares Mac file handling and routes each phone operation to the active transport. */
internal class MacUsbTransferGateway(
    private val adb: AdbTransferTransport,
    helper: MtpHelperClient = MtpHelperClient(),
    private val mtp: AndroidTransferTransport = MtpTransferTransport(helper)
) : UsbTransferGateway {
    private val mac = MacTransferFiles(helper)
    private val lock = Mutex()
    private var transport = mtp

    /** Changes transport only after the previous session has released its resources. */
    override suspend fun switchMode(mode: UsbTransferMode) = lock.withLock {
        val next = if (mode == UsbTransferMode.ADB) adb else mtp
        if (transport != next) {
            transport.disconnect()
            transport = next
        }
    }

    /** Offers the executable picker only while using ADB. */
    override suspend fun locateAdb(): Boolean = lock.withLock { transport == adb && adb.locate() }

    /** Returns the default local folder. */
    override suspend fun localRoot() = mac.localRoot()

    /** Requests a local folder from the Mac picker. */
    override suspend fun chooseMacFolder() = mac.chooseMacFolder()

    /** Discovers phones using only the selected transport. */
    override suspend fun devices() = lock.withLock { transport.devices() }

    /** Opens the chosen phone using the current transport. */
    override suspend fun connect(device: UsbDevice) = lock.withLock { transport.connect(device) }

    /** Closes the phone session and the helper used for local file publication. */
    override suspend fun disconnect() = lock.withLock {
        try {
            transport.disconnect()
        } finally {
            if (transport != mtp) mtp.disconnect()
        }
    }

    /** Reads the requested pane using its filesystem implementation. */
    override suspend fun children(side: UsbSide, folder: UsbItem): List<UsbItem> =
        if (side == UsbSide.MAC) mac.children(folder) else lock.withLock { transport.children(folder) }

    /** Makes a fresh folder in the selected pane. */
    override suspend fun createFolder(side: UsbSide, destination: UsbItem, name: String): UsbItem =
        if (side == UsbSide.MAC) mac.createFolder(destination, name) else lock.withLock {
            require(isValidUsbName(name))
            transport.createFolder(destination, name)
        }

    /** Copies a single file while retaining the active phone transport for the operation. */
    override suspend fun copyFile(
        sourceSide: UsbSide, source: UsbItem, destination: UsbItem, name: String, onProgress: (Long, Long?) -> Unit
    ) = lock.withLock {
        require(isValidUsbName(name))
        if (sourceSide == UsbSide.MAC) {
            transport.upload(mac.sourcePath(source), destination, name, onProgress)
        } else {
            mac.download(source, destination, name) { transport.download(source, it, onProgress) }
        }
    }
}
