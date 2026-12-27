package com.example.androidmaiden.platform

import androidx.compose.runtime.*
import com.example.androidmaiden.domain.hardware.repository.DesktopResourceMonitor
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.map
import org.koin.core.context.GlobalContext
import java.awt.FileDialog
import java.awt.Frame

import com.example.androidmaiden.domain.service.AttachmentInput
import com.example.androidmaiden.domain.service.AttachmentSource
import androidx.compose.ui.Modifier
import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.ui.draganddrop.*
import androidx.compose.ui.input.key.*
import java.io.File
import java.awt.Toolkit
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.Transferable
import okio.source

private fun File.attachment(origin: AttachmentSource) = AttachmentInput(name, origin) {
    require(isFile) { "Choose a regular file." }
    source()
}

internal fun desktopFileInputs(data: Transferable, origin: AttachmentSource): List<AttachmentInput> {
    if (!data.isDataFlavorSupported(DataFlavor.javaFileListFlavor)) return emptyList()
    return (data.getTransferData(DataFlavor.javaFileListFlavor) as List<*>)
        .filterIsInstance<File>().map { it.attachment(origin) }
}

@Composable
internal actual fun rememberAttachmentPicker(onFiles: (List<AttachmentInput>) -> Unit): () -> Unit = {
    onFiles(chooseDesktopFiles("Attach files").map { it.attachment(AttachmentSource.PICKER) })
}

internal fun chooseDesktopFiles(title: String, accept: (String) -> Boolean = { true }, multiple: Boolean = true): List<File> {
    val dialog = FileDialog(null as Frame?, title, FileDialog.LOAD)
    try {
        dialog.isMultipleMode = multiple
        dialog.setFilenameFilter { _, name -> accept(name) }
        dialog.isVisible = true
        return dialog.files.toList()
    } finally {
        dialog.dispose()
    }
}

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
internal actual fun Modifier.composerDrop(onHover: (Boolean) -> Unit, onFiles: (List<AttachmentInput>) -> Unit): Modifier {
    val hover by rememberUpdatedState(onHover)
    val submit by rememberUpdatedState(onFiles)
    val target = remember {
        object : DragAndDropTarget {
            override fun onEntered(event: DragAndDropEvent) = hover(true)
            override fun onExited(event: DragAndDropEvent) = hover(false)
            override fun onEnded(event: DragAndDropEvent) = hover(false)
            override fun onDrop(event: DragAndDropEvent): Boolean {
                hover(false)
                val batch = runCatching { desktopFileInputs(event.awtTransferable, AttachmentSource.DROP) }.getOrDefault(emptyList())
                if (batch.isEmpty()) return false
                submit(batch)
                return true
            }
        }
    }
    return dragAndDropTarget({ it.awtTransferable.isDataFlavorSupported(DataFlavor.javaFileListFlavor) }, target)
        .onPreviewKeyEvent { key ->
            if (key.type != KeyEventType.KeyDown || key.key != Key.V || !(key.isMetaPressed || key.isCtrlPressed)) {
                return@onPreviewKeyEvent false
            }
            val batch = runCatching {
                desktopFileInputs(Toolkit.getDefaultToolkit().systemClipboard.getContents(null), AttachmentSource.PASTE)
            }.getOrDefault(emptyList())
            if (batch.isNotEmpty()) submit(batch)
            batch.isNotEmpty()
        }
}

@Composable
internal actual fun rememberChatHardware(): kotlinx.coroutines.flow.Flow<ChatHardwareSample> = remember {
    GlobalContext.getOrNull()?.getOrNull<DesktopResourceMonitor>()?.samples?.map {
        ChatHardwareSample(
            residentMemoryMiB = it.appRss?.div(1_048_576),
            processCpuPercent = it.appCpu?.let { cpu -> (cpu * 100).toInt() },
            batteryPercent = it.battery?.percentage
        )
    } ?: emptyFlow()
}

