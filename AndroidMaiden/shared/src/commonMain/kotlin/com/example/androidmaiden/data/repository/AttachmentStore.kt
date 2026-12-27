package com.example.androidmaiden.data.repository

import com.example.androidmaiden.data.local.AttachmentMember
import com.example.androidmaiden.domain.model.ChatImage
import com.example.androidmaiden.domain.service.*
import kotlinx.coroutines.*
import kotlinx.coroutines.IO
import okio.*
import okio.Path.Companion.toPath
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

private const val MIB = 1024L * 1024
private val textTypes = "txt md markdown csv json log kt kts java c cpp h hpp cs py js jsx ts tsx html css xml yaml yml toml sh swift rs go sql rb php dart lua scala vue gradle properties".split(" ")

internal fun fileType(name: String): Pair<String, Long> = when (name.substringAfterLast('.', "").lowercase()) {
    "jpeg", "jpg" -> "image/jpeg" to 20 * MIB
    "png" -> "image/png" to 20 * MIB
    "webp" -> "image/webp" to 20 * MIB
    "mp3" -> "audio/mpeg" to 100 * MIB
    "m4a" -> "audio/mp4" to 100 * MIB
    "wav" -> "audio/wav" to 100 * MIB
    "flac" -> "audio/flac" to 100 * MIB
    in textTypes -> "text/plain" to 2 * MIB
    else -> error("Choose an image, audio recording or UTF-8 text file.")
}

class AttachmentStore(directory: String, private val processor: AttachmentProcessor) {
    private val root = directory.toPath()
    private val fs = FileSystem.SYSTEM

    @OptIn(ExperimentalUuidApi::class)
    suspend fun import(input: AttachmentInput): AttachmentMember = withContext(Dispatchers.IO) {
        val (mime, limit) = fileType(input.name)
        fs.createDirectories(root)
        val key = Uuid.random().toString()
        val temp = root / "$key.part"
        var size = 0L
        try {
            input.open().buffer().use { source ->
                fs.sink(temp).buffer().use { sink ->
                    val buffer = Buffer()
                    while (true) {
                        ensureActive()
                        val read = source.read(buffer, 65536)
                        if (read == -1L) break
                        size += read
                        require(size <= limit) { "File exceeds ${limit / MIB} MiB." }
                        sink.write(buffer, read)
                    }
                }
            }
            require(size > 0) { "Empty file." }
            val header = fs.read(temp) { readByteArray(minOf(16L, size)) }
            fun matches(value: String, offset: Int = 0) = value.indices.all {
                header.getOrNull(offset + it)?.toInt()?.and(255) == value[it].code
            }
            require(when (mime) {
                "image/png" -> matches("\u0089PNG")
                "image/jpeg" -> matches("\u00ff\u00d8\u00ff")
                "image/webp" -> matches("RIFF") && matches("WEBP", 8)
                "audio/mpeg" -> matches("ID3") || (matches("\u00ff") && header.size > 1 && header[1].toInt() and 224 == 224)
                "audio/mp4" -> matches("ftyp", 4)
                "audio/flac" -> matches("fLaC")
                "audio/wav" -> matches("RIFF") && matches("WAVE", 8)
                else -> !fs.read(temp) { readByteArray() }.decodeToString(throwOnInvalidSequence = true).contains('\u0000')
            }) { "The file does not match its format." }
            fs.atomicMove(temp, root / key)
            AttachmentMember(0, 0, key, input.name, mime, size, input.source.name)
        } finally {
            fs.delete(temp, mustExist = false)
        }
    }

    suspend fun sameContents(first: AttachmentMember, second: AttachmentMember) = withContext(Dispatchers.IO) {
        if (first.legacy != null) return@withContext false
        fs.source(root / first.key).buffer().use { left ->
            fs.source(root / second.key).buffer().use { right ->
                var remaining = first.size
                while (remaining > 0) {
                    ensureActive()
                    val count = minOf(remaining, 65536L)
                    if (left.readByteString(count) != right.readByteString(count)) return@withContext false
                    remaining -= count
                }
                true
            }
        }
    }

    suspend fun prepare(item: AttachmentMember): PreparedAttachment = withContext(Dispatchers.IO) {
        val path = root / item.key
        when {
            item.legacy != null -> PreparedAttachment(item,
                ChatContentPart.Image(ChatImage(item.name, item.mime, item.legacy)), item.name)
            fs.metadataOrNull(path)?.size != item.size -> error("File missing or changed. Reattach the original.")
            item.kind == ChatAttachmentKind.TEXT -> {
                val text = fs.read(path) { readByteArray() }.decodeToString(throwOnInvalidSequence = true)
                PreparedAttachment(item, ChatContentPart.Text(text), "${text.length} characters")
            }
            else -> processor.prepare(item, path.toString())
        }
    }

    val companionFiles = CompanionFiles(root / "companion")

    suspend fun playback(item: AttachmentMember): LocalTrack = withContext(Dispatchers.IO) {
        require(item.kind == ChatAttachmentKind.AUDIO && item.key.matches(Regex("[0-9a-f-]{36}")))
        val path = root / item.key
        check(fs.metadataOrNull(path)?.size == item.size) { "Recording unavailable. Reattach the original." }
        LocalTrack(path.toString(), item.name, "chat:" + item.key, sizeBytes = item.size)
    }

    fun trackWindows(track: LocalTrack) = processor.windows(track.path)

    fun windows(item: AttachmentMember) = processor.windows((root / item.key).toString())

    suspend fun collectOrphans(references: Set<String>) = withContext(Dispatchers.IO) {
        val owned = Regex("[0-9a-f-]{36}(\\.part)?")
        fs.listOrNull(root).orEmpty().filter { it.name.matches(owned) && it.name !in references }
            .forEach { fs.delete(it, mustExist = false) }
    }
}
