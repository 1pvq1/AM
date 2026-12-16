package com.example.androidmaiden.presentation.ui.screens.fileSystem

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.filled.*
import androidx.compose.ui.graphics.vector.ImageVector
import com.example.androidmaiden.domain.model.FileItem
import com.example.androidmaiden.domain.model.FileSysNode
import com.example.androidmaiden.domain.model.SubcategoryInfo

// Define a stable structure for Category definitions
data class CategoryDef(
    val name: String, val icon: ImageVector, val type: String
)

data class FileCategory(
    val name: String,
    val icon: ImageVector,
    val type: String,
    val count: Int? = null,
    val totalSizeBytes: Long? = null,
    val files: List<FileItem> = emptyList(),
    val subcategories: List<SubcategoryInfo> = emptyList()
)

internal object FileCategoryDefinitions {
    /**
     * Central source of truth for file category definitions.
     */
    val categoryDefinitions = listOf(
        CategoryDef("Images", Icons.Default.Image, "Images"),
        CategoryDef("Videos", Icons.Default.Videocam, "Videos"),
        CategoryDef("Audio", Icons.Default.MusicNote, "Audio"),
        CategoryDef("Documents", Icons.Default.Description, "Documents"),
        CategoryDef("APKs", Icons.Default.Android, "APKs"),
        CategoryDef("Archives", Icons.Default.Archive, "Archives"),
        CategoryDef("Thumbnails", Icons.Default.PhotoLibrary, "Thumbnails"),
    )

    /**
     * Specialized categories for analysis (Non-extension based).
     */
    val analysisDefinitions = listOf(
        CategoryDef("Large Files (> 50MB)", Icons.Default.DiscFull, "LargeFiles"),
        CategoryDef("Recent Files (Last 7 Days)", Icons.Default.Schedule, "RecentFiles"),
    )

    val otherDefinitions = listOf(
        CategoryDef("Apps", Icons.Default.Apps, "Apps"),
        CategoryDef("Other/Unknown Files", Icons.AutoMirrored.Filled.InsertDriveFile, "Other")
    )

    val all = categoryDefinitions + analysisDefinitions + otherDefinitions
}

/**
 * Internal data class for category mapping with FileSysNode support.
 */
private data class FileCategoryOfFileSysNode(
    val name: String,
    val icon: ImageVector,
    val type: String,
    val count: Int? = null,
    val totalSizeBytes: Long? = null,
    val files: List<FileSysNode> = emptyList()
)
