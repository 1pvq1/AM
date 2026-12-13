package com.example.androidmaiden.domain.service

import com.example.androidmaiden.data.repository.fileType
import kotlin.test.*

class AttachmentTest {
    @Test
    fun limitsTypesAndMixedMediaUsingModelCapabilities() {
        val image = ChatAttachmentKind.IMAGE
        val audio = ChatAttachmentKind.AUDIO
        val caps = ModelInputCapabilities(images = 2, audio = 1)
        assertFalse(caps.accepts(ChatContentPart.Audio(ByteArray(640045))))
        assertTrue(caps.accepts(ChatContentPart.Audio(ByteArray(640044))))
        assertFalse(caps.copy(audioFormats = emptySet()).accepts(ChatContentPart.Audio(ByteArray(44))))
        assertFalse(ModelInputCapabilities().accepts(listOf(audio)))
        assertTrue(caps.accepts(listOf(image, image)))
        assertFalse(caps.accepts(listOf(image, audio)))
        assertTrue(caps.copy(mixed = true).accepts(listOf(image, audio)))
        assertFalse(caps.accepts(List(9) { ChatAttachmentKind.TEXT }))
        assertEquals(20L * 1024 * 1024, fileType("photo.PNG").second)
        assertEquals(100L * 1024 * 1024, fileType("test.m4a").second)
        assertEquals(2L * 1024 * 1024, fileType("file.kt").second)
        assertFails { fileType("image.png.zip") }
    }
}
