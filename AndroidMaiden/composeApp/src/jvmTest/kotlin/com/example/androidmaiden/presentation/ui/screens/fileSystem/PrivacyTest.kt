package com.example.androidmaiden.presentation.ui.screens.fileSystem

import com.example.androidmaiden.domain.model.DeveloperDisplaySettings
import com.example.androidmaiden.domain.model.FilePrivacySettings
import com.example.androidmaiden.platform.ChatHardwareSample
import com.example.androidmaiden.presentation.privacy.FileAliases
import com.example.androidmaiden.presentation.privacy.FilePrivacyFormatter
import com.example.androidmaiden.presentation.ui.screens.interaction.ChatTurnMetrics
import com.example.androidmaiden.presentation.ui.screens.interaction.components.diagnosticSnapshot
import kotlin.test.*

class PrivacyTest {
    @Test
    fun aliasesAreSessionScopedLazyAndDistinctAcrossFolders() {
        val aliases = FileAliases()
        val privacy = FilePrivacyFormatter(FilePrivacySettings(true), aliases)
        val index = List(100_000) { "/private/$it/private.png" }
        assertEquals(0, aliases.count)
        assertEquals("Image 0001", privacy.name(index.last()))
        assertEquals("Image 0002", privacy.name(index.first()))
        assertEquals(2, aliases.count)
        index.forEach { privacy.name(it) }
        assertEquals(100_000, aliases.count)
        assertTrue(privacy.path(index.last(), false).endsWith("Image 0001"))
        assertEquals("Image 0001", FilePrivacyFormatter(FilePrivacySettings(true)).name(index.first()))
        assertTrue(privacy.hideMedia)
        assertFalse("private" in listOf(privacy.path(index.first()), privacy.tag(1, "private"),
            privacy.app("private"), privacy.detail("private")).joinToString())
        assertEquals(index.first(), FilePrivacyFormatter(FilePrivacySettings()).path(index.first()))
    }

    @Test
    fun snapshotOmitsDisabledCardsAndPrivateIdentifiers() {
        val hidden = DeveloperDisplaySettings(developer = true, context = false, tokens = false, model = false,
            hardware = false, timing = false, attachments = false)
        assertFalse(hidden.hasDetails)
        fun snapshot(settings: DeveloperDisplaySettings) = diagnosticSnapshot(settings, "secret", "/private",
            ChatTurnMetrics(contextLimit = 8192), ChatHardwareSample())
        assertTrue(snapshot(hidden).isEmpty())
        assertEquals(setOf("context_limit", "history_trimmed"),
            snapshot(hidden.copy(context = true, model = true, privacy = FilePrivacySettings(true))).keys)
        assertTrue(snapshot(DeveloperDisplaySettings(developer = true, export = false)).isEmpty())
    }
}
