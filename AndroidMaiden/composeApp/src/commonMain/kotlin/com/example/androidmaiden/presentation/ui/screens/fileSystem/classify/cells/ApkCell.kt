package com.example.androidmaiden.presentation.ui.screens.fileSystem.classify.cells

import com.example.androidmaiden.presentation.ui.screens.fileSystem.formatWorkspaceSize
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Android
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
import com.example.androidmaiden.domain.model.ApkSubcategory
import com.example.androidmaiden.domain.model.FileItem
import com.example.androidmaiden.presentation.ui.features.fileSys.ViewMode

/**
 * Item cell composable for APK files.
 * Extracts and displays the actual application icon from `.apk` / `.aab` files on Android,
 * falling back gracefully to the default Android vector icon on error or non-Android platforms.
 *
 * @param file The APK [FileItem] metadata.
 * @param viewMode Current layout view mode (LIST or GRID).
 * @param modifier Optional layout modifier.
 */
@Composable
fun APKCell(
    file: FileItem,
    viewMode: ViewMode,
    modifier: Modifier = Modifier
) {
    val subcategory = remember(file) { FileTypeUtils.getApkSubcategory(file) }
    val defaultPainter = rememberVectorPainter(Icons.Default.Android)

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
                        contentScale = ContentScale.Fit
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

                val badgeText = if (subcategory == ApkSubcategory.AAB_SPLIT) "AAB" else "APK"
                Text(
                    text = "$badgeText • ${formatWorkspaceSize(file.size)}",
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
                Text(
                    text = "${subcategory.displayName} • ${formatWorkspaceSize(file.size)} • ${formatDateTime(file.lastModified)}",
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
                        contentScale = ContentScale.Fit
                    )
                }
            },
            modifier = modifier
        )
    }
}
