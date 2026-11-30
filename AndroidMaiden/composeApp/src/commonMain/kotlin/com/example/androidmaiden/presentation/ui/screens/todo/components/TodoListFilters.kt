package com.example.androidmaiden.presentation.ui.screens.todo.components

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.androidmaiden.domain.model.*
import com.example.androidmaiden.presentation.ui.screens.todo.TodoUiState

/** Shows composable category, priority, and multi-tag filters. */
@Composable
internal fun TodoListFilters(
    state: TodoUiState,
    onCategory: (String?) -> Unit,
    onPriority: (TodoPriority?) -> Unit,
    onTag: (String) -> Unit
) {
    var showCategories by remember { mutableStateOf(false) }
    var showPriorities by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box {
            FilterChip(state.query.category != null, { showCategories = true }, { Text(state.query.category ?: "Category") })
            DropdownMenu(showCategories, { showCategories = false }) {
                DropdownMenuItem(text = { Text("All categories") }, onClick = {
                    onCategory(null)
                    showCategories = false
                })
                (state.categories + listOfNotNull(state.query.category)).distinctBy(String::lowercase).forEach { category ->
                    DropdownMenuItem(text = { Text(category) }, onClick = {
                        onCategory(category)
                        showCategories = false
                    })
                }
            }
        }
        Box {
            FilterChip(state.query.priority != null, { showPriorities = true }, { Text(state.query.priority?.name ?: "Priority") })
            DropdownMenu(showPriorities, { showPriorities = false }) {
                DropdownMenuItem(text = { Text("All priorities") }, onClick = {
                    onPriority(null)
                    showPriorities = false
                })
                TodoPriority.entries.forEach { priority ->
                    DropdownMenuItem(text = { Text(priority.name) }, onClick = {
                        onPriority(priority)
                        showPriorities = false
                    })
                }
            }
        }
        (state.tags + state.query.tags).distinctBy(String::lowercase).forEach { tag ->
            FilterChip(
                selected = state.query.tags.any { it.equals(tag, ignoreCase = true) },
                onClick = { onTag(tag) },
                label = { Text(tag) }
            )
        }
    }
}
