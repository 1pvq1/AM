package com.example.androidmaiden.presentation.ui.screens.themeMatching

import androidmaiden.composeapp.generated.resources.Res
import androidmaiden.composeapp.generated.resources.expression_preview_original
import androidmaiden.composeapp.generated.resources.expression_preview_picker
import androidmaiden.composeapp.generated.resources.expression_preview_unavailable
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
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
import com.example.androidmaiden.presentation.ui.features.character.PreviewExpression
import com.example.androidmaiden.presentation.ui.features.character.labelId
import com.example.androidmaiden.presentation.ui.features.character.rememberExpressionPreview
import com.example.androidmaiden.presentation.ui.theme.AppTheme
import com.example.androidmaiden.presentation.ui.screens.themeMatching.components.ActionLibraryCard
import com.example.androidmaiden.presentation.ui.screens.themeMatching.components.AnimationGuideButton
import com.example.androidmaiden.presentation.ui.screens.themeMatching.components.LivePreviewCard
import com.example.androidmaiden.presentation.ui.screens.themeMatching.components.TableLayoutPreviewCard
import kotlinx.coroutines.launch
import org.jetbrains.compose.ui.tooling.preview.Preview
import org.jetbrains.compose.resources.stringResource as composeString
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
    val previewRequester = remember { BringIntoViewRequester() }
    val scope = rememberCoroutineScope()
    val plannedAction = uiState.plannedAction.takeUnless { showing3D }
    var lastTwoDimensional by remember {
        mutableStateOf(uiState.artStyle.takeUnless { it.usesIllustrationRig } ?: AvatarArtStyle.PIXEL_ART)
    }
    var lastLayered by remember {
        mutableStateOf(uiState.artStyle.takeIf { it.usesIllustrationRig } ?: AvatarArtStyle.DETAILED_25D)
    }
    LaunchedEffect(uiState.artStyle) {
        if (uiState.artStyle.usesIllustrationRig) lastLayered = uiState.artStyle
        else lastTwoDimensional = uiState.artStyle
    }
    val viewMode = when {
        showing3D -> ThemeMatchingViewMode.THREE_D
        uiState.artStyle.usesIllustrationRig -> ThemeMatchingViewMode.TWO_AND_HALF_D
        else -> ThemeMatchingViewMode.TWO_D
    }
    var expression by remember { mutableStateOf<PreviewExpression?>(null) }
    val expressionPreview = rememberExpressionPreview(expression.takeIf {
        viewMode == ThemeMatchingViewMode.TWO_AND_HALF_D
    })
    val previewDetails: @Composable () -> Unit = {
        PreviewDetails(viewMode, uiState.artStyle, onArtStyleSelected) {
            ExpressionPreviewPicker(expression, { expression = it }, expressionPreview?.isFailure == true)
        }
    }
    val animationControls: @Composable () -> Unit = {
        ActionLibraryCard(
            selectedAction = plannedAction?.id ?: uiState.activeAction,
            actions = uiState.actions,
            plannedActions = if (showing3D) emptyList() else uiState.plannedActions,
            onActionSelected = { action ->
                onActionSelected(action)
                if (!isWideScreen && !showing3D && uiState.plannedActions.any { it.id == action }) {
                    scope.launch { previewRequester.bringIntoView() }
                }
            },
            isPlaying = uiState.isPlaying,
            onPlayPauseToggle = onPlayPauseToggle,
            speedScale = uiState.speedScale,
            onSpeedScaleChange = onSpeedScaleChange,
            playbackEnabled = plannedAction == null,
            showFilters = !showing3D,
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
    val currentPlannedAction by rememberUpdatedState(plannedAction)
    val currentDirector by rememberUpdatedState(director)
    val currentExpressionPreview by rememberUpdatedState(expressionPreview?.getOrNull())
    // Keep the current frame when resizing moves the preview to the other layout.
    val livePreview = remember {
        movableContentOf<Modifier> { modifier ->
            LivePreviewCard(
                modifier = modifier,
                director = currentDirector,
                activeLabel = previewState.actions.firstOrNull { it.id == previewState.activeAction }?.variant?.label ?: "Idle",
                artStyle = previewState.artStyle,
                isPlaying = previewState.isPlaying,
                showDiagnostics = showing3D,
                plannedAction = currentPlannedAction,
                expressionPreview = currentExpressionPreview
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
            val previewHeight = if (viewMode == ThemeMatchingViewMode.TWO_AND_HALF_D) {
                (maxHeight - 182.dp).coerceIn(180.dp, 300.dp)
            } else 300.dp
            Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PreviewModePicker(viewMode, Modifier.weight(1f, fill = false)) { selected ->
                        showing3D = selected == ThemeMatchingViewMode.THREE_D
                        when (selected) {
                            ThemeMatchingViewMode.TWO_D -> onArtStyleSelected(lastTwoDimensional)
                            ThemeMatchingViewMode.TWO_AND_HALF_D -> onArtStyleSelected(lastLayered)
                            ThemeMatchingViewMode.THREE_D -> Unit
                        }
                    }
                    AnimationGuideButton(uiState.artStyle, showing3D)
                }
                if (isWideScreen) {
                    Row(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(24.dp)
                    ) {
                        Column(
                            modifier = Modifier.weight(1.2f).fillMaxHeight().verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            if (showing3D) ModelTools()
                            animationControls()
                        }
                        Column(
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            previewDetails()
                            livePreview(Modifier.fillMaxWidth().weight(1f))
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        previewDetails()
                        if (showing3D) ModelTools()
                        livePreview(Modifier.fillMaxWidth().height(previewHeight).bringIntoViewRequester(previewRequester))
                        animationControls()
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PreviewModePicker(
    selectedMode: ThemeMatchingViewMode,
    modifier: Modifier,
    onSelection: (ThemeMatchingViewMode) -> Unit
) {
    SingleChoiceSegmentedButtonRow(modifier.widthIn(max = 360.dp).fillMaxWidth()) {
        ThemeMatchingViewMode.entries.forEachIndexed { index, mode ->
            SegmentedButton(
                selected = selectedMode == mode,
                onClick = { onSelection(mode) },
                shape = SegmentedButtonDefaults.itemShape(index, ThemeMatchingViewMode.entries.size)
            ) { Text(stringResource(id = mode.labelId)) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PreviewDetails(
    mode: ThemeMatchingViewMode,
    style: AvatarArtStyle,
    onStyleSelected: (AvatarArtStyle) -> Unit,
    expressionPicker: @Composable () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (mode == ThemeMatchingViewMode.THREE_D) {
            Text(stringResource(id = "avatar_diagnostics_mode"), style = MaterialTheme.typography.titleMedium)
        } else {
            val layered = mode == ThemeMatchingViewMode.TWO_AND_HALF_D
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Column {
                    Text(stringResource(id = "avatar_art_style"), style = MaterialTheme.typography.labelLarge)
                    var expanded by remember(mode) { mutableStateOf(false) }
                    Box {
                        OutlinedButton(onClick = { expanded = true }) { Text(stringResource(id = style.labelId)) }
                        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                            AvatarArtStyle.entries.filter { it.usesIllustrationRig == layered }.forEach { candidate ->
                                DropdownMenuItem(
                                    text = { Text(stringResource(id = candidate.labelId)) },
                                    onClick = {
                                        onStyleSelected(candidate)
                                        expanded = false
                                    }
                                )
                            }
                        }
                    }
                    Text(
                        text = stringResource(id = "avatar_style_default_caption"),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (layered) expressionPicker()
            }
        }
    }
}

@Composable
private fun ExpressionPreviewPicker(
    selection: PreviewExpression?,
    onSelection: (PreviewExpression?) -> Unit,
    failed: Boolean
) {
    var expanded by remember { mutableStateOf(false) }
    val original = Res.string.expression_preview_original
    Column {
        Text(composeString(Res.string.expression_preview_picker), style = MaterialTheme.typography.labelLarge)
        Box {
            OutlinedButton(onClick = { expanded = true }) {
                Text(composeString(selection?.label ?: original))
            }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                for (expression in listOf(null) + PreviewExpression.entries) {
                    DropdownMenuItem(
                        text = { Text(composeString(expression?.label ?: original)) },
                        onClick = {
                            onSelection(expression)
                            expanded = false
                        }
                    )
                }
            }
        }
        if (failed) {
            Text(
                composeString(Res.string.expression_preview_unavailable),
                modifier = Modifier.widthIn(max = 200.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error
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
                stats = listOf(CharacterStats("Actions", "6", "Companion"))
            ),
            onBack = {},
            onActionSelected = {},
            onPlayPauseToggle = {},
            onSpeedScaleChange = {},
            onTabSelected = {}
        )
    }
}
