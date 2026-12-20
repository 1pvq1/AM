package com.example.androidmaiden.presentation.ui.screens.fileSystem.classify

import com.example.androidmaiden.presentation.privacy.LocalDeveloperDisplay
import com.example.androidmaiden.domain.model.FileItem
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.unit.dp
import com.example.androidmaiden.presentation.privacy.LocalPrivacy

internal enum class AppKind(val label: String) { All("All"), User("User Apps"), System("System Apps"), Unknown("Status unknown") }

internal sealed interface Logo {
    data object Loading : Logo
    data class Loaded(val image: ImageBitmap) : Logo
    data class Missing(val reason: String) : Logo
}

@Composable
internal expect fun packageLogo(packageName: String, revision: Long): Logo

@Composable
internal expect fun packageKinds(packages: List<String>, revision: Long): Map<String, AppKind>?

@Composable
internal expect fun archiveMetadataResolved(file: FileItem): Boolean

internal fun allowMetadataCheck(developer: Boolean, protected: Boolean) = developer && protected

@Composable
internal fun ProtectedIcon(modifier: Modifier = Modifier, resolved: @Composable () -> Boolean) {
    val developer = LocalDeveloperDisplay.current.developer
    val protected = LocalPrivacy.current.active
    Box(modifier, contentAlignment = Alignment.Center) {
        Icon(Icons.Default.Shield, "Icon protected")
        // Never fetch a hidden bitmap. Only ask for metadata when diagnostics are enabled.
        if (allowMetadataCheck(developer, protected) && resolved()) {
            Surface(Modifier.align(Alignment.BottomEnd), shape = androidx.compose.foundation.shape.CircleShape,
                color = MaterialTheme.colorScheme.primaryContainer) {
                Icon(Icons.Default.Check, "Metadata resolved", Modifier.size(16.dp))
            }
        }
    }
}

@Composable
internal fun AppIdentity(packageName: String?, revision: Long = 0, kinds: Map<String, AppKind>? = null) {
    val privacy = LocalPrivacy.current
    if (privacy.hideIdentities || privacy.hideMedia) {
        ProtectedIcon(Modifier.size(44.dp)) {
            if (packageName == null) false else {
                val result = kinds ?: packageKinds(listOf(packageName), revision)
                when (result?.get(packageName)) {
                    AppKind.User, AppKind.System -> true
                    else -> false
                }
            }
        }
        return
    }
    val logo = if (packageName == null) Logo.Missing("Folder attribution only") else packageLogo(packageName, revision)
    var explain by remember(logo) { mutableStateOf(false) }
    Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
        when (logo) {
            Logo.Loading -> CircularProgressIndicator(Modifier.size(20.dp))
            is Logo.Loaded -> Image(logo.image, null, Modifier.size(38.dp))
            is Logo.Missing -> {
                IconButton({ explain = true }) {
                    Icon(if (packageName == null) Icons.Default.Folder else Icons.Default.HelpOutline, logo.reason)
                }
                DropdownMenu(explain, { explain = false }) { Text(logo.reason, Modifier.padding(12.dp)) }
            }
        }
    }
}
