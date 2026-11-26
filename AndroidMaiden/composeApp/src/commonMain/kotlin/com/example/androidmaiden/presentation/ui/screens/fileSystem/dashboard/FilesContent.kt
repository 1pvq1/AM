package com.example.androidmaiden.presentation.ui.screens.fileSystem.dashboard

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.*
import androidx.compose.ui.input.nestedscroll.*
import androidx.compose.ui.layout.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.unit.*
import com.example.androidmaiden.core.util.formatSize
import com.example.androidmaiden.domain.model.Screen
import com.example.androidmaiden.platform.stringResource
import com.example.androidmaiden.presentation.ui.components.BaseCard
import com.example.androidmaiden.presentation.ui.theme.AppTheme
import com.example.androidmaiden.presentation.ui.theme.core.AppThemeType
import com.example.androidmaiden.presentation.ui.theme.core.ButtonDisplayStyle
import com.example.androidmaiden.presentation.ui.theme.core.ThemeMode
import com.example.androidmaiden.presentation.viewmodel.StorageStats
import org.jetbrains.compose.ui.tooling.preview.Preview

/**
 * Data class representing a file-related feature in the dashboard.
 */
data class FileFeature(
    val title: String,
    val description: String,
    val icon: ImageVector,
    val screen: Screen? = null
)

/**
 * The Stateless UI for the Files screen.
 *
 * Handles compact mobile layouts with scroll-animated collapsing description and transforming storage summary card,
 * as well as multi-column layouts for wider screens.
 *
 * @param columns Number of columns to display features.
 * @param features List of available file features.
 * @param storageStats Current storage usage statistics.
 * @param onNavigate Callback for navigation.
 */
@Composable
fun FilesContent(
    columns: Int,
    features: List<FileFeature>,
    storageStats: StorageStats,
    onNavigate: (Screen) -> Unit
) {
    var isGbMode by remember { mutableStateOf(false) }

    if (columns == 1) {
        val scrollState = rememberScrollState()
        val density = LocalDensity.current
        var maxCollapsePx by remember { mutableFloatStateOf(with(density) { 180.dp.toPx() }) }
        var headerOffsetPx by remember { mutableFloatStateOf(0f) }

        val nestedScrollConnection = remember {
            object : NestedScrollConnection {
                override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                    val delta = available.y
                    if (delta < 0f) {
                        // Scrolling down: collapse header first
                        val newOffset = (headerOffsetPx + delta).coerceIn(-maxCollapsePx, 0f)
                        val consumed = newOffset - headerOffsetPx
                        headerOffsetPx = newOffset
                        return Offset(0f, consumed)
                    } else if (delta > 0f && scrollState.value == 0) {
                        // Scrolling up at top of list: expand header
                        val newOffset = (headerOffsetPx + delta).coerceIn(-maxCollapsePx, 0f)
                        val consumed = newOffset - headerOffsetPx
                        headerOffsetPx = newOffset
                        return Offset(0f, consumed)
                    }
                    return Offset.Zero
                }
            }
        }

        val scrollFraction = if (maxCollapsePx > 0f) {
            (-headerOffsetPx / maxCollapsePx).coerceIn(0f, 1f)
        } else 0f

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp)
                .nestedScroll(nestedScrollConnection)
        ) {
            /**
             * Top Header Row containing page title and top-right compact storage badge.
             */
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(id = "file_management"),
                    style = MaterialTheme.typography.headlineMedium,
                    modifier = Modifier.weight(1f, fill = false)
                )

                if (scrollFraction > 0.01f) {
                    CompactStorageBadge(
                        stats = storageStats,
                        isGbMode = isGbMode,
                        onToggleGbMode = { isGbMode = !isGbMode },
                        modifier = Modifier.graphicsLayer {
                            alpha = scrollFraction
                            scaleX = 0.7f + 0.3f * scrollFraction
                            scaleY = 0.7f + 0.3f * scrollFraction
                        }
                    )
                }
            }

            /**
             * Collapsible Header Section (Description + Full Storage Card) placed above the scroll container.
             * Collapses smoothly via NestedScrollConnection without layout loops or jitter.
             */
            val headerAlpha = 1f - scrollFraction
            if (headerAlpha > 0.01f) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .onSizeChanged { size ->
                            if (size.height > 0) {
                                maxCollapsePx = size.height.toFloat()
                            }
                        }
                        .graphicsLayer {
                            alpha = headerAlpha
                            translationY = headerOffsetPx * 0.3f
                        }
                        .layout { measurable, constraints ->
                            val placeable = measurable.measure(constraints)
                            val targetHeight = (placeable.height + headerOffsetPx.toInt()).coerceAtLeast(0)
                            layout(placeable.width, targetHeight) {
                                placeable.placeRelative(0, 0)
                            }
                        }
                        .clipToBounds()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Text(
                            text = stringResource(id = "file_management_description"),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.8f)
                        )

                        StorageSummaryCard(
                            stats = storageStats,
                            isGbMode = isGbMode,
                            onToggleGbMode = { isGbMode = !isGbMode }
                        )
                    }
                }
            }

            /**
             * Scrollable container for feature cards.
             */
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(scrollState),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                features.forEach { feature ->
                    FileFeatureCard(feature, onNavigate)
                }
            }
        }
    } else {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp)
        ) {
            Text(
                text = stringResource(id = "file_management"),
                style = MaterialTheme.typography.headlineMedium
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = stringResource(id = "file_management_description"),
                style = MaterialTheme.typography.bodyMedium
            )

            Spacer(Modifier.height(24.dp))

            /**
             * Storage Summary Section for multi-column expanded viewports.
             */
            StorageSummaryCard(
                stats = storageStats,
                isGbMode = isGbMode,
                onToggleGbMode = { isGbMode = !isGbMode }
            )

            Spacer(Modifier.height(24.dp))

            LazyVerticalGrid(
                columns = GridCells.Fixed(columns),
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                items(features) { feature ->
                    FileFeatureCard(feature, onNavigate)
                }
            }
        }
    }
}

