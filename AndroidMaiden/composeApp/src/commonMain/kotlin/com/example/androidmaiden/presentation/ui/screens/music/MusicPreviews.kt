package com.example.androidmaiden.presentation.ui.screens.music

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.androidmaiden.domain.model.AppThemeType
import com.example.androidmaiden.domain.model.ThemeMode
import com.example.androidmaiden.domain.model.MusicPanelPreferences
import com.example.androidmaiden.presentation.ui.screens.music.components.MusicCover
import com.example.androidmaiden.presentation.ui.screens.music.components.MusicTransport
import com.example.androidmaiden.presentation.ui.screens.music.components.PlayerControls
import com.example.androidmaiden.presentation.ui.screens.music.components.PlayerSlider
import com.example.androidmaiden.presentation.ui.screens.music.components.PlayerTimeline
import com.example.androidmaiden.presentation.ui.screens.music.components.RecordJacket
import com.example.androidmaiden.presentation.ui.screens.music.components.SignalMeter
import com.example.androidmaiden.presentation.ui.screens.music.components.Turntable
import com.example.androidmaiden.presentation.ui.screens.music.library.AlbumCollection
import com.example.androidmaiden.presentation.ui.screens.music.library.AlbumCommand
import com.example.androidmaiden.presentation.ui.screens.music.library.AlbumReader
import com.example.androidmaiden.presentation.ui.screens.music.library.LibraryLocation
import com.example.androidmaiden.presentation.ui.screens.music.library.LocalMusicCatalog
import com.example.androidmaiden.presentation.ui.screens.music.library.LocalPanelTier
import com.example.androidmaiden.presentation.ui.screens.music.library.MusicBrowser
import com.example.androidmaiden.presentation.ui.screens.music.library.MusicCatalog
import com.example.androidmaiden.presentation.ui.screens.music.library.MusicCollection
import com.example.androidmaiden.presentation.ui.screens.music.library.MusicLibraryPanel
import com.example.androidmaiden.presentation.ui.screens.music.library.MusicLibraryViewMode
import com.example.androidmaiden.presentation.ui.screens.music.library.MusicOrder
import com.example.androidmaiden.presentation.ui.screens.music.library.MusicPanelFrame
import com.example.androidmaiden.presentation.ui.screens.music.library.MusicQueue
import com.example.androidmaiden.presentation.ui.screens.music.library.MusicTrackRow
import com.example.androidmaiden.presentation.ui.screens.music.library.PanelTier
import com.example.androidmaiden.presentation.ui.screens.music.library.groupTracks
import com.example.androidmaiden.presentation.ui.screens.music.lyrics.LyricReader
import com.example.androidmaiden.presentation.ui.screens.music.player.AlbumTile
import com.example.androidmaiden.presentation.ui.screens.music.player.ClassicPlayer
import com.example.androidmaiden.presentation.ui.screens.music.player.MusicBadge
import com.example.androidmaiden.presentation.ui.screens.music.player.MusicTags
import com.example.androidmaiden.presentation.ui.screens.music.player.VinylPlayer
import com.example.androidmaiden.presentation.ui.theme.AppTheme
import com.example.androidmaiden.presentation.ui.theme.core.AppSpacing
import org.jetbrains.compose.ui.tooling.preview.Preview

@Composable
internal fun MusicPreviewSurface(content: @Composable () -> Unit) {
    AppTheme(
        themeType = AppThemeType.DEFAULT,
        themeMode = ThemeMode.LIGHT,
        useDynamicColor = false
    ) {
        Surface(Modifier.fillMaxSize(), content = content)
    }
}

@Composable
private fun MusicPreviewCatalog(content: @Composable () -> Unit) {
    val catalog = remember {
        MusicCatalog(AlbumReader { track ->
            MusicTags(
                title = track.name.substringBeforeLast('.'),
                artist = "Nora Vale",
                album = "Acoustic Sessions"
            )
        })
    }
    CompositionLocalProvider(LocalMusicCatalog provides catalog, content = content)
}

@Preview(name = "Classic Player", widthDp = 420, heightDp = 800, showBackground = true)
@Composable
internal fun ClassicPlayerPreview() {
    MusicPreviewSurface {
        ClassicPlayer(
            MusicPreviewFixtures.playerState,
            null,
            MusicPreviewFixtures.actions,
            openQueue = {})
    }
}

