package com.example.androidmaiden.platform

import com.example.androidmaiden.data.local.AttachmentMember
import com.example.androidmaiden.domain.model.ChatImage
import com.example.androidmaiden.domain.service.*
import kotlinx.coroutines.flow.emptyFlow
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import java.io.ByteArrayOutputStream

internal class MobileAttachmentProcessor : AttachmentProcessor {
    override fun windows(path: String) = emptyFlow<AudioWindow>()
    override suspend fun prepare(item: AttachmentMember, path: String): PreparedAttachment {
        if (item.kind != ChatAttachmentKind.IMAGE) return PreparedAttachment(item, null, item.name,
            problem = "Audio processing requires desktop Gemma.")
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
