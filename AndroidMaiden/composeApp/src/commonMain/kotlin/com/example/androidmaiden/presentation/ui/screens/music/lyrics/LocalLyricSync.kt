package com.example.androidmaiden.presentation.ui.screens.music.lyrics

import com.example.androidmaiden.data.repository.AttachmentStore
import com.example.androidmaiden.data.repository.LyricEdition
import com.example.androidmaiden.data.repository.SettingsRepository
import com.example.androidmaiden.data.repository.trackKey
import com.example.androidmaiden.domain.repository.LocalModelRepository
import com.example.androidmaiden.domain.service.*
import com.example.androidmaiden.presentation.ui.screens.music.player.MusicTags
import com.example.androidmaiden.presentation.ui.screens.music.player.MusicTrack
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

internal sealed interface SyncStatus {
    data object Idle : SyncStatus
    data class Running(val key: String, val through: Long, val duration: Long) : SyncStatus
    data class Failed(val key: String, val message: String) : SyncStatus
}

internal fun MusicLyrics.alignedEdition(label: String, alignment: LyricAlignment): LyricEdition {
    require(!timed && alignment.times.size == lines.size && alignment.matched > 0)
    val source = buildString {
        lines.forEachIndexed { index, line ->
            if (index > 0) appendLine()
            if (line.stanza) appendLine()
            alignment.times[index]?.let { append("[" + lrcTime(it) + "]") }
            append(line.text)
        }
    }
    val translated = if (lines.any { it.translation != null }) {
        lines.joinToString("\n") { it.translation.orEmpty() }
    } else null
    return LyricEdition(label, source, translated, matchedLines = alignment.matched)
}

/** One local operation for the app session, independent of the player and dialog lifetimes. */
internal class LocalLyricSync(
    private val service: LlmService,
    private val settings: SettingsRepository,
    private val files: AttachmentStore,
    private val models: LocalModelRepository?
) {
    private val status = MutableStateFlow<SyncStatus>(SyncStatus.Idle)
    val state = status.asStateFlow()
    private var job: Job? = null

    fun cancel(reset: Boolean = false) {
        val active = status.value as? SyncStatus.Running
        job?.cancel()
        job = null
        status.value = if (reset || active == null) SyncStatus.Idle
            else SyncStatus.Failed(active.key, "assistant_interrupted")
    }

    fun start(scope: CoroutineScope, track: MusicTrack, tags: MusicTags, duration: Long, label: String) {
        if (job?.isActive == true) return
        val lyrics = tags.parsedLyrics
        if (lyrics.timed || lyrics.lines.isEmpty()) return
        val key = trackKey(track.identity)
        status.value = SyncStatus.Running(key, 0, duration)
        job = scope.launch {
            var failure = "assistant_audio_model"
            try {
                check(!settings.filesProtected())
                check(settings.selectedProviderId.first() in setOf("on_device", "local_file"))
                val repository = checkNotNull(models)
                if (repository.activeModel.first() == null) repository.discoverLocalModels()
                val model = checkNotNull(repository.activeModel.first()).id
                check(service.modelCapabilities(model).inputs.segmentedAudio)
                failure = "assistant_read_error"
                val documents = files.companionFiles
                val source = documents.lyrics(key)
                failure = "assistant_failed"
                val alignment = withContext(Dispatchers.Default) {
                    LyricAligner(service).align(lyrics.lines.map { it.text }, files.trackWindows(track), model) { _, end ->
                        ensureActive()
                        status.update {
                            if (it is SyncStatus.Running && it.key == key) it.copy(through = end) else it
                        }
                    }
                }
                failure = "music_sync_unmatched"
                check(alignment.matched > 0)
                val edition = lyrics.alignedEdition(label, alignment)
                val result = MusicLyrics(edition.original, edition.translation)
                check(result.lines.size == lyrics.lines.size && result.lines.map { it.time.takeIf { t -> t >= 0 } } == alignment.times)
                failure = "music_save_error"
                ensureActive()
                check(!settings.filesProtected())
                documents.saveAlignment(key, source, edition, result.lrc(matchedOnly = true))
                status.value = SyncStatus.Idle
            } catch (cancelled: CancellationException) {
                if (job === coroutineContext.job) status.value = SyncStatus.Failed(key, "assistant_interrupted")
                throw cancelled
            } catch (_: Exception) {
                if (isActive) status.value = SyncStatus.Failed(key, failure)
            }
        }
    }
}
