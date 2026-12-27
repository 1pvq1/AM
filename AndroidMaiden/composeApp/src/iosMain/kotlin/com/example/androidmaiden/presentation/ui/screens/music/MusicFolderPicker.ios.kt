@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.example.androidmaiden.presentation.ui.screens.music

import androidx.compose.runtime.*
import com.example.androidmaiden.domain.service.MusicDirectory
import platform.Foundation.*
import platform.UIKit.*
import platform.UniformTypeIdentifiers.UTTypeFolder
import platform.darwin.NSObject

@Composable
internal actual fun rememberMusicFolderPicker(result: (Result<MusicDirectory?>) -> Unit): () -> Unit {
    val callback by rememberUpdatedState(result)
    val delegate = remember {
        object : NSObject(), UIDocumentPickerDelegateProtocol {
            override fun documentPicker(controller: UIDocumentPickerViewController, didPickDocumentsAtURLs: List<*>) {
                callback(runCatching {
                    val url = didPickDocumentsAtURLs.single() as NSURL
                    check(url.startAccessingSecurityScopedResource())
                    try {
                        val data = requireNotNull(url.bookmarkDataWithOptions(0uL, null, null, null))
                        MusicDirectory(requireNotNull(url.path), requireNotNull(url.lastPathComponent),
                            data.base64EncodedStringWithOptions(0uL))
                    } finally {
                        url.stopAccessingSecurityScopedResource()
                    }
                })
            }

            override fun documentPickerWasCancelled(controller: UIDocumentPickerViewController) {
                callback(Result.success(null))
            }
        }
    }
    return {
        val picker = UIDocumentPickerViewController(forOpeningContentTypes = listOf(UTTypeFolder), asCopy = false)
        picker.delegate = delegate
        val root = requireNotNull(UIApplication.sharedApplication.keyWindow?.rootViewController)
        (root.presentedViewController ?: root).presentViewController(picker, true, null)
    }
}
