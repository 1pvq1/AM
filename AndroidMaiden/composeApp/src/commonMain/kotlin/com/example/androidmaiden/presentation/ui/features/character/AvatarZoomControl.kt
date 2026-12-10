package com.example.androidmaiden.presentation.ui.features.character

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.androidmaiden.platform.stringResource
import com.example.androidmaiden.presentation.ui.components.AdaptiveActionButton

internal val AvatarZoomInset = 8.dp
private val zoomSliderWidth = 132.dp

internal fun avatarZoomBottomPadding(width: Dp, height: Dp): Dp {
    val closeup = detailedAvatarCamera(Size(width.value, height.value), 1f, DetailedAvatarMargin.value)
    val sideSpace = width - closeup.viewport.right.dp
    val panelWidth = 48.dp + zoomSliderWidth + AvatarZoomInset
    return if (sideSpace >= panelWidth) 0.dp else 76.dp
}

@Composable
internal fun AvatarZoomControl(
    zoom: Float,
    onZoomChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    showInMenu: Boolean = false
) {
    var expanded by remember { mutableStateOf(false) }
    val buttonFocus = remember { FocusRequester() }
    val sliderFocus = remember { FocusRequester() }
    val zoomLabel = stringResource(id = "avatar_zoom")

    LaunchedEffect(expanded) {
        if (expanded) {
            withFrameNanos { }
            sliderFocus.requestFocus()
        }
    }

    val sliderKeys = Modifier.onPreviewKeyEvent { event ->
        if (!expanded || event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
        when (event.key) {
            Key.Escape -> {
                expanded = false
                if (!showInMenu) buttonFocus.requestFocus()
            }
            Key.DirectionLeft, Key.DirectionDown -> onZoomChange((zoom - 0.05f).coerceAtLeast(0f))
            Key.DirectionRight, Key.DirectionUp -> onZoomChange((zoom + 0.05f).coerceAtMost(1f))
            Key.MoveHome -> onZoomChange(0f)
            Key.MoveEnd -> onZoomChange(1f)
            else -> return@onPreviewKeyEvent false
        }
        true
    }
    val button = @Composable {
        IconButton(onClick = { expanded = !expanded }, modifier = Modifier.focusRequester(buttonFocus)) {
            Icon(Icons.Default.ZoomIn, contentDescription = zoomLabel)
        }
    }
    val slider = @Composable { panelModifier: Modifier ->
        Column(panelModifier.widthIn(max = zoomSliderWidth)) {
            Slider(
                value = zoom,
                onValueChange = onZoomChange,
                modifier = Modifier.fillMaxWidth().focusRequester(sliderFocus)
                    .semantics { contentDescription = zoomLabel }
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(stringResource(id = "avatar_zoom_full_body"), style = MaterialTheme.typography.labelSmall)
                Text(stringResource(id = "avatar_zoom_waist_up"), style = MaterialTheme.typography.labelSmall)
            }
        }
    }
    if (showInMenu) {
        Box(modifier) {
            AdaptiveActionButton(
                icon = Icons.Default.ZoomIn,
                label = stringResource(id = "chat_action_zoom"),
                tooltip = zoomLabel,
                onClick = { expanded = !expanded }
            )
            DropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
                modifier = Modifier.widthIn(min = 180.dp)
            ) {
                slider(sliderKeys.align(Alignment.CenterHorizontally).padding(horizontal = 12.dp))
            }
        }
        return
    }

    Surface(
        modifier = modifier.then(sliderKeys),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 2.dp
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            button()
            AnimatedVisibility(expanded, enter = expandHorizontally(), exit = shrinkHorizontally()) {
                slider(Modifier.widthIn(max = zoomSliderWidth).padding(end = 10.dp, bottom = 6.dp))
            }
        }
    }
}
