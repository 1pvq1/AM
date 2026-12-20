@file:OptIn(kotlin.time.ExperimentalTime::class)

package com.example.androidmaiden.data.repository

import kotlinx.serialization.json.Json
import com.example.androidmaiden.data.local.CleanReview
import com.example.androidmaiden.data.local.CleanRow
import com.example.androidmaiden.data.local.FolderIndexEntry
import com.example.androidmaiden.domain.model.FileItem
import com.example.androidmaiden.domain.service.CleanupFile
import com.example.androidmaiden.domain.service.FileAppContext
import com.example.androidmaiden.domain.service.FileIdentity

internal fun CleanupFinding.row(generation: String, volume: String) = CleanRow(
    file.path, generation, volume, reason.name, file.name, file.size, file.lastModified, file.isDirectory,
    file.tagged, reviewed?.identity?.stamp, reviewed?.identity?.objectKey, reviewed?.ownedCache == true,
    reviewed?.managedDirectory == true, protection, keeper, keeperStamp, keeperVolume, sha256, app?.packageName, app?.label, app?.source,
    app?.installed, reviewed == null
)

internal fun CleanRow.finding(): CleanupFinding {
    val entry = FolderIndexEntry(path, name, directory, bytes, modified, tagged)
    val app = packageId?.let { FileAppContext(it, label, evidence.orEmpty(), installed) }
    val inspected = if (cached || stamp == null || objectKey == null) null else {
        val item = FileItem(path, name, directory, modified, bytes, path.substringBeforeLast('/'))
        CleanupFile(FileIdentity(item, stamp, objectKey), volume, app, ownedCache, managed)
    }
    return CleanupFinding(entry, CleanupReason.valueOf(reason), app, inspected, protection, keeper, sha256, generation, keeperStamp, keeperVolume)
}

/** The UI compares the reviewed storage identities with the current mounts on resume. */
internal fun CleanReview.volumeMap(): Map<String, String> =
    Json.decodeFromString<Map<String, String>>(volumes)

fun CleanReview.volumeIds(): Set<String> = volumeMap().values.toSet()
