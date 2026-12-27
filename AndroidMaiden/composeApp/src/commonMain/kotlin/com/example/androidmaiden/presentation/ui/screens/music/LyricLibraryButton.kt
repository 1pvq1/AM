package com.example.androidmaiden.presentation.ui.screens.music

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import com.example.androidmaiden.data.repository.*
import com.example.androidmaiden.platform.rememberAttachmentPicker
import com.example.androidmaiden.platform.stringResource
import com.example.androidmaiden.presentation.ui.components.AdaptiveActionButton
import com.example.androidmaiden.presentation.ui.theme.core.AppSpacing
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
    AlertDialog(onDismissRequest = { open = false }, title = { Text(track.name) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(AppSpacing.small)) {
                if (lyrics.lines.isNotEmpty()) LyricReader(lyrics, state.positionMs, music::seek, state.durationMs)
                else Text(stringResource("music_lyrics_missing"))
                HorizontalDivider()
                val choices = listOf(null to stringResource("lyrics_auto"), "embedded" to stringResource("lyrics_embedded")) +
                    shelf.editions.mapIndexed { i, item -> item.id to "${i+1} · ${item.label}" }
                for ((id, name) in choices) {
                    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        RadioButton(shelf.choice == id, { music.selectLyrics(key, null, id) })
                        Text(name, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                FlowRow {
                    AdaptiveActionButton(Icons.Default.FileOpen, stringResource("lyrics_import"), onClick = picker)
                    AdaptiveActionButton(Icons.Default.SaveAlt, stringResource("lyrics_export"),
                        onClick = { export(lyrics.lrc()) }, enabled = lyrics.synchronized)
                }
                if (!lyrics.synchronized) Text(stringResource("lyrics_no_export"), style = MaterialTheme.typography.labelMedium)
                (notice ?: error)?.let { Text(stringResource(it)) }
            }
        }, confirmButton = { AdaptiveActionButton(Icons.Default.Check, stringResource("catalog_close"), onClick = { open = false }) })
}
