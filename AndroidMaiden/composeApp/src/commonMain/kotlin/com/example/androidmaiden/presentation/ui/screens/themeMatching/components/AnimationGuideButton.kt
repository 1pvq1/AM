package com.example.androidmaiden.presentation.ui.screens.themeMatching.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.HelpOutline
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.androidmaiden.domain.model.AvatarArtStyle
import com.example.androidmaiden.platform.stringResource

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AnimationGuideButton(artStyle: AvatarArtStyle, diagnostics: Boolean) {
    var open by remember { mutableStateOf(false) }
    val label = stringResource(id = "theme_animation_guide")
    val tooltip = rememberTooltipState()
    TooltipBox(
        positionProvider = TooltipDefaults.rememberPlainTooltipPositionProvider(),
        tooltip = { PlainTooltip { Text(label) } },
        state = tooltip
    ) {
        IconButton(onClick = {
            tooltip.dismiss()
            open = true
        }) {
            Icon(Icons.Outlined.HelpOutline, contentDescription = label)
        }
    }
    if (open) {
        Dialog(onDismissRequest = { open = false }) {
            Surface(
                modifier = Modifier.widthIn(max = 440.dp).fillMaxWidth(),
                shape = MaterialTheme.shapes.extraLarge,
                tonalElevation = 6.dp
            ) {
                Column(
                    Modifier.verticalScroll(rememberScrollState()).padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(label, style = MaterialTheme.typography.headlineSmall)
                    Text(
                        stringResource(id = when {
                            diagnostics -> "theme_guide_diagnostics"
                            artStyle.usesIllustrationRig -> "theme_guide_layered"
                            artStyle == AvatarArtStyle.ILLUSTRATION -> "theme_guide_illustration"
                            else -> "theme_guide_pixel"
                        }),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(stringResource(id = "theme_guide_preview"), style = MaterialTheme.typography.bodyMedium)
                    if (!diagnostics) {
                        Text(stringResource(id = "theme_guide_tree"), style = MaterialTheme.typography.bodyMedium)
                    }
                    TextButton(onClick = { open = false }, modifier = Modifier.align(Alignment.End)) {
                        Text(stringResource(id = "theme_guide_close"))
                    }
                }
            }
        }
    }
}
