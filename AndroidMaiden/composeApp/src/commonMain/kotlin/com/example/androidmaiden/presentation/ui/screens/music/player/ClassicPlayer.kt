package com.example.androidmaiden.presentation.ui.screens.music.player

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import com.example.androidmaiden.platform.stringResource
import com.example.androidmaiden.presentation.ui.screens.music.MusicActions
import com.example.androidmaiden.presentation.ui.screens.music.MusicUiState
import com.example.androidmaiden.presentation.ui.screens.music.components.PlayerControls
import com.example.androidmaiden.presentation.ui.screens.music.components.PlayerSlider
import com.example.androidmaiden.presentation.ui.screens.music.components.PlayerTimeline
import com.example.androidmaiden.presentation.ui.screens.music.library.format
import com.example.androidmaiden.presentation.ui.theme.core.AppSpacing
import com.example.androidmaiden.presentation.ui.theme.core.MusicTokens as Tokens
import com.example.androidmaiden.presentation.ui.theme.core.withTabularFigures

@Composable
internal fun ClassicPlayer(state: MusicUiState, cover: Painter?, actions: MusicActions, openQueue: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    BoxWithConstraints(Modifier.fillMaxSize().background(colors.surface), contentAlignment = Alignment.Center) {
        val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
        val wide = maxWidth >= Tokens.coverBreakpoint * scale
        val inset = if (wide) AppSpacing.section else AppSpacing.large
        val width = minOf(maxWidth - inset * 2, Tokens.classicWidth)
        val size = if (wide) minOf(width * .31f, Tokens.classicCover, (maxHeight * .54f))
            .coerceAtLeast(Tokens.footerWidth) else minOf(width, Tokens.compactCover, maxHeight * .36f)
        Column(Modifier.width(width).verticalScroll(rememberScrollState()).padding(vertical = inset),
            horizontalAlignment = Alignment.CenterHorizontally) {
            if (wide) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Tokens.transportGap)) {
                    AlbumTile(cover, size, Tokens.classicCorner)
                    Column(Modifier.weight(1f).heightIn(min = size), verticalArrangement = Arrangement.SpaceBetween) {
                        ClassicMetadata(state, wide = true)
                        PlayerTimeline(state, actions, remaining = false)
                    }
                }
            } else {
                AlbumTile(cover, size, Tokens.classicCorner)
                Spacer(Modifier.height(AppSpacing.large))
                ClassicMetadata(state, wide = false)
                PlayerTimeline(state, actions, remaining = false)
            }
            Spacer(Modifier.height(if (wide) Tokens.transportGap else AppSpacing.medium))
            Surface(shape = MaterialTheme.shapes.extraLarge, color = colors.surfaceContainerHigh) {
                Box(Modifier.fillMaxWidth().padding(vertical = if (wide) AppSpacing.large else AppSpacing.small),
                    contentAlignment = Alignment.Center) {
                    PlayerControls(state, actions, vinyl = false)
                }
            }
            Spacer(Modifier.height(AppSpacing.medium))
            ClassicFooter(state, actions, openQueue, wide)
        }
    }
}

@Composable
internal fun AlbumTile(cover: Painter?, size: Dp, radius: Dp) {
    Box(Modifier.size(size).clip(RoundedCornerShape(radius))
        .background(MaterialTheme.colorScheme.secondaryContainer), contentAlignment = Alignment.Center) {
        if (cover != null) Image(cover, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else Icon(Icons.Default.Album, null, Modifier.size(size * .38f),
            tint = MaterialTheme.colorScheme.onSecondaryContainer)
    }
}

@Composable
private fun ClassicMetadata(state: MusicUiState, wide: Boolean) {
    val typography = MaterialTheme.typography
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().padding(top = AppSpacing.tiny),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.tiny)) {
        Text(state.title, style = if (wide) typography.headlineLarge else typography.headlineSmall,
            maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(state.tags.artist?.takeIf { it.isNotBlank() } ?: stringResource("music_artist"),
            style = if (wide) typography.titleLarge else typography.titleMedium, color = colors.onSurfaceVariant,
            maxLines = 2, overflow = TextOverflow.Ellipsis)
        val album = state.tags.album?.takeIf { it.isNotBlank() }
        val format = state.current?.format?.takeIf { it.length in 2..5 }
        MusicBadge(album ?: format ?: stringResource("music_local"))
    }
}

@Composable
internal fun MusicBadge(label: String, compact: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    Surface(if (compact) Modifier else Modifier.padding(top = AppSpacing.tiny),
        color = if (compact) colors.surfaceVariant else colors.secondaryContainer,
        shape = if (compact) MaterialTheme.shapes.extraSmall else MaterialTheme.shapes.small) {
        val style = if (compact) MaterialTheme.typography.labelSmall else MaterialTheme.typography.labelLarge
        Text(label, if (compact) Modifier.padding(horizontal = AppSpacing.tiny)
            else Modifier.padding(horizontal = AppSpacing.medium, vertical = AppSpacing.tiny),
            style = style.withTabularFigures(), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun ClassicFooter(state: MusicUiState, actions: MusicActions, openQueue: () -> Unit, wide: Boolean) {
    val colors = MaterialTheme.colorScheme
    val next = state.nextIndex?.let { state.queue[it] }
    val muted = state.volume == 0f
    Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large).background(colors.surfaceContainer)
        .padding(horizontal = AppSpacing.small, vertical = AppSpacing.tiny),
        verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).heightIn(min = Tokens.minimumControl).clickable(onClick = openQueue),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppSpacing.small)) {
            Icon(Icons.AutoMirrored.Filled.QueueMusic, stringResource("music_queue"), Modifier.padding(start = AppSpacing.small))
            Column(Modifier.weight(1f)) {
                Text(stringResource(if (next == null) "music_queue" else "music_next"),
                    style = MaterialTheme.typography.labelSmall, color = colors.primary)
                Text(next?.name ?: state.title, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodyMedium)
            }
        }
        IconButton({ actions.volume(if (muted) state.audibleVolume else 0f) }) {
            Icon(if (muted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                stringResource(if (muted) "music_unmute" else "music_mute"))
        }
        PlayerSlider(
            state.volume, stringResource("music_volume"), actions.volume,
            Modifier.width(if (wide) Tokens.footerWidth else Tokens.albumThumb)
        )
        if (wide) {
            Text("${(state.volume * 100).toInt()}%", Modifier.width(Tokens.minimumControl).padding(start = AppSpacing.small),
                style = MaterialTheme.typography.labelSmall.withTabularFigures())
            Icon(Icons.Default.Devices, stringResource("music_output"), Modifier.padding(horizontal = AppSpacing.small),
                tint = colors.onSurfaceVariant)
        }
    }
}
