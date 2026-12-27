@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)

package com.example.androidmaiden.platform

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.example.androidmaiden.data.repository.SavedMusicFolders
import com.example.androidmaiden.domain.service.*
import kotlinx.coroutines.*
import okio.Path.Companion.toPath
import platform.Foundation.*

private fun musicSupportPath(): String {
    val files = NSFileManager.defaultManager
    val support = requireNotNull(files.URLForDirectory(NSApplicationSupportDirectory,
        NSUserDomainMask, null, true, null))
    val directory = requireNotNull(support.URLByAppendingPathComponent("Music", true))
    check(files.createDirectoryAtURL(directory, true, null, null))
    check(directory.setResourceValue(true, NSURLIsExcludedFromBackupKey, null))
    return requireNotNull(directory.path)
}

fun MusicDirectory.resolveMusicFolder(): NSURL {
    val data = requireNotNull(NSData.create(base64EncodedString = requireNotNull(bookmark), options = 0uL))
    return requireNotNull(NSURL.URLByResolvingBookmarkData(data, 0uL, null, null, null))
}

internal class IosMusicFolders : SavedMusicFolders(PreferenceDataStoreFactory.createWithPath {
    "${musicSupportPath()}/folders.preferences_pb".toPath()
}) {
    override suspend fun scan(folder: MusicDirectory) = withContext(Dispatchers.Default) {
        val url = folder.resolveMusicFolder()
        check(url.startAccessingSecurityScopedResource())
        try {
            val files = NSFileManager.defaultManager
            val pending = ArrayDeque<String>()
            val root = requireNotNull(url.path)
            pending.add(root)
            val tracks = mutableListOf<LocalTrack>()
            var partial = false
            while (pending.isNotEmpty()) {
                ensureActive()
                val parent = pending.removeFirst()
                val children = files.contentsOfDirectoryAtPath(parent, null)
                if (children == null) {
                    check(parent != root)
                    partial = true
                    continue
                }
                for (name in children.filterIsInstance<String>()) {
                    ensureActive()
                    val path = "$parent/$name"
                    val attributes = files.attributesOfItemAtPath(path, null)
                    when (attributes?.get(NSFileType)) {
                        NSFileTypeDirectory -> pending.add(path)
                        NSFileTypeRegular -> if (isSupportedMusic(name)) tracks += LocalTrack(
                            path, name, directory = folder, relativeFolder = parent.removePrefix(root).trimStart('/'),
                            modifiedMs = (attributes?.get(NSFileModificationDate) as? NSDate)
                                ?.let { (it.timeIntervalSince1970 * 1000).toLong() },
                            sizeBytes = (attributes?.get(NSFileSize) as? NSNumber)?.longLongValue
                        )
                        null -> partial = true
                    }
                }
            }
            FolderTracks(tracks.sortedBy { it.path.lowercase() }, partial)
        } finally {
            url.stopAccessingSecurityScopedResource()
        }
    }
}
