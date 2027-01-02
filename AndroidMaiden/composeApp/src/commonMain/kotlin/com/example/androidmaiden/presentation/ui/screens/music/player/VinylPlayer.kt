package com.example.androidmaiden.presentation.ui.screens.music.player

import androidx.compose.animation.core.Animatable
import com.example.androidmaiden.platform.limitVoiceMotion
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import com.example.androidmaiden.platform.stringResource
import com.example.androidmaiden.presentation.ui.screens.music.MusicActions
import com.example.androidmaiden.presentation.ui.screens.music.MusicUiState
import com.example.androidmaiden.presentation.ui.screens.music.components.PlayerControls
import com.example.androidmaiden.presentation.ui.screens.music.components.PlayerTimeline
import com.example.androidmaiden.presentation.ui.screens.music.components.SignalMeter
import com.example.androidmaiden.presentation.ui.screens.music.components.Turntable
import com.example.androidmaiden.presentation.ui.screens.music.lyrics.highlighted
import com.example.androidmaiden.presentation.ui.theme.core.AppSpacing
import com.example.androidmaiden.presentation.ui.theme.core.MusicTokens as Tokens
import com.example.androidmaiden.presentation.ui.theme.core.VinylPalette as Paint
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
internal fun VinylPlayer(state: MusicUiState, cover: Painter?, actions: MusicActions) {
    BoxWithConstraints(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Paint.panel, Paint.base))),
        contentAlignment = Alignment.Center) {
        val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
        val wide = maxWidth >= Tokens.coverBreakpoint * scale
        val inset = if (wide) AppSpacing.section else AppSpacing.medium
        val width = minOf(maxWidth - inset * 2, Tokens.vinylWidth)
        val scroll = rememberScrollState()
        if (wide) {
            val gap = if (width > Tokens.classicWidth) Tokens.spreadGap else AppSpacing.section
            val deck = minOf((width - gap) * .54f, Tokens.deckWidth,
                ((maxHeight - inset * 2) * Tokens.deckRatio).coerceAtLeast(Tokens.classicCover))
            val panel = minOf(width - gap - deck, deck)
            val lyricHeight = (deck / Tokens.deckRatio - Tokens.albumThumb * 3)
                .coerceIn(Tokens.lyricCompact * scale, Tokens.lyricPanel * scale)
            Row(Modifier.verticalScroll(scroll).padding(vertical = inset),
                horizontalArrangement = Arrangement.spacedBy(gap), verticalAlignment = Alignment.CenterVertically) {
                Turntable(state, cover, actions, deck)
                Column(Modifier.width(panel), verticalArrangement = Arrangement.spacedBy(AppSpacing.medium)) {
                    VinylNotes(state, cover, actions, panel, lyricHeight)
                    VinylTransport(state, actions)
                }
            }
        } else {
            val lyricHeight = (maxHeight - Tokens.vinylControls - Tokens.deckMinimum / Tokens.deckRatio)
                .coerceIn(Tokens.lyricFocus * scale, Tokens.lyricCompact * scale)
            val deck = minOf(width, Tokens.classicCover,
                ((maxHeight - Tokens.vinylControls - lyricHeight) * Tokens.deckRatio).coerceAtLeast(Tokens.deckMinimum))
            val panel = minOf(width, Tokens.previewWidth)
            Column(Modifier.width(panel).padding(vertical = inset),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(AppSpacing.medium)) {
                Column(Modifier.weight(1f, fill = false).verticalScroll(scroll),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(AppSpacing.medium)) {
                    Turntable(state, cover, actions, deck)
                    VinylNotes(state, cover, actions, panel, lyricHeight)
                }
                VinylTransport(state, actions)
            }
        }
    }
}

