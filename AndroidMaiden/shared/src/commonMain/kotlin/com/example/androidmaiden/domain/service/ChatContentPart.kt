package com.example.androidmaiden.domain.service

import com.example.androidmaiden.data.local.AttachmentMember
import com.example.androidmaiden.domain.model.ChatImage
import kotlinx.coroutines.flow.Flow
import okio.Source

enum class ChatAttachmentKind { IMAGE, AUDIO, TEXT }
enum class AttachmentSource { PICKER, DROP, PASTE, RECORDING }
enum class AttachmentState { IMPORTING, PROCESSING, READY, UNSUPPORTED, FAILED }

data class AttachmentInput(val name: String, val source: AttachmentSource, val open: () -> Source)

data class ModelInputCapabilities(
    val images: Int = 0,
    val audio: Int = 0,
    val mixed: Boolean = false,
    val maximumFiles: Int = 8,
    val audioSeconds: Int = 20,
    val audioOnly: Boolean = false,
    val segmentedAudio: Boolean = false,
    val imageFormats: Set<String> = setOf("image/png", "image/jpeg", "image/webp"),
    val audioFormats: Set<String> = setOf("audio/wav")
) {
    fun accepts(part: ChatContentPart): Boolean = when (part) {
        is ChatContentPart.Image -> images > 0 && part.value.mimeType in imageFormats
        // Prepared WAV payloads are PCM16 mono at 16 kHz.
        is ChatContentPart.Audio -> audio > 0 && "audio/wav" in audioFormats &&
            part.wave.size <= 44L + audioSeconds * 32_000L
        is ChatContentPart.Text -> true
    }

    fun accepts(kinds: List<ChatAttachmentKind>): Boolean {
        val pictures = kinds.count { it == ChatAttachmentKind.IMAGE }
        val sounds = kinds.count { it == ChatAttachmentKind.AUDIO }
        return kinds.size <= maximumFiles && pictures <= images && sounds <= audio &&
            (mixed || pictures == 0 || sounds == 0)
    }
}

sealed interface ChatContentPart {
    data class Text(val value: String) : ChatContentPart
    data class Image(val value: ChatImage) : ChatContentPart
    data class Audio(val wave: ByteArray) : ChatContentPart
}

data class PreparedAttachment(
    val member: AttachmentMember,
    val part: ChatContentPart?,
    val details: String,
    val waveform: WaveformFrame? = null,
    val problem: String? = null,
    val preparing: Boolean = false
) {
    val kind get() = member.kind
    fun state(inputs: ModelInputCapabilities) = when {
        preparing -> AttachmentState.PROCESSING
        problem != null -> AttachmentState.FAILED
        kind == ChatAttachmentKind.AUDIO && waveform != null && inputs.audio > 0 &&
            inputs.segmentedAudio && inputs.audioSeconds >= 20 && "audio/wav" in inputs.audioFormats -> AttachmentState.READY
        part == null || !inputs.accepts(part) || !inputs.accepts(listOf(kind)) -> AttachmentState.UNSUPPORTED
        else -> AttachmentState.READY
    }
}

val AttachmentMember.kind get() = when (mime.substringBefore('/')) {
    "image" -> ChatAttachmentKind.IMAGE
    "audio" -> ChatAttachmentKind.AUDIO
    else -> ChatAttachmentKind.TEXT
}

data class AudioWindow(val startMillis: Long, val endMillis: Long, val wave: ByteArray)

interface AttachmentProcessor {
    suspend fun prepare(item: AttachmentMember, path: String): PreparedAttachment
    fun windows(path: String): Flow<AudioWindow>
}
