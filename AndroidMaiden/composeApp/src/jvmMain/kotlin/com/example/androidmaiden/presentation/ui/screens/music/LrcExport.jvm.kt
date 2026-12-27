package com.example.androidmaiden.presentation.ui.screens.music

import androidx.compose.runtime.*
import kotlinx.coroutines.*
import java.awt.FileDialog
import java.awt.Frame
import java.nio.file.Files
import java.nio.file.StandardOpenOption

@Composable
internal actual fun rememberLrcExport(done: (Boolean) -> Unit): (String) -> Unit {
    val scope = rememberCoroutineScope()
    return { text ->
        val picker = FileDialog(null as Frame?, "Export LRC", FileDialog.SAVE)
        try {
            picker.file = "lyrics.lrc"
            picker.isVisible = true
            picker.files.singleOrNull()?.let { file ->
                scope.launch {
                    done(withContext(Dispatchers.IO) {
                        runCatching { Files.writeString(file.toPath(), text, StandardOpenOption.CREATE_NEW) }.isSuccess
                    })
                }
            }
        } finally {
            picker.dispose()
        }
    }
}
