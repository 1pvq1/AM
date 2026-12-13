@file:OptIn(ExperimentalTime::class)
package com.example.androidmaiden.presentation.ui.features.panel

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import com.example.androidmaiden.platform.stringResource
import com.example.androidmaiden.presentation.ui.theme.core.AppSpacing
import com.example.androidmaiden.presentation.ui.theme.core.withTabularFigures
import androidx.compose.ui.unit.dp
import com.example.androidmaiden.domain.model.*
import com.example.androidmaiden.presentation.ui.screens.todo.TodoHomeState
import com.example.androidmaiden.presentation.ui.screens.todo.TodoViewModel
import androidx.lifecycle.compose.*
import org.jetbrains.compose.ui.tooling.preview.Preview
import kotlin.time.*

/**
 * A panel displaying a summary of current tasks.
 *
 * @param viewModel TodoViewModel providing reactive tasks UI state.
 */
@Composable
fun PanelOfTask(viewModel: TodoViewModel) {
    val state by viewModel.homeState.collectAsStateWithLifecycle()
    TaskPanelContent(state, viewModel::toggleChecked)
}

/** Displays the first few active tasks as an independent home summary. */
@Composable
internal fun TaskPanelContent(uiState: TodoHomeState, onChecked: (TodoItem, Boolean) -> Unit) {
    val total = uiState.totalCount
    val done = uiState.completedCount
    val remaining = total - done - uiState.items.size
    Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.fillMaxWidth().padding(AppSpacing.large), verticalArrangement = Arrangement.spacedBy(AppSpacing.small)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource("home_daily_tasks"), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                if (total > 0) {
                    Text("$done / $total", style = MaterialTheme.typography.titleMedium.withTabularFigures(),
                        color = MaterialTheme.colorScheme.primary)
                }
            }
            if (uiState.isLoading) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
            } else if (total > 0) {
                LinearProgressIndicator(progress = { done.toFloat() / total }, modifier = Modifier.fillMaxWidth())
            }
            uiState.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            if (!uiState.isLoading && uiState.error == null && uiState.items.isEmpty()) {
                Text(stringResource(if (total == 0) "home_empty" else "home_complete"),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            uiState.items.forEach { task ->
                key(task.id) { TaskPreviewItem(task) { onChecked(task, it) } }
            }
            if (remaining > 0) {
                Text(stringResource("home_more") + "  " + remaining,
                    style = MaterialTheme.typography.labelLarge.withTabularFigures(),
                    color = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

@Composable
fun TaskPreviewItem(task: TodoItem, onCheckedChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp)
            .toggleable(task.isChecked, role = Role.Checkbox, onValueChange = onCheckedChange),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(AppSpacing.medium)
    ) {
        Checkbox(checked = task.isChecked, onCheckedChange = null)
        Text(task.text, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/** Preview for a populated independent home task list. */
@Preview
@Composable
private fun ActiveTaskPanelPreview() {
    val task = TodoItem(id = 1, text = "Review weekly notes", createdAt = Instant.fromEpochMilliseconds(0))
    MaterialTheme { TaskPanelContent(TodoHomeState(listOf(task), 2, 1, false)) { _, _ -> } }
}

/** Preview for the home panel when all tasks are complete. */
@Preview
@Composable
private fun EmptyTaskPanelPreview() {
    MaterialTheme { TaskPanelContent(TodoHomeState(isLoading = false)) { _, _ -> } }
}
