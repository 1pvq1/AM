package com.example.androidmaiden.presentation.ui.screens.todo.components

import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.androidmaiden.domain.usecase.*
import com.example.androidmaiden.presentation.ui.screens.todo.TodoPlanningActions
import com.example.androidmaiden.presentation.ui.screens.todo.TodoUiState
import org.jetbrains.compose.ui.tooling.preview.Preview

/**
 * Collapsible Chip Bar component containing status filter chips, sort order dropdown menu, and category/tag filters.
 *
 * @param isVisible Flag controlling bar visibility expansion.
 * @param uiState Reactive task UI state.
 * @param onFilterSelected Callback when view status filter chip is clicked.
 * @param onSortOrderSelected Callback when task sort criterion is selected.
 * @param actions Planning actions for category/tag filtering.
 */
@Composable
fun TodoCollapsibleFilterBar(
    isVisible: Boolean,
    uiState: TodoUiState,
    onFilterSelected: (TodoFilter) -> Unit,
    onSortOrderSelected: (TodoSortOrder) -> Unit,
    actions: TodoPlanningActions = TodoPlanningActions()
) {
    val isTrash = uiState.selectedFilter == TodoFilter.TRASH

    AnimatedVisibility(
        visible = isVisible,
        enter = fadeIn() + expandVertically(),
        exit = fadeOut() + shrinkVertically()
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TodoFilter.entries.forEach { filter ->
                    FilterChip(
                        selected = uiState.selectedFilter == filter,
                        onClick = { onFilterSelected(filter) },
                        label = { Text(filter.label) }
                    )
                }

                Spacer(Modifier.width(8.dp))

                /* Sort Options Dropdown in Chip Bar */
                var sortExpanded by remember { mutableStateOf(false) }
                Box {
                    AssistChip(
                        onClick = { sortExpanded = true },
                        label = { Text("Sort: ${uiState.sortOrder.label}") },
                        trailingIcon = { Icon(Icons.Default.ArrowDropDown, contentDescription = "Sort Menu") }
                    )
                    DropdownMenu(
                        expanded = sortExpanded,
                        onDismissRequest = { sortExpanded = false }
                    ) {
                        TodoSortOrder.entries.forEach { sort ->
                            DropdownMenuItem(
                                text = { Text("Sort by ${sort.label}") },
                                onClick = {
                                    onSortOrderSelected(sort)
                                    sortExpanded = false
                                }
                            )
                        }
                    }
                }
            }

            if (!isTrash) TodoListFilters(uiState, actions.category, actions.priority, actions.tag)
        }
    }
}

/**
 * Preview for [TodoCollapsibleFilterBar].
 */
@Preview
@Composable
fun TodoCollapsibleFilterBarPreview() {
    MaterialTheme {
        TodoCollapsibleFilterBar(
            isVisible = true,
            uiState = TodoUiState(),
            onFilterSelected = {},
            onSortOrderSelected = {}
        )
    }
}
