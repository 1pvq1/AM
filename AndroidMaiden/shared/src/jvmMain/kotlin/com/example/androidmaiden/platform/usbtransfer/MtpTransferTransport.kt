package com.example.androidmaiden.platform.usbtransfer

import com.example.androidmaiden.domain.usbtransfer.*
import java.nio.file.Path
import kotlinx.serialization.json.*

/** Adapts existing MTP helper requests to the common phone operations. */
internal class MtpTransferTransport(private val helper: MtpHelperClient) : AndroidTransferTransport {
    /** Reads currently attached MTP devices. */
    override suspend fun devices(): List<UsbDevice> = helper.execute("devices").jsonArray.map {
        val device = it.jsonObject
        UsbDevice(checkNotNull(device.string("id")), checkNotNull(device.string("name")))
    }

    /** Opens a device and returns its MTP storage volumes. */
    override suspend fun connect(device: UsbDevice): List<UsbItem> =
        entries(helper.execute("open", mapOf("device" to JsonPrimitive(device.id))))

    /** Releases the existing MTP session. */
    override suspend fun disconnect() = helper.disconnect()

    /** Reads a folder using its MTP object handle. */
    override suspend fun children(folder: UsbItem): List<UsbItem> =
        entries(helper.execute("list", remoteFolder(folder)))

    /** Creates a folder under the selected MTP parent. */
    override suspend fun createFolder(folder: UsbItem, name: String): UsbItem =
        entry(helper.execute("mkdir", remoteFolder(folder) + ("name" to JsonPrimitive(name))))

    /** Streams a local file through the MTP helper. */
    override suspend fun upload(path: Path, folder: UsbItem, name: String, progress: (Long, Long?) -> Unit) {
        helper.execute("upload", remoteFolder(folder) + mapOf(
            "name" to JsonPrimitive(name), "path" to JsonPrimitive(path.toString())
        ), progress)
    }

    /** Downloads an MTP object to the caller's temporary file. */
    override suspend fun download(item: UsbItem, path: Path, progress: (Long, Long?) -> Unit) {
        helper.execute("download", mapOf(
            "object" to JsonPrimitive(item.id.substringAfter(':').toLong()),
            "path" to JsonPrimitive(path.toString())
        ), progress)
    }

    /** Splits a storage ID and object handle without deriving them from filenames. */
    private fun remoteFolder(folder: UsbItem): Map<String, JsonElement> = mapOf(
        "storage" to JsonPrimitive(folder.id.substringBefore(':').toLong()),
        "parent" to JsonPrimitive(folder.id.substringAfter(':').toLong())
    )

    /** Converts a helper listing into portable entries. */
    private fun entries(value: JsonElement): List<UsbItem> = value.jsonArray.map(::entry)

    /** Separates a display name from the underlying object handle. */
    private fun entry(value: JsonElement): UsbItem {
        val data = value.jsonObject
        return UsbItem(checkNotNull(data.string("id")), checkNotNull(data.string("name")),
            data.getValue("folder").jsonPrimitive.boolean, data["bytes"]?.jsonPrimitive?.longOrNull)
    }
}

/** Publishes a staged Mac download with the native helper's exclusive rename. */
internal suspend fun MtpHelperClient.publish(stage: Path, destination: Path) {
    execute("publish", mapOf(
        "path" to JsonPrimitive(stage.toString()), "destination" to JsonPrimitive(destination.toString())
    ))
}
