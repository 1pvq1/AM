package com.example.androidmaiden.presentation.ui.features.fileSys

import com.example.androidmaiden.presentation.ui.screens.fileSystem.formatWorkspaceSize
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.androidmaiden.core.util.*
import com.example.androidmaiden.presentation.ui.screens.fileSystem.StorageStats
import org.jetbrains.compose.ui.tooling.preview.Preview

/**
 * Preview for the storage summary header.
 */
@Preview
@Composable
fun PreviewStorageSummaryHeader() {
    val stats = StorageStats(
        totalSize = 1024L * 1024 * 1024,
        fileCount = 2048,
        folderCount = 4096
    )
    StorageSummaryHeader(stats)

}

/**
 * Header component displaying a summary of storage usage.
 */
@Composable
fun StorageSummaryHeader(stats: StorageStats) {
    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
        shape = MaterialTheme.shapes.large
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                Icons.Default.Storage,
                contentDescription = null,
                modifier = Modifier.size(40.dp),
                tint = MaterialTheme.colorScheme.onPrimaryContainer
            )
            Spacer(Modifier.width(16.dp))
            Column {
                Text(
                    text = "Total Storage Used",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.7f)
                )
                Text(
                    text = formatWorkspaceSize(stats.totalSize),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
                Text(
                    text = "${stats.fileCount} Files â€?${stats.folderCount} Folders",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                )
            }
        }
    }
}
