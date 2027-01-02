package com.example.androidmaiden.presentation.ui.screens.music

import android.app.PendingIntent
import android.content.Intent
import android.os.Looper
import android.os.Process
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import androidx.media3.common.*
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.example.androidmaiden.MainActivity
import com.example.androidmaiden.presentation.ui.screens.fileSystem.Playback
import com.example.androidmaiden.presentation.ui.screens.music.player.MusicTags
import com.google.common.util.concurrent.Futures
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import org.koin.core.context.GlobalContext

private val MusicUiState.hasSession get() = current != null &&
    (audio.phase == Playback.Playing || audio.phase == Playback.Paused || audio.phase == Playback.Loading)

@Composable
internal actual fun BindMusicPlatform(session: MusicViewModel) {
    val app = LocalContext.current.applicationContext
    LaunchedEffect(session) {
        session.uiState.map { it.hasSession }.distinctUntilChanged().collect { active ->
            if (active) {
                try {
                    checkNotNull(app.startService(Intent(app, MusicPlaybackService::class.java)))
                } catch (_: IllegalStateException) {
                    session.playbackFailed()
                } catch (_: SecurityException) {
                    session.playbackFailed()
                }
            }
        }
    }
}

/** Media3 owns the transport notification and foreground lifetime. The process session owns decoding. */
@androidx.annotation.OptIn(UnstableApi::class)
class MusicPlaybackService : MediaSessionService() {
    private val scope = MainScope()
    private val music by lazy { GlobalContext.get().get<MusicViewModel>() }
    private lateinit var session: MediaSession
    private lateinit var transport: MusicTransportPlayer

    override fun onCreate() {
        super.onCreate()
        transport = MusicTransportPlayer(music)
        val activity = PendingIntent.getActivity(this, 0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        session = MediaSession.Builder(this, transport)
            .setSessionActivity(activity)
            .setCallback(object : MediaSession.Callback {
                override fun onConnect(session: MediaSession, controller: MediaSession.ControllerInfo): MediaSession.ConnectionResult {
                    if (!allowed(controller)) return MediaSession.ConnectionResult.reject()
                    return super.onConnect(session, controller)
                }
            }).build()
        addSession(session)
        scope.launch {
            music.uiState.collect {
                transport.sync()
                if (!it.hasSession) stopSelf()
            }
        }
    }

    private fun allowed(controller: MediaSession.ControllerInfo) =
        controller.uid == Process.myUid() || controller.isTrusted

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? =
        session.takeIf { allowed(controllerInfo) && music.uiState.value.hasSession }

    override fun onTaskRemoved(rootIntent: Intent?) {
        music.close()
        stopSelf()
    }

    override fun onDestroy() {
        scope.cancel()
        removeSession(session)
        session.release()
        transport.release()
        super.onDestroy()
    }
}

/** A read-only window on the queue avoids mirroring a large library or exposing file URIs. */
@androidx.annotation.OptIn(UnstableApi::class)
private class MusicTransportPlayer(private val music: MusicViewModel) : SimpleBasePlayer(Looper.getMainLooper()) {
    fun sync() = invalidateState()

    override fun getState(): State {
        val snapshot = music.uiState.value
        val audio = snapshot.audio
        val commands = Player.Commands.Builder().addAll(
            Player.COMMAND_GET_CURRENT_MEDIA_ITEM, Player.COMMAND_GET_TIMELINE, Player.COMMAND_GET_METADATA,
            Player.COMMAND_PLAY_PAUSE, Player.COMMAND_STOP, Player.COMMAND_RELEASE
        )
        if (!snapshot.hasSession) return State.Builder().setAvailableCommands(commands.build()).build()
        if (snapshot.canGoBack) commands.addAll(Player.COMMAND_SEEK_TO_PREVIOUS, Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
        if (snapshot.canGoForward) commands.addAll(Player.COMMAND_SEEK_TO_NEXT, Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
        if (audio.duration > 0) commands.add(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM)
        val start = maxOf(0, snapshot.index - 1)
        val end = minOf(snapshot.queue.lastIndex, snapshot.index + 1)
        val items = (start..end).map { index ->
            val current = index == snapshot.index
            val tags = if (current) snapshot.tags else MusicTags()
            val track = snapshot.queue[index]
            val metadata = MediaMetadata.Builder()
                .setTitle(if (current) snapshot.title else track.name)
                .setArtist(tags.artist)
                .setAlbumTitle(tags.album)
                .apply { tags.artwork?.let { setArtworkData(it, MediaMetadata.PICTURE_TYPE_FRONT_COVER) } }
                .build()
            val id = "music-$index"
            MediaItemData.Builder(id)
                .setMediaItem(MediaItem.Builder().setMediaId(id).setMediaMetadata(metadata).build())
                .setMediaMetadata(metadata)
                .setIsSeekable(current && audio.duration > 0)
                .setDurationUs(if (current && audio.duration > 0) audio.duration * 1000 else C.TIME_UNSET)
                .build()
        }
        return State.Builder()
            .setAvailableCommands(commands.build())
            .setPlaylist(items)
            .setCurrentMediaItemIndex(snapshot.index - start)
            .setContentPositionMs(audio.position)
            .setPlaybackState(if (audio.phase == Playback.Loading) Player.STATE_BUFFERING else Player.STATE_READY)
            .setPlayWhenReady(audio.phase != Playback.Paused, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
            .build()
    }

    override fun handleSetPlayWhenReady(playWhenReady: Boolean) = Futures.immediateVoidFuture().also {
        if (playWhenReady) music.resume() else music.pause()
    }

    override fun handleStop() = Futures.immediateVoidFuture().also { music.close() }

    override fun handleSeek(mediaItemIndex: Int, positionMs: Long, seekCommand: Int) = Futures.immediateVoidFuture().also {
        when {
            seekCommand == Player.COMMAND_SEEK_TO_NEXT || seekCommand == Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM -> music.next()
            seekCommand == Player.COMMAND_SEEK_TO_PREVIOUS || seekCommand == Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM -> music.previous()
            seekCommand == Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM -> music.seek(positionMs)
        }
    }
}