@Composable
private fun VinylNotes(state: MusicUiState, cover: Painter?, actions: MusicActions, width: Dp, lyricHeight: Dp) {
    val type = MaterialTheme.typography
    val large = width > Tokens.classicCover
    val thumb = if (large) Tokens.albumThumb else Tokens.primaryControl
    Column(Modifier.width(width), verticalArrangement = Arrangement.spacedBy(AppSpacing.medium),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.large)) {
            AlbumTile(cover, thumb, AppSpacing.small)
            Column(Modifier.weight(1f)) {
                Text(state.title, style = if (large) type.headlineSmall else type.titleMedium,
                    fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(state.tags.artist?.takeIf(String::isNotBlank) ?: stringResource("music_artist"),
                    style = type.bodyMedium, color = Paint.gold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(state.tags.album?.takeIf(String::isNotBlank) ?: stringResource("music_no_album"),
                    style = type.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            if (state.tags.parsedLyrics.estimatesPosition(state.durationMs)) {
                Text(stringResource("music_lyrics_estimated"), style = type.labelMedium, color = Paint.paper)
            }
            VinylLyrics(state, actions.seek, lyricHeight)
        }
    }
}

@Composable
private fun VinylTransport(state: MusicUiState, actions: MusicActions) {
    Surface(shape = MaterialTheme.shapes.large, color = Paint.panel) {
        Column(Modifier.padding(horizontal = AppSpacing.medium).padding(bottom = AppSpacing.medium),
            horizontalAlignment = Alignment.CenterHorizontally) {
            PlayerTimeline(state, actions, remaining = true)
            PlayerControls(state, actions, vinyl = true)
        }
    }
}

/** Keep only the active cue and its immediate neighbours on screen, even on long tracks. */
@Composable
private fun VinylLyrics(state: MusicUiState, seek: (Long) -> Unit, height: Dp) {
    val tags = state.tags
    val lyrics = tags.parsedLyrics
    Box(Modifier.fillMaxWidth().height(height).clipToBounds(), contentAlignment = Alignment.Center) {
        if (lyrics.lines.isEmpty()) {
            Column(horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(AppSpacing.small)) {
                SignalMeter(
                    state, Modifier.fillMaxWidth(.68f).height(Tokens.signal),
                    state.audio.position.toFloat() / state.audio.duration.coerceAtLeast(1)
                )
                Text(stringResource("music_lyrics_missing"), style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            return@Box
        }
        val timing = lyrics.cursorAt(state.positionMs, state.durationMs)
        val index = timing.index
        val target = index.coerceAtLeast(0).toFloat()
        val slide = remember(lyrics) { Animatable(target) }
        val reduced = limitVoiceMotion()
        LaunchedEffect(target, reduced, slide) {
            if (reduced || abs(target - slide.value) > 1f) slide.snapTo(target)
            else slide.animateTo(target, tween(Tokens.lyricSlideMs))
        }
        val cursor = slide.value
        val scale = LocalDensity.current.fontScale
        val row = Tokens.lyricRow * scale
        val center = cursor.roundToInt()
        for (i in center - 3..center + 3) {
            val cue = lyrics.lines.getOrNull(i) ?: continue
            val delta = i - cursor
            val emphasis = i == index
            val focusHeight = if (height >= Tokens.lyricPanel * scale) Tokens.lyricFocus * scale else Tokens.albumThumb * scale
            val offset = row * delta + (focusHeight - row) * .5f * delta.coerceIn(-1f, 1f)
            if (!emphasis && abs(offset.value) + row.value * .35f > height.value / 2) continue
            val opacity = if (emphasis) 1f else (.75f - abs(delta) * .17f).coerceIn(.15f, .64f)
            Column(Modifier.offset(y = offset).alpha(opacity)
                .clickable(enabled = cue.time >= 0, onClickLabel = stringResource("music_seek")) { seek(cue.time) }
                .padding(horizontal = AppSpacing.small, vertical = AppSpacing.tiny),
                horizontalAlignment = Alignment.CenterHorizontally) {
                val title = if (height >= Tokens.lyricPanel * scale) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium
                val end = if (emphasis) cue.sungEnd(timing, reduced) else 0
                Text(cue.highlighted(end, Paint.gold), style = if (emphasis) title else MaterialTheme.typography.bodyMedium,
                    color = Paint.paper, fontFamily = FontFamily.Serif,
                    fontWeight = if (emphasis) FontWeight.Bold else FontWeight.Normal,
                    textAlign = TextAlign.Center, maxLines = if (emphasis) 2 else 1, overflow = TextOverflow.Ellipsis)
                if (emphasis && cue.translation != null) {
                    Text(cue.translation, style = MaterialTheme.typography.bodyMedium, maxLines = 1,
                        overflow = TextOverflow.Ellipsis, color = Paint.paper, textAlign = TextAlign.Center)
                }
            }
        }
    }
}
