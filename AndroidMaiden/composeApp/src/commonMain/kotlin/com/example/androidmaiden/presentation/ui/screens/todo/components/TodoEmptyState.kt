package com.example.androidmaiden.presentation.ui.screens.todo.components

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.ui.tooling.preview.Preview

/**
 * Empty State Placeholder component displaying empty list or search query results messaging.
 *
 * @param searchQuery Active text search query string.
 * @param isTrash Flag indicating if current view is the Trash view.
 */
@Composable
fun TodoEmptyState(
    searchQuery: String,
    isTrash: Boolean
) {
    Box(
        modifier = Modifier.fillMaxSize().padding(32.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                imageVector = Icons.Default.CheckCircle,
                contentDescription = "Empty State",
                modifier = Modifier.size(64.dp),
                tint = MaterialTheme.colorScheme.outline
            )
            Spacer(Modifier.height(16.dp))
            Text(
                text = if (searchQuery.isNotBlank()) {
                    "No tasks matching '$searchQuery'"
                } else if (isTrash) {
                    "Recently Deleted is empty"
                } else {
                    "No tasks in this view"
                },
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/**
 * Preview for [TodoEmptyState].
 */
@Preview
@Composable
fun TodoEmptyStatePreview() {
    MaterialTheme {
        TodoEmptyState(
            searchQuery = "",
            isTrash = false
        )
    }
}
