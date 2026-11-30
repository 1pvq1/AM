package com.example.androidmaiden.presentation.ui.screens.todo.components

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.androidmaiden.domain.model.TodoViewMode
import org.jetbrains.compose.ui.tooling.preview.Preview

/**
 * Top Header Bar component featuring marquee scrolling title, search overlay transition, view mode toggle switch, and a dual-purpose tool toggle switch.
 *
 * @param searchQuery Current search text query.
 * @param onSearchQueryChanged Callback when search text query is updated.
 * @param isSearchExpanded Search bar active expansion state.
 * @param onToggleSearchExpanded Callback when search expanded state changes.
 * @param isChipBarVisible Filter/tool chip bar visibility state.
 * @param onToggleChipBarVisible Callback when filter tool toggle button is clicked.
 * @param viewMode Current view mode (LIST or GROUPS).
 * @param onViewModeSelected Callback when view mode is toggled.
 */
@Composable
fun TodoHeaderBar(
    searchQuery: String,
    onSearchQueryChanged: (String) -> Unit,
    isSearchExpanded: Boolean,
    onToggleSearchExpanded: (Boolean) -> Unit,
    isChipBarVisible: Boolean,
    onToggleChipBarVisible: (Boolean) -> Unit,
    viewMode: TodoViewMode = TodoViewMode.LIST,
    onViewModeSelected: (TodoViewMode) -> Unit = {}
) {
    AnimatedContent(
        targetState = isSearchExpanded || searchQuery.isNotEmpty(),
        transitionSpec = {
            fadeIn(animationSpec = tween(220)) + expandHorizontally() togetherWith
                    fadeOut(animationSpec = tween(180)) + shrinkHorizontally()
        },
        label = "SearchHeaderAnimation",
        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
    ) { showSearch ->
        if (showSearch) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchQueryChanged,
                placeholder = { Text("Search tasks, tags, categories...") },
                leadingIcon = {
                    IconButton(onClick = {
                        onSearchQueryChanged("")
                        onToggleSearchExpanded(false)
                    }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Close search")
                    }
                },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { onSearchQueryChanged("") }) {
                            Icon(Icons.Default.Clear, contentDescription = "Clear search")
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )
        } else {
            Row(
                modifier = Modifier.fillMaxWidth().height(48.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .horizontalScroll(rememberScrollState())
                ) {
                    Text(
                        text = "Tasks & Reminders",
                        style = MaterialTheme.typography.headlineMedium,
                        maxLines = 1
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    /* Search Icon Button */
                    IconButton(onClick = { onToggleSearchExpanded(true) }) {
                        Icon(Icons.Default.Search, contentDescription = "Search tasks")
                    }

                    /* View Mode Toggle (List vs Groups) */
                    IconButton(onClick = {
                        onViewModeSelected(if (viewMode == TodoViewMode.LIST) TodoViewMode.GROUPS else TodoViewMode.LIST)
                    }) {
                        Icon(
                            imageVector = if (viewMode == TodoViewMode.LIST) Icons.Default.Folder else Icons.AutoMirrored.Filled.List,
                            contentDescription = if (viewMode == TodoViewMode.LIST) "Switch to Groups View" else "Switch to List View",
                            tint = if (viewMode == TodoViewMode.GROUPS) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    /* Dual-Purpose Filter/Tool Toggle Switch Button */
                    IconToggleButton(
                        checked = isChipBarVisible,
                        onCheckedChange = onToggleChipBarVisible,
                        colors = IconButtonDefaults.iconToggleButtonColors(
                            checkedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            checkedContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Default.Tune,
                            contentDescription = "Toggle filters and sorting"
                        )
                    }
                }
            }
        }
    }
}

/**
 * Preview for [TodoHeaderBar].
 */
@Preview
@Composable
fun TodoHeaderBarPreview() {
    MaterialTheme {
        TodoHeaderBar(
            searchQuery = "",
            onSearchQueryChanged = {},
            isSearchExpanded = false,
            onToggleSearchExpanded = {},
            isChipBarVisible = false,
            onToggleChipBarVisible = {}
        )
    }
}
