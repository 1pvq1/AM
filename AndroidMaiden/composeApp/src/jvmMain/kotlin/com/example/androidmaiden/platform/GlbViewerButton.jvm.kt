package com.example.androidmaiden.platform

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal actual fun GlbViewerButton() {
    if (!System.getProperty("os.name").startsWith("Mac") ||
        System.getProperty("os.arch") !in setOf("aarch64", "arm64")
    ) return

    val scope = rememberCoroutineScope()
    var launching by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    Column {
        OutlinedButton(enabled = !launching, onClick = {
            error = null
            launching = true
            scope.launch {
                try {
                    error = withContext(Dispatchers.IO) { openGlbViewer() }
                } finally {
                    launching = false
                }
            }
        }) {
            Text(stringResource(id = "open_glb_viewer"))
        }
        Text(
            stringResource(id = "glb_viewer_debug_caption"),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.labelSmall
        )
        error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
    }
}

private fun openGlbViewer(): String? {
    val workingDirectory = File(System.getProperty("user.dir"))
    val packagedResources = System.getProperty("compose.application.resources.dir")?.let(::File)
    val ancestors = sequenceOf(workingDirectory, packagedResources).filterNotNull()
        .flatMap { generateSequence(it.absoluteFile) { directory -> directory.parentFile } }
        .distinct().toList()
    val bundleName = "glb-viewer/AndroidMaiden 3D Viewer.app"
    val packaged = packagedResources?.resolve(bundleName)
    val built = ancestors.asSequence().flatMap { directory ->
        sequenceOf(directory.resolve("build/usbTransfer/resources/macos-arm64/$bundleName"),
            directory.resolve("composeApp/build/usbTransfer/resources/macos-arm64/$bundleName"))
    }.firstOrNull { it.isDirectory }
    val viewer = packaged?.takeIf { it.isDirectory } ?: built
        ?: return "The 3D viewer is missing from this build."
    val library = System.getenv("AM_MODEL_LIBRARY")?.let(::File)?.takeIf { it.isDirectory }
        ?: ancestors.firstNotNullOfOrNull { it.resolve("Private/civital").takeIf(File::isDirectory) }
    val args = mutableListOf("/usr/bin/open", viewer.absolutePath, "--args", ProcessHandle.current().pid().toString())
    library?.let { args += it.absolutePath }
    return try {
        val open = ProcessBuilder(args).redirectErrorStream(true).start()
        open.inputStream.use { it.readBytes() }
        if (open.waitFor() == 0) null else "macOS could not open the 3D viewer."
    } catch (_: java.io.IOException) {
        "macOS could not open the 3D viewer."
    }
}
