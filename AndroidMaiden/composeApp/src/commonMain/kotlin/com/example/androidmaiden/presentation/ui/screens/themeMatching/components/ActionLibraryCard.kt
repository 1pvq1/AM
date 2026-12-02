package com.example.androidmaiden.presentation.ui.screens.themeMatching.components

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.androidmaiden.domain.character.ActionCategory
import com.example.androidmaiden.domain.character.ActionId
import com.example.androidmaiden.domain.character.BoundAction
import com.example.androidmaiden.domain.character.RendererBinding
import com.example.androidmaiden.domain.model.CharacterAction
import com.example.androidmaiden.platform.stringResource
import com.example.androidmaiden.presentation.ui.theme.AppTheme
import org.jetbrains.compose.ui.tooling.preview.Preview

/**
 * Controller card containing the list of available actions and playback properties.
 *
 * @param activeAction The currently selected action ID.
 * @param onActionSelected Invoked when an action card is clicked.
 * @param isPlaying Whether animations are active.
 * @param onPlayPauseToggle Invoked when play/pause action is clicked.
 * @param speedScale Current animation speed factor.
 * @param onSpeedScaleChange Invoked when the speed slider changes.
 */
@Composable
fun ActionLibraryCard(
    activeAction: ActionId,
    onActionSelected: (ActionId) -> Unit,
    isPlaying: Boolean,
    onPlayPauseToggle: () -> Unit,
    speedScale: Float,
    onSpeedScaleChange: (Float) -> Unit,
    actions: List<BoundAction> = emptyList(),
    title: String = stringResource(id = "avatar_action_library")
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(bottom = 12.dp)
            )

            // Grid array of actions
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val chunks = actions.chunked(2)
                chunks.forEach { rowList ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        rowList.forEach { action ->
                            val isSelected = activeAction == action.id
                            OutlinedCard(
                                onClick = { onActionSelected(action.id) },
                                modifier = Modifier.weight(1f),
                                colors = CardDefaults.outlinedCardColors(
                                    containerColor = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                                    contentColor = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                                ),
                                border = BorderStroke(
                                    1.dp,
                                    if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
                                )
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = action.icon,
                                        contentDescription = action.variant.label,
                                        tint = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                                        modifier = Modifier.size(24.dp)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Column {
                                        Text(
                                            text = action.variant.label,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = action.variant.description,
                                            style = MaterialTheme.typography.labelSmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            Spacer(Modifier.height(12.dp))

            // Playback controls (Play/Pause state and speed slider)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    FilledIconButton(onClick = onPlayPauseToggle) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                            contentDescription = if (isPlaying) "Pause" else "Play"
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = if (isPlaying) "Playing" else "Paused",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.width(180.dp)
                ) {
                    Icon(
                        Icons.Default.Speed,
                        contentDescription = "Speed",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Slider(
                        value = speedScale,
                        onValueChange = onSpeedScaleChange,
                        valueRange = 0.2f..2.5f,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "${(speedScale * 100).toInt()}%",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.width(40.dp),
                        textAlign = TextAlign.End
                    )
                }
            }
        }
    }
}

@Preview
@Composable
fun ActionLibraryCardPreview() {
    AppTheme {
        ActionLibraryCard(
            activeAction = ActionId.Idle,
            onActionSelected = {},
            isPlaying = true,
            onPlayPauseToggle = {},
            speedScale = 1.0f,
            onSpeedScaleChange = {}
        )
    }
}

private val BoundAction.icon
    get() = when ((binding as? RendererBinding.PixelAtlas)?.atlas) {
        CharacterAction.IDLE -> Icons.Default.HourglassEmpty
        CharacterAction.WALKING -> Icons.Default.DirectionsWalk
        CharacterAction.RUNNING -> Icons.Default.DirectionsRun
        CharacterAction.WAVING -> Icons.Default.Accessibility
        CharacterAction.JUMPING -> Icons.Default.ArrowUpward
        CharacterAction.SLEEPING -> Icons.Default.NightsStay
        null -> when (id.category) {
            ActionCategory.IDLE -> Icons.Default.HourglassEmpty
            ActionCategory.IDLE_ACTIVITY -> Icons.Default.SelfImprovement
            ActionCategory.REACTION -> Icons.Default.Face
            else -> Icons.Default.Accessibility
        }
    }
