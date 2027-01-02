package com.example.androidmaiden.presentation.ui.screens.music

import androidx.compose.foundation.layout.*
import com.example.androidmaiden.domain.model.MusicPanelPreferences
import com.example.androidmaiden.domain.model.MusicPanelLayoutMode
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import com.example.androidmaiden.presentation.ui.adaptive.WindowSizeCategory
import com.example.androidmaiden.presentation.ui.adaptive.WindowSizeClass
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import coil3.compose.AsyncImagePainter
import coil3.compose.LocalPlatformContext
import coil3.compose.rememberAsyncImagePainter
import coil3.request.ImageRequest
import com.example.androidmaiden.platform.stringResource
import com.example.androidmaiden.presentation.privacy.LocalPrivacy
import com.example.androidmaiden.presentation.privacy.ProtectionHint
import com.example.androidmaiden.presentation.ui.features.fileSys.preview.AudioPreviewPanel
import com.example.androidmaiden.presentation.ui.screens.fileSystem.*
import com.example.androidmaiden.presentation.ui.screens.music.lyrics.LyricLibraryButton
import com.example.androidmaiden.presentation.ui.screens.music.components.MusicCover
import com.example.androidmaiden.presentation.ui.screens.music.components.MusicTransport
import com.example.androidmaiden.presentation.ui.screens.music.library.LibraryLocation
import com.example.androidmaiden.presentation.ui.screens.music.library.LocalMusicCatalog
import com.example.androidmaiden.presentation.ui.screens.music.library.LocalPanelTier
import com.example.androidmaiden.presentation.ui.screens.music.library.MusicBrowser
import com.example.androidmaiden.presentation.ui.screens.music.library.MusicCatalog
import com.example.androidmaiden.presentation.ui.screens.music.library.MusicLibraryPanel
import com.example.androidmaiden.presentation.ui.screens.music.library.MusicPanelFrame
import com.example.androidmaiden.presentation.ui.screens.music.library.MusicQueue
import com.example.androidmaiden.presentation.ui.screens.music.library.QueueAction
import com.example.androidmaiden.presentation.ui.screens.music.library.panelTier
import com.example.androidmaiden.presentation.ui.screens.music.library.rememberAlbumReader
import com.example.androidmaiden.presentation.ui.screens.music.library.rememberMusicFolderPicker
import com.example.androidmaiden.presentation.ui.screens.music.player.ClassicPlayer
import com.example.androidmaiden.presentation.ui.screens.music.player.MusicTrack
import com.example.androidmaiden.presentation.ui.screens.music.player.VinylPlayer
import com.example.androidmaiden.presentation.ui.screens.music.player.rememberMusicPicker
import com.example.androidmaiden.presentation.ui.screens.pages.BasePage
import com.example.androidmaiden.presentation.ui.theme.DefaultTheme.DarkDefaultColorScheme
import com.example.androidmaiden.presentation.ui.theme.core.AppSpacing
import com.example.androidmaiden.presentation.ui.theme.core.MusicTokens
import com.example.androidmaiden.presentation.ui.theme.core.VinylPalette
import com.example.androidmaiden.presentation.ui.theme.core.withTabularFigures
import kotlinx.coroutines.delay
import org.koin.compose.koinInject

internal class MusicActions(
    val pick: () -> Unit,
    val select: (Int) -> Unit,
    val toggle: () -> Unit,
    val seek: (Long) -> Unit,
    val interrupt: () -> Unit,
    val shuffle: () -> Unit = {},
    val repeat: () -> Unit = {},
    val volume: (Float) -> Unit = {},
    val lift: () -> Unit = {},
    val chooseLayout: ((MusicLayout) -> Unit)? = null,
    val move: (String, Int) -> Unit = { _, _ -> },
    val remove: (String) -> Unit = {},
    val clear: () -> Unit = {},
    val playGroup: (List<MusicTrack>) -> Unit = {}
)

