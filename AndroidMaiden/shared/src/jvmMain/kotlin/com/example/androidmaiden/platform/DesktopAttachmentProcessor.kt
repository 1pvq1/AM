package com.example.androidmaiden.platform

import com.example.androidmaiden.data.local.AttachmentMember
import com.example.androidmaiden.domain.model.ChatImage
import com.example.androidmaiden.domain.service.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.io.File
import java.nio.ByteBuffer

internal class DesktopAttachmentProcessor : AttachmentProcessor {
    override suspend fun prepare(item: AttachmentMember, path: String) = withContext(Dispatchers.IO) {
        val file = File(path)
        when (item.kind) {
            ChatAttachmentKind.IMAGE -> {
                val dimensions = tool("ffprobe", "-select_streams", "v:0", "-show_entries", "stream=width,height",
                    "-of", "csv=s=x:p=0", path).decodeToString().trim()
                val (width, height) = dimensions.split("x").map(String::toLong)
                require(width in 1..16384 && height in 1..16384 && width * height <= 40_000_000) {
                    "Image exceeds the 40 megapixel limit."
                }
                val data = tool("ffmpeg", "-i", path, "-frames:v", "1", "-vf",
                    "scale=w=min(1536\\,iw):h=min(1536\\,ih):force_original_aspect_ratio=decrease",
                    "-c:v", "png", "-f", "image2pipe", "pipe:1")
                val result = ByteBuffer.wrap(data).apply { position(16) }
                PreparedAttachment(item, ChatContentPart.Image(ChatImage(item.name, "image/png", data)),
                    "$dimensions → ${result.int}×${result.int}")
            }
            ChatAttachmentKind.AUDIO -> {
                val peaks = FloatArray(16)
                var duration = 0L
                var level = 0f
                readPcmFile(file) { frame, _ ->
                    duration = frame.elapsedMillis
                    level = maxOf(frame.level, level)
                    for (i in peaks.indices) peaks[i] = maxOf(peaks[i], frame.bands[i])
                }
                val part = if (duration <= 20_000) ChatContentPart.Audio(windows(path).first().wave) else null
                val seconds = (duration + 500) / 1000
                val time = "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}"
                PreparedAttachment(item, part, time, WaveformFrame(level, peaks.toList(), duration))
            }
            else -> error("Expected media")
        }
    }

    override fun windows(path: String) = channelFlow {
        val windows = PcmWindows { send(it) }
        decodePcmFile(File(path), VOICE_PCM_RATE) { bytes, count -> windows.append(bytes, count) }
        windows.finish()
    }.buffer(0).flowOn(Dispatchers.IO)

    private fun tool(name: String, vararg args: String): ByteArray {
        val executable = listOfNotNull(System.getenv("MAIDEN_FFMPEG")?.let { File(it).parent },
            "/opt/homebrew/bin", "/usr/local/bin", "/usr/bin")
            .map { File(it, name) }.firstOrNull(File::canExecute) ?: error("Install FFmpeg to process media.")
        val process = ProcessBuilder(executable.path, "-v", "error", "-protocol_whitelist", "file,pipe", *args)
            .redirectError(ProcessBuilder.Redirect.DISCARD).start()
        try {
            val data = process.inputStream.use { it.readNBytes(12 * 1024 * 1024) }
            check(data.isNotEmpty() && data.size < 12 * 1024 * 1024 && process.waitFor() == 0) { "Cannot decode image." }
            return data
        } finally {
            process.destroyForcibly()
        }
    }
}
