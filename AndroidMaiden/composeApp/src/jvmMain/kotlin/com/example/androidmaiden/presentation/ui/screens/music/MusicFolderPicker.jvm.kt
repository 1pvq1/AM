package com.example.androidmaiden.presentation.ui.screens.music

import androidx.compose.runtime.Composable
import com.example.androidmaiden.domain.service.MusicDirectory
import com.example.androidmaiden.platform.chooseDesktopFiles
import com.example.androidmaiden.platform.stringResource
import java.awt.KeyboardFocusManager
import java.io.File
import javax.swing.JFileChooser

@Composable
internal actual fun rememberMusicFolderPicker(result: (Result<MusicDirectory?>) -> Unit): () -> Unit {
    val title = stringResource("music_add_folder")
    return {
        result(runCatching {
            pickDirectory(title)?.let { MusicDirectory(it.absolutePath, it.name.ifBlank { it.absolutePath }) }
        })
    }
}

private fun pickDirectory(title: String): File? {
    if (System.getProperty("os.name").startsWith("Mac")) {
        val key = "apple.awt.fileDialogForDirectories"
        val previous = System.setProperty(key, "true")
        return try {
            chooseDesktopFiles(title, multiple = false).singleOrNull()
        } finally {
            if (previous == null) System.clearProperty(key) else System.setProperty(key, previous)
        }
    }
    val chooser = JFileChooser().apply {
        dialogTitle = title
        fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
    }
    val window = KeyboardFocusManager.getCurrentKeyboardFocusManager().activeWindow
    return if (chooser.showOpenDialog(window) == JFileChooser.APPROVE_OPTION) chooser.selectedFile else null
}
