package com.example.androidmaiden.presentation.ui.screens.interaction.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.androidmaiden.data.network.LlmProvider
import com.example.androidmaiden.data.network.LlmProviderType
import com.example.androidmaiden.domain.character.*
import com.example.androidmaiden.domain.model.*
import com.example.androidmaiden.domain.model.Sender
import com.example.androidmaiden.platform.stringResource
import com.example.androidmaiden.presentation.ui.features.character.CharacterCanvas
import com.example.androidmaiden.presentation.ui.features.character.AvatarZoomControl
import com.example.androidmaiden.presentation.ui.features.character.SPRITE_HEIGHT
import com.example.androidmaiden.presentation.ui.features.character.SPRITE_WIDTH
import com.example.androidmaiden.presentation.ui.features.character.labelId
import org.jetbrains.compose.ui.tooling.preview.Preview
import kotlinx.coroutines.launch

data class ModelDrivenAvatarActions(val enabled: Boolean, val onToggle: (Boolean) -> Unit)

/**
 * Composable for a virtual interaction view where the character is prominent.
 */
@Composable
fun VirtualChatView(
    modifier: Modifier = Modifier,
    chatHistory: List<ChatMessage>,
    isSending: Boolean = false,
    text: String,
    onTextChange: (String) -> Unit,
    onSendMessage: () -> Unit,
    selectedProvider: LlmProvider?,
    onProviderClick: () -> Unit,
    showProviderPicker: Boolean,
    availableProviders: List<LlmProvider>,
    onProviderSelect: (LlmProvider) -> Unit,
    onDismissPicker: () -> Unit,
    selectedModel: String?,
    availableModels: List<String>,
    onModelSelect: (String) -> Unit,
    showModelPicker: Boolean,
    onModelClick: () -> Unit,
    onDismissModelPicker: () -> Unit,
    onStopMessage: () -> Unit = {},
    generationError: String? = null,
    modelLabels: Map<String, String> = emptyMap(),
    composerPresets: List<PromptPreset> = emptyList(),
    tokenUsage: Float,
    animation: AnimationDirector? = null,
    modelDrivenActions: ModelDrivenAvatarActions? = null,
    sessionId: String? = null,
    defaultAvatarArtStyle: AvatarArtStyle = AvatarArtStyle.PIXEL_ART,
    avatarArtStyleOverride: AvatarArtStyle? = null,
    onAvatarArtStyleChange: (AvatarArtStyle?) -> Unit = {},
    toolbarActions: @Composable RowScope.() -> Unit = {},
    appContentPadding: PaddingValues = PaddingValues(0.dp)
) {
    val latestReply = chatHistory.lastOrNull { it.sender == Sender.CHARACTER }
        ?.message?.takeIf { it.isNotBlank() }
    val artStyle = avatarArtStyleOverride ?: defaultAvatarArtStyle
    val scope = rememberCoroutineScope()
    val registry = animation?.registry?.collectAsState()?.value
    val actions = remember(registry, artStyle) {
        registry?.actions(artStyle.characterBackend).orEmpty().filter { it.id != ActionId.Idle }
    }
    val renderState = animation?.state?.collectAsState()
    val displayedAction by remember(renderState) {
        derivedStateOf(structuralEqualityPolicy()) { renderState?.value?.body?.action ?: ActionId.Idle }
    }
    var zoom by remember(sessionId) { mutableFloatStateOf(0f) }
    val colors = MaterialTheme.colorScheme
    val portraitBackdrop = artStyle.usesIllustrationRig
    val overlayAlpha = if (portraitBackdrop) 0.72f else 0.82f
    val renderAvatar: @Composable (Modifier) -> Unit = { bounds ->
        val tapLabel = stringResource(id = "avatar_interact")
        val actionLabel = actions.firstOrNull { it.id == displayedAction }?.variant?.label
        CharacterCanvas(
            director = animation,
            artStyle = artStyle,
            zoom = zoom,
            modifier = bounds.clipToBounds()
                .clickable(enabled = actions.isNotEmpty(), role = Role.Button, onClickLabel = tapLabel) {
                    scope.launch { animation?.submit(CharacterInput.Tap) }
                }
                .semantics {
                    contentDescription = "Pixel Maid"
                    stateDescription = actionLabel ?: "Idle"
                }
        )
    }

    val currentRenderer by rememberUpdatedState(renderAvatar)
    val avatar = remember { movableContentOf<Modifier> { currentRenderer(it) } }
    val fittedAvatar = @Composable {
        BoxWithConstraints(Modifier.fillMaxSize().clipToBounds(), contentAlignment = Alignment.Center) {
            val aspect = SPRITE_WIDTH.toFloat() / SPRITE_HEIGHT
            val spriteWidth = minOf(maxWidth, maxHeight * aspect)
            avatar(Modifier.size(spriteWidth, spriteWidth / aspect))
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(colors.surface, colors.surfaceContainer)))
    ) {
        // Keep the illustration camera independent of all layout and IME insets for the controls.
        if (portraitBackdrop) avatar(Modifier.matchParentSize())
        val overlayInsets = if (portraitBackdrop) Modifier.padding(appContentPadding) else Modifier
        VirtualChatStage(
            modifier = Modifier.matchParentSize().then(overlayInsets)
                .consumeWindowInsets(appContentPadding).imePadding(),
            avatar = if (portraitBackdrop) null else fittedAvatar,
            toolbar = {
                VirtualChatToolbar(overlayAlpha) {
                    toolbarActions()
                    key(sessionId) {
                        ChatAvatarArtStyleMenu(artStyle, avatarArtStyleOverride, onAvatarArtStyleChange)
                        ChatAvatarActions(actions, displayedAction != ActionId.Idle, modelDrivenActions) { action ->
                            scope.launch {
                                animation?.submit(action?.let { CharacterInput.Select(it) } ?: CharacterInput.StopAction)
                            }
                        }
                        if (artStyle.usesIllustrationRig) {
                            AvatarZoomControl(zoom, { zoom = it }, showInMenu = true)
                        }
                    }
                }
            },
            reply = {
                if (latestReply != null) key(sessionId) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        color = colors.surfaceContainerHigh.copy(alpha = overlayAlpha),
                        contentColor = colors.onSurface,
                        shape = MaterialTheme.shapes.large,
                        border = BorderStroke(1.dp, colors.outlineVariant)
                    ) {
                        Text(
                            text = latestReply,
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.verticalScroll(rememberScrollState())
                                .padding(horizontal = 16.dp, vertical = 8.dp)
                        )
                    }
                }
            },
            composer = {
                ChatInput(
                    text = text,
                    onTextChange = onTextChange,
                    onSendMessage = onSendMessage,
                    useTransparentStyle = true,
                    selectedProvider = selectedProvider,
                    onProviderClick = onProviderClick,
                    showProviderPicker = showProviderPicker,
                    availableProviders = availableProviders,
                    onProviderSelect = onProviderSelect,
                    onDismissPicker = onDismissPicker,
                    selectedModel = selectedModel,
                    availableModels = availableModels,
                    onModelSelect = onModelSelect,
                    showModelPicker = showModelPicker,
                    onModelClick = onModelClick,
                    onDismissModelPicker = onDismissModelPicker,
                    isSending = isSending,
                    onStopMessage = onStopMessage,
                    generationError = generationError,
                    modelLabels = modelLabels,
                    composerPresets = composerPresets,
                    tokenUsage = tokenUsage
                )
            }
        )
    }
}

