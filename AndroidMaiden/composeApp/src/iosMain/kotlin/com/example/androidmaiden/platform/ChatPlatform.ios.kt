@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.example.androidmaiden.platform

import androidx.compose.runtime.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withContext
import platform.darwin.NSObject
import platform.Foundation.NSProcessInfo
import platform.Foundation.thermalState
import platform.Foundation.NSURL
import platform.UIKit.UIApplication
import platform.UIKit.UIDevice
import platform.UIKit.UIDocumentPickerDelegateProtocol
import platform.UIKit.UIDocumentPickerViewController

import com.example.androidmaiden.domain.service.AttachmentInput
import com.example.androidmaiden.domain.service.AttachmentSource
import androidx.compose.ui.Modifier
import platform.UniformTypeIdentifiers.UTTypeData
import okio.FileSystem
import okio.Path.Companion.toPath

@Composable
internal actual fun rememberAttachmentPicker(onFiles: (List<AttachmentInput>) -> Unit): () -> Unit {
    val callback by rememberUpdatedState(onFiles)
    val delegate = remember {
        object : NSObject(), UIDocumentPickerDelegateProtocol {
            override fun documentPicker(controller: UIDocumentPickerViewController, didPickDocumentsAtURLs: List<*>) {
                callback(didPickDocumentsAtURLs.filterIsInstance<NSURL>().map { url ->
                    AttachmentInput(url.lastPathComponent.orEmpty(), AttachmentSource.PICKER) {
                        FileSystem.SYSTEM.source(requireNotNull(url.path).toPath())
                    }
                })
            }
        }
    }
    return {
        val controller = UIDocumentPickerViewController(forOpeningContentTypes = listOf(UTTypeData), asCopy = true)
        controller.allowsMultipleSelection = true
        controller.delegate = delegate
        val root = UIApplication.sharedApplication.keyWindow?.rootViewController
        (root?.presentedViewController ?: root)?.presentViewController(controller, animated = true, completion = null)
        Unit
    }
}

@Composable
internal actual fun Modifier.composerDrop(onHover: (Boolean) -> Unit, onFiles: (List<AttachmentInput>) -> Unit): Modifier = this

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