/**
 * Card showing a summary of storage usage.
 *
 * @param stats Current storage usage statistics.
 * @param isGbMode Whether storage size is displayed in GB mode.
 * @param onToggleGbMode Callback to toggle unit display mode.
 */
@Composable
private fun StorageSummaryCard(
    stats: StorageStats,
    isGbMode: Boolean,
    onToggleGbMode: () -> Unit
) {
    ElevatedCard(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onToggleGbMode() },
        colors = CardDefaults.elevatedCardColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer
        )
    ) {
        Row(
            modifier = Modifier.padding(20.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Used Storage",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSecondaryContainer
                )
                Text(
                    text = if (isGbMode) {
                        "${stats.totalSize / (1024 * 1024 * 1024)} GB"
                    } else {
                        formatSize(stats.totalSize)
                    },
                    style = MaterialTheme.typography.headlineLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSecondaryContainer
                )
                Text(
                    text = "${stats.fileCount} Files • ${stats.folderCount} Folders",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.7f)
                )
            }
            Icon(
                imageVector = Icons.Default.Storage,
                contentDescription = null,
                modifier = Modifier.size(64.dp),
                tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)
            )
        }
    }
}

/**
 * Compact badge showing storage icon and numerical value aligned with the top-right corner of title.
 *
 * @param stats Current storage statistics.
 * @param isGbMode Whether storage size is displayed in GB mode.
 * @param onToggleGbMode Callback to toggle unit display mode.
 * @param modifier Modifier for positioning and animation.
 */
@Composable
private fun CompactStorageBadge(
    stats: StorageStats,
    isGbMode: Boolean,
    onToggleGbMode: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.clickable { onToggleGbMode() },
        shape = CardDefaults.shape,
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Storage,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
                tint = MaterialTheme.colorScheme.primary
            )
            Text(
                text = if (isGbMode) {
                    "${stats.totalSize / (1024 * 1024 * 1024)} GB"
                } else {
                    formatSize(stats.totalSize)
                },
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

/**
 * Card representing a single file feature.
 *
 * @param feature FileFeature configuration object.
 * @param onNavigate Callback for navigation on click.
 */
@Composable
private fun FileFeatureCard(feature: FileFeature, onNavigate: (Screen) -> Unit) {
    val isClickable = feature.screen != null
    BaseCard(
        title = feature.title,
        description = feature.description,
        icon = feature.icon,
        onClick = { feature.screen?.let(onNavigate) },
        isClickable = isClickable,
        trailingIcon = if (isClickable) Icons.AutoMirrored.Filled.ArrowForward else null,
        iconTint = MaterialTheme.colorScheme.secondary
    )
}

/**
 * Preview for the Files content.
 */
@Preview
@Composable
fun FileSysContentPreview() {
    AppTheme(
        themeType = AppThemeType.DEFAULT,
        themeMode = ThemeMode.LIGHT,
        useDynamicColor = false,
        buttonDisplayStyle = ButtonDisplayStyle.ICON_AND_TEXT
    ) {
        Surface {
            FilesContent(
                columns = 1,
                features = listOf(
                    FileFeature("Analyze", "Analyze your storage", Icons.Default.Analytics),
                    FileFeature("Clean", "Clean up temporary files", Icons.Default.CleaningServices)
                ),
                storageStats = StorageStats(totalSize = 1024L * 1024 * 1024 * 5, fileCount = 1200, folderCount = 150),
                onNavigate = {}
            )
        }
    }
}
