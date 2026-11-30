package com.example.androidmaiden.domain.usbtransfer

import kotlinx.coroutines.CancellationException

/** A file or directory identified by a backend-specific path or object handle. */
data class UsbItem(
    val id: String,
    val name: String,
    val isFolder: Boolean,
    val bytes: Long? = null
)

/** USB transports supported by the transfer screen. */
enum class UsbTransferMode { MTP, ADB }

/** The state of a detected USB device before opening its storage. */
enum class UsbDeviceState { READY, AUTHORIZE, OFFLINE, UNAVAILABLE }

/** A phone and its availability in the currently selected transport. */
data class UsbDevice(val id: String, val name: String, val state: UsbDeviceState = UsbDeviceState.READY)

/** Explains why an installed ADB could not be used. */
class AdbSetupRequired(val missingExecutable: Boolean, message: String) : Exception(message)

/** The source and destination sides of the transfer browser. */
enum class UsbSide(val label: String) {
    MAC("Mac"), ANDROID("Android");

    /** Returns the other end of the copy operation. */
    fun opposite(): UsbSide = if (this == MAC) ANDROID else MAC
}

/** Reports that a phone session is no longer usable and must be reopened. */
open class UsbSessionLost(message: String) : Exception(message)

/** Marks a conflict discovered by the destination during the final write. */
class UsbDestinationChanged : Exception("The destination now contains this name.")

/** Carries any cleanup information reported while stopping an active USB operation. */
class UsbCopyCancelled(message: String) : CancellationException(message)

/** Provides structured, cancellable USB and Mac filesystem operations to the shared workflow. */
interface UsbTransferGateway {
    /** Releases the previous phone session before selecting a new transport. */
    suspend fun switchMode(mode: UsbTransferMode) = Unit

    /** Validates and saves an explicitly chosen ADB executable. */
    suspend fun locateAdb(): Boolean = false

    /** Returns the initial Mac folder. */
    suspend fun localRoot(): UsbItem

    /** Opens a host directory picker and returns its selection, if any. */
    suspend fun chooseMacFolder(): UsbItem?

    /** Finds USB devices in the selected transport. */
    suspend fun devices(): List<UsbDevice>

    /** Opens the selected phone and returns its browsable storage roots. */
    suspend fun connect(device: UsbDevice): List<UsbItem>

    /** Releases the current USB session and its helper process. */
    suspend fun disconnect()

    /** Lists the immediate children of a folder or storage root. */
    suspend fun children(side: UsbSide, folder: UsbItem): List<UsbItem>

    /** Creates a fresh folder for a copied tree and returns its destination handle. */
    suspend fun createFolder(side: UsbSide, destination: UsbItem, name: String): UsbItem

    /** Copies one file, staging or cleaning up unfinished data on the destination. */
    suspend fun copyFile(
        sourceSide: UsbSide,
        source: UsbItem,
        destination: UsbItem,
        name: String,
        onProgress: (Long, Long?) -> Unit
    )
}
