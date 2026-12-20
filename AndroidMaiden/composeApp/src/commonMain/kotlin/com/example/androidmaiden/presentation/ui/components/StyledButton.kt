package com.example.androidmaiden.presentation.ui.components

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.style.TextOverflow
import com.example.androidmaiden.domain.model.ButtonDisplayStyle
import com.example.androidmaiden.presentation.ui.theme.core.LocalButtonDisplayStyle

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StyledButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector,
    text: String,
    tooltip: String
) {
    val style = LocalButtonDisplayStyle.current

    when (style) {
        ButtonDisplayStyle.ICON_AND_TEXT -> {
            FilledTonalButton(onClick = onClick, modifier = modifier, enabled = enabled) {
                Icon(icon, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text(text)
            }
        }
        ButtonDisplayStyle.ICON_ONLY -> {
            TooltipAction(tooltip) {
                IconButton(onClick = onClick, modifier = modifier, enabled = enabled) {
                    Icon(icon, contentDescription = text)
                }
            }
        }
        ButtonDisplayStyle.TEXT_ONLY -> {
            Button(onClick = onClick, modifier = modifier, enabled = enabled) {
                Text(text)
            }
        }
    }
}

/** Uses the app's button format while leaving placement and wrapping to the parent. */
@Composable
internal fun AdaptiveActionButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tooltip: String = label,
    enabled: Boolean = true,
    prominent: Boolean = false,
    iconContent: @Composable (String?) -> Unit = { description ->
        Icon(icon, contentDescription = description, modifier = Modifier.size(20.dp))
    }
) {
    val style = LocalButtonDisplayStyle.current
    if (style == ButtonDisplayStyle.ICON_ONLY) {
        TooltipAction(tooltip) {
            if (prominent) {
                FilledIconButton(onClick = onClick, modifier = modifier, enabled = enabled) { iconContent(tooltip) }
            } else {
                IconButton(onClick = onClick, modifier = modifier, enabled = enabled) { iconContent(tooltip) }
            }
        }
        return
    }

    val content: @Composable RowScope.() -> Unit = {
        if (style == ButtonDisplayStyle.ICON_AND_TEXT) {
            iconContent(null)
            Spacer(Modifier.width(8.dp))
        }
        Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    if (prominent) {
        Button(onClick = onClick, modifier = modifier, enabled = enabled, content = content)
    } else {
        TextButton(
            onClick = onClick, modifier = modifier, enabled = enabled,
            contentPadding = PaddingValues(horizontal = 8.dp), content = content
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TooltipAction(tooltip: String, content: @Composable () -> Unit) {
    TooltipBox(
        positionProvider = TooltipDefaults.rememberPlainTooltipPositionProvider(),
        tooltip = { PlainTooltip { Text(tooltip) } },
        state = rememberTooltipState(),
        content = content
    )
}
