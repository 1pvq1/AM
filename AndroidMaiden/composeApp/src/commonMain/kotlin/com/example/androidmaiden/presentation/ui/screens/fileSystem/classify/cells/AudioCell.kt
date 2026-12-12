package com.example.androidmaiden.presentation.ui.screens.fileSystem.classify.cells

import com.example.androidmaiden.presentation.ui.screens.fileSystem.formatWorkspaceSize
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.example.androidmaiden.core.util.*
import com.example.androidmaiden.domain.model.AudioSubcategory
import com.example.androidmaiden.domain.model.FileItem
import com.example.androidmaiden.presentation.ui.features.fileSys.ViewMode

/**
 * Item cell composable for audio files with smart subcategory and embedded artwork display.
 * Displays local embedded album cover artwork if available; otherwise falls back to a category-specific default audio icon.
 *
 * @param file The audio [FileItem] metadata.
 * @param viewMode Current layout view mode (LIST or GRID).
 * @param modifier Optional layout modifier.
 */
@Composable
fun AudioCell(
    file: FileItem,
    viewMode: ViewMode,
    modifier: Modifier = Modifier
) {
    val subcategory = remember(file) { FileTypeUtils.getAudioSubcategory(file) }

    val defaultIcon = when (subcategory) {
        AudioSubcategory.RECORDINGS -> Icons.Default.Mic
        AudioSubcategory.RINGTONES -> Icons.Default.Notifications
        AudioSubcategory.PODCASTS_AUDIOBOOKS -> Icons.AutoMirrored.Filled.MenuBook
        else -> Icons.Default.Audiotrack
    }
    val defaultPainter = rememberVectorPainter(defaultIcon)

    if (viewMode == ViewMode.GRID) {
        ElevatedCard(
            modifier = modifier
                .fillMaxWidth()
                .padding(2.dp),
            shape = MaterialTheme.shapes.medium
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier
                    .padding(8.dp)
                    .fillMaxWidth()
            ) {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    modifier = Modifier.size(46.dp)
                ) {
                    AsyncImage(
                        model = file.path,
                        contentDescription = file.name,
                        placeholder = defaultPainter,
                        error = defaultPainter,
                        fallback = defaultPainter,
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(MaterialTheme.shapes.medium),
                        contentScale = ContentScale.Crop
                    )
                }

                Text(
                    text = file.name,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )

                val artistText = file.artist ?: subcategory.displayName
                Text(
                    text = "$artistText • ${formatWorkspaceSize(file.size)}",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    color = MaterialTheme.colorScheme.outline,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    } else {
        ListItem(
            headlineContent = {
                Text(
                    text = file.name,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    fontWeight = FontWeight.Medium
                )
            },
            supportingContent = {
                val author = file.artist ?: subcategory.displayName
                val album = file.album ?: ""
                val albumText = if (album.isNotBlank()) " • $album" else ""
                val bitrateText = file.bitrate?.let { " • ${it / 1000}kbps" } ?: ""
                val durationText = file.duration?.let { " • ${formatDuration(it)}" } ?: ""
                Text(
                    text = "$author$albumText$bitrateText$durationText • ${formatWorkspaceSize(file.size)}",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            },
            leadingContent = {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    modifier = Modifier.size(42.dp)
                ) {
                    AsyncImage(
                        model = file.path,
                        contentDescription = file.name,
                        placeholder = defaultPainter,
                        error = defaultPainter,
                        fallback = defaultPainter,
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(MaterialTheme.shapes.small),
                        contentScale = ContentScale.Crop
                    )
                }
            },
            trailingContent = {
                val durationText = file.duration?.let { formatDuration(it) } ?: ""
                if (durationText.isNotBlank()) {
                    Text(durationText, style = MaterialTheme.typography.labelSmall)
                }
            },
            modifier = modifier
        )
    }
}
