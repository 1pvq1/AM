package com.example.androidmaiden.platform

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.example.androidmaiden.data.repository.SettingsRepository
import com.example.androidmaiden.domain.service.MusicDirectory
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import java.nio.file.Files
import kotlin.io.path.createTempDirectory
import kotlin.test.*

class DesktopMusicFoldersTest {
    @Test
    fun persistedFoldersRefreshRecursivelyIgnoreLinksAndLeaveOriginalFilesIntact() = runBlocking {
        val temporary = createTempDirectory("music-library").toFile().canonicalFile
        val album = temporary.resolve("Album").apply { mkdirs() }
        val disc = album.resolve("Disc").apply { mkdirs() }
        val root = MusicDirectory(album.path, album.name)
        val profile = temporary.resolve("profile")
        val first = CoroutineScope(Dispatchers.IO + SupervisorJob())
        val second = CoroutineScope(Dispatchers.IO + SupervisorJob())
        fun settings(scope: CoroutineScope) = SettingsRepository(PreferenceDataStoreFactory.create(scope = scope) {
            profile.resolve("settings.preferences_pb")
        })
        try {
            album.resolve("Title.MP3").writeText("sample")
            disc.resolve("Intro.flac").writeText("sample")
            disc.resolve("Cover.jpg").writeText("not a track")
            val outside = temporary.resolve("Outside").apply { mkdirs() }
            outside.resolve("Secret.wav").writeText("outside")
            Files.createSymbolicLink(disc.resolve("outside").toPath(), outside.toPath())
            Files.createSymbolicLink(disc.resolve("loop").toPath(), album.toPath())
            val source = DesktopMusicFolders(profile, first)
            val preferences = settings(first)
            assertFalse(preferences.musicBackground.first())
            assertFalse(preferences.miniPlayerEnabled.first())
            assertNull(preferences.musicLayout.first())
            preferences.saveMusicBackground(true)
            preferences.saveMusicLayout("Cover")
            source.register(root)
            source.register(root)
            val scanned = source.scan(root).tracks
            assertEquals(listOf("Intro.flac", "Title.MP3"), scanned.map { it.name })
            assertEquals(listOf("Disc", ""), scanned.map { it.relativeFolder })
            assertTrue(scanned.all { it.modifiedMs != null && it.directory == root })
            first.coroutineContext.job.cancelAndJoin()

            val library = DesktopMusicFolders(profile, second)
            val restored = settings(second)
            assertTrue(restored.musicBackground.first())
            assertFalse(restored.miniPlayerEnabled.first())
            assertEquals("Cover", restored.musicLayout.first())
            assertEquals(listOf(root), library.saved())
            album.resolve("New.opus").writeText("sample")
            assertEquals(3, library.scan(root).tracks.size)
            val moved = temporary.resolve("Moved")
            assertTrue(album.renameTo(moved))
            assertFails { library.scan(root) }
            assertEquals(listOf(root), library.saved())
            val reconnected = library.register(MusicDirectory(moved.path, "Moved"), replacing = root)
            assertEquals(listOf(reconnected), library.saved())
            library.remove(reconnected)
            assertTrue(library.saved().isEmpty())
            assertTrue(moved.resolve("New.opus").exists())
        } finally {
            first.coroutineContext.job.cancelAndJoin()
            second.coroutineContext.job.cancelAndJoin()
            Files.walk(temporary.toPath()).use { paths ->
                paths.sorted(Comparator.reverseOrder()).forEach(Files::deleteIfExists)
            }
        }
        Unit
    }
}