@Preview(name = "Cover Player", widthDp = 390, heightDp = 800, showBackground = true)
@Composable
internal fun MusicCoverPreview() {
    MusicPreviewSurface {
        MusicCover(
            MusicPreviewFixtures.pausedPlayerState,
            null,
            MusicPreviewFixtures.actions,
            openQueue = {})
    }
}

@Preview(name = "Record Jacket", widthDp = 360, heightDp = 560, showBackground = true)
@Composable
internal fun RecordJacketPreview() {
    MusicPreviewSurface {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            RecordJacket(
                state = MusicPreviewFixtures.pausedPlayerState,
                cover = null,
                width = 260.dp,
                actions = MusicPreviewFixtures.actions,
                openQueue = {}
            )
        }
    }
}

@Preview(name = "Turntable", widthDp = 420, heightDp = 320, showBackground = true)
@Composable
internal fun TurntablePreview() {
    MusicPreviewSurface {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Turntable(
                MusicPreviewFixtures.pausedPlayerState,
                null,
                MusicPreviewFixtures.actions,
                width = 340.dp
            )
        }
    }
}

@Preview(name = "Vinyl Player", widthDp = 420, heightDp = 820, showBackground = true)
@Composable
internal fun VinylPlayerPreview() {
    MusicPreviewSurface {
        VinylPlayer(MusicPreviewFixtures.pausedPlayerState, null, MusicPreviewFixtures.actions)
    }
}

@Preview(name = "Music Queue", widthDp = 380, heightDp = 760, showBackground = true)
@Composable
internal fun MusicQueuePreview() {
    MusicPreviewSurface {
        MusicQueue(
            MusicPreviewFixtures.playerState,
            MusicPreviewFixtures.actions,
            browse = {},
            selected = {})
    }
}

@Preview(name = "Empty Music Queue", widthDp = 380, heightDp = 560, showBackground = true)
@Composable
internal fun EmptyMusicQueuePreview() {
    MusicPreviewSurface {
        MusicQueue(MusicUiState(), MusicPreviewFixtures.actions, browse = {}, selected = {})
    }
}

@Preview(name = "Music Browser", widthDp = 380, heightDp = 760, showBackground = true)
@Composable
internal fun MusicBrowserPreview() {
    MusicPreviewSurface {
        CompositionLocalProvider(LocalPanelTier provides PanelTier.Half) {
            MusicBrowser(
                source = MusicPreviewFixtures.libraryState,
                location = LibraryLocation.Tracks(MusicPreviewFixtures.libraryFolder.id),
                session = MusicPreviewFixtures.playerState,
                sources = {},
                refresh = {},
                cancel = {},
                send = { _, _ -> },
                play = {}
            )
        }
    }
}

@Preview(name = "Album Collection", widthDp = 380, heightDp = 720, showBackground = true)
@Composable
internal fun AlbumCollectionPreview() {
    MusicPreviewSurface {
        MusicPreviewCatalog {
            AlbumCollection(
                tracks = MusicPreviewFixtures.tracks,
                current = MusicPreviewFixtures.playerState.current?.identity,
                mode = MusicLibraryViewMode.GRID,
                expanded = emptyList(),
                change = {},
                jump = null,
                jumped = {},
                selectMode = {},
                command = AlbumCommand.PlayAll {},
                row = {}
            )
        }
    }
}

@Preview(name = "Grouped Music Collection", widthDp = 380, heightDp = 720, showBackground = true)
@Composable
internal fun MusicCollectionPreview() {
    val state = MusicPreviewFixtures.playerState
    val listing = remember { groupTracks(state.queue, MusicOrder.Name, descending = false) }
    MusicPreviewSurface {
        MusicCollection(
            mode = MusicLibraryViewMode.GROUPED,
            listing = listing,
            session = state,
            jump = null,
            jumped = {},
            selectMode = {},
            command = AlbumCommand.PlayAll {},
            row = { track, index ->
                MusicTrackRow(track, index, state, failed = false, play = {}, trailing = {})
            }
        )
    }
}

