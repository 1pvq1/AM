package com.example.androidmaiden.domain.service

import com.example.androidmaiden.core.util.FileTypeUtils
import kotlinx.serialization.Serializable
import okio.ByteString.Companion.toByteString

/** Only directory grants are durable. A track's path is a platform playback handle. */
@Serializable
data class MusicDirectory(
    val id: String,
    val name: String,
    val bookmark: String? = null,
    val ownsReadGrant: Boolean = false
)

data class LocalTrack(
    val path: String,
    val name: String,
    val identity: String = path,
    val directory: MusicDirectory? = null,
    val relativeFolder: String = "",
    val modifiedMs: Long? = null,
    val sizeBytes: Long? = null
)

data class FolderTracks(val tracks: List<LocalTrack>, val partial: Boolean = false)

interface MusicFolders {
    suspend fun saved(): List<MusicDirectory>
    suspend fun register(folder: MusicDirectory, replacing: MusicDirectory? = null): MusicDirectory
    suspend fun remove(folder: MusicDirectory)
    suspend fun scan(folder: MusicDirectory): FolderTracks
}

fun isSupportedMusic(name: String): Boolean =
    FileTypeUtils.getExtensionType(name) == "Audio" ||
        name.substringAfterLast('.', "").lowercase() in setOf("aif", "aiff", "opus", "oga", "alac", "m4b", "wma")

/** Stable across rescans and independent of a document provider's URI. */
fun artworkSignature(bytes: ByteArray) = bytes.toByteString().sha256().hex()
