@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.example.androidmaiden.platform

import com.example.androidmaiden.data.local.AttachmentMember
import com.example.androidmaiden.domain.model.ChatImage
import com.example.androidmaiden.domain.service.*
import kotlinx.coroutines.flow.emptyFlow
import platform.UIKit.*
import platform.Foundation.*
import kotlinx.cinterop.*
import platform.posix.memcpy

internal class MobileAttachmentProcessor : AttachmentProcessor {
    override fun windows(path: String) = emptyFlow<AudioWindow>()
    override suspend fun prepare(item: AttachmentMember, path: String): PreparedAttachment {
        if (item.kind != ChatAttachmentKind.IMAGE) return PreparedAttachment(item, null, item.name,
            problem = "Audio processing requires desktop Gemma.")
        val source = requireNotNull(UIImage.imageWithContentsOfFile(path))
        val width = source.size.useContents { width }
        val height = source.size.useContents { height }
        require(width in 1.0..16384.0 && height in 1.0..16384.0 && width * height <= 40_000_000)
        val ratio = minOf(1.0, 1536 / maxOf(width, height))
        val w = width * ratio
        val h = height * ratio
        UIGraphicsBeginImageContextWithOptions(platform.CoreGraphics.CGSizeMake(w, h), false, 1.0)
        try {
            source.drawInRect(platform.CoreGraphics.CGRectMake(0.0, 0.0, w, h))
            val data = checkNotNull(UIImagePNGRepresentation(checkNotNull(UIGraphicsGetImageFromCurrentImageContext())))
            val bytes = ByteArray(data.length.toInt())
            bytes.usePinned { memcpy(it.addressOf(0), data.bytes, data.length) }
            return PreparedAttachment(item, ChatContentPart.Image(ChatImage(item.name, "image/png", bytes)),
                "${width.toInt()}×${height.toInt()} → ${w.toInt()}×${h.toInt()}")
        } finally {
            UIGraphicsEndImageContext()
        }
    }
}