@Preview(name = "Music Tuner", widthDp = 560, heightDp = 180, showBackground = true)
@Composable
internal fun MusicTunerPreview() {
    MusicPreviewSurface {
        Box(Modifier.fillMaxSize().padding(AppSpacing.medium), contentAlignment = Alignment.Center) {
            MusicTuner(MusicLayout.Vinyl, choose = {})
        }
    }
}

@Preview(name = "Music Panel", widthDp = 720, heightDp = 820, showBackground = true)
@Composable
internal fun MusicPanelFramePreview() {
    MusicPreviewSurface {
        MusicPanelFrame(
            open = true,
            prefs = MusicPanelPreferences(),
            resize = { _, _ -> },
            dismiss = {},
            player = {
                ClassicPlayer(
                    MusicPreviewFixtures.playerState,
                    null,
                    MusicPreviewFixtures.actions,
                    openQueue = {})
            },
            content = {
                MusicLibraryPanel(
                    state = MusicPreviewFixtures.libraryState,
                    hasQueue = true,
                    selection = MusicSelection.Idle,
                    files = {},
                    pick = {},
                    setAction = {},
                    use = {},
                    remove = {},
                    refresh = {},
                    cancel = {}
                )
            }
        )
    }
}

@Preview(name = "Synchronized Lyrics", widthDp = 380, heightDp = 560, showBackground = true)
@Composable
internal fun LyricReaderPreview() {
    MusicPreviewSurface {
        LyricReader(
            lyrics = MusicPreviewFixtures.playerState.tags.parsedLyrics,
            position = MusicPreviewFixtures.playerState.positionMs,
            seek = {},
            duration = MusicPreviewFixtures.playerState.durationMs
        )
    }
}

@Preview(name = "Player Controls", widthDp = 380, heightDp = 380, showBackground = true)
@Composable
internal fun PlayerControlsPreview() {
    MusicPreviewSurface {
        Column(
            Modifier.fillMaxSize().padding(AppSpacing.large),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.medium, Alignment.CenterVertically)
        ) {
            PlayerTimeline(
                MusicPreviewFixtures.playerState,
                MusicPreviewFixtures.actions,
                remaining = false
            )
            PlayerControls(
                MusicPreviewFixtures.playerState,
                MusicPreviewFixtures.actions,
                vinyl = false
            )
            PlayerControls(
                MusicPreviewFixtures.pausedPlayerState,
                MusicPreviewFixtures.actions,
                vinyl = true
            )
        }
    }
}

@Preview(name = "Music Controls and Rows", widthDp = 380, heightDp = 520, showBackground = true)
@Composable
internal fun MusicComponentsPreview() {
    val state = MusicPreviewFixtures.playerState
    MusicPreviewSurface {
        Column(
            Modifier.fillMaxSize().padding(AppSpacing.medium),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.medium, Alignment.CenterVertically)
        ) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(AppSpacing.medium)
            ) {
                AlbumTile(null, 72.dp, AppSpacing.small)
                Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.tiny)) {
                    MusicBadge("Acoustic Sessions")
                    MusicBadge("FLAC", compact = true)
                }
            }
            MusicTransport(state, MusicPreviewFixtures.actions)
            PlayerSlider(value = state.volume, label = "Preview volume", change = {})
            SignalMeter(state, Modifier.fillMaxWidth().height(28.dp))
            MusicTrackRow(
                track = state.current!!,
                index = state.index,
                state = state,
                failed = false,
                play = {},
                trailing = {}
            )
        }
    }
}

@Preview(name = "Retry Playback", widthDp = 380, heightDp = 240, showBackground = true)
@Composable
internal fun FailedMusicTransportPreview() {
    MusicPreviewSurface {
        MusicTransport(MusicPreviewFixtures.failedPlayerState, MusicPreviewFixtures.actions)
    }
}

@Preview(name = "Music Screen", widthDp = 900, heightDp = 900, showBackground = true)
@Composable
internal fun MusicContentPreview() {
    MusicPreviewSurface {
        MusicContent(
            state = MusicPreviewFixtures.playerState,
            actions = MusicPreviewFixtures.actions,
            onBack = {},
            cover = null,
            initialLayout = MusicLayout.Classic
        )
    }
}
