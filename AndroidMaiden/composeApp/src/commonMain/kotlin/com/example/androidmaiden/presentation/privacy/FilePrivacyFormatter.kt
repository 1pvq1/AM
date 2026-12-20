package com.example.androidmaiden.presentation.privacy

import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.material3.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Shield
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.*
import com.example.androidmaiden.domain.model.DeveloperDisplaySettings
import com.example.androidmaiden.domain.model.FilePrivacySettings
import com.example.androidmaiden.platform.stringResource

internal val LocalDeveloperDisplay = compositionLocalOf { DeveloperDisplaySettings() }
internal val LocalPrivacy = compositionLocalOf { FilePrivacyFormatter(FilePrivacySettings()) }

// UI-thread only. Never persist aliases or use them as operation targets.
internal class FileAliases {
    private val ids = mutableMapOf<String, Int>()
    fun id(key: String) = ids.getOrPut(key) { ids.size + 1 }.toString().padStart(4, '0')
    val count get() = ids.size
}

internal class FilePrivacyFormatter(
    private val policy: FilePrivacySettings,
    private val aliases: FileAliases = FileAliases(),
    private val labels: Map<String, String> = emptyMap()
) {
    val active get() = policy.enabled
    val queryTransformation: VisualTransformation
        get() = if (hideNames || hidePaths || hideIdentities) PasswordVisualTransformation() else VisualTransformation.None

    val hideMedia get() = active && policy.previews
    val hideNames get() = active && policy.names
    val hideIdentities get() = active && policy.identities
    val hidePaths get() = active && policy.paths
    private fun label(kind: String) = labels[kind] ?: kind.replaceFirstChar { it.uppercase() }
    private fun alias(kind: String, key: String) = "${label(kind)} ${aliases.id(key)}"
    fun detail(raw: String) = if (active) label("hidden") else raw

    private fun type(name: String) = when (name.substringAfterLast('.', "").lowercase()) {
        "jpeg", "jpg", "png", "webp", "gif", "heic", "heif", "bmp", "avif", "svg" -> "image"
        "mp4", "mkv", "mov", "webm", "avi", "3gp" -> "video"
        "mp3", "m4a", "wav", "aac", "ogg", "flac", "opus" -> "audio"
        "pdf", "txt", "doc", "docx", "xlsx", "pptx", "md", "csv" -> "document"
        else -> "file"
    }

    fun name(path: String, raw: String = path.substringAfterLast('/'), folder: Boolean = false): String {
        if (!hideNames) return raw
        return alias(if (folder) "folder" else type(raw), "path:" + path.trimEnd('/'))
    }

    fun path(path: String, folder: Boolean = true): String {
        if (!hidePaths && !hideNames) {
            if (!hideIdentities) return path
            return packageFolder.replace(path) { it.groupValues[1] + app(it.groupValues[2]) }
        }
        val clean = path.trimEnd('/')
        val root = volumeRoot.find(clean)?.value.orEmpty()
        var current = root
        val parts = mutableListOf(if (root.startsWith("/storage/emulated/")) label("internal")
            else alias("storage", "root:$root"))
        for (segment in clean.removePrefix(root).split('/').filter { it.isNotEmpty() }) {
            current += "/$segment"
            val kind = if (current == clean && !folder) type(segment) else "folder"
            parts += alias(kind, "path:$current")
        }
        return parts.joinToString(" / ")
    }

    fun app(id: String, raw: String = id) = if (hideIdentities) alias("app", "app:$id") else raw
    fun tag(id: Long, raw: String) = if (hideIdentities) alias("tag", "tag:$id") else raw
    fun rule(id: String, raw: String) = if (active) alias("rule", "rule:$id") else raw

    private companion object {
        val volumeRoot = Regex("^/storage/(?:emulated/[0-9]+|[^/]+)(?=/|$)")
        val packageFolder = Regex("(/Android/(?:media|data|obb)/)([^/]+)")
    }

    fun volume(path: String, raw: String) = if (hidePaths || hideNames) path(path) else raw
}

@Composable
internal fun PrivacyProvider(
    display: DeveloperDisplaySettings,
    aliases: FileAliases = remember(display.privacy.enabled) { FileAliases() },
    onProtect: (Boolean) -> Unit = {},
    content: @Composable () -> Unit
) {
    val labels = listOf("image", "video", "audio", "document", "file", "folder", "app", "tag",
        "storage", "internal", "hidden", "rule").associateWith { stringResource("dev_$it") }
    val formatter = remember(display.privacy, aliases, labels) {
        FilePrivacyFormatter(display.privacy, aliases, labels)
    }
    CompositionLocalProvider(LocalDeveloperDisplay provides display, LocalPrivacy provides formatter) {
        Column(Modifier.fillMaxSize()) {
            if (formatter.active || display.developer) {
                var explain by remember { mutableStateOf(false) }
                Surface(onClick = { explain = !explain }, color = MaterialTheme.colorScheme.secondaryContainer) {
                    Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 12.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.Shield, null, Modifier.size(18.dp))
                        Text(stringResource(if (!formatter.active) "dev_protect" else if (explain) "dev_blocked" else "dev_protected"),
                            style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
                        if (display.developer) Switch(formatter.active, onProtect)
                    }
                }
            }
            val insets = if (formatter.active || display.developer) Modifier.consumeWindowInsets(WindowInsets.statusBars.only(WindowInsetsSides.Top))
                else Modifier
            Box(Modifier.weight(1f).then(insets)) { content() }
        }
    }
}

@Composable
internal fun ProtectionHint() {
    Text(stringResource("dev_blocked"), Modifier.padding(12.dp), style = MaterialTheme.typography.bodySmall)
}
