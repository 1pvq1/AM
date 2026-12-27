package com.example.androidmaiden.presentation.ui.screens.skills

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import com.example.androidmaiden.domain.model.*
import androidx.compose.ui.Alignment
import com.example.androidmaiden.presentation.ui.theme.core.LocalAppExtraShapes
import com.example.androidmaiden.presentation.ui.components.*
import com.example.androidmaiden.presentation.ui.screens.skills.components.SkillTree
import com.example.androidmaiden.platform.stringResource

/**
 * The Stateless UI for the Skills screen.
 */
@Composable
fun SkillsContent(
    columns: Int,
    features: List<Feature>,
    capabilities: PlatformCapabilities,
    isTreeViewActive: Boolean,
    onTreeViewActiveChange: (Boolean) -> Unit,
    onNavigate: (Screen) -> Unit
) {
    Column(
        modifier = Modifier.fillMaxSize()
    ) {
        // Top Toolbar
        SkillsTopBar(
            isTreeViewActive = isTreeViewActive,
            onTreeViewActiveChange = onTreeViewActiveChange
        )

        Box(
            modifier = Modifier
                .fillMaxSize()
                .weight(1f)
        ) {
            if (!isTreeViewActive) {
                BoxWithConstraints(Modifier.fillMaxSize()) {
                    // The navigation rail can change the available width without resizing the window.
                    val visibleColumns = ((maxWidth - 16.dp) / 286.dp).toInt().coerceIn(1, columns)
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(visibleColumns),
                        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        contentPadding = PaddingValues(bottom = 16.dp)
                    ) {
                        SkillArea.entries.forEach { area ->
                            val areaFeatures = features.filter { it.area == area }
                            if (areaFeatures.isEmpty()) return@forEach
                            item(key = area.name, span = { GridItemSpan(maxLineSpan) }) { SkillAreaHeading(area) }
                            items(areaFeatures, key = { it.id }) { feature ->
                                FeatureCard(feature, capabilities) {
                                    feature.screen?.let(onNavigate)
                                }
                            }
                            if (area == SkillArea.EXTENDED) {
                                item(span = { GridItemSpan(maxLineSpan) }) { Spacer(Modifier.height(40.dp)) }
                            }
                        }
                    }
                }
            } else {
                SkillTree(onNavigate = onNavigate, capabilities = capabilities,
                    music = features.firstOrNull { it.screen == Screen.MusicAnnouncer })
            }
        }
    }
}

/** Labels each section and visually separates it from the previous one. */
@Composable
private fun SkillAreaHeading(area: SkillArea) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (area != SkillArea.BASIC) HorizontalDivider()
        Text(
            area.label,
            modifier = Modifier.fillMaxWidth().semantics { heading() },
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.primary
        )
    }
}

/** Switches between the adaptive grid and the interactive tree. */
@Composable
private fun SkillsTopBar(
    isTreeViewActive: Boolean,
    onTreeViewActiveChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
    ) {
        Text(
            text = stringResource(id = "skills_title"),
            style = MaterialTheme.typography.headlineMedium
        )

        Row(
            modifier = Modifier
                .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(20.dp))
                .padding(4.dp)
        ) {
            IconButton(
                onClick = { onTreeViewActiveChange(false) },
                colors = IconButtonDefaults.iconButtonColors(
                    containerColor = if (!isTreeViewActive) MaterialTheme.colorScheme.primary else Color.Transparent,
                    contentColor = if (!isTreeViewActive) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                ),
                modifier = Modifier.size(36.dp)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.List,
                    contentDescription = "List View",
                    modifier = Modifier.size(20.dp)
                )
            }
            IconButton(
                onClick = { onTreeViewActiveChange(true) },
                colors = IconButtonDefaults.iconButtonColors(
                    containerColor = if (isTreeViewActive) MaterialTheme.colorScheme.primary else Color.Transparent,
                    contentColor = if (isTreeViewActive) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                ),
                modifier = Modifier.size(36.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.AccountTree,
                    contentDescription = "Interactive Skill Tree",
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

/**
 * Composable for displaying a feature as a card.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FeatureCard(feature: Feature, capabilities: PlatformCapabilities, onClick: () -> Unit) {
    if (feature.screen?.let { !capabilities.allows(it) } == true) {
        UnavailableSkillCard(feature)
        return
    }
    val isClickable = feature.screen != null
    BaseCard(
        title = feature.title,
        description = feature.description,
        icon = feature.icon,
        onClick = onClick,
        isClickable = isClickable,
        trailingIcon = if (isClickable) Icons.AutoMirrored.Filled.ArrowForward else null,
        horizontalArrangement = 10.dp
    )
}


/** Draws the availability overlay on a static card with no click or keyboard action. */
@Composable
private fun UnavailableSkillCard(feature: Feature) {
    val (platform, description) = skillPlatformNotice(feature.screen) ?: return
    Card(Modifier.fillMaxWidth(), shape = LocalAppExtraShapes.current.cardClickable) {
        Column {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(feature.icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(feature.title, style = MaterialTheme.typography.titleLarge)
            }
            Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    AppIconArtwork(AppIcon.ORIGINAL, null, Modifier.size(28.dp))
                    Column {
                        Text(platform, style = MaterialTheme.typography.labelLarge)
                        Text(description, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
}

/** Returns the platform explanation shared by the card and tree detail. */
internal fun skillPlatformNotice(screen: Screen?): Pair<String, String>? = when (screen) {
    Screen.Files -> "Android only" to "Browse, organize, and clean files on Android devices."
    Screen.UsbFileTransfer -> "Apple Silicon Mac only" to "Copy files between Mac and Android over USB."
    else -> null
}
