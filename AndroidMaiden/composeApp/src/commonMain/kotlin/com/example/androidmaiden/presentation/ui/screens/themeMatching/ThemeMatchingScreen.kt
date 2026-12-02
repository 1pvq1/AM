package com.example.androidmaiden.presentation.ui.screens.themeMatching

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.androidmaiden.domain.model.AvatarArtStyle
import com.example.androidmaiden.presentation.ui.adaptive.LocalWindowSizeClass
import com.example.androidmaiden.presentation.ui.adaptive.WindowSizeCategory
import com.example.androidmaiden.domain.character.ActionId
import com.example.androidmaiden.domain.character.AnimationDirector
import com.example.androidmaiden.domain.themematching.model.CharacterStats
import com.example.androidmaiden.platform.stringResource
import com.example.androidmaiden.platform.GlbViewerButton
import com.example.androidmaiden.presentation.ui.features.character.labelId
import com.example.androidmaiden.presentation.ui.theme.AppTheme
import com.example.androidmaiden.presentation.ui.screens.themeMatching.components.ActionLibraryCard
import com.example.androidmaiden.presentation.ui.screens.themeMatching.components.AnimationGuideCard
import com.example.androidmaiden.presentation.ui.screens.themeMatching.components.LivePreviewCard
import com.example.androidmaiden.presentation.ui.screens.themeMatching.components.TableLayoutPreviewCard
import org.jetbrains.compose.ui.tooling.preview.Preview
import org.koin.compose.viewmodel.koinViewModel

private enum class ThemeMatchingViewMode(val labelId: String) {
    TWO_D("theme_view_2d"),
    TWO_AND_HALF_D("theme_view_25d"),
    THREE_D("theme_view_3d")
}

