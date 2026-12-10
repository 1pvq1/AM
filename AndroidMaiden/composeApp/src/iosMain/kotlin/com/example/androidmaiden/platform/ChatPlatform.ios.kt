@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.example.androidmaiden.platform

import androidx.compose.runtime.*
import com.example.androidmaiden.domain.model.ChatImage
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import platform.darwin.NSObject
import platform.Foundation.NSProcessInfo
import platform.Foundation.thermalState
import platform.Foundation.NSURL
import platform.UIKit.UIApplication
import platform.UIKit.UIDevice
import platform.UIKit.UIDocumentPickerDelegateProtocol
import platform.UIKit.UIDocumentPickerViewController
import platform.UniformTypeIdentifiers.UTTypeJPEG
import platform.UniformTypeIdentifiers.UTTypePNG
import platform.posix.fclose
import platform.posix.fopen
import platform.posix.fread

@Composable
internal actual fun rememberChatImagePicker(onResult: (Result<ChatImage>) -> Unit): () -> Unit {
    val callback by rememberUpdatedState(onResult)
    val scope = rememberCoroutineScope()
    val delegate = remember {
        object : NSObject(), UIDocumentPickerDelegateProtocol {
            override fun documentPicker(controller: UIDocumentPickerViewController, didPickDocumentsAtURLs: List<*>) {
                val url = didPickDocumentsAtURLs.firstOrNull() as? NSURL ?: return
                scope.launch {
                    val result = withContext(Dispatchers.Default) {
                        runCatching {
                            val path = checkNotNull(url.path) { "Could not open the image." }
                            val file = checkNotNull(fopen(path, "rb")) { "Could not open the image." }
                            val buffer = ByteArray(MAX_CHAT_IMAGE_BYTES + 1)
                            val length = try {
                                buffer.usePinned { fread(it.addressOf(0), 1uL, buffer.size.toULong(), file).toInt() }
                            } finally {
                                fclose(file)
                            }
                            val bytes = buffer.copyOf(length)
                            readChatImage(url.lastPathComponent ?: "Image", bytes).getOrThrow()
                        }
                    }
                    callback(result)
                }
            }
        }
    }
    return {
        val controller = UIDocumentPickerViewController(forOpeningContentTypes = listOf(UTTypePNG, UTTypeJPEG), asCopy = true)
        controller.delegate = delegate
        val root = UIApplication.sharedApplication.keyWindow?.rootViewController
        (root?.presentedViewController ?: root)?.presentViewController(controller, animated = true, completion = null)
        Unit
    }
}

@Composable
internal actual fun rememberChatHardware(): Flow<ChatHardwareSample> = remember {
    flow {
        val device = UIDevice.currentDevice
        val monitoring = device.batteryMonitoringEnabled
        device.batteryMonitoringEnabled = true
        try {
            while (true) {
                emit(ChatHardwareSample(
                    batteryPercent = device.batteryLevel.takeIf { it in 0f..1f }?.let { (it * 100).toInt() },
                    thermalStatus = listOf("Nominal", "Fair", "Serious", "Critical")
                        .getOrNull(NSProcessInfo.processInfo.thermalState.value.toInt())
                ))
                delay(1_000)
            }
        } finally {
            device.batteryMonitoringEnabled = monitoring
        }
    }
}

