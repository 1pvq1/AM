package com.example.androidmaiden.presentation.ui.screens.music.library

import androidx.compose.runtime.Composable
import com.example.androidmaiden.domain.service.*
import com.example.androidmaiden.presentation.ui.screens.music.player.MusicTrack
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

@Composable
internal expect fun rememberMusicFolderPicker(result: (Result<MusicDirectory?>) -> Unit): () -> Unit

internal enum class QueueAction { Add, Replace }
internal enum class LibraryStatus { Ready, Picking, Scanning, Cancelled, Failed, Duplicate, Empty }

internal data class MusicFolder(
    val directory: MusicDirectory,
    val contents: FolderTracks? = null
)

internal sealed interface LibraryLocation {
    data object Sources : LibraryLocation
    data class Tracks(val folderId: String? = null) : LibraryLocation
}

internal data class MusicLibraryState(
    val folders: List<MusicFolder> = emptyList(),
    val status: LibraryStatus = LibraryStatus.Ready,
    val action: QueueAction = QueueAction.Add,
    val location: LibraryLocation = LibraryLocation.Sources
) {
    val busy get() = status == LibraryStatus.Picking || status == LibraryStatus.Scanning
}

/** Scans never change playback until a user-requested import has valid results. */
internal class MusicLibrary(
    private val source: MusicFolders,
    private val scope: CoroutineScope,
    private val dispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val enqueue: (List<MusicTrack>, QueueAction) -> Boolean
) {
    private val mutable = MutableStateFlow(MusicLibraryState())
    val state = mutable.asStateFlow()
    private var work: Job? = null
    private var reconnect: MusicDirectory? = null
    private var enabled = true

    fun setEnabled(value: Boolean) {
        enabled = value
        if (!enabled) {
            work?.cancel()
            reconnect = null
            mutable.value = MusicLibraryState()
        }
    }

    fun leave() {
        if (state.value.status == LibraryStatus.Picking) cancel()
        action(QueueAction.Add)
    }

    fun action(value: QueueAction) {
        if (!state.value.busy) mutable.update { it.copy(action = value) }
    }

    fun pick(open: () -> Unit, replacing: MusicDirectory? = null) {
        if (!enabled || state.value.busy) return
        reconnect = replacing
        status(LibraryStatus.Picking)
        try {
            open()
        } catch (_: Exception) {
            status(LibraryStatus.Failed)
        }
    }

    fun picked(result: Result<MusicDirectory?>) {
        if (!enabled || state.value.status != LibraryStatus.Picking) return
        val folder = result.getOrNull() ?: return status(
            if (result.isFailure) LibraryStatus.Failed else LibraryStatus.Cancelled
        )
        val replacing = reconnect
        reconnect = null
        scan {
            val registered = withContext(dispatcher) { source.register(folder, replacing) }
            ensureActive()
            val other = state.value.folders.filterNot {
                it.directory.id == registered.id || it.directory.id == replacing?.id
            }
            val entry = read(registered)
            ensureActive()
            mutable.update {
                it.copy(folders = other + entry, action = QueueAction.Add, status = LibraryStatus.Ready,
                    location = if (entry.contents == null) LibraryLocation.Sources
                        else LibraryLocation.Tracks(registered.id))
            }
        }
    }

    fun browse(location: LibraryLocation) {
        mutable.update { it.copy(location = location, action = QueueAction.Add,
            status = if (it.busy) it.status else LibraryStatus.Ready) }
    }

    fun refresh() {
        if (!enabled || state.value.busy) return
        scan {
            val folders = source.saved().map { folder ->
                ensureActive()
                read(folder)
            }
            ensureActive()
            mutable.update { state ->
                val id = (state.location as? LibraryLocation.Tracks)?.folderId
                val unavailable = id != null && folders.none { it.directory.id == id && it.contents != null }
                state.copy(folders = folders, status = LibraryStatus.Ready,
                    location = if (unavailable) LibraryLocation.Sources else state.location)
            }
        }
    }

    fun remove(folder: MusicDirectory) {
        if (!enabled || state.value.busy) return
        scan {
            withContext(dispatcher) { source.remove(folder) }
            ensureActive()
            mutable.update { state ->
                state.copy(folders = state.folders.filterNot { it.directory.id == folder.id },
                    location = LibraryLocation.Sources, status = LibraryStatus.Ready)
            }
        }
    }

    fun use(folder: MusicFolder? = null) {
        if (!enabled || state.value.busy) return
        val tracks = if (folder == null) state.value.folders.flatMap { it.contents?.tracks.orEmpty() }
            else folder.contents?.tracks.orEmpty()
        send(tracks, state.value.action)
    }

    fun send(tracks: List<MusicTrack>, mode: QueueAction) {
        if (!enabled || state.value.busy) return
        when {
            tracks.isEmpty() -> status(LibraryStatus.Empty)
            !enqueue(tracks, mode) -> status(LibraryStatus.Duplicate)
            else -> status(LibraryStatus.Ready)
        }
        action(QueueAction.Add)
    }

    private suspend fun read(folder: MusicDirectory) = try {
        MusicFolder(folder, source.scan(folder))
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        MusicFolder(folder)
    }

    private fun scan(block: suspend CoroutineScope.() -> Unit) {
        status(LibraryStatus.Scanning)
        work = scope.launch {
            try {
                block()
            } catch (cancelled: CancellationException) {
                if (isActive) status(LibraryStatus.Cancelled)
                throw cancelled
            } catch (_: Exception) {
                if (isActive) status(LibraryStatus.Failed)
            }
        }
    }

    fun cancel() {
        if (!state.value.busy) return
        work?.cancel()
        reconnect = null
        status(LibraryStatus.Cancelled)
    }

    private fun status(value: LibraryStatus) = mutable.update { it.copy(status = value) }
}
