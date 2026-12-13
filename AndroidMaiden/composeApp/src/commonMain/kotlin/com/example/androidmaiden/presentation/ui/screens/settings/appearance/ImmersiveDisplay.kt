package com.example.androidmaiden.presentation.ui.screens.settings.appearance

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.example.androidmaiden.platform.stringResource

internal data class ImmersiveDisplay(val enabled: Boolean, val onChange: (Boolean) -> Unit)

internal val LocalImmersiveDisplay = staticCompositionLocalOf<ImmersiveDisplay?> { null }

@Composable
internal fun ImmersiveDisplaySetting(display: ImmersiveDisplay) {
    Row(
        Modifier.fillMaxWidth().toggleable(display.enabled, role = Role.Switch, onValueChange = display.onChange)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f).padding(end = 16.dp)) {
            Text(stringResource("settings_immersive_display"), style = MaterialTheme.typography.bodyLarge)
            Text(
                stringResource("settings_immersive_display_summary"),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(display.enabled, onCheckedChange = null)
    }
}
