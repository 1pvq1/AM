package com.example.androidmaiden

import android.system.Os
import java.io.IOException
import android.app.Application
import android.content.*
import android.net.Uri
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import android.widget.Toast
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.*
import androidx.media3.exoplayer.ExoPlayer
import com.example.androidmaiden.data.repository.SettingsRepository
import com.example.androidmaiden.domain.model.FileItem
import com.example.androidmaiden.presentation.ui.screens.fileSystem.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import org.koin.core.context.GlobalContext
import java.io.File

internal class AndroidFileActions(private val app: Application) : AndroidViewModel(app), FileActions {
    private val settings = GlobalContext.get().get<SettingsRepository>()
    private val audio = MutableStateFlow(AudioState())
    override val state = audio.asStateFlow()
    override val miniPlayerEnabled = settings.miniPlayerEnabled
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    override fun setMiniPlayerEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settings.saveMiniPlayerEnabled(enabled)
            if (!enabled) dismiss()
        }
    }

    private var player: ExoPlayer? = null
    private var playback: Job? = null
    private var opening: Job? = null
    private val cache = File(app.cacheDir, "viewer")

    init {
        viewModelScope.launch {
            settings.developerDisplay.collect {
                if (it.privacy.enabled) {
                    opening?.cancel()
                    dismiss()
                }
            }
        }
        viewModelScope.launch(Dispatchers.IO) {
            cache.listFiles()?.filter { it.lastModified() < System.currentTimeMillis() - 86400000 }
                ?.forEach { it.delete() }
        }
    }

    private fun checked(item: FileItem): File {
        val file = File(item.path)
        require(file.absolutePath.startsWith("/storage/") && file.canonicalFile == file &&
            file.isFile && file.canRead() && file.length() == item.size)
        return file
    }

    private suspend fun content(item: FileItem): Uri {
        val file = checked(item)
        val original = Os.stat(file.path)
        val collection = MediaStore.Files.getContentUri("external")
        try {
            app.contentResolver.query(collection, arrayOf("_id"), "_data = ?", arrayOf(file.path), null)?.use {
                if (it.moveToFirst()) {
                    val uri = ContentUris.withAppendedId(collection, it.getLong(0))
                    app.contentResolver.openFileDescriptor(uri, "r")?.use {
                        val payload = Os.fstat(it.fileDescriptor)
                        if (payload.st_dev == original.st_dev && payload.st_ino == original.st_ino) return uri
                    }
                }
            }
        } catch (_: IOException) {
            // A stale index entry can point to an unavailable descriptor.
        } catch (_: SecurityException) {
            // Files accessible by path may not be visible to MediaStore.
        }
        cache.mkdirs()
        require(cache.usableSpace > file.length() + 1048576)
        val copy = File.createTempFile("view", "." + file.extension.take(16), cache)
        try {
            file.inputStream().use { input ->
                copy.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val count = input.read(buffer)
                        if (count < 0) break
                        output.write(buffer, 0, count)
                    }
                }
            }
            val after = Os.stat(checked(item).path)
            require(copy.length() == item.size && after.st_dev == original.st_dev &&
                after.st_ino == original.st_ino && after.st_mtime == original.st_mtime)
            currentCoroutineContext().ensureActive()
            return FileProvider.getUriForFile(app, app.packageName + ".viewer", copy, file.name)
        } catch (error: Exception) {
            copy.delete()
            throw error
        }
    }

    override fun open(file: FileItem) {
        if (opening?.isActive == true) return
        opening = viewModelScope.launch {
            try {
                if (settings.filesProtected()) return@launch
                val uri = withContext(Dispatchers.IO) { content(file) }
                val type = MimeTypeMap.getSingleton().getMimeTypeFromExtension(file.extension)
                    ?: file.mimeType?.takeIf { it.contains('/') } ?: "*/*"
                if (settings.filesProtected()) return@launch
                val intent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, type)
                    clipData = ClipData.newRawUri("file", uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                app.startActivity(Intent.createChooser(intent, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                Toast.makeText(app, "Cannot open file. Check storage and available apps.", Toast.LENGTH_LONG).show()
            }
        }
    }

    override fun prepareAudio(file: FileItem) {
        if (state.value.path == file.path && player != null) return
        dismiss()
        playback = viewModelScope.launch {
            try {
                if (settings.filesProtected()) return@launch
                audio.value = AudioState(file.name, Playback.Loading, path = file.path)
                val uri = withContext(Dispatchers.IO) { Uri.fromFile(checked(file)) }
                if (settings.filesProtected()) return@launch
                val engine = ExoPlayer.Builder(app).build()
                player = engine
                engine.setAudioAttributes(AudioAttributes.DEFAULT, true)
                engine.setHandleAudioBecomingNoisy(true)
                engine.setMediaItem(MediaItem.fromUri(uri))
                engine.prepare()
                while (isActive) {
                    engine.playerError?.let { throw it }
                    val phase = when {
                        engine.playbackState == Player.STATE_ENDED -> Playback.Ended
                        engine.isPlaying -> Playback.Playing
                        engine.playbackState == Player.STATE_BUFFERING || engine.playbackState == Player.STATE_IDLE -> Playback.Loading
                        else -> Playback.Paused
                    }
                    audio.value = AudioState(file.name, phase, engine.currentPosition, engine.duration.coerceAtLeast(0), file.path)
                    delay(250)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                player?.release()
                player = null
                audio.value = AudioState(file.name, Playback.Failed, path = file.path)
            }
        }
    }

    override fun toggle() {
        player?.run {
            if (isPlaying) pause() else {
                if (playbackState == Player.STATE_ENDED) seekTo(0)
                play()
            }
        }
    }

    override fun seek(position: Long) { player?.seekTo(position) }
    fun background() {
        opening?.cancel()
        if (player == null) dismiss() else player?.pause()
    }
    override fun dismiss() {
        playback?.cancel()
        player?.release()
        player = null
        audio.value = AudioState()
    }
    override fun onCleared() = dismiss()
}
