package com.example.androidmaiden.presentation.ui.screens.music.lyrics

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.*
import androidx.compose.ui.text.font.FontWeight
import com.example.androidmaiden.platform.limitVoiceMotion
import com.example.androidmaiden.platform.stringResource
import com.example.androidmaiden.presentation.ui.components.AdaptiveActionButton
import com.example.androidmaiden.presentation.ui.screens.fileSystem.elapsed
import com.example.androidmaiden.presentation.ui.theme.core.*

@Composable
internal fun LyricReader(
    lyrics: MusicLyrics,
    position: Long? = null,
    seek: ((Long) -> Unit)? = null,
    duration: Long = 0
) {
    val colors = MaterialTheme.colorScheme
    val cursor = lyrics.cursorAt(position ?: -1L, duration)
    val active = if (position == null) -1 else cursor.index
    val list = rememberLazyListState()
    val reduced = limitVoiceMotion()
    var follow by remember(lyrics) { mutableStateOf(true) }
    val manual = remember(lyrics) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput && available.y != 0f) follow = false
                return Offset.Zero
            }
        }
    }
    val height = list.layoutInfo.viewportSize.height
    LaunchedEffect(active, follow, lyrics, height, reduced) {
        if (!follow || height <= 0 || lyrics.lines.isEmpty()) return@LaunchedEffect
        if (active < 0) {
            list.scrollToItem(0)
        } else {
            val offset = -height / 3
            val visible = list.layoutInfo.visibleItemsInfo.any { it.index == active }
            if (reduced || !visible) list.scrollToItem(active, offset)
            else list.animateScrollToItem(active, offset)
        }
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(ChatSpacing.small)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(ChatSpacing.small)) {
            Icon(Icons.Default.MusicNote, null, tint = colors.primary)
            Text(stringResource(when {
                lyrics.estimatesPosition(duration) -> "music_lyrics_estimated"
                lyrics.synchronized -> "lyrics_synced"
                lyrics.timed -> "lyrics_windows"
                else -> "lyrics_song"
            }), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = colors.primary)
            if (!follow && position != null && (lyrics.timed || lyrics.estimatesPosition(duration))) {
                AdaptiveActionButton(Icons.Default.MyLocation, stringResource("turn_follow"), onClick = { follow = true })
            }
        }
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = ChatLayout.segmentHeight * 1.6f).nestedScroll(manual),
            state = list, verticalArrangement = Arrangement.spacedBy(ChatSpacing.small)) {
            items(lyrics.lines.size) { i ->
                val row = lyrics.lines[i]
                val current = i == active
                val showTime = row.time >= 0 && lyrics.lines.getOrNull(i - 1)?.time != row.time
                Row(Modifier.fillMaxWidth()
                    .clickable(enabled = seek != null && row.time >= 0) {
                        follow = true
                        seek?.invoke(row.time)
                    }
                    .padding(top = if (row.stanza) ChatSpacing.medium else ChatSpacing.tiny),
                    horizontalArrangement = Arrangement.spacedBy(ChatSpacing.medium)) {
                    if (lyrics.timed) Text(if (showTime) elapsed(row.time) else "",
                        Modifier.widthIn(min = ChatLayout.avatarSize),
                        style = MaterialTheme.typography.labelMedium.withTabularFigures(),
                        color = if (current) colors.primary else colors.onSurfaceVariant)
                    Column(Modifier.weight(1f)) {
                        val end = if (current) row.sungEnd(cursor, reduced) else 0
                        Text(row.highlighted(end, colors.primary), style = MaterialTheme.typography.bodyLarge,
                            fontWeight = if (current) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (current) colors.onSurfaceVariant else colors.onSurface)
                        row.translation?.let { Text(it, style = MaterialTheme.typography.bodyMedium,
                            color = colors.onSurfaceVariant) }
                    }
                }
            }
        }
    }
}
