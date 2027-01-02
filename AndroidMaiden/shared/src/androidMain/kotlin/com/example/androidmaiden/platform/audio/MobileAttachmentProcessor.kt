package com.example.androidmaiden.platform.audio

import com.example.androidmaiden.data.local.AttachmentMember
import com.example.androidmaiden.platform.PcmWindows
import com.example.androidmaiden.platform.VOICE_PCM_RATE
import com.example.androidmaiden.domain.model.ChatImage
import com.example.androidmaiden.domain.service.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.nio.ByteBuffer
import java.nio.ByteOrder
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import java.io.ByteArrayOutputStream

internal class MobileAttachmentProcessor(private val context: android.content.Context? = null) : AttachmentProcessor {
    override fun windows(path: String) = flow {
        val windows = PcmWindows { emit(it) }
        decodeAndroidPcm(path, context) { windows.append(it, it.size) }
        windows.finish()
    }.flowOn(Dispatchers.IO).buffer(0)

    private suspend fun audio(item: AttachmentMember, path: String): PreparedAttachment {
        val spectrum = SpeechSpectrum()
        val samples = ShortArray(spectrum.sampleCount)
        var count = 0L
        var level = 0f
        val bands = FloatArray(16)
        fun analyze() {
            val frame = spectrum.analyze(samples, count * 1000 / VOICE_PCM_RATE)
            level = maxOf(level, frame.level)
            for (i in bands.indices) bands[i] = maxOf(bands[i], frame.bands[i])
        }
        decodeAndroidPcm(path, context) { bytes ->
            val data = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            while (data.hasRemaining()) {
                samples[(count % samples.size).toInt()] = data.short
                count++
                if (count % samples.size == 0L) analyze()
            }
        }
        require(count > 0) { "The recording contains no audio." }
        if (count % samples.size != 0L) {
            samples.fill(0, (count % samples.size).toInt())
            analyze()
        }
        val duration = (count * 1000 + VOICE_PCM_RATE - 1) / VOICE_PCM_RATE
        val seconds = (duration + 500) / 1000
        val part = if (duration <= 20_000) ChatContentPart.Audio(windows(path).first().wave) else null
        return PreparedAttachment(item, part, "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}",
            WaveformFrame(level, bands.toList(), duration))
    }

    override suspend fun prepare(item: AttachmentMember, path: String): PreparedAttachment {
        if (item.kind == ChatAttachmentKind.AUDIO) return audio(item, path)
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, options)
        val w = options.outWidth
        val h = options.outHeight
        require(w in 1..16384 && h in 1..16384 && w.toLong() * h <= 40_000_000)
        options.inJustDecodeBounds = false
        while (maxOf(w,h) / options.inSampleSize.coerceAtLeast(1) > 1536) {
            options.inSampleSize = options.inSampleSize.coerceAtLeast(1) * 2
        }
        val source = requireNotNull(BitmapFactory.decodeFile(path, options))
        val orientation = runCatching { ExifInterface(path).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1) }.getOrDefault(1)
        val transform = Matrix().apply {
            when (orientation) {
                3, 4 -> setRotate(180f)
                5, 6 -> setRotate(90f)
                7, 8 -> setRotate(270f)
            }
            if (orientation in listOf(2, 4, 5, 7)) postScale(-1f, 1f)
        }
        val bitmap = Bitmap.createBitmap(source, 0, 0, source.width, source.height, transform, true)
        val output = ByteArrayOutputStream()
        check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, output))
        val details = "$w×$h → ${bitmap.width}×${bitmap.height}"
        bitmap.recycle()
        if (source !== bitmap) source.recycle()
        return PreparedAttachment(item, ChatContentPart.Image(ChatImage(item.name, "image/png", output.toByteArray())), details)
    }
}
