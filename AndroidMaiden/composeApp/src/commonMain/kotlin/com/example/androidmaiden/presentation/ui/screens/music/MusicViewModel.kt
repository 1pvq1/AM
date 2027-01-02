package com.example.androidmaiden.presentation.ui.screens.music

import androidx.lifecycle.viewModelScope
import com.example.androidmaiden.domain.model.MusicPanelLayoutMode
import com.example.androidmaiden.data.repository.*
import com.example.androidmaiden.core.arch.MaidenViewModel
import com.example.androidmaiden.presentation.ui.screens.fileSystem.AudioState
import com.example.androidmaiden.presentation.ui.screens.fileSystem.Playback
import com.example.androidmaiden.domain.service.MusicFolders
import com.example.androidmaiden.presentation.ui.screens.music.library.MusicLibrary
import com.example.androidmaiden.presentation.ui.screens.music.library.QueueAction
import com.example.androidmaiden.presentation.ui.screens.music.lyrics.LocalLyricSync
import com.example.androidmaiden.presentation.ui.screens.music.lyrics.resolve
import com.example.androidmaiden.presentation.ui.screens.music.player.MusicPlayer
import com.example.androidmaiden.presentation.ui.screens.music.player.MusicTags
import com.example.androidmaiden.presentation.ui.screens.music.player.MusicTrack
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

internal enum class MusicSelection { Idle, Picking, Cancelled, Failed }
internal enum class MusicRepeat { Off, Queue, Track }

/** The queue, selection and transport snapshot are shared by all player surfaces. */
internal data class MusicUiState(
    val queue: List<MusicTrack> = emptyList(),
    val index: Int = -1,
    val audio: AudioState = AudioState(),
    val tags: MusicTags = MusicTags(),
    val selection: MusicSelection = MusicSelection.Idle,
    val levels: List<Float> = emptyList(),
    val originalOrder: List<MusicTrack>? = null,
    val repeat: MusicRepeat = MusicRepeat.Off,
    val volume: Float = 1f,
    val audibleVolume: Float = 1f,
    val failedTracks: Set<String> = emptySet(),
    val durations: Map<String, Long> = emptyMap()
) {
    val current get() = queue.getOrNull(index)
    val sourceId get() = current?.let { it.directory?.id ?: it.identity }
    val lyricLines get() = tags.parsedLyrics.lines
    val positionMs get() = audio.position
    val durationMs get() = audio.duration
    val isPlaying get() = audio.phase == Playback.Playing
    val title get() = tags.title?.takeIf { it.isNotBlank() }
        ?: audio.name.substringBeforeLast('.').ifBlank { audio.name }
    val canGoBack get() = index > 0
    val canGoForward get() = index >= 0 && index < queue.lastIndex
    val nextIndex get() = when {
        current == null -> null
        repeat == MusicRepeat.Track -> index
        canGoForward -> index + 1
        repeat == MusicRepeat.Queue -> 0
        else -> null
    }
}

