@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.example.androidmaiden.presentation.ui.screens.music

import androidx.compose.runtime.*
import com.example.androidmaiden.platform.resolveMusicFolder
import com.example.androidmaiden.presentation.ui.screens.fileSystem.AudioState
import com.example.androidmaiden.presentation.ui.screens.fileSystem.Playback
import com.example.androidmaiden.presentation.ui.screens.music.library.AlbumReader
import com.example.androidmaiden.presentation.ui.screens.music.player.MAX_COVER_BYTES
import com.example.androidmaiden.presentation.ui.screens.music.player.MusicMeter
import com.example.androidmaiden.presentation.ui.screens.music.player.MusicPlayer
import com.example.androidmaiden.presentation.ui.screens.music.player.MusicTags
import com.example.androidmaiden.presentation.ui.screens.music.player.MusicTrack
import com.example.androidmaiden.presentation.ui.screens.music.player.PROGRESS_INTERVAL
import kotlinx.cinterop.*
import kotlinx.coroutines.*
import platform.AVFAudio.*
import platform.AVFoundation.*
import platform.Foundation.*
import platform.UIKit.*
import platform.UniformTypeIdentifiers.UTTypeAudio
import platform.darwin.NSObject
import platform.posix.memcpy
import kotlin.math.pow

@Composable
internal actual fun rememberMusicPicker(onResult: (Result<List<MusicTrack>>) -> Unit): () -> Unit {
    val callback by rememberUpdatedState(onResult)
    val delegate = remember {
        object : NSObject(), UIDocumentPickerDelegateProtocol {
            override fun documentPicker(controller: UIDocumentPickerViewController, didPickDocumentsAtURLs: List<*>) {
                callback(runCatching {
                    didPickDocumentsAtURLs.filterIsInstance<NSURL>().map {
                        MusicTrack(requireNotNull(it.path), requireNotNull(it.lastPathComponent))
                    }
                })
            }

            override fun documentPickerWasCancelled(controller: UIDocumentPickerViewController) {
                callback(Result.success(emptyList()))
            }
        }
    }
    return {
        val controller = UIDocumentPickerViewController(forOpeningContentTypes = listOf(UTTypeAudio), asCopy = true)
        controller.allowsMultipleSelection = true
        controller.delegate = delegate
        val root = requireNotNull(UIApplication.sharedApplication.keyWindow?.rootViewController)
        (root.presentedViewController ?: root).presentViewController(controller, animated = true, completion = null)
    }
}

internal class IosMusicPlayer : MusicPlayer {
    override val meter = MusicMeter()
    private var player: AVAudioPlayer? = null
    override var volume = 1f
        set(value) {
            field = value
            player?.volume = value
        }
    private var completed: Boolean? = null

    private val events = object : NSObject(), AVAudioPlayerDelegateProtocol {
        override fun audioPlayerDidFinishPlaying(player: AVAudioPlayer, successfully: Boolean) {
            completed = successfully
        }

        override fun audioPlayerDecodeErrorDidOccur(player: AVAudioPlayer, error: NSError?) {
            completed = false
        }
    }

    override suspend fun play(track: MusicTrack, publish: (AudioState, MusicTags) -> Unit) {
        val folder = track.directory?.resolveMusicFolder()
        if (folder != null) check(folder.startAccessingSecurityScopedResource())
        try {
            playFile(track, publish)
        } finally {
            folder?.stopAccessingSecurityScopedResource()
        }
    }

    private suspend fun playFile(track: MusicTrack, publish: (AudioState, MusicTags) -> Unit) {
        val url = NSURL.fileURLWithPath(track.path)
        val (audio, tags) = withContext(Dispatchers.Default) {
            val audio = AVAudioPlayer(contentsOfURL = url, error = null)
            check(audio.prepareToPlay())
            audio to readTags(url)
        }
        player = audio
        try {
            audio.delegate = events
            audio.meteringEnabled = true
            audio.volume = volume
            check(audio.play())
            while (completed == null) {
                val phase = if (audio.playing) Playback.Playing else Playback.Paused
                publish(AudioState(track.name, phase, (audio.currentTime * 1000).toLong(),
                    (audio.duration * 1000).toLong(), track.path), tags)
                repeat(4) {
                    if (audio.playing) {
                        audio.updateMeters()
                        meter.add(10f.pow(audio.peakPowerForChannel(0u) / 20f))
                    }
                    delay(PROGRESS_INTERVAL / 4)
                }
            }
            check(completed == true)
        } finally {
            audio.stop()
            audio.delegate = null
            player = null
        }
    }

    override fun setPlaying(playing: Boolean) {
        player?.let { if (playing) check(it.play()) else it.pause() }
    }

    override fun seek(position: Long) { player?.currentTime = position / 1000.0 }
}

@Composable
internal actual fun rememberDurationReader(): (MusicTrack) -> Long? = { track ->
    val scope = track.directory?.resolveMusicFolder()
    if (scope != null) check(scope.startAccessingSecurityScopedResource())
    try {
        val asset = AVURLAsset(uRL = NSURL.fileURLWithPath(track.path), options = null)
        val seconds = platform.CoreMedia.CMTimeGetSeconds(asset.duration)
        if (seconds.isFinite()) (seconds * 1000).toLong() else null
    } finally {
        scope?.stopAccessingSecurityScopedResource()
    }
}

private fun readTags(url: NSURL): MusicTags {
    val asset = AVURLAsset(uRL = url, options = null)
    val items = asset.commonMetadata.filterIsInstance<AVMetadataItem>().associateBy { it.commonKey }
    val data = items[AVMetadataCommonKeyArtwork]?.dataValue
    val cover = data?.takeIf { it.length in 1uL..MAX_COVER_BYTES.toULong() }?.let {
        ByteArray(it.length.toInt()).apply { usePinned { pin -> memcpy(pin.addressOf(0), it.bytes, it.length) } }
    }
    return MusicTags(
        title = items[AVMetadataCommonKeyTitle]?.stringValue,
        artist = items[AVMetadataCommonKeyArtist]?.stringValue,
        album = items[AVMetadataCommonKeyAlbumName]?.stringValue,
        composer = items[AVMetadataCommonKeyCreator]?.stringValue,
        lyrics = asset.lyrics,
        artwork = cover
    )
}

@Composable
internal actual fun rememberAlbumReader(): AlbumReader = AlbumReader { track ->
    val scope = track.directory?.resolveMusicFolder()
    if (scope != null) check(scope.startAccessingSecurityScopedResource())
    try {
        readTags(NSURL.fileURLWithPath(track.path))
    } finally {
        scope?.stopAccessingSecurityScopedResource()
    }
}