@Composable
private fun VirtualChatToolbar(overlayAlpha: Float, actions: @Composable RowScope.() -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = MaterialTheme.shapes.large,
        color = colors.surfaceContainerHigh.copy(alpha = overlayAlpha),
        contentColor = colors.onSurface,
        border = BorderStroke(1.dp, colors.outlineVariant)
    ) {
        BoxWithConstraints {
            val showTitle = maxWidth >= 520.dp
            Row(
                modifier = if (showTitle) Modifier.fillMaxWidth().padding(start = 16.dp)
                else Modifier.horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (showTitle) {
                    Text(
                        stringResource(id = "character_interaction"),
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                actions()
            }
        }
    }
}

@Composable
private fun ChatAvatarActions(
    actions: List<BoundAction>,
    actionActive: Boolean,
    modelDrivenActions: ModelDrivenAvatarActions?,
    onAction: (ActionId?) -> Unit
) {
    var menuOpen by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { menuOpen = true }) {
            Icon(Icons.Default.MoreHoriz, contentDescription = stringResource(id = "avatar_actions"))
        }
        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
            actions.forEach { action ->
                DropdownMenuItem(
                    text = { Text(action.variant.labelResource?.let { stringResource(id = it) } ?: action.variant.label) },
                    onClick = {
                        onAction(action.id)
                        menuOpen = false
                    }
                )
            }
            DropdownMenuItem(
                text = { Text(stringResource(id = "avatar_stop_action")) },
                enabled = actionActive,
                onClick = {
                    onAction(null)
                    menuOpen = false
                }
            )
            if (modelDrivenActions != null) {
                HorizontalDivider()
                DropdownMenuItem(
                    text = { Text(stringResource(id = "avatar_model_driven_actions")) },
                    trailingIcon = { Checkbox(checked = modelDrivenActions.enabled, onCheckedChange = null) },
                    modifier = Modifier.semantics { selected = modelDrivenActions.enabled },
                    onClick = { modelDrivenActions.onToggle(!modelDrivenActions.enabled) }
                )
            }
        }
    }
}

