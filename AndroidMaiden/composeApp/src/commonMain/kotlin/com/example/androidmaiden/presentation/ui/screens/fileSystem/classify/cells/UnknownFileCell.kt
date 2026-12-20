package com.example.androidmaiden.presentation.ui.screens.fileSystem.classify.cells

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import com.example.androidmaiden.data.local.AppSource
import com.example.androidmaiden.data.repository.packageFromFolder
import com.example.androidmaiden.domain.model.FileItem
import com.example.androidmaiden.presentation.privacy.LocalPrivacy
import com.example.androidmaiden.presentation.ui.screens.fileSystem.classify.AppIdentity
import com.example.androidmaiden.presentation.ui.screens.fileSystem.formatWorkspaceSize
import com.example.androidmaiden.presentation.ui.theme.core.AppSpacing
import com.example.androidmaiden.presentation.ui.theme.core.withTabularFigures

@Composable
internal fun UnknownFileCell(file: FileItem, source: AppSource?, grid: Boolean, modifier: Modifier) {
    val privacy = LocalPrivacy.current
    val pkg = source?.packageName ?: packageFromFolder(file.path)
    val folder = file.parentPath.substringAfterLast('/').ifBlank { "Storage" }
    val origin = when {
        source != null -> privacy.app(source.packageName, source.displayName)
        pkg != null -> "Folder · " + privacy.app(pkg, pkg)
        privacy.hidePaths || privacy.hideNames || privacy.hideIdentities -> "Folder"
        else -> "Folder · $folder"
    }
    val name = privacy.name(file.path, file.name)
    val detail = MaterialTheme.typography.bodySmall.withTabularFigures()
    if (grid) {
        Surface(modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainer) {
            Column(Modifier.padding(AppSpacing.small), horizontalAlignment = Alignment.CenterHorizontally) {
                AppIdentity(pkg)
                Text(name, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("Unknown type", style = detail, color = MaterialTheme.colorScheme.primary)
                Text(origin, style = detail, minLines = 2, maxLines = 2, textAlign = androidx.compose.ui.text.style.TextAlign.Center, overflow = TextOverflow.Ellipsis)
                Text(formatWorkspaceSize(file.size), style = detail)
            }
        }
    } else ListItem(
        modifier = modifier,
        leadingContent = { AppIdentity(pkg) },
        headlineContent = { Text(name, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        supportingContent = {
            Column {
                Text("Unknown type · ${formatWorkspaceSize(file.size)}", style = detail)
                Text(origin, style = detail, color = MaterialTheme.colorScheme.primary)
            }
        }
    )
}
