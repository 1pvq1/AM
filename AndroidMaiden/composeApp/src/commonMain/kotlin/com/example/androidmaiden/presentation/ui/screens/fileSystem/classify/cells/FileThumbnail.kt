package com.example.androidmaiden.presentation.ui.screens.fileSystem.classify.cells

import com.example.androidmaiden.presentation.ui.screens.fileSystem.classify.ProtectedIcon
import com.example.androidmaiden.presentation.ui.screens.fileSystem.classify.archiveMetadataResolved
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import coil3.compose.AsyncImage
import com.example.androidmaiden.domain.model.FileItem
import com.example.androidmaiden.presentation.privacy.LocalPrivacy

@Composable
internal fun FileThumbnail(file: FileItem, fallback: Painter, modifier: Modifier, scale: ContentScale = ContentScale.Crop) {
    val privacy = LocalPrivacy.current
    val description = privacy.name(file.path, file.name)
    val archive = file.extension.lowercase() in setOf("apk", "aab", "apks", "xapk")
    if (archive && (privacy.hideMedia || privacy.hideIdentities)) {
        ProtectedIcon(modifier) { archiveMetadataResolved(file) }
    } else if (privacy.hideMedia) {
        Box(modifier, contentAlignment = Alignment.Center) {
            Icon(fallback, description, Modifier.size(32.dp))
        }
    } else {
        Box(modifier, contentAlignment = Alignment.Center) {
            var loaded by remember(file.path) { mutableStateOf(false) }
            var missing by remember(file.path) { mutableStateOf(false) }
            if (archive && missing) Icon(Icons.Default.HelpOutline, "Archive icon unavailable")
            else if (!loaded) Icon(fallback, null, Modifier.size(32.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            AsyncImage(model = file.path, contentDescription = description,
                modifier = Modifier.matchParentSize(), contentScale = scale,
                onSuccess = { loaded = true; missing = false }, onError = { loaded = false; missing = true })
        }
    }
}
