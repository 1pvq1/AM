package com.example.androidmaiden.presentation.ui.screens.interaction

import com.example.androidmaiden.domain.service.AttachmentSource
import com.example.androidmaiden.platform.desktopFileInputs
import com.example.androidmaiden.presentation.ui.screens.interaction.components.textPages
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.StringSelection
import java.awt.datatransfer.Transferable
import java.io.File
import kotlin.test.*

class DesktopIntakeTest {
    @Test
    fun mixedDropKeepsOrderForIndependentValidationAndDoesNotInterceptTextPaste() {
        val files = listOf(File("image.png"), File("archive.zip"), File("notes.txt"))
        val transfer = object : Transferable {
            override fun getTransferDataFlavors() = arrayOf(DataFlavor.javaFileListFlavor)
            override fun isDataFlavorSupported(flavor: DataFlavor) = flavor == DataFlavor.javaFileListFlavor
            override fun getTransferData(flavor: DataFlavor) = files
        }
        val inputs = desktopFileInputs(transfer, AttachmentSource.DROP)
        assertEquals(files.map { it.name }, inputs.map { it.name })
        assertTrue(inputs.all { it.source == AttachmentSource.DROP })
        assertTrue(desktopFileInputs(StringSelection("hello"), AttachmentSource.PASTE).isEmpty())
    }

    @Test
    fun pagedExcerptsPreserveUnicodeAndEveryCharacter() {
        val original = "a".repeat(2047) + "🌎中文" + "x".repeat(9000)
        val pages = textPages(original)
        assertTrue(pages.all { it.length <= 2048 && !it.last().isHighSurrogate() })
        assertEquals(original, pages.joinToString(""))
    }
}
