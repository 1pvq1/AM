package com.example.androidmaiden.presentation.ui.screens.fileSystem

import android.net.Uri
import androidx.media3.common.AudioAttributes
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer

/** Callers own file validation and the player lifetime. Both surfaces share audio focus and transport rules. */
internal fun ExoPlayer.prepareLocalAudio(uri: Uri, autoplay: Boolean) {
    setAudioAttributes(AudioAttributes.DEFAULT, true)
    setHandleAudioBecomingNoisy(true)
    setMediaItem(MediaItem.fromUri(uri))
    playWhenReady = autoplay
    prepare()
}

internal fun ExoPlayer.audioSnapshot(name: String, path: String): AudioState {
    playerError?.let { throw it }
    val phase = when {
        playbackState == Player.STATE_ENDED -> Playback.Ended
        isPlaying -> Playback.Playing
        playbackState == Player.STATE_BUFFERING || playbackState == Player.STATE_IDLE -> Playback.Loading
        else -> Playback.Paused
    }
    return AudioState(name, phase, currentPosition.coerceAtLeast(0), duration.coerceAtLeast(0), path)
}
