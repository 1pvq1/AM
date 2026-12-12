package com.example.androidmaiden.presentation.ui.features.character

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccessibilityNew
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Face
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.example.androidmaiden.platform.stringResource
import kotlin.math.abs

internal val AvatarZoomInset = 8.dp

internal class AvatarFramingState {
    var zoom by mutableFloatStateOf(AvatarFraming.FULL_BODY.zoom)
        private set
    private var animate by mutableStateOf(false)

    fun select(preset: AvatarFraming) {
        animate = true
        zoom = preset.zoom
    }

    fun adjust(value: Float) {
        animate = false
        zoom = value.coerceIn(0f, 1f)
    }

    @Composable
    fun cameraZoom(): Float = animateFloatAsState(
        zoom, animationSpec = if (animate) tween(180) else snap(), label = "Avatar framing"
    ).value
}

private val AvatarFraming.icon
    get() = when (this) {
        AvatarFraming.FULL_BODY -> Icons.Outlined.AccessibilityNew
        AvatarFraming.WAIST_UP -> Icons.Outlined.PersonOutline
        AvatarFraming.AVATAR -> Icons.Outlined.Face
    }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AvatarZoomControl(framing: AvatarFramingState, modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    var restoreFocus by remember { mutableStateOf(false) }
    val anchor = remember { FocusRequester() }
    val firstPreset = remember { FocusRequester() }
    val tooltip = rememberTooltipState()
    val label = stringResource(id = "avatar_framing")
    val nearest = AvatarFraming.entries.minBy { abs(it.zoom - framing.zoom) }
    val selectedPreset = nearest.takeIf { abs(it.zoom - framing.zoom) < 0.001f }
    val currentFraming = stringResource(id = selectedPreset?.labelId ?: "avatar_zoom_custom")
    LaunchedEffect(open) {
        if (!open && restoreFocus) {
            restoreFocus = false
            withFrameNanos { }
            anchor.requestFocus()
        }
    }
    Box(modifier) {
        TooltipBox(
            positionProvider = TooltipDefaults.rememberPlainTooltipPositionProvider(),
            tooltip = { PlainTooltip { Text(label) } },
            state = tooltip
        ) {
            IconButton(
                onClick = {
                    tooltip.dismiss()
                    restoreFocus = true
                    open = true
                },
                modifier = Modifier.focusRequester(anchor).semantics { stateDescription = currentFraming }
            ) {
                Icon(nearest.icon, contentDescription = label)
            }
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, modifier = Modifier.width(224.dp)) {
            LaunchedEffect(Unit) { firstPreset.requestFocus() }
            AvatarFraming.entries.forEach { preset ->
                val selected = preset == selectedPreset
                DropdownMenuItem(
                    text = { Text(stringResource(id = preset.labelId)) },
                    leadingIcon = { Icon(preset.icon, contentDescription = null) },
                    trailingIcon = if (selected) {
                        { Icon(Icons.Outlined.Check, contentDescription = null) }
                    } else null,
                    modifier = (if (preset == AvatarFraming.FULL_BODY) Modifier.focusRequester(firstPreset) else Modifier)
                        .semantics {
                            role = Role.Button
                            this.selected = selected
                        },
                    onClick = { framing.select(preset) }
                )
            }
            HorizontalDivider()
            val fineZoom = stringResource(id = "avatar_zoom")
            Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                Text(fineZoom, style = MaterialTheme.typography.labelMedium)
                Slider(
                    value = framing.zoom,
                    onValueChange = framing::adjust,
                    modifier = Modifier.fillMaxWidth()
                        .semantics { contentDescription = fineZoom }
                        .onPreviewKeyEvent { event ->
                            if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            val zoom = when (event.key) {
                                Key.DirectionLeft, Key.DirectionDown -> framing.zoom - 0.05f
                                Key.DirectionRight, Key.DirectionUp -> framing.zoom + 0.05f
                                Key.MoveHome -> 0f
                                Key.MoveEnd -> 1f
                                else -> return@onPreviewKeyEvent false
                            }
                            framing.adjust(zoom)
                            true
                        }
                )
            }
        }
    }
}