@Composable
private fun ChatAvatarArtStyleMenu(
    style: AvatarArtStyle,
    selectedOverride: AvatarArtStyle?,
    onStyleChange: (AvatarArtStyle?) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val styleLabel = stringResource(id = style.labelId)
    Box {
        IconButton(
            onClick = { expanded = true },
            modifier = Modifier.semantics { stateDescription = styleLabel }
        ) {
            Icon(Icons.Default.Palette, contentDescription = stringResource(id = "avatar_art_style"))
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            (listOf(null) + AvatarArtStyle.entries).forEach { choice ->
                val isSelected = choice == selectedOverride
                DropdownMenuItem(
                    text = { Text(stringResource(id = choice?.labelId ?: "avatar_style_default")) },
                    modifier = Modifier.semantics { selected = isSelected },
                    trailingIcon = if (isSelected) {
                        { Icon(Icons.Default.Check, contentDescription = null) }
                    } else {
                        null
                    },
                    onClick = {
                        onStyleChange(choice)
                        expanded = false
                    }
                )
            }
        }
    }
}

/**
 * Preview for the virtual interaction chat view.
 */
@Preview
@Composable
fun VirtualChatViewPreview() {
    MaterialTheme {
        VirtualChatView(
            chatHistory = listOf(
                ChatMessage(stringResource(id = "chat_greeting_3"), Sender.CHARACTER),
                ChatMessage(stringResource(id = "chat_greeting_5"), Sender.USER)
            ),
            isSending = false,
            text = stringResource(id = "chat_preview_2"),
            onTextChange = {},
            onSendMessage = {},
            selectedProvider = LlmProvider("gemini", "Gemini", LlmProviderType.GEMINI),
            onProviderClick = {},
            showProviderPicker = false,
            availableProviders = emptyList(),
            onProviderSelect = {},
            onDismissPicker = {},
            selectedModel = "gemini-1.5-pro",
            availableModels = listOf("gemini-1.5-pro"),
            onModelSelect = {},
            showModelPicker = false,
            onModelClick = {},
            onDismissModelPicker = {},
            tokenUsage = 0.6f
        )
    }
}
