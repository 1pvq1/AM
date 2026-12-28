package com.example.androidmaiden.platform.litert

import com.example.androidmaiden.domain.model.LocalBackend
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Reads section labels only. Native loading and the model library still validate the bundle. */
internal class LiteRtHeader private constructor(metadata: String, complete: Boolean) {
    // E4B v2 and 12B both contain a hardware encoder and a drafter. Only 12B omits both adapters.
    val integrated = complete && "tf_lite_audio_encoder_hw" in metadata && "tf_lite_mtp_drafter" in metadata &&
        "tf_lite_audio_adapter" !in metadata && "tf_lite_vision_adapter" !in metadata
    val vision = "tf_lite_vision_encoder" in metadata && ("tf_lite_vision_adapter" in metadata || integrated)
    val audio = "tf_lite_audio_encoder" in metadata && ("tf_lite_audio_adapter" in metadata || integrated)

    // A filename can be changed by the document provider. Only rule out CPU on positive evidence.
    val gpuOnly = complete && "tf_lite_artisan_text_decoder" in metadata &&
        "gpu_artisan" in metadata && "tf_lite_prefill_decode" !in metadata

    fun checkBackend(backend: LocalBackend) {
        check(!gpuOnly || backend != LocalBackend.CPU) {
            "This model requires GPU. Select Auto or GPU, or choose the Standard version for CPU support."
        }
    }

    companion object {
        private const val PREFIX_BYTES = 32
        private const val MAX_HEADER_BYTES = 64 * 1024

        fun read(file: File): LiteRtHeader = RandomAccessFile(file, "r").use { input ->
            val size = input.length()
            val prefix = ByteArray(minOf(size, PREFIX_BYTES.toLong()).toInt())
            input.readFully(prefix)
            // LiteRT-LM v1 stores the absolute end of the metadata at byte 24, little endian.
            val fields = ByteBuffer.wrap(prefix).order(ByteOrder.LITTLE_ENDIAN)
            val end = if (prefix.size == PREFIX_BYTES && prefix.decodeToString(0, 8) == "LITERTLM" &&
                fields.getInt(8) == 1) fields.getLong(24) else 0L
            val complete = end in PREFIX_BYTES.toLong()..minOf(size, MAX_HEADER_BYTES.toLong())
            val limit = if (complete) end else minOf(size, 16384L)
            val bytes = ByteArray(limit.toInt())
            input.seek(0)
            input.readFully(bytes)
            LiteRtHeader(bytes.decodeToString(), complete)
        }
    }
}