@Composable
internal fun MusicAnnouncerScreen(onBack: () -> Unit, viewModel: MusicViewModel = koinInject()) {
    val state by viewModel.uiState.collectAsState()
    val options by viewModel.options.collectAsState()
    if (LocalPrivacy.current.active) {
        MusicPage(onBack) { ProtectionHint() }
        return
    }
    val library = requireNotNull(viewModel.library)
    val picker = rememberMusicPicker { result ->
        viewModel.picked(result, library.state.value.action)
        library.action(QueueAction.Add)
    }
    val folders = rememberMusicFolderPicker(library::picked)
    LaunchedEffect(library, options.enabled) {
        if (options.enabled) library.refresh()
    }
    LaunchedEffect(state.selection) {
        if (state.selection == MusicSelection.Cancelled) {
            delay(3_000)
            viewModel.clearSelectionNotice()
        }
    }
    val actions = MusicActions({ viewModel.pick(picker) }, viewModel::select, viewModel::toggle,
        viewModel::seek, viewModel::interrupt, viewModel::shuffle, viewModel::cycleRepeat,
        viewModel::setVolume, viewModel::liftStylus, viewModel::chooseLayout,
        viewModel::moveTrack, viewModel::removeTrack, viewModel::clearQueue, viewModel::playGroup)
    val error by viewModel.error.collectAsState()
    val listing by library.state.collectAsState()
    MusicContent(state, actions, onBack, initialLayout = options.layout, error = error,
        panelPrefs = options.panel, resize = viewModel::setPanelWidth, leaveLibrary = library::leave, backToSources = if (listing.location is LibraryLocation.Tracks)
            ({ library.browse(LibraryLocation.Sources) }) else null) { played ->
        when (val location = listing.location) {
            LibraryLocation.Sources -> MusicLibraryPanel(
                listing, state.current != null, state.selection, actions.pick,
                { library.pick(folders, it) }, library::action, library::use, library::remove,
                library::refresh, library::cancel
            ) { folder ->
                library.browse(LibraryLocation.Tracks(folder?.directory?.id))
            }
            is LibraryLocation.Tracks -> MusicBrowser(
                listing,
                location,
                state,
                { library.browse(LibraryLocation.Sources) },
                library::refresh,
                library::cancel,
                library::send,
                addFolder = { library.pick(folders) },
                files = actions.pick,
                selection = state.selection
            ) {
                viewModel.playNow(it)
                played()
            }
        }
    }
}

@Composable
internal fun rememberMusicCover(bytes: ByteArray?): Painter? {
    if (bytes == null) return null
    val context = LocalPlatformContext.current
    return key(bytes) {
        val request = remember(context) {
            ImageRequest.Builder(context).data(bytes).size(960).build()
        }
        val image by rememberAsyncImagePainter(request).state.collectAsState()
        (image as? AsyncImagePainter.State.Success)?.painter
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MusicPage(
    onBack: () -> Unit,
    tuning: (@Composable () -> Unit)? = null,
    buttons: @Composable RowScope.() -> Unit = {},
    content: @Composable ColumnScope.() -> Unit
) {
    val title = stringResource("music_title")
    BasePage(title = title, header = {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
            val wide = maxWidth >= MusicTokens.tunerBreakpoint * scale
            val centerTuner = maxWidth >= (MusicTokens.tunerWidth + MusicTokens.headerActions * 1.5f) * scale
            val tunerWidth = minOf(MusicTokens.tunerWidth,
                if (wide) maxWidth - MusicTokens.headerActions * scale else maxWidth)
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Row(Modifier.fillMaxWidth().padding(AppSpacing.tiny), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource("music_back")) }
                    Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (wide && tuning != null) Box(Modifier.width(tunerWidth)) { tuning() }
                    if (centerTuner && tuning != null) Spacer(Modifier.weight(1f))
                    buttons()
                }
                if (!wide && tuning != null) Box(Modifier.width(tunerWidth)) { tuning() }
            }
        }
    }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding),
            horizontalAlignment = Alignment.CenterHorizontally, content = content)
    }
}

