package com.example.androidmaiden.presentation.ui.screens.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.ArrowDropUp
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import com.example.androidmaiden.platform.stringResource
import com.example.androidmaiden.presentation.ui.theme.core.AppSpacing

internal val LocalPickerInteraction = staticCompositionLocalOf<() -> Unit> { {} }

/** Keep the indicator and check outside the wrapping label. The whole row is one radio option. */
@Composable
internal fun <T> RichPicker(
    title: String,
    icon: ImageVector,
    selected: T,
    options: List<Pair<T, String>>,
    onSelect: (T) -> Unit,
    enabled: Boolean = true,
    fallback: String = "",
    subtitle: @Composable (T) -> String? = { null },
    indicator: @Composable (T) -> Unit = {}
) {
    var expanded by remember(enabled) { mutableStateOf(false) }
    val interact = LocalPickerInteraction.current
    val current = options.firstOrNull { it.first == selected }
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp)
                .clickable(enabled = enabled, onClickLabel = stringResource(
                    if (expanded) "settings_collapse" else "settings_expand"
                )) { interact(); expanded = !expanded }
                .padding(horizontal = AppSpacing.large, vertical = AppSpacing.medium),
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.medium),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, null)
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.bodyLarge)
                Text(current?.second ?: fallback, style = MaterialTheme.typography.bodyMedium,
                    color = if (enabled) colors.primary else colors.onSurfaceVariant)
            }
            if (current != null) Box(Modifier.clearAndSetSemantics {}) { indicator(selected) }
            if (enabled) Icon(if (expanded) Icons.Default.ArrowDropUp else Icons.Default.ArrowDropDown, null)
        }
        if (expanded) {
            Column(Modifier.selectableGroup().padding(horizontal = AppSpacing.small)) {
                options.forEach { (value, name) ->
                    val active = value == selected
                    Surface(shape = MaterialTheme.shapes.medium,
                        color = if (active) colors.secondaryContainer else colors.surfaceContainerLow) {
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                .selectable(active, role = Role.RadioButton) {
                                    expanded = false
                                    interact()
                                    if (!active) onSelect(value)
                                }
                                .padding(horizontal = AppSpacing.medium, vertical = AppSpacing.small),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(AppSpacing.small)
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(name, style = MaterialTheme.typography.bodyLarge)
                                subtitle(value)?.takeIf { it.isNotBlank() && it != name }?.let {
                                    Text(it, style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                            Box(Modifier.clearAndSetSemantics {}) { indicator(value) }
                            Box(Modifier.size(24.dp)) {
                                if (active) Icon(Icons.Default.Check, null)
                            }
                        }
                    }
                }
            }
        }
    }
}
