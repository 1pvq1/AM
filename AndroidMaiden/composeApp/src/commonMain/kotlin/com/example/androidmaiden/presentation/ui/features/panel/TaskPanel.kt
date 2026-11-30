@file:OptIn(ExperimentalTime::class)
package com.example.androidmaiden.presentation.ui.features.panel

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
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
private fun TaskPanelContent(uiState: TodoHomeState, onChecked: (TodoItem, Boolean) -> Unit) {
    val previewTasks = uiState.items
    val remaining = uiState.totalCount - uiState.completedCount - previewTasks.size

    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.fillMaxWidth().padding(8.dp)
    ) {
        OutlinedCard(
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = if (uiState.totalCount == 0) "Tasks" else "Tasks (${uiState.completedCount}/${uiState.totalCount})",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )

                uiState.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                if (uiState.isLoading) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                } else if (previewTasks.isEmpty()) {
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "No active tasks",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                } else {
                    previewTasks.forEach { task ->
                        TaskPreviewItem(
                            task = task,
                            onCheckedChange = { checked ->
                                onChecked(task, checked)
                            }
                        )
                    }

                    if (remaining > 0) {
                        Text(
                            text = "... and $remaining more tasks",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.align(Alignment.End).padding(top = 4.dp)
                        )
                    }
                }
            }
        }
    }
}

/**
 * A simplified list item for task preview.
 *
 * @param task Target task item preview.
 * @param onCheckedChange Callback when check box is toggled.
 */
@Composable
fun TaskPreviewItem(task: TodoItem, onCheckedChange: (Boolean) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth()
    ) {
        Checkbox(
            checked = task.isChecked,
            onCheckedChange = onCheckedChange
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = task.text,
            style = MaterialTheme.typography.bodyLarge,
            color = if (task.isChecked)
                MaterialTheme.colorScheme.outline
            else
                MaterialTheme.colorScheme.onSurface,
            maxLines = 1
        )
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
