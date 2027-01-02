package com.example.androidmaiden.presentation.ui.screens.music.lyrics

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.example.androidmaiden.data.repository.*
import com.example.androidmaiden.platform.rememberAttachmentPicker
import com.example.androidmaiden.platform.stringResource
import com.example.androidmaiden.presentation.ui.components.AdaptiveActionButton
import com.example.androidmaiden.presentation.ui.theme.core.AppSpacing
import com.example.androidmaiden.presentation.ui.theme.core.withTabularFigures
import com.example.androidmaiden.presentation.ui.screens.fileSystem.elapsed
import com.example.androidmaiden.presentation.ui.screens.music.MusicViewModel
import com.example.androidmaiden.presentation.ui.screens.music.player.MusicTrack
import kotlinx.coroutines.*
import kotlinx.coroutines.IO
import okio.buffer
import okio.use

@Composable
internal expect fun rememberLrcExport(done: (Boolean) -> Unit): (String) -> Unit

@Composable
internal fun LyricLibraryButton(track: MusicTrack, music: MusicViewModel) {
    val files = music.documents ?: return
    var open by remember(track.identity) { mutableStateOf(false) }
    AdaptiveActionButton(Icons.Default.Subtitles, stringResource("lyrics_library"), onClick = { open = true })
    if (!open) return
    val state by music.uiState.collectAsState()
    val revision by files.revision.collectAsState()
    val key = remember(track.identity) { trackKey(track.identity) }
    val scope = rememberCoroutineScope()
    var notice by remember { mutableStateOf<String?>(null) }
    var shelf by remember { mutableStateOf(LyricShelf()) }
    val error by music.error.collectAsState()
    LaunchedEffect(key, revision) {
        try {
            shelf = files.lyrics(key)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            notice = "assistant_read_error"
        }
    }
    val export = rememberLrcExport { notice = if (it) "lyrics_exported" else "lyrics_export_failed" }
    val picker = rememberAttachmentPicker { inputs ->
        if (inputs.isNotEmpty()) scope.launch {
            try {
                val item = inputs.single()
                val edition = withContext(Dispatchers.IO) {
                    require(item.name.endsWith(".lrc", true))
                    val source = item.open().buffer().use {
                        require(!it.request(262145))
                        it.readByteArray().decodeToString(throwOnInvalidSequence = true).removePrefix("\uFEFF")
                    }
                    require(MusicLyrics(source, null).synchronized)
                    LyricEdition(item.name, source)
                }
                music.selectLyrics(key, edition)
                notice = null
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                notice = "lyrics_import_error"
            }
        }
    }
    val lyrics = state.tags.parsedLyrics
    val status = music.lyricSync?.collectAsState()?.value ?: SyncStatus.Idle
    val selected = shelf.editions.find { it.id == shelf.choice && it.original == state.tags.lyrics }
    val matched = selected?.matchedLines ?: 0
    val canExport = lyrics.synchronized || (matched > 0 && lyrics.timed)
    val label = stringResource("music_sync_label")
    val selectingEnabled = status !is SyncStatus.Running || status.key != key
    AlertDialog(onDismissRequest = { open = false }, title = { Text(track.name) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(AppSpacing.small)) {
                if (lyrics.lines.isNotEmpty()) LyricReader(
                    lyrics,
                    state.positionMs,
                    music::seek,
                    state.durationMs
                )
                else Text(stringResource("music_lyrics_missing"))
                if (music.lyricSync != null) LyricSyncControls(
                    lyrics, matched, status, key, { music.syncLyrics(label) }, music::cancelSync
                )
                HorizontalDivider()
                val choices = listOf(null to stringResource("lyrics_auto"), "embedded" to stringResource("lyrics_embedded")) +
                    shelf.editions.mapIndexed { i, item -> item.id to "${i+1} · ${item.label}" }
                for ((id, name) in choices) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(shelf.choice == id, { music.selectLyrics(key, null, id) },
                            enabled = selectingEnabled)
                        Text(name, style = MaterialTheme.typography.bodyMedium.withTabularFigures())
                    }
                }
                FlowRow {
                    AdaptiveActionButton(Icons.Default.FileOpen, stringResource("lyrics_import"), onClick = picker,
                        enabled = selectingEnabled)
                    AdaptiveActionButton(Icons.Default.SaveAlt, stringResource("lyrics_export"),
                        onClick = { export(lyrics.lrc(matchedOnly = matched > 0)) }, enabled = canExport)
                }
                if (!canExport) Text(stringResource("lyrics_no_export"), style = MaterialTheme.typography.labelMedium)
                (notice ?: error)?.let { Text(stringResource(it)) }
            }
        }, confirmButton = { AdaptiveActionButton(Icons.Default.Check, stringResource("catalog_close"), onClick = { open = false }) })
}

@Composable
internal fun LyricSyncControls(
    lyrics: MusicLyrics,
    matched: Int,
    status: SyncStatus,
    key: String,
    start: () -> Unit,
    cancel: () -> Unit
) {
    if (status is SyncStatus.Running) {
        Text(stringResource(if (status.key == key) "music_sync_running" else "music_sync_other"))
        if (status.duration > 0) {
            LinearProgressIndicator(
                progress = { (status.through.toFloat() / status.duration).coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth()
            )
            Text("${elapsed(status.through)} / ${elapsed(status.duration)}",
                style = MaterialTheme.typography.labelMedium.withTabularFigures())
        } else LinearProgressIndicator(Modifier.fillMaxWidth())
        TextButton({ cancel() }) { Text(stringResource("catalog_cancel")) }
    } else if (lyrics.lines.isNotEmpty() && !lyrics.timed) {
        if (status is SyncStatus.Failed && status.key == key) {
            Text(stringResource(status.message), color = MaterialTheme.colorScheme.error)
        }
        FilledTonalButton({ start() }) {
            Text(stringResource("music_sync_action"))
        }
        Text(stringResource("music_sync_hint"), style = MaterialTheme.typography.bodySmall)
    }
    if (matched > 0) {
        Text("${stringResource("music_sync_saved")} · $matched/${lyrics.lines.size}",
            style = MaterialTheme.typography.labelLarge.withTabularFigures())
        if (!lyrics.synchronized) Text(stringResource("music_sync_partial"),
            style = MaterialTheme.typography.bodySmall)
    }
}
