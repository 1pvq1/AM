package com.example.androidmaiden.platform

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.example.androidmaiden.data.repository.SavedMusicFolders
import com.example.androidmaiden.domain.service.*
import kotlinx.coroutines.*
import java.io.File
import java.nio.file.Files

class DesktopMusicFolders(
    private val profile: File = desktopDataDirectory,
    scope: CoroutineScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
) : SavedMusicFolders(PreferenceDataStoreFactory.create(scope = scope) {
    profile.resolve("music.preferences_pb")
}) {
    override fun acquire(folder: MusicDirectory): MusicDirectory {
        val root = File(folder.id).canonicalFile
        require(root.isDirectory && root.canRead())
        return folder.copy(id = root.path)
    }

    override suspend fun scan(folder: MusicDirectory) = withContext(Dispatchers.IO) {
        val root = File(folder.id)
        require(root.isDirectory && root.canRead() && root.canonicalFile == root)
        val pending = ArrayDeque<File>()
        val tracks = mutableListOf<LocalTrack>()
        pending.add(root)
        var partial = false
        while (pending.isNotEmpty()) {
            ensureActive()
            val parent = pending.removeFirst()
            val children = parent.listFiles()
            if (children == null) {
                check(parent != root)
                partial = true
                continue
            }
            for (file in children) {
                ensureActive()
                if (Files.isSymbolicLink(file.toPath())) continue
                if (file.isDirectory) pending.add(file)
                else if (file.isFile && isSupportedMusic(file.name)) {
                    if (file.canRead()) tracks += LocalTrack(
                        file.path, file.name, directory = folder,
                        relativeFolder = parent.relativeTo(root).invariantSeparatorsPath,
                        modifiedMs = file.lastModified().takeIf { it > 0 }, sizeBytes = file.length()
                    )
                    else partial = true
                }
            }
        }
        FolderTracks(tracks.sortedBy { it.path.lowercase() }, partial)
    }
}
