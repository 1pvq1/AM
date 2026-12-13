package com.example.androidmaiden.presentation.ui.screens.settings.appearance

import androidx.compose.foundation.layout.*
import com.example.androidmaiden.platform.stringResource
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.androidmaiden.domain.model.*
import com.example.androidmaiden.presentation.ui.components.*
import org.jetbrains.compose.ui.tooling.preview.*

/** Lets the user preview and apply the same artwork to navigation and the running Dock icon. */
@Composable
internal fun AppIconSetting(icon: AppIcon, onSelect: (AppIcon) -> Unit) {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource("settings_app_icon"), style = MaterialTheme.typography.bodyLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AppIcon.entries.forEach { choice ->
                FilterChip(
                    selected = icon == choice, onClick = { onSelect(choice) },
                    leadingIcon = { AppIconArtwork(choice, null, Modifier.size(24.dp)) },
                    label = { Text(choice.label) }
                )
            }
        }
    }
}

/** Previews the picker with an alternate icon already selected. */
@Preview
@Composable
private fun AppIconSettingPreview() {
    MaterialTheme { AppIconSetting(AppIcon.KMP, {}) }
}
