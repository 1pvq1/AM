package com.example.androidmaiden.presentation.ui.screens.fileSystem

import com.example.androidmaiden.presentation.privacy.LocalPrivacy
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.androidmaiden.core.util.formatDateTime

enum class FileContentState { Loading, Scanning, Populated, Cached, Empty, Partial, PermissionLimited, Unavailable, Error }

fun fileContentState(status: String?, count: Int, loading: Boolean, verifiedCount: Int? = null): FileContentState = when {
    loading && status != null && status != "Pending" -> FileContentState.Scanning
    status == "Restricted" -> FileContentState.PermissionLimited
    status == "Partial" -> FileContentState.Partial
    status == "Unavailable" || status == "Missing" -> FileContentState.Unavailable
    status == "Error" || status == "Interrupted" -> FileContentState.Error
    status == "Ready" && verifiedCount == 0 -> FileContentState.Empty
    status == "Ready" -> FileContentState.Populated
    count > 0 -> FileContentState.Cached
    else -> FileContentState.Loading
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FileContentStatus(
    state: FileContentState,
    status: String?,
    verifiedAt: Long?,
    onRefresh: (() -> Unit)? = null,
    requestAccess: (() -> Unit)? = null,
    attemptAt: Long? = null,
    scope: String? = null,
    reason: String? = null,
    timeLabel: String = "Last verified"
) {
    var details by remember { mutableStateOf(false) }
    val label = when (state) {
        FileContentState.Loading -> "Awaiting scan"
        FileContentState.Scanning -> "Scanning"
        FileContentState.Populated -> "Indexed"
        FileContentState.Cached -> "Cached"
        FileContentState.Empty -> "Verified empty"
        FileContentState.Partial -> "Partial results"
        FileContentState.PermissionLimited -> "Restricted"
        FileContentState.Unavailable -> "Unavailable"
        FileContentState.Error -> "Scan failed"
    }
    val canRequest = requestAccess != null &&
        (status == null || status == "Pending" || status == "Partial" || status == "Restricted") &&
        reason !in setOf("ProtectedPath", "ReadOnlyMount", "VolumeUnavailable")
    Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Row(
            Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AssistChip(
                onClick = { details = true },
                label = { Text(label) }
            )
            if (verifiedAt != null) {
                Text("$timeLabel ${formatDateTime(verifiedAt)}",
                    Modifier.weight(1f).padding(start = 8.dp),
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"))
            } else Spacer(Modifier.weight(1f))
            if (onRefresh != null) {
                IconButton(onClick = onRefresh, enabled = state != FileContentState.Scanning) {
                    Icon(Icons.Default.Refresh, "Refresh")
                }
            }
        }
    }
    if (details) {
        ModalBottomSheet(onDismissRequest = { details = false }) {
            Column(
                Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Status details", style = MaterialTheme.typography.titleLarge)
                Text(label)
                scope?.let { Text(LocalPrivacy.current.path(it), style = MaterialTheme.typography.bodyMedium) }
                Text(when (reason ?: status) {
                    "ProtectedPath" -> "Android protects private system paths and other apps’ Android/data and Android/obb folders."
                    "ReadOnlyMount" -> "This volume is mounted read-only. Files can be browsed."
                    "PermissionRequired", "Restricted" -> "Android is limiting storage access."
                    "IncompleteListing", "Partial" -> "Some paths could not be read. Previously indexed files may still appear."
                    "VolumeUnavailable", "Unavailable" -> "Reconnect the original storage volume to read this path."
                    "Missing" -> "The folder could not be found."
                    "Interrupted" -> "The previous scan was interrupted."
                    "IoFailure", "Error" -> "The file listing could not be read."
                    else -> "The index shows the files available from the latest readable listing."
                })
                verifiedAt?.let { Text("$timeLabel ${formatDateTime(it)}",
                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum")) }
                attemptAt?.let { Text("Last attempt ${formatDateTime(it)}",
                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum")) }
                if (canRequest) Button(onClick = { details = false; requestAccess?.invoke() }) {
                    Text("Storage access")
                }
            }
        }
    }
}
