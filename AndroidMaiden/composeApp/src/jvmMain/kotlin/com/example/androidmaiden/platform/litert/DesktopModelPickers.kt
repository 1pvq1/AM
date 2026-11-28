package com.example.androidmaiden.platform.litert

import com.example.androidmaiden.domain.service.*
import java.awt.KeyboardFocusManager
import javax.swing.*
import javax.swing.filechooser.*
import kotlinx.coroutines.*
import kotlinx.coroutines.swing.*

/** Shows a desktop file chooser filtered to LiteRT-LM models. */
internal class DesktopModelFilePicker : LocalModelFilePicker {
    /** Returns the selected file path when the user confirms. */
    override suspend fun pickModel(): String? = withContext(Dispatchers.Swing) {
        val picker = JFileChooser().apply {
            dialogTitle = "Import LiteRT-LM Model"
            fileFilter = FileNameExtensionFilter("LiteRT-LM models", "litertlm")
            isAcceptAllFileFilterUsed = false
        }
        picker.selectedPath()
    }
}

/** Shows a folder chooser on the Swing event dispatch thread. */
internal fun pickDesktopModelFolder(): String? = JFileChooser().apply {
    dialogTitle = "Add Model Folder"
    fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
}.selectedPath()

/** Returns a selected path, or null on cancellation. */
private fun JFileChooser.selectedPath(): String? =
    if (showOpenDialog(activeDesktopWindow()) == JFileChooser.APPROVE_OPTION) selectedFile.absolutePath else null

/** Finds the active desktop window so the chooser is owned by the application. */
private fun activeDesktopWindow() = KeyboardFocusManager.getCurrentKeyboardFocusManager().activeWindow
