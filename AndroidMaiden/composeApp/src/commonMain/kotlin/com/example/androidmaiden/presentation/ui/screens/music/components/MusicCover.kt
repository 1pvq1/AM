package com.example.androidmaiden.presentation.ui.screens.music.components

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import com.example.androidmaiden.platform.limitVoiceMotion
import com.example.androidmaiden.platform.stringResource
import com.example.androidmaiden.presentation.ui.screens.fileSystem.elapsed
import com.example.androidmaiden.presentation.ui.screens.music.MusicUiState
import com.example.androidmaiden.presentation.ui.screens.music.lyrics.highlighted
import com.example.androidmaiden.presentation.ui.screens.music.MusicActions
import com.example.androidmaiden.presentation.ui.theme.core.AppSpacing
import com.example.androidmaiden.presentation.ui.theme.core.MusicTokens as Tokens
import com.example.androidmaiden.presentation.ui.theme.core.withTabularFigures

@Composable
internal fun MusicCover(state: MusicUiState, cover: Painter?, actions: MusicActions, openQueue: () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize().background(Tokens.shadow), contentAlignment = Alignment.Center) {
        if (cover != null) {
            Image(cover, null, Modifier.fillMaxSize().blur(Tokens.blur), contentScale = ContentScale.Crop,
                colorFilter = remember { ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(.48f) }) })
        }
        val shade = Tokens.shadow
        Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(
            listOf(shade.copy(alpha = .77f), shade.copy(alpha = .66f), shade.copy(alpha = if (maxWidth < Tokens.coverBreakpoint) .7f else .5f))
        )))
        val scale = LocalDensity.current.fontScale
        val wide = maxWidth >= Tokens.coverBreakpoint * scale.coerceAtLeast(1f)
        val width = minOf(maxWidth, Tokens.spreadMaximum)
        val height = maxHeight
        val scroll = rememberScrollState()
        CompositionLocalProvider(LocalContentColor provides Tokens.ink) {
            if (wide) {
                val margin = width * .08f
                val gap = minOf(Tokens.spreadGap, width * .05f)
                val jacket = minOf((width - margin * 2 - gap) * .48f, (height - AppSpacing.section) * Tokens.coverRatio)
                    .coerceIn(Tokens.coverMinimum, Tokens.coverMaximum)
                val panel = minOf(width - margin * 2 - jacket - gap, jacket * 1.2f)
                Row(Modifier.verticalScroll(scroll).padding(vertical = AppSpacing.medium),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(gap)) {
                    CoverNotes(state, panel, jacket / Tokens.coverRatio, compact = false)
                    RecordJacket(state, cover, jacket, actions, openQueue)
                }
            } else {
                val panel = width - AppSpacing.large * 2
                val jacket = minOf(panel, Tokens.compactCover, (height * .39f).coerceAtLeast(Tokens.coverMinimum))
                Column(Modifier.verticalScroll(scroll).padding(vertical = AppSpacing.medium),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(AppSpacing.large)) {
                    RecordJacket(state, cover, jacket, actions, openQueue)
                    CoverNotes(state, panel.coerceAtMost(Tokens.previewWidth), jacket, compact = true)
                }
            }
        }
    }
}

@Composable
private fun CoverNotes(state: MusicUiState, width: Dp, height: Dp, compact: Boolean) {
    val tags = state.tags
    val source = tags.source?.takeIf { it.isNotBlank() }
    val album = tags.album?.takeIf { it.isNotBlank() }
    val audio = state.audio
    val type = MaterialTheme.typography
    val lyrics = tags.parsedLyrics
    val cursor = lyrics.cursorAt(audio.position, audio.duration)
    val line = lyrics.lines.getOrNull(cursor.index) ?: lyrics.lines.firstOrNull()?.takeUnless { lyrics.timed }
    val muted = Tokens.ink.copy(alpha = .88f)
    val titleScale = (width / Tokens.coverMaximum * 1.12f).coerceIn(.55f, 1f) *
        if (state.title.length > 16) .85f else 1f
    val titleStyle = type.displayLarge.copy(
        fontFamily = FontFamily.Serif, fontStyle = FontStyle.Italic, fontWeight = FontWeight.Medium,
        fontSize = Tokens.titleSize * titleScale, lineHeight = Tokens.titleSize * titleScale * 1.07f,
        letterSpacing = Tokens.titleTracking * titleScale
    )
    Column(Modifier.width(width).then(if (compact) Modifier else Modifier.heightIn(min = height)),
        verticalArrangement = Arrangement.SpaceBetween) {
        Column {
            if (!compact) {
                SignalMeter(state, Modifier.width(AppSpacing.medium).height(height * .28f))
                Spacer(Modifier.height(AppSpacing.small))
            }
            val duration = if (audio.duration > 0) elapsed(audio.duration).padStart(5, '0') else "–:––"
            Text("${elapsed(audio.position).padStart(5, '0')}  /  $duration",
                style = type.titleMedium.withTabularFigures().copy(fontFamily = FontFamily.Serif,
                    textDirection = TextDirection.Ltr))
            Text(state.title, style = if (compact) titleStyle.copy(fontSize = type.headlineLarge.fontSize,
                lineHeight = type.headlineLarge.lineHeight) else titleStyle,
                maxLines = 3, overflow = TextOverflow.Ellipsis)
            Text(source ?: album ?: stringResource("music_local"),
                style = type.bodyLarge.copy(fontFamily = FontFamily.Serif, fontStyle = FontStyle.Italic),
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(AppSpacing.small))
            Text(tags.artist?.takeIf { it.isNotBlank() } ?: stringResource("music_artist"),
                Modifier.background(Tokens.seal).padding(horizontal = AppSpacing.small, vertical = AppSpacing.tiny),
                style = type.titleLarge.copy(fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold),
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(AppSpacing.small))
            tags.composer?.takeIf { it.isNotBlank() }?.let { Credit("music_composer", it) }
            if (source != null || album == null) {
                Credit("music_album", album ?: stringResource("music_no_album"))
            }
        }
        Column(Modifier.padding(top = if (compact) AppSpacing.large else AppSpacing.section)) {
            if (lyrics.estimatesPosition(audio.duration)) {
                Text(stringResource("music_lyrics_estimated"), style = type.labelMedium, color = muted)
            }
            if (line != null) {
                val end = line.sungEnd(cursor, limitVoiceMotion())
                Text(line.highlighted(end, Tokens.lyricAccent), color = Tokens.ink,
                    style = type.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                line.translation?.let {
                    Text(it, Modifier.padding(top = AppSpacing.tiny), style = type.bodyMedium, color = muted,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            } else if (tags.lyrics.isNullOrBlank()) {
                Text(stringResource("music_lyrics_missing"), style = type.bodyMedium, color = muted)
            }
        }
    }
}

@Composable
private fun Credit(label: String, value: String) {
    Row(Modifier.padding(vertical = AppSpacing.hairline), horizontalArrangement = Arrangement.spacedBy(AppSpacing.small)) {
        Text(stringResource(label), Modifier.background(Tokens.ink).padding(horizontal = AppSpacing.tiny),
            style = MaterialTheme.typography.labelSmall, color = Tokens.shadow)
        Text(value, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall,
            color = Tokens.ink.copy(alpha = .85f), maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}