/**
 * The Stateful Entry Point for the Theme Matching Screen.
 * Cohesively coordinates vertical layout lists for compact phone views
 * and horizontal split grid views for larger tablet or desktop monitors.
 *
 * @param onBack Callback interface invoked to exit this screen.
 * @param viewModel ViewModel holding active states and actions, injected via Koin.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ThemeMatchingScreen(
    onBack: () -> Unit,
    viewModel: ThemeMatchingViewModel = koinViewModel()
) {
    val uiState by viewModel.uiState.collectAsState()

    ThemeMatchingContent(
        uiState = uiState,
        director = viewModel.animation,
        onBack = onBack,
        onToggleGuide = { viewModel.toggleGuide() },
        onArtStyleSelected = viewModel::selectArtStyle,
        onActionSelected = { viewModel.selectAction(it) },
        onPlayPauseToggle = { viewModel.togglePlayback() },
        onSpeedScaleChange = { viewModel.updateSpeedScale(it) },
        onTabSelected = { viewModel.selectTableTab(it) }
    )
}

/**
 * The Stateless Content for the Theme Matching Screen.
 * Useful for Previews and testing.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ThemeMatchingContent(
    uiState: ThemeMatchingUiState,
    onBack: () -> Unit,
    onToggleGuide: () -> Unit,
    onActionSelected: (ActionId) -> Unit,
    onPlayPauseToggle: () -> Unit,
    onSpeedScaleChange: (Float) -> Unit,
    onTabSelected: (Int) -> Unit,
    onArtStyleSelected: (AvatarArtStyle) -> Unit = {},
    director: AnimationDirector? = null
) {
    val windowSizeClass = LocalWindowSizeClass.current
    val isWideScreen = windowSizeClass.widthCategory != WindowSizeCategory.Compact
    var showing3D by remember { mutableStateOf(false) }
    var lastIllustration by remember {
        mutableStateOf(uiState.artStyle.takeIf { it.usesIllustrationRig } ?: AvatarArtStyle.DETAILED_25D)
    }
    LaunchedEffect(uiState.artStyle) {
        if (uiState.artStyle.usesIllustrationRig) lastIllustration = uiState.artStyle
    }
    val viewMode = when {
        showing3D -> ThemeMatchingViewMode.THREE_D
        uiState.artStyle.usesIllustrationRig -> ThemeMatchingViewMode.TWO_AND_HALF_D
        else -> ThemeMatchingViewMode.TWO_D
    }
    val viewPicker: @Composable () -> Unit = {
        PreviewModePicker(viewMode) { selected ->
            showing3D = selected == ThemeMatchingViewMode.THREE_D
            when (selected) {
                ThemeMatchingViewMode.TWO_D -> onArtStyleSelected(AvatarArtStyle.PIXEL_ART)
                ThemeMatchingViewMode.TWO_AND_HALF_D -> onArtStyleSelected(lastIllustration)
                ThemeMatchingViewMode.THREE_D -> Unit
            }
        }
    }
    val animationControls: @Composable () -> Unit = {
        if (!showing3D) {
            AnimationGuideCard(
                expanded = uiState.showGuide,
                onToggle = onToggleGuide,
                artStyle = uiState.artStyle
            )
        }
        ActionLibraryCard(
            activeAction = uiState.activeAction,
            actions = uiState.actions,
            onActionSelected = onActionSelected,
            isPlaying = uiState.isPlaying,
            onPlayPauseToggle = onPlayPauseToggle,
            speedScale = uiState.speedScale,
            onSpeedScaleChange = onSpeedScaleChange,
            title = stringResource(id = if (showing3D) "avatar_diagnostic_actions" else "avatar_action_library")
        )
        if (!showing3D) {
            TableLayoutPreviewCard(
                selectedTab = uiState.selectedTableTab,
                onTabSelected = onTabSelected,
                activeAction = uiState.activeAction,
                stats = uiState.stats,
                actions = uiState.actions,
                artStyle = uiState.artStyle
            )
        }
    }
    val previewState by rememberUpdatedState(uiState)
    val currentDirector by rememberUpdatedState(director)
    // Keep the current frame when resizing moves the preview to the other layout.
    val livePreview = remember {
        movableContentOf<Modifier> { modifier ->
            LivePreviewCard(
                modifier = modifier,
                director = currentDirector,
                activeLabel = previewState.actions.firstOrNull { it.id == previewState.activeAction }?.variant?.label ?: "Idle",
                artStyle = previewState.artStyle,
                isPlaying = previewState.isPlaying,
                showDiagnostics = showing3D
            )
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Theme Matching & Character Animation") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    titleContentColor = MaterialTheme.colorScheme.onPrimaryContainer
                )
            )
        }
    ) { paddingValues ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .background(MaterialTheme.colorScheme.background)
        ) {
            if (isWideScreen) {
                Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    viewPicker()
                    Row(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(24.dp)
                    ) {
                        Column(
                            modifier = Modifier.weight(1.2f).fillMaxHeight().verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            animationControls()
                            if (showing3D) ModelTools()
                        }
                        Column(
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            PreviewDetails(viewMode, uiState.artStyle, onArtStyleSelected)
                            livePreview(Modifier.fillMaxWidth().weight(1f))
                        }
                    }
                }
            } else {
                val previewHeight = if (viewMode == ThemeMatchingViewMode.TWO_AND_HALF_D) {
                    (maxHeight - 182.dp).coerceIn(180.dp, 300.dp)
                } else {
                    300.dp
                }
                // Vertical layout for phone screens
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        viewPicker()
                        PreviewDetails(viewMode, uiState.artStyle, onArtStyleSelected)
                        if (showing3D) ModelTools()
                    }
                    livePreview(Modifier.fillMaxWidth().height(previewHeight))
                    animationControls()
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PreviewModePicker(selectedMode: ThemeMatchingViewMode, onSelection: (ThemeMatchingViewMode) -> Unit) {
    SingleChoiceSegmentedButtonRow(Modifier.widthIn(max = 360.dp).fillMaxWidth()) {
        ThemeMatchingViewMode.entries.forEachIndexed { index, mode ->
            SegmentedButton(
                selected = selectedMode == mode,
                onClick = { onSelection(mode) },
                shape = SegmentedButtonDefaults.itemShape(index, ThemeMatchingViewMode.entries.size)
            ) { Text(stringResource(id = mode.labelId)) }
        }
    }
}

@Composable
private fun PreviewDetails(
    mode: ThemeMatchingViewMode,
    style: AvatarArtStyle,
    onStyleSelected: (AvatarArtStyle) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (mode == ThemeMatchingViewMode.THREE_D) {
            Text(stringResource(id = "avatar_diagnostics_mode"), style = MaterialTheme.typography.titleMedium)
        } else {
            Text(stringResource(id = "avatar_art_style"), style = MaterialTheme.typography.labelLarge)
            if (mode == ThemeMatchingViewMode.TWO_AND_HALF_D) {
                var expanded by remember { mutableStateOf(false) }
                Box {
                    OutlinedButton(onClick = { expanded = true }) { Text(stringResource(id = style.labelId)) }
                    DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                        AvatarArtStyle.entries.filter { it.usesIllustrationRig }.forEach { illustration ->
                            DropdownMenuItem(
                                text = { Text(stringResource(id = illustration.labelId)) },
                                onClick = {
                                    onStyleSelected(illustration)
                                    expanded = false
                                }
                            )
                        }
                    }
                }
            } else {
                Text(stringResource(id = style.labelId), style = MaterialTheme.typography.titleMedium)
            }
            Text(
                text = stringResource(id = "avatar_style_default_caption"),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun ModelTools() {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            stringResource(id = "theme_view_3d_pending"),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        GlbViewerButton()
    }
}

@Preview
@Composable
fun ThemeMatchingPreview() {
    AppTheme {
        ThemeMatchingContent(
            uiState = ThemeMatchingUiState(
                stats = listOf(CharacterStats("Actions", "6", "Pixel Maid"))
            ),
            onBack = {},
            onToggleGuide = {},
            onActionSelected = {},
            onPlayPauseToggle = {},
            onSpeedScaleChange = {},
            onTabSelected = {}
        )
    }
}
