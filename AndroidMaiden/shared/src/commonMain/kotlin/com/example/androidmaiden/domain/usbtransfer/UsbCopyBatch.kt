package com.example.androidmaiden.domain.usbtransfer

import kotlinx.coroutines.*

/** The two safe choices for a destination name already in use. */
enum class UsbConflictChoice { KEEP_BOTH, SKIP }

/** Identifies the item and destination shown in a conflict review. */
data class UsbNameConflict(val itemName: String, val destination: String)

/** Progress for the currently copied file. */
data class UsbCopyProgress(val name: String, val bytes: Long, val totalBytes: Long?)

/** The outcome accumulated for a single user-requested copy. */
data class UsbCopyReport(
    val completed: List<String> = emptyList(),
    val skipped: List<String> = emptyList(),
    val failed: String? = null,
    val cancelled: Boolean = false,
    val detail: String? = null
)

/** Plans a batch before writing and rechecks names as transfers advance. */
class UsbCopyBatch(private val gateway: UsbTransferGateway) {
    private data class PlannedCopy(val item: UsbItem, val name: String)

    /** Copies selected items in order and reports progress, conflicts, and each completed result. */
    suspend fun copy(
        sourceSide: UsbSide,
        items: List<UsbItem>,
        destination: UsbItem,
        onConflict: suspend (UsbNameConflict) -> UsbConflictChoice,
        onProgress: (UsbCopyProgress) -> Unit,
        onReport: (UsbCopyReport) -> Unit
    ) {
        val targetSide = sourceSide.opposite()
        var report = UsbCopyReport()
        var current = destination.name

        /** Records a skipped path immediately so it remains visible after cancellation. */
        fun skip(path: String) {
            report = report.copy(skipped = report.skipped + path)
            onReport(report)
        }

        try {
            val occupied = contents(targetSide, destination)
            val plan = buildList {
                for (item in items.distinctBy { it.id }) {
                    current = item.name
                    val name = reserve(item.name, destination, occupied, onConflict)
                    if (name == null) skip(item.name) else add(PlannedCopy(item, name))
                }
            }
            for ((item, name) in plan) {
                current = item.name
                val copied = copyTree(sourceSide, item, destination, name, item.name, onConflict, { progress ->
                    current = progress.name
                    onProgress(progress)
                }, ::skip, emptySet())
                if (copied) report = report.copy(completed = report.completed + item.name)
                onReport(report)
            }
        } catch (cancelled: CancellationException) {
            report = report.copy(cancelled = true, detail = (cancelled as? UsbCopyCancelled)?.message)
            onReport(report)
            throw cancelled
        } catch (error: Exception) {
            report = report.copy(failed = current, detail = error.message ?: "Copy failed.")
            onReport(report)
            if (error is UsbSessionLost) throw error
        }
    }

    /** Copies a tree into a brand-new destination folder and never merges an existing folder. */
    private suspend fun copyTree(
        sourceSide: UsbSide,
        source: UsbItem,
        destination: UsbItem,
        requestedName: String,
        path: String,
        onConflict: suspend (UsbNameConflict) -> UsbConflictChoice,
        onProgress: (UsbCopyProgress) -> Unit,
        onSkip: (String) -> Unit,
        ancestors: Set<String>
    ): Boolean {
        currentCoroutineContext().ensureActive()
        val targetSide = sourceSide.opposite()
        check(source.id !in ancestors) { "The source contains a circular folder reference." }
        val occupied = contents(targetSide, destination)
        var name = reserve(requestedName, destination, occupied, onConflict)
        while (name != null) {
            onProgress(UsbCopyProgress(path, 0, source.bytes))
            val folder = try {
                if (source.isFolder) {
                    gateway.createFolder(targetSide, destination, name)
                } else {
                    gateway.copyFile(sourceSide, source, destination, name) { bytes, total ->
                        onProgress(UsbCopyProgress(path, bytes, total ?: source.bytes))
                    }
                    return true
                }
            } catch (_: UsbDestinationChanged) {
                occupied += contents(targetSide, destination)
                name = reserve(requestedName, destination, occupied, onConflict)
                continue
            }
            for (child in gateway.children(sourceSide, source)) {
                copyTree(sourceSide, child, folder, child.name, "$path/${child.name}",
                    onConflict, onProgress, onSkip, ancestors + source.id)
            }
            return true
        }
        onSkip(path)
        return false
    }

    /** Reads a fresh list to guard against changes made after the review. */
    private suspend fun contents(side: UsbSide, directory: UsbItem): MutableSet<String> =
        gateway.children(side, directory).mapTo(mutableSetOf()) { it.name.lowercase() }

    /** Asks before using a conflicting name and reserves the first free numbered suffix. */
    private suspend fun reserve(
        original: String,
        destination: UsbItem,
        occupied: MutableSet<String>,
        onConflict: suspend (UsbNameConflict) -> UsbConflictChoice
    ): String? {
        require(isValidUsbName(original)) { "Cannot copy an invalid file or folder name." }
        if (occupied.add(original.lowercase())) return original
        if (onConflict(UsbNameConflict(original, destination.name)) == UsbConflictChoice.SKIP) return null
        val dot = original.lastIndexOf('.').takeIf { it > 0 } ?: original.length
        var suffix = 2
        while (true) {
            val candidate = "${original.substring(0, dot)} (${suffix++})${original.substring(dot)}"
            if (occupied.add(candidate.lowercase())) return candidate
        }
    }
}

/** Checks that a remote name can be used as a single filesystem path component. */
fun isValidUsbName(name: String): Boolean =
    name.isNotBlank() && name != "." && name != ".." && name.none { it == '/' || it == '\\' || it == '\u0000' }
