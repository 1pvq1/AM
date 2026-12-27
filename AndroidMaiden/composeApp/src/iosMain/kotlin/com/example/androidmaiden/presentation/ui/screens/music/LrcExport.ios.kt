@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
package com.example.androidmaiden.presentation.ui.screens.music

import androidx.compose.runtime.*
import okio.FileSystem
import okio.Path.Companion.toPath
import platform.Foundation.*
import platform.UIKit.*
import platform.darwin.NSObject

@Composable
internal actual fun rememberLrcExport(done: (Boolean) -> Unit): (String) -> Unit {
    val callback by rememberUpdatedState(done)
    val delegate = remember {
        object : NSObject(), UIDocumentPickerDelegateProtocol {
            override fun documentPicker(controller: UIDocumentPickerViewController, didPickDocumentsAtURLs: List<*>) {
                callback(didPickDocumentsAtURLs.isNotEmpty())
            }
        }
    }
    return { text ->
        runCatching {
            val path = NSTemporaryDirectory().toPath() / (NSUUID().UUIDString + ".lrc")
            FileSystem.SYSTEM.write(path) { writeUtf8(text) }
            val picker = UIDocumentPickerViewController(forExportingURLs = listOf(NSURL.fileURLWithPath(path.toString())), asCopy = true)
            picker.delegate = delegate
            val root = checkNotNull(UIApplication.sharedApplication.keyWindow?.rootViewController)
            (root.presentedViewController ?: root).presentViewController(picker, animated = true, completion = null)
        }.onFailure { done(false) }
        Unit
    }
}
