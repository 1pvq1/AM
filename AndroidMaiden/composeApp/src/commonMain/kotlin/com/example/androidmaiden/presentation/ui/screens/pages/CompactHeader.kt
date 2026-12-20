package com.example.androidmaiden.presentation.ui.screens.pages

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.example.androidmaiden.presentation.ui.theme.core.AppSpacing

/** Secondary controls stay outside the action row. Drop decoration first when space runs out. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CompactHeader(
    title: String,
    icon: ImageVector,
    onBack: () -> Unit,
    subtitle: String? = null,
    secondary: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit
) {
    Column {
        TopAppBar(
            navigationIcon = {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
            },
            title = {
                BoxWithConstraints {
                    val measure = rememberTextMeasurer()
                    val available = constraints.maxWidth
                    val style = MaterialTheme.typography.titleMedium
                    val caption = MaterialTheme.typography.bodySmall
                    val width = maxOf(measure.measure(title, style).size.width,
                        measure.measure(subtitle.orEmpty(), caption).size.width)
                    Row(verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(AppSpacing.small)) {
                        if (available >= width + with(androidx.compose.ui.platform.LocalDensity.current) { 40.dp.roundToPx() }) {
                            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.secondaryContainer) {
                                Icon(icon, null, Modifier.padding(AppSpacing.tiny).size(AppSpacing.section))
                            }
                        }
                        Column {
                            Text(title, style = if (width > available) MaterialTheme.typography.titleSmall else style)
                            if (subtitle != null) Text(subtitle, style = caption, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            },
            actions = actions
        )
        secondary()
    }
}