internal enum class MusicSurface { Player, Queue, Library }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MusicContent(
    state: MusicUiState,
    actions: MusicActions,
    onBack: () -> Unit,
    cover: Painter? = rememberMusicCover(state.tags.artwork),
    initialLayout: MusicLayout = MusicLayout.Preview,
    error: String? = null,
    leaveLibrary: () -> Unit = {},
    backToSources: (() -> Unit)? = null,
    panelPrefs: MusicPanelPreferences = MusicPanelPreferences(),
    resize: (MusicPanelLayoutMode, Float) -> Unit = { _, _ -> },
    library: @Composable (() -> Unit) -> Unit = {}
) {
    var localLayout by rememberSaveable { mutableStateOf(initialLayout) }
    val layout = if (actions.chooseLayout != null) initialLayout else localLayout
    val choose = actions.chooseLayout ?: { next: MusicLayout -> localLayout = next }
    var surface by rememberSaveable { mutableStateOf(MusicSurface.Player) }
    val empty = state.current == null
    val active = if (empty && surface == MusicSurface.Player) MusicSurface.Library else surface
    fun change(next: MusicSurface) {
        if (active == MusicSurface.Library && next != active) leaveLibrary()
        surface = if (empty && next == MusicSurface.Library) MusicSurface.Player else next
    }
    val close = { change(MusicSurface.Player) }
    val back: () -> Unit = when {
        active == MusicSurface.Library && backToSources != null -> backToSources
        !empty && active != MusicSurface.Player -> close
        else -> ({ leaveLibrary(); onBack() })
    }
    FileBackHandler(true, back)
    val holder = rememberSaveableStateHolder()
    val reader = rememberAlbumReader()
    val catalog = remember { MusicCatalog(reader) }
    val scheme = when (layout) {
        MusicLayout.Cover -> DarkDefaultColorScheme
        MusicLayout.Vinyl -> VinylPalette.scheme
        else -> MaterialTheme.colorScheme
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val expanded = WindowSizeClass.calculate(maxWidth, maxHeight).widthCategory == WindowSizeCategory.Expanded
        val open = active != MusicSurface.Player
        val queue = { change(MusicSurface.Queue) }
        val browse = { change(MusicSurface.Library) }
        val selected = { if (!expanded || empty) close() }
        val panel: @Composable () -> Unit = {
            CompositionLocalProvider(LocalMusicCatalog provides catalog) {
                Surface(Modifier.fillMaxSize()) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Row(verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = AppSpacing.medium),
                            horizontalArrangement = Arrangement.spacedBy(AppSpacing.small)) {
                            FilterChip(active == MusicSurface.Queue, queue,
                                label = { Text(stringResource("music_queue")) }, modifier = Modifier.weight(1f))
                            FilterChip(active == MusicSurface.Library, browse,
                                label = { Text(stringResource("music_library")) }, modifier = Modifier.weight(1f))
                            if (!empty) IconButton(close) { Icon(Icons.Default.Close, stringResource("catalog_close")) }
                        }
                        holder.SaveableStateProvider(active.name) {
                            when (active) {
                                MusicSurface.Queue -> MusicQueue(
                                    state,
                                    actions,
                                    browse,
                                    selected
                                )
                                MusicSurface.Library -> library(selected)
                                MusicSurface.Player -> Unit
                            }
                        }
                    }
                }
            }
        }
        if (empty) {
            MusicPage(back) {
                CompositionLocalProvider(
                    LocalPanelTier provides panelTier(
                        this@BoxWithConstraints.maxWidth
                    )
                ) { panel() }
            }
            return@BoxWithConstraints
        }
        MusicPanelFrame(
            open,
            panelPrefs,
            resize,
            close,
            player = {
                MaterialTheme(colorScheme = scheme) {
                    MusicPage(
                        back,
                        tuning = {
                            MusicTuner(
                                layout,
                                choose
                            )
                        },
                        buttons = {
                            LocalMusic.current?.let { session ->
                                state.current?.let {
                                    LyricLibraryButton(
                                        it,
                                        session
                                    )
                                }
                            }
                            TextButton(queue) {
                                Icon(
                                    Icons.AutoMirrored.Filled.QueueMusic,
                                    stringResource("music_queue")
                                )
                                Spacer(Modifier.width(AppSpacing.tiny))
                                Text(
                                    "${state.index + 1}/${state.queue.size}",
                                    style = MaterialTheme.typography.labelLarge.withTabularFigures()
                                )
                            }
                            IconButton(browse) {
                                Icon(
                                    Icons.Default.FolderOpen,
                                    stringResource("music_library")
                                )
                            }
                        }) {
                        if (error != null) Text(
                            stringResource(error),
                            color = MaterialTheme.colorScheme.error
                        )
                        Crossfade(
                            layout,
                            animationSpec = tween(MusicTokens.viewFadeMs),
                            label = "Player layout"
                        ) { view ->
                            when (view) {
                                MusicLayout.Cover -> MusicCover(
                                    state,
                                    cover,
                                    actions,
                                    queue
                                )

                                MusicLayout.Classic -> ClassicPlayer(
                                    state,
                                    cover,
                                    actions,
                                    queue
                                )

                                MusicLayout.Vinyl -> VinylPlayer(
                                    state,
                                    cover,
                                    actions
                                )

                                MusicLayout.Preview -> MusicPreview(
                                    state,
                                    cover,
                                    actions
                                )
                            }
                        }
                    }
                }
            },
            content = panel
        )
    }
}

@Composable
private fun MusicPreview(state: MusicUiState, cover: Painter?, actions: MusicActions) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
        val coverSize = (maxHeight - MusicTokens.previewControls * scale)
            .coerceIn(MusicTokens.previewIcon, MusicTokens.previewCover)
        Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), contentAlignment = Alignment.Center) {
            val subtitle = listOfNotNull(state.tags.artist, state.tags.album).filter { it.isNotBlank() }.joinToString(" · ")
            AudioPreviewPanel(state.title, subtitle.ifBlank { stringResource("music_local") }, cover, coverSize) {
                MusicTransport(
                    state,
                    actions
                )
            }
        }
    }
}
