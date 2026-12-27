package com.example.androidmaiden.data.repository

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.*
import com.example.androidmaiden.domain.service.MusicDirectory
import com.example.androidmaiden.domain.service.MusicFolders
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** Device-local folder references. Registration never persists the playing queue or individual picks. */
abstract class SavedMusicFolders(private val store: DataStore<Preferences>) : MusicFolders {
    private val folders = stringPreferencesKey("music_folders")
    private val changes = Mutex()

    override suspend fun saved(): List<MusicDirectory> =
        store.data.first()[folders]?.let { Json.decodeFromString<List<MusicDirectory>>(it) }.orEmpty()

    protected open fun acquire(folder: MusicDirectory) = folder
    protected open fun release(folder: MusicDirectory) = Unit

    override suspend fun register(folder: MusicDirectory, replacing: MusicDirectory?) = changes.withLock {
        val current = saved()
        val existing = current.find { it.id == folder.id }
        val registered = acquire(folder.copy(ownsReadGrant = existing?.ownsReadGrant == true))
        val old = current.find { it.id == replacing?.id && it.id != registered.id }
        val updated = current.filterNot { it == old || it.id == registered.id } + registered
        try {
            store.edit { it[folders] = Json.encodeToString(updated) }
        } catch (error: Exception) {
            if (existing == null) release(registered)
            throw error
        }
        old?.let(::release)
        registered
    }

    override suspend fun remove(folder: MusicDirectory) = changes.withLock {
        val current = saved()
        val old = current.find { it.id == folder.id } ?: return@withLock
        store.edit { it[folders] = Json.encodeToString(current - old) }
        release(old)
    }
}
