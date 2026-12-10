package com.example.androidmaiden.platform

import androidx.compose.runtime.Composable
import com.example.androidmaiden.domain.model.ChatImage
import kotlinx.coroutines.flow.Flow

internal const val MAX_CHAT_IMAGE_BYTES = 4 * 1024 * 1024

internal fun readChatImage(name: String, bytes: ByteArray): Result<ChatImage> = runCatching {
    require(bytes.size <= MAX_CHAT_IMAGE_BYTES) { "Choose an image up to 4 MiB." }
    val mime = when {
        bytes.size >= 8 && bytes.take(8) == listOf(-119, 80, 78, 71, 13, 10, 26, 10).map { it.toByte() } -> "image/png"
        bytes.size >= 3 && bytes[0] == 0xff.toByte() && bytes[1] == 0xd8.toByte() && bytes[2] == 0xff.toByte() -> "image/jpeg"
        else -> error("Choose a PNG or JPEG image.")
    }
    ChatImage(name, mime, bytes)
}

@Composable
internal expect fun rememberChatImagePicker(onResult: (Result<ChatImage>) -> Unit): () -> Unit

@Composable
internal expect fun rememberChatHardware(): Flow<ChatHardwareSample>

internal data class ChatHardwareSample(
    val residentMemoryMiB: Long? = null,
    val proportionalMemoryMiB: Int? = null,
    val processCpuPercent: Int? = null,
    val batteryPercent: Int? = null,
    val thermalStatus: String? = null
)