/** One app-scoped session. Screen, mini player and native controls are only clients. */
internal class MusicViewModel(
    private val settings: SettingsRepository? = null,
    folders: MusicFolders? = null,
    val documents: CompanionFiles? = null,
    private val aligner: LocalLyricSync? = null,
    private val createPlayer: () -> MusicPlayer
) : MaidenViewModel<MusicUiState>(MusicUiState()) {
    val library = folders?.let { MusicLibrary(it, viewModelScope, enqueue = ::enqueue) }
    private val preferences = MutableStateFlow(MusicPreferences())
    val options = preferences.asStateFlow()
    private var permitted = settings == null
    private var foreground = true
    private val canPlay get() = permitted && (foreground || options.value.background)
    var beforeChatPlayback: (() -> Unit)? = null
    var beforePlay: (() -> Unit)? = null
    private var playback: Job? = null
    private var player: MusicPlayer? = null

    private var embedded = MusicTags()
    private var shelf = LyricShelf()

    val lyricSync = aligner?.state
    fun syncLyrics(label: String) {
        if (!permitted) return
        val state = uiState.value
        val track = state.current ?: return
        aligner?.start(viewModelScope, track, state.tags, state.durationMs, label)
    }

    fun cancelSync() = aligner?.cancel()

    fun selectLyrics(key: String, edition: LyricEdition?, choice: String? = edition?.id) {
        if (!permitted || documents == null) return
        viewModelScope.launch {
            try {
                documents.select(key, choice, edition)
                clearError()
            } catch (failure: Exception) {
                if (failure is CancellationException) throw failure
                _error.value = "music_save_error"
            }
        }
    }

    init {
        if (documents != null) viewModelScope.launch {
            combine(uiState.map { it.current?.identity }.distinctUntilChanged(), documents.revision) { id, _ -> id }
                .collectLatest { identity ->
                    if (identity == null) return@collectLatest
                    try {
                        val saved = documents.lyrics(trackKey(identity))
                        if (uiState.value.current?.identity == identity) {
                            shelf = saved
                            updateState { it.copy(tags = embedded.resolve(saved)) }
                        }
                    } catch (failure: Exception) {
                        if (failure is CancellationException) throw failure
                        _error.value = "assistant_read_error"
                    }
                }
        }
        if (settings != null) {
            library?.setEnabled(false)
            viewModelScope.launch {
                combine(settings.developerDisplay, settings.musicBackground, settings.musicLayout,
                    settings.miniPlayerEnabled, settings.musicPanel) { display, background, layout, mini, panel ->
                    MusicPreferences(
                        enabled = !display.privacy.enabled,
                        background = background,
                        layout = MusicLayout.entries.find { it.name == layout } ?: MusicLayout.Preview,
                        mini = mini, panel = panel
                    )
                }.collect { next ->
                    preferences.value = next
                    setAllowed(next.enabled)
                }
            }
        }
    }

    fun setAllowed(enabled: Boolean) {
        permitted = enabled
        library?.setEnabled(enabled)
        if (!enabled) close() else if (!canPlay) pause()
    }

    fun foreground(visible: Boolean) {
        foreground = visible
        if (!canPlay) pause()
    }

    fun setPanelMode(mode: MusicPanelLayoutMode) = save { saveMusicPanelMode(mode) }
    fun setPanelWidth(mode: MusicPanelLayoutMode, value: Float) = save { saveMusicPanelWidth(mode, value) }
    fun setBackground(enabled: Boolean) = save { saveMusicBackground(enabled) }
    fun setMini(enabled: Boolean) = save { saveMiniPlayerEnabled(enabled) }
    fun chooseLayout(layout: MusicLayout) = save { saveMusicLayout(layout.name) }

    private fun save(write: suspend SettingsRepository.() -> Unit) {
        val repository = settings ?: return
        viewModelScope.launch {
            try {
                repository.write()
                clearError()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                _error.value = "music_save_error"
            }
        }
    }

    fun clearSelectionNotice() = updateState { it.copy(selection = MusicSelection.Idle) }

    fun pick(launch: () -> Unit) {
        if (!permitted || uiState.value.selection == MusicSelection.Picking) return
        updateState { it.copy(selection = MusicSelection.Picking) }
        try {
            launch()
        } catch (_: Exception) {
            selectionFailed()
        }
    }

    fun picked(result: Result<List<MusicTrack>>, action: QueueAction = QueueAction.Replace) {
        if (uiState.value.selection != MusicSelection.Picking) return
        val files = result.getOrNull()?.distinctBy { it.identity } ?: return selectionFailed()
        if (files.isEmpty()) {
            updateState { it.copy(selection = MusicSelection.Cancelled) }
        } else {
            clearSelectionNotice()
            enqueue(files, action)
        }
    }

    private fun selectionFailed() = updateState { it.copy(selection = MusicSelection.Failed) }

    fun enqueue(files: List<MusicTrack>, action: QueueAction): Boolean {
        if (!permitted || files.isEmpty()) return false
        val state = uiState.value
        if (state.queue.isEmpty() || action == QueueAction.Replace) {
            clearSelectionNotice()
            load(files.distinctBy { it.identity }, 0, originalOrder = null, skipUnreadable = true)
        } else {
            val seen = state.queue.mapTo(mutableSetOf()) { it.identity }
            val extra = files.filter { seen.add(it.identity) }
            if (extra.isEmpty()) return false
            updateState { it.copy(queue = it.queue + extra, originalOrder = it.originalOrder?.plus(extra)) }
        }
        return true
    }

    fun playNow(track: MusicTrack) {
        if (!canPlay) return
        val state = uiState.value
        val existing = state.queue.indexOfFirst { it.identity == track.identity }
        when {
            existing < 0 -> load(state.queue + track, state.queue.size, state.originalOrder?.plus(track))
            existing == state.index && state.audio.phase != Playback.Failed -> resume()
            else -> {
                // A reconnected folder can supply a new playback handle for the same document.
                fun List<MusicTrack>.reconnect() = map { if (it.identity == track.identity) track else it }
                load(state.queue.reconnect(), existing, state.originalOrder?.reconnect())
            }
        }
    }

    /** An explicit album play groups its entries at their first queue position, keeping all other tracks. */
    fun playGroup(tracks: List<MusicTrack>) {
        if (!canPlay || tracks.isEmpty()) return
        val state = uiState.value
        val ids = tracks.mapTo(mutableSetOf()) { it.identity }
        val group = state.queue.filter { it.identity in ids }
        if (group.isEmpty()) return
        val start = state.queue.indexOf(group.first())
        val next = state.queue.filterNot { it.identity in ids }.toMutableList().apply { addAll(start, group) }
        if (group.first() == state.current) {
            updateState { it.copy(queue = next, index = start) }
            resume()
        } else {
            load(next, start, skipUnreadable = true)
        }
    }

    fun moveTrack(identity: String, offset: Int) = updateState { state ->
        val from = state.queue.indexOfFirst { it.identity == identity }
        val to = from + offset
        if (from < 0 || to !in state.queue.indices) return@updateState state
        val order = state.queue.toMutableList().apply { add(to, removeAt(from)) }
        state.copy(queue = order, index = order.indexOf(state.current))
    }

    fun removeTrack(identity: String) {
        val state = uiState.value
        val removed = state.queue.indexOfFirst { it.identity == identity }
        if (removed < 0) return
        if (state.queue.size == 1) return clearQueue()
        val remaining = state.queue.filterNot { it.identity == identity }
        val original = state.originalOrder?.filterNot { it.identity == identity }?.takeIf { it.size > 1 }
        val next = if (removed == state.index) removed.coerceAtMost(remaining.lastIndex)
            else remaining.indexOf(state.current)
        if (removed != state.index) {
            updateState { it.copy(queue = remaining, index = next, originalOrder = original,
                failedTracks = it.failedTracks - identity) }
        } else if (canPlay && (state.isPlaying || state.audio.phase == Playback.Loading)) {
            load(remaining, next, original)
        } else {
            playback?.cancel()
            player = null
            val track = remaining[next]
            updateState { it.copy(queue = remaining, index = next, originalOrder = original,
                audio = AudioState(track.name, Playback.Paused, path = track.path),
                tags = MusicTags(), levels = emptyList(), failedTracks = it.failedTracks - identity) }
        }
    }

    fun clearQueue() {
        playback?.cancel()
        player = null
        updateState { MusicUiState(volume = it.volume, audibleVolume = it.audibleVolume, repeat = it.repeat) }
    }

    fun previous() {
        val state = uiState.value
        if (state.canGoBack && canPlay) select(state.index - 1)
    }

    fun next() {
        val state = uiState.value
        if (state.canGoForward && canPlay) select(state.index + 1)
    }

    fun resume() {
        if (!canPlay) return
        when (uiState.value.audio.phase) {
            Playback.Paused -> {
                if (player == null) return select(uiState.value.index)
                beforeChatPlayback?.invoke()
                beforePlay?.invoke()
                control { setPlaying(true) }
            }
            Playback.Ended, Playback.Failed, Playback.Interrupted -> select(uiState.value.index)
            else -> Unit
        }
    }

    fun select(index: Int) {
        if (canPlay) load(uiState.value.queue, index)
    }

    fun cycleRepeat() = updateState { state ->
        val modes = MusicRepeat.entries
        state.copy(repeat = modes[(state.repeat.ordinal + 1) % modes.size])
    }

    fun setVolume(value: Float) {
        if (!value.isFinite()) return
        val level = value.coerceIn(0f, 1f)
        updateState { it.copy(volume = level, audibleVolume = if (level > 0f) level else it.audibleVolume) }
        control { volume = level }
    }

    fun liftStylus() {
        pause()
        seek(0)
    }

    fun shuffle() = updateState { state ->
        val current = state.current ?: return@updateState state
        if (state.queue.size < 2) return@updateState state
        val original = state.originalOrder
        if (original != null) {
            state.copy(queue = original, index = original.indexOf(current), originalOrder = null)
        } else {
            state.copy(queue = listOf(current) + (state.queue - current).shuffled(),
                index = 0, originalOrder = state.queue)
        }
    }

    fun toggle() {
        if (uiState.value.audio.phase == Playback.Playing) pause() else resume()
    }

    fun seek(position: Long) {
        val audio = uiState.value.audio
        if (audio.duration > 0 && (audio.phase == Playback.Playing || audio.phase == Playback.Paused)) {
            control { seek(position.coerceIn(0, audio.duration)) }
        }
    }

    fun pause() {
        when (uiState.value.audio.phase) {
            // A resume command may still be waiting for the next native snapshot.
            Playback.Playing, Playback.Paused -> control { setPlaying(false) }
            Playback.Loading -> interrupt()
            else -> Unit
        }
    }

    private fun control(command: MusicPlayer.() -> Unit) {
        try {
            player?.command()
        } catch (_: Exception) {
            finish(Playback.Failed)
        }
    }

    fun interrupt() = finish(Playback.Interrupted)

    fun playbackFailed() = finish(Playback.Failed)

    private fun finish(phase: Playback) {
        playback?.cancel()
        player = null
        updateState { state ->
            val id = state.current?.identity
            state.copy(audio = state.audio.copy(phase = phase),
                failedTracks = if (phase == Playback.Failed && id != null) state.failedTracks + id else state.failedTracks)
        }
    }

    fun close() {
        aligner?.cancel(reset = true)
        playback?.cancel()
        player = null
        updateState { MusicUiState() }
    }

    private fun load(
        queue: List<MusicTrack>,
        index: Int,
        originalOrder: List<MusicTrack>? = uiState.value.originalOrder,
        skipUnreadable: Boolean = false
    ) {
        if (!permitted) return
        val track = queue.getOrNull(index) ?: return
        if (!canPlay && uiState.value.current != null) return
        playback?.cancel()
        player = null
        if (uiState.value.current?.identity != track.identity) shelf = LyricShelf()
        embedded = MusicTags()
        updateState {
            MusicUiState(queue, index, AudioState(track.name, Playback.Loading, path = track.path),
                tags = embedded.resolve(shelf),
                originalOrder = originalOrder, selection = it.selection, repeat = it.repeat,
                volume = it.volume, audibleVolume = it.audibleVolume,
                durations = it.durations, failedTracks = it.failedTracks - track.identity)
        }
        if (!canPlay) return interrupt()
        beforeChatPlayback?.invoke()
        beforePlay?.invoke()
        fun failed() {
            val state = uiState.value
            finish(Playback.Failed)
            // Limit automatic recovery to the remaining entries, even with repeat enabled.
            if (skipUnreadable && canPlay && state.audio.phase == Playback.Loading && state.canGoForward) {
                load(state.queue, state.index + 1, skipUnreadable = true)
            }
        }
        playback = viewModelScope.launch(start = CoroutineStart.LAZY) {
            try {
                val engine = createPlayer()
                engine.volume = uiState.value.volume
                player = engine
                var timeout: Job? = null
                fun checkLoading() {
                    if (timeout == null) timeout = launch {
                        delay(30_000)
                        failed()
                    }
                }
                checkLoading()
                try {
                    engine.play(track) { audio, tags ->
                        if (!isActive || player !== engine) return@play
                        if (audio.phase == Playback.Loading) checkLoading() else {
                            timeout?.cancel()
                            timeout = null
                        }
                        updateState { state ->
                            val durations = if (audio.duration > 0 && state.durations[track.identity] != audio.duration)
                                state.durations + (track.identity to audio.duration) else state.durations
                            val effective = if (embedded == tags) state.tags else tags.resolve(shelf)
                            embedded = tags
                            state.copy(audio = audio, tags = effective, durations = durations,
                                levels = engine.meter?.peaks.orEmpty())
                        }
                    }
                } finally {
                    timeout?.cancel()
                }
                ensureActive()
                val next = uiState.value.nextIndex
                if (next != null && canPlay) {
                    load(uiState.value.queue, next, skipUnreadable = true)
                } else {
                    player = null
                    updateState {
                        it.copy(audio = it.audio.copy(phase = Playback.Ended, position = it.audio.duration))
                    }
                }
            } catch (cancelled: CancellationException) {
                if (isActive) finish(Playback.Interrupted)
                throw cancelled
            } catch (_: Exception) {
                if (isActive) failed()
            }
        }
        playback?.start()
    }
}
