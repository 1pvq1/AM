package com.example.androidmaiden.platform

import androidx.compose.runtime.*
import com.example.androidmaiden.domain.hardware.repository.DesktopResourceMonitor
import com.example.androidmaiden.domain.model.ChatImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.core.context.GlobalContext
import java.awt.FileDialog
import java.awt.Frame

@Composable
internal actual fun rememberChatImagePicker(onResult: (Result<ChatImage>) -> Unit): () -> Unit {
    val callback by rememberUpdatedState(onResult)
    val scope = rememberCoroutineScope()
    return {
        val file = FileDialog(null as Frame?, "Choose an image", FileDialog.LOAD).let { dialog ->
            try {
                dialog.isVisible = true
                dialog.files.firstOrNull()
            } finally {
                dialog.dispose()
            }
        }
        if (file != null) scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val bytes = file.inputStream().use { it.readNBytes(MAX_CHAT_IMAGE_BYTES + 1) }
                    readChatImage(file.name, bytes).getOrThrow()
                }
            }
            callback(result)
        }
    }
}

@Composable
internal actual fun rememberChatHardware(): kotlinx.coroutines.flow.Flow<ChatHardwareSample> = remember {
    GlobalContext.getOrNull()?.getOrNull<DesktopResourceMonitor>()?.samples?.map {
        ChatHardwareSample(
            residentMemoryMiB = it.appRss?.div(1_048_576),
            processCpuPercent = it.appCpu?.let { cpu -> (cpu * 100).toInt() },
            batteryPercent = it.battery?.percentage
        )
    } ?: emptyFlow()
}

