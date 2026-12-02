package com.example.androidmaiden.presentation.ui.screens.themeMatching.components

import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.androidmaiden.domain.model.AvatarArtStyle
import com.example.androidmaiden.presentation.ui.theme.AppTheme
import org.jetbrains.compose.ui.tooling.preview.Preview

/**
 * Collapsible documentation card explaining pixel art animation concepts.
 *
 * @param expanded Whether the guide content is visible.
 * @param onToggle Invoked when the card header is clicked to expand/collapse the content.
 */
@Composable
fun AnimationGuideCard(
    expanded: Boolean,
    onToggle: () -> Unit,
    artStyle: AvatarArtStyle = AvatarArtStyle.PIXEL_ART
) {
    val detailed = artStyle.usesIllustrationRig
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onToggle() },
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Info,
                        contentDescription = "Info",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(24.dp)
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = when (artStyle) {
                            AvatarArtStyle.DETAILED_SVG -> "SVG Animation Guide"
                            AvatarArtStyle.DETAILED_25D -> "2.5D Animation Guide"
                            AvatarArtStyle.PIXEL_ART -> "Pixel Art Animation Guide"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Icon(
                    imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = "Toggle Guide"
                )
            }

            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier.padding(top = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    Text(
                        text = if (detailed) {
                            "Move the pointer to steer the character's gaze. Click the character to interact, or open the zoom slider to see the upper body up close."
                        } else {
                            "Each action plays a sequence of drawn poses. The preview keeps the pixels sharp and aligns the frames to the same ground line."
                        },
                        style = MaterialTheme.typography.bodyMedium
                    )
                    GuideBulletPoint(
                        title = "Playback",
                        desc = "Choose an action to start its loop. Pause holds the current pose, and the speed slider changes the rate from that point."
                    )
                    GuideBulletPoint(
                        title = "Timing",
                        desc = "The timing table shows the entry, loop, and exit segments at 100% speed."
                    )
                }
            }
        }
    }
}

/**
 * Bullet point view for a single guidelines entry.
 *
 * @param title Bold header text for the guidelines entry.
 * @param desc Explanatory text for the guidelines entry.
 */
@Composable
private fun GuideBulletPoint(title: String, desc: String) {
    Column {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary
        )
        Text(
            text = desc,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
            modifier = Modifier.padding(start = 8.dp, top = 2.dp)
        )
    }
}

@Preview
@Composable
fun AnimationGuideCardPreview() {
    AppTheme {
        AnimationGuideCard(
            expanded = true,
            onToggle = {}
        )
    }
}
