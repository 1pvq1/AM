package com.example.androidmaiden.presentation.ui.screens.music

import com.example.androidmaiden.platform.DesktopMusicFolders
import com.example.androidmaiden.presentation.ui.screens.fileSystem.AudioState
import com.example.androidmaiden.presentation.ui.screens.fileSystem.Playback
import com.example.androidmaiden.presentation.ui.screens.music.player.MusicTags
import com.example.androidmaiden.presentation.ui.screens.music.player.MusicTrack
import java.io.ByteArrayInputStream
import java.io.File
import javax.sound.sampled.*
import kotlin.io.path.createTempDirectory
import kotlin.test.*
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel

class DesktopMusicPlayerTest {
    @Test
    fun gainScalesBothChannelsAndLeavesUnwrittenBytesAlone() {
        val pcm = byteArrayOf(0, -128, -1, 127, 73)
        assertEquals(.5f, applyMusicGain(pcm, 4, .5f))
        assertContentEquals(byteArrayOf(0, -64, -1, 63, 73), pcm)
        assertEquals(0f, applyMusicGain(pcm, 4, 0f))
        assertContentEquals(byteArrayOf(0, 0, 0, 0, 73), pcm)
    }

    @Test
    fun pickerAcceptsMusicExtensionsAndRejectsNonAudioFiles() {
        assertTrue(isMusicFile("Nightfall.MP3"))
        assertTrue(isMusicFile("Sketch.opus"))
        assertFalse(isMusicFile("Notes.mp3.txt"))
        assertFalse(isMusicFile("Recording.mp4"))
    }

    /** Opt in with a local profile. Only read the saved roots and play through muted app gain. */
    @Test
    fun configuredLibraryTracksAdvancePauseAndRewindTheLyricCursor() = runBlocking {
        val profile = System.getenv("MAIDEN_LYRIC_PROFILE") ?: return@runBlocking
        val temp = createTempDirectory("lyric-test-").toFile()
        val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        try {
            File(profile, "music.preferences_pb").copyTo(temp.resolve("music.preferences_pb"))
            val folders = DesktopMusicFolders(temp, scope)
            val tracks = folders.saved().flatMap { folders.scan(it).tracks }
            val track = tracks.first { readMusicTags(File(it.path)).second.parsedLyrics.lines.size >= 12 }
            val player = DesktopMusicPlayer().apply { volume = 0f }
            val events = Channel<Pair<AudioState, MusicTags>>(Channel.CONFLATED)
            val playback = launch { player.play(track) { audio, tags -> events.trySend(audio to tags) } }
            try {
                withTimeout(20_000) {
                    val (initial, tags) = events.receive()
                    val lyrics = tags.parsedLyrics
                    val duration = initial.duration
                    val middle = lyrics.lines.size / 2
                    val boundary = if (lyrics.synchronized) lyrics.lines[middle].time
                        else (middle * duration + lyrics.lines.lastIndex) / lyrics.lines.size
                    player.seek(boundary - 900)
                    var audio = events.receive().first
                    while (audio.position < boundary - 900) audio = events.receive().first
                    assertEquals(middle - 1, lyrics.indexAt(audio.position, duration))
                    while (audio.position < boundary) audio = events.receive().first
                    assertEquals(middle, lyrics.indexAt(audio.position, duration))
                    player.setPlaying(false)
                    while (audio.phase != Playback.Paused) audio = events.receive().first
                    val paused = events.receive().first
                    assertEquals(paused.position, events.receive().first.position)
                    player.seek(0)
                    do { audio = events.receive().first } while (audio.position != 0L)
                    assertTrue(lyrics.indexAt(audio.position, duration) < middle)
                    println("Library tracks=${tracks.size}, lyric rows=${lyrics.lines.size}, exact=${lyrics.synchronized}")
                }
            } finally {
                playback.cancelAndJoin()
            }
        } finally {
            scope.coroutineContext.job.cancelAndJoin()
            temp.deleteRecursively()
        }
    }

    /** Optional hardware smoke check. Only generated silence is sent to the audio device. */
    @Test
    fun silentFilePlaysPausesSeeksAndEndsOnTheDesktopOutput() = runBlocking {
        if (System.getenv("MAIDEN_MUSIC_SMOKE") != "1") return@runBlocking
        val file = File.createTempFile("music-test-", ".wav")
        try {
            val audio = AudioInputStream(ByteArrayInputStream(ByteArray(88200 * 3)),
                AudioFormat(44100f, 16, 1, true, false), 44100L * 3)
            audio.use { AudioSystem.write(it, AudioFileFormat.Type.WAVE, file) }
            val player = DesktopMusicPlayer()
            val phases = mutableSetOf<Playback>()
            var furthest = 0L
            withTimeout(10_000) {
                player.play(MusicTrack(file.absolutePath, file.name)) { state, _ ->
                    phases.add(state.phase)
                    assertEquals(3000, state.duration)
                    furthest = maxOf(furthest, state.position)
                    if (state.phase == Playback.Paused) {
                        player.seek(2000)
                        player.setPlaying(true)
                    } else if (state.position > 0 && Playback.Paused !in phases) {
                        player.setPlaying(false)
                    }
                }
            }
            assertEquals(setOf(Playback.Playing, Playback.Paused), phases)
            assertTrue(furthest >= 2000)
        } finally {
            file.delete()
        }
    }
}
