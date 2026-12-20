package com.example.androidmaiden.presentation.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.androidmaiden.presentation.ui.theme.core.AppSpacing
import com.example.androidmaiden.presentation.ui.theme.core.withTabularFigures

private val MinimumTileWidth = 114.dp
private val PreferredTileWidth = 180.dp

/** Width excludes the pane's outer padding. Keep a pair of tiles on narrow phones. */
internal fun categoryColumns(width: Float, scale: Float, limit: Int): Int {
    val gap = AppSpacing.medium.value
    val font = scale.coerceAtLeast(1f)
    if (width < 2 * MinimumTileWidth.value * font + gap) return 1
    return ((width + gap) / (PreferredTileWidth.value * font + gap)).toInt().coerceIn(2, limit)
}

internal data class CategoryLabel(val title: String, val summary: String)

private const val SummaryLines = 2

/** Measure the small, finite category set so all rows share one height, including the last row. */
@Composable
internal fun categoryTileHeight(width: Dp, columns: Int, labels: Collection<CategoryLabel>): Dp {
    val tileWidth = (width - AppSpacing.medium * (columns - 1)) / columns
    val verticalPadding = AppSpacing.medium
    val measurer = rememberTextMeasurer(cacheSize = 32)
    val titleStyle = MaterialTheme.typography.titleSmall
    val summaryStyle = MaterialTheme.typography.bodySmall.withTabularFigures()
    return with(LocalDensity.current) {
        val bounds = Constraints(maxWidth = (tileWidth.toPx().toInt() - 2 * AppSpacing.small.roundToPx()).coerceAtLeast(1))
        val textHeight = labels.maxOfOrNull {
            val title = measurer.measure(it.title, titleStyle, constraints = bounds)
            val summary = measurer.measure(it.summary, summaryStyle, constraints = bounds, maxLines = SummaryLines)
            title.size.height + summary.size.height
        } ?: 0
        val content = verticalPadding * 2 + AppSpacing.section + AppSpacing.medium + AppSpacing.small + textHeight.toDp()
        maxOf(content, (tileWidth * 0.68f).coerceAtMost(156.dp))
    }
}

@Composable
internal fun CategoryTile(
    label: CategoryLabel,
    icon: ImageVector,
    height: Dp,
    expandLabel: String? = null,
    onClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Surface(shape = MaterialTheme.shapes.large, color = colors.surfaceContainer) {
        Column(
            Modifier.fillMaxWidth().heightIn(min = height)
                .clickable(onClickLabel = expandLabel, onClick = onClick)
                .padding(horizontal = AppSpacing.small, vertical = AppSpacing.medium),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.small)
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween) {
                Surface(shape = CircleShape, color = colors.secondaryContainer) {
                    Icon(icon, null, Modifier.padding(AppSpacing.medium / 2).size(AppSpacing.section))
                }
                if (expandLabel != null) Icon(Icons.Default.ExpandMore, null, tint = colors.onSurfaceVariant)
            }
            Column {
                Text(label.title, style = MaterialTheme.typography.titleSmall)
                Text(label.summary, style = MaterialTheme.typography.bodySmall.withTabularFigures(),
                    color = colors.onSurfaceVariant, maxLines = SummaryLines, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
