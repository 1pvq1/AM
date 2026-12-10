package com.example.androidmaiden.presentation.ui.screens.themeMatching.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.androidmaiden.domain.character.ActionCategory
import com.example.androidmaiden.domain.character.ActionId
import com.example.androidmaiden.domain.character.ActionVariant
import com.example.androidmaiden.domain.character.BoundAction
import com.example.androidmaiden.platform.stringResource
import com.example.androidmaiden.presentation.ui.features.character.layeredWaveLabel

private enum class ActionFilter(val labelId: String) {
    ALL("theme_action_all"),
    PLAYABLE("theme_action_playable"),
    PLANNED("theme_action_planned")
}

private data class LibraryEntry(val variant: ActionVariant, val status: ActionFilter, val action: BoundAction? = null)

@Composable
fun ActionLibraryCard(
    selectedAction: ActionId,
    onActionSelected: (ActionId) -> Unit,
    isPlaying: Boolean,
    onPlayPauseToggle: () -> Unit,
    speedScale: Float,
    onSpeedScaleChange: (Float) -> Unit,
    actions: List<BoundAction>,
    plannedActions: List<ActionVariant>,
    playbackEnabled: Boolean,
    showFilters: Boolean,
    title: String = stringResource(id = "avatar_action_library")
) {
    var filter by remember { mutableStateOf(ActionFilter.ALL) }
    val expandedCategories = remember { mutableStateMapOf<ActionCategory, Boolean>() }
    val expandedFamilies = remember { mutableStateMapOf<Pair<ActionCategory, String>, Boolean>() }
    val groups = remember(actions, plannedActions, filter, showFilters) {
        val entries = actions.map { LibraryEntry(it.variant, ActionFilter.PLAYABLE, it) } +
            plannedActions.map { LibraryEntry(it, ActionFilter.PLANNED) }
        entries.filter { !showFilters || filter == ActionFilter.ALL || filter == it.status }
            .groupBy { it.variant.id.category }
            .mapValues { (_, entries) -> entries.groupBy { it.variant.id.action } }
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            PlaybackControls(isPlaying, speedScale, playbackEnabled, onPlayPauseToggle, onSpeedScaleChange)
            HorizontalDivider()
            if (showFilters) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ActionFilter.entries.forEach { option ->
                        FilterChip(
                            selected = filter == option,
                            onClick = { filter = option },
                            label = { Text(stringResource(id = option.labelId)) }
                        )
                    }
                }
            }

            if (groups.isEmpty()) {
                Text(
                    stringResource(id = "theme_action_empty"),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            ActionCategory.entries.forEach { category ->
                val families = groups[category] ?: return@forEach
                val categoryOpen = expandedCategories[category] ?: (selectedAction.category == category)
                key(category) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        ActionBranch(stringResource(id = category.labelId), categoryOpen) {
                            expandedCategories[category] = !categoryOpen
                        }
                        if (categoryOpen) {
                            Column(Modifier.padding(start = 16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                families.forEach { (family, variants) ->
                                    key(family) {
                                        val familyKey = category to family
                                        val open = expandedFamilies[familyKey] ?: variants.any { it.variant.id == selectedAction }
                                        ActionFamily(family, variants, open, selectedAction, onActionSelected) {
                                        expandedFamilies[familyKey] = !open
                                    }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private val actionWordBoundary = Regex("([a-z0-9])([A-Z])")

@Composable
private fun ActionFamily(
    family: String,
    variants: List<LibraryEntry>,
    expanded: Boolean,
    selectedAction: ActionId,
    onSelected: (ActionId) -> Unit,
    onToggle: () -> Unit
) {
    if (variants.size == 1) {
        val entry = variants.single()
        ActionEntry(entry, entry.variant.id == selectedAction, { onSelected(entry.variant.id) }, Modifier.fillMaxWidth())
        return
    }
    ActionBranch(family.replace(actionWordBoundary, "$1 $2"), expanded, onToggle)
    if (expanded) {
        Column(Modifier.padding(start = 16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            variants.forEach { entry ->
                val id = entry.variant.id
                key(id) {
                    ActionEntry(entry, id == selectedAction, { onSelected(id) }, Modifier.fillMaxWidth())
                }
            }
        }
    }
}

@Composable
private fun ActionBranch(label: String, expanded: Boolean, onToggle: () -> Unit) {
    val stateLabel = stringResource(id = if (expanded) "theme_action_expanded" else "theme_action_collapsed")
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onToggle)
            .semantics { stateDescription = stateLabel }.padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            if (expanded) Icons.Default.ExpandMore else Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            modifier = Modifier.size(20.dp)
        )
        Text(label, style = MaterialTheme.typography.titleSmall)
    }
}

@Composable
private fun ActionEntry(entry: LibraryEntry, selected: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    OutlinedCard(
        onClick = onClick,
        modifier = modifier.semantics { this.selected = selected },
        colors = CardDefaults.outlinedCardColors(
            containerColor = if (selected) colors.primaryContainer else colors.surface,
            contentColor = if (selected) colors.onPrimaryContainer else colors.onSurface
        ),
        border = BorderStroke(1.dp, if (selected) colors.primary else colors.outlineVariant)
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
            val label = entry.action?.let { layeredWaveLabel(it) } ?: entry.variant.label
            Text(label, style = MaterialTheme.typography.titleSmall)
            Text(stringResource(id = entry.status.labelId), style = MaterialTheme.typography.labelMedium)
            Text(
                entry.variant.description,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun PlaybackControls(
    isPlaying: Boolean,
    speedScale: Float,
    enabled: Boolean,
    onPlayPauseToggle: () -> Unit,
    onSpeedScaleChange: (Float) -> Unit
) {
    val playing = isPlaying && enabled
    val speedLabel = stringResource(id = "theme_action_speed")
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        FilledIconButton(onClick = onPlayPauseToggle, enabled = enabled) {
            Icon(
                if (playing) Icons.Default.Pause else Icons.Default.PlayArrow,
                contentDescription = stringResource(id = if (playing) "theme_action_pause" else "theme_action_play")
            )
        }
        Text(
            stringResource(id = if (playing) "theme_action_playing" else "theme_action_paused"),
            style = MaterialTheme.typography.bodyMedium
        )
        Spacer(Modifier.weight(1f))
        Icon(Icons.Default.Speed, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Slider(
            value = speedScale,
            onValueChange = onSpeedScaleChange,
            enabled = enabled,
            valueRange = 0.2f..2.5f,
            modifier = Modifier.widthIn(max = 144.dp).weight(2f).semantics { contentDescription = speedLabel }
        )
        Text("${(speedScale * 100).toInt()}%", Modifier.width(42.dp), style = MaterialTheme.typography.bodySmall)
    }
}

private val ActionCategory.labelId: String
    get() = when (this) {
        ActionCategory.IDLE -> "theme_action_category_idle"
        ActionCategory.IDLE_ACTIVITY -> "theme_action_category_activity"
        ActionCategory.ETIQUETTE -> "theme_action_category_etiquette"
        ActionCategory.REACTION -> "theme_action_category_reaction"
        ActionCategory.LOCOMOTION -> "theme_action_category_locomotion"
        ActionCategory.EXPRESSIONS -> "theme_action_category_expressions"
    }
