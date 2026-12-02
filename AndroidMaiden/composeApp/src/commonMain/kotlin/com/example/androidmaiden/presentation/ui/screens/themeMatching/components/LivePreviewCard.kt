package com.example.androidmaiden.presentation.ui.screens.themeMatching.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.androidmaiden.domain.model.AvatarArtStyle
import com.example.androidmaiden.domain.model.AvatarChatState
import com.example.androidmaiden.domain.character.AnimationDirector
import com.example.androidmaiden.domain.character.CharacterInput
import com.example.androidmaiden.platform.stringResource
import com.example.androidmaiden.presentation.ui.features.character.AvatarZoomControl
import com.example.androidmaiden.presentation.ui.features.character.AvatarZoomInset
import com.example.androidmaiden.presentation.ui.features.character.CharacterCanvas
import com.example.androidmaiden.presentation.ui.features.character.avatarZoomBottomPadding
import com.example.androidmaiden.presentation.ui.theme.AppTheme
import org.jetbrains.compose.ui.tooling.preview.Preview
import kotlinx.coroutines.launch

@Composable
fun LivePreviewCard(
    modifier: Modifier = Modifier,
    activeLabel: String,
    isPlaying: Boolean,
    director: AnimationDirector? = null,
    artStyle: AvatarArtStyle = AvatarArtStyle.PIXEL_ART,
    showDiagnostics: Boolean = false
) {
    val detailed = artStyle.usesIllustrationRig
    var zoom by remember { mutableFloatStateOf(0f) }
    var simulatedChat by remember(showDiagnostics) { mutableStateOf(AvatarChatState()) }
    var simulatedReplyId by remember { mutableLongStateOf(0L) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(director, simulatedChat) {
        director?.submit(CharacterInput.Chat(simulatedChat))
    }

    Card(
        modifier = modifier,
        elevation = CardDefaults.cardElevation(defaultElevation = 6.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f),
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.15f)
                        )
                    )
                ),
            contentAlignment = Alignment.Center
        ) {
            // Background Grid Lines for a pixelated blueprint view
            Canvas(modifier = Modifier.fillMaxSize()) {
                val gridColor = Color.LightGray.copy(alpha = 0.15f)
                val strokeWidth = 1f
                val spacing = 20.dp.toPx()

                // Draw vertical lines
                var x = 0f
                while (x < size.width) {
                    drawLine(gridColor, start = Offset(x, 0f), end = Offset(x, size.height), strokeWidth = strokeWidth)
                    x += spacing
                }

                // Draw horizontal lines
                var y = 0f
                while (y < size.height) {
                    drawLine(gridColor, start = Offset(0f, y), end = Offset(size.width, y), strokeWidth = strokeWidth)
                    y += spacing
                }
            }

            val rendererBounds = when {
                showDiagnostics -> Modifier.fillMaxSize()
                detailed -> Modifier.padding(bottom = avatarZoomBottomPadding(maxWidth, maxHeight))
                    .fillMaxSize()
                    .clickable(
                        enabled = isPlaying,
                        role = Role.Button,
                        onClickLabel = stringResource(id = "avatar_interact")
                    ) { scope.launch { director?.submit(CharacterInput.Tap) } }
                else -> Modifier.padding(16.dp).sizeIn(maxWidth = 420.dp, maxHeight = 560.dp).fillMaxSize()
            }
            CharacterCanvas(
                director = director,
                artStyle = artStyle,
                zoom = zoom,
                playing = isPlaying,
                modifier = if (showDiagnostics) rendererBounds else rendererBounds.semantics {
                    contentDescription = "Pixel Maid: $activeLabel"
                },
                renderOverride = if (showDiagnostics) {
                    { readFrame, panelModifier ->
                        AvatarDiagnosticsPanel(
                            readFrame = readFrame,
                            simulatedPhase = simulatedChat.phase,
                            onPhaseSelected = { simulatedChat = AvatarChatState(phase = it) },
                            onReply = { simulatedChat = AvatarChatState(replyId = ++simulatedReplyId) },
                            onTap = { scope.launch { director?.submit(CharacterInput.Tap) } },
                            modifier = panelModifier
                        )
                    }
                } else null
            )
            if (detailed && !showDiagnostics) {
                AvatarZoomControl(zoom, { zoom = it }, Modifier.align(Alignment.BottomEnd).padding(AvatarZoomInset))
            }
        }
    }
}

@Preview
@Composable
fun LivePreviewCardPreview() {
    AppTheme {
        LivePreviewCard(
            activeLabel = "Idle",
            isPlaying = true
        )
    }
}
