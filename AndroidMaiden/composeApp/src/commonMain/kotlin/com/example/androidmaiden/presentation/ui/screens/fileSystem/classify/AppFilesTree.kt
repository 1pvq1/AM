package com.example.androidmaiden.presentation.ui.screens.fileSystem.classify

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextDirection
import com.example.androidmaiden.data.repository.AppFilesRepository
import com.example.androidmaiden.data.repository.AppTree
import com.example.androidmaiden.presentation.ui.screens.fileSystem.LocalRequestFileAccess
import com.example.androidmaiden.presentation.ui.screens.fileSystem.LocalStageFile
import com.example.androidmaiden.presentation.ui.screens.fileSystem.formatFileNumber
import com.example.androidmaiden.presentation.ui.screens.fileSystem.formatWorkspaceSize
import com.example.androidmaiden.presentation.ui.theme.core.AppSpacing
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import org.koin.compose.koinInject

private sealed interface TreeState {
    data object Loading : TreeState
    data object Failed : TreeState
    data class Loaded(val tree: AppTree) : TreeState
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AppFilesPage(volume: String?, onBack: () -> Unit) {
    val repository = koinInject<AppFilesRepository>()
    var retry by remember { mutableIntStateOf(0) }
    val state by key(volume, retry) {
        remember {
            repository.observe(volume).map<AppTree, TreeState> { TreeState.Loaded(it) }
                .catch { emit(TreeState.Failed) }
        }.collectAsState(TreeState.Loading)
    }
    Scaffold(topBar = {
        TopAppBar(title = { Text("Apps") }, navigationIcon = {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
        }, actions = { TextButton(onClick = { retry++ }) { Text("Reload") } })
    }) { padding ->
        Column(Modifier.padding(padding)) {
            when (val current = state) {
                TreeState.Loading -> LinearProgressIndicator(Modifier.fillMaxWidth())
                TreeState.Failed -> Text("Could not load app files. Try Reload.", Modifier.padding(AppSpacing.large))
                is TreeState.Loaded -> AppFilesTree(current.tree)
            }
        }
    }
}

@Composable
internal fun AppFilesTree(tree: AppTree, initiallyExpanded: String? = null) {
    val stage = LocalStageFile.current
    val access = LocalRequestFileAccess.current
    var expanded by rememberSaveable { mutableStateOf(initiallyExpanded) }
    val groups = remember(tree) { tree.branches.groupBy { it.app.category } }
    val metrics = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum", textDirection = TextDirection.ContentOrLtr)
    LazyColumn(Modifier.padding(horizontal = AppSpacing.medium)) {
        if (tree.partial || groups.isEmpty()) item {
            Text(if (groups.isEmpty()) "No indexed files could be linked to apps. Refresh Classify to update the index."
                else "Some app information is unavailable.", Modifier.padding(vertical = AppSpacing.small))
            if (access != null) TextButton(onClick = access) { Text("Storage access") }
        }
        for ((category, branches) in groups) {
            item(key = "category:$category") {
                Text(category, Modifier.padding(vertical = AppSpacing.medium),
                    style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
            }
            for (branch in branches) {
                val open = expanded == branch.packageName
                item(key = branch.packageName) {
                    Surface(
                        onClick = { expanded = if (open) null else branch.packageName },
                        shape = MaterialTheme.shapes.medium,
                        color = if (open) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth().padding(vertical = AppSpacing.tiny)
                    ) {
                        ListItem(
                            colors = ListItemDefaults.colors(containerColor = androidx.compose.ui.graphics.Color.Transparent),
                            headlineContent = { Text(branch.app.name) },
                            supportingContent = {
                                Column {
                                    if (branch.app.name != branch.packageName) Text(branch.packageName, style = metrics)
                                    val count = if (branch.files.size == 1) "1 file" else "${formatFileNumber(branch.files.size)} files"
                                    Text("$count · ${formatWorkspaceSize(branch.bytes)}", style = metrics)
                                }
                            },
                            trailingContent = {
                                Icon(if (open) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                    if (open) "Collapse files" else "Expand files")
                            }
                        )
                    }
                }
                if (open) items(branch.files, key = { "${branch.packageName}:${it.path}" }) { file ->
                    ListItem(
                        modifier = Modifier.padding(start = AppSpacing.large),
                        headlineContent = { Text(file.path.substringAfterLast('/')) },
                        supportingContent = {
                            Column {
                                Text(file.path.substringBeforeLast('/'), style = metrics.copy(textDirection = TextDirection.Ltr))
                                Text("${file.evidence} · ${formatWorkspaceSize(file.size)}", style = metrics)
                            }
                        },
                        trailingContent = stage?.let { add -> { TextButton(onClick = { add(file.path) }) { Text("Stage") } } }
                    )
                }
            }
        }
    }
}
