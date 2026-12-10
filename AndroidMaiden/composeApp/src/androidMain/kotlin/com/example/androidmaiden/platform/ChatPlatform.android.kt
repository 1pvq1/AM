package com.example.androidmaiden.platform

import android.content.Context
import android.os.BatteryManager
import android.os.Debug
import android.os.PowerManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

@Composable
internal actual fun rememberChatImagePicker(onResult: (Result<com.example.androidmaiden.domain.model.ChatImage>) -> Unit): () -> Unit {
    val context = LocalContext.current
    val callback by rememberUpdatedState(onResult)
    val scope = rememberCoroutineScope()
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val source = checkNotNull(context.contentResolver.openInputStream(uri)) { "Could not open the image." }
                    val bytes = source.use {
                        val output = ByteArrayOutputStream()
                        val buffer = ByteArray(8192)
                        while (output.size() <= MAX_CHAT_IMAGE_BYTES) {
                            val count = it.read(buffer)
                            if (count < 0) break
                            output.write(buffer, 0, count)
                        }
                        output.toByteArray()
                    }
                    readChatImage(uri.lastPathSegment?.substringAfterLast('/') ?: "Image", bytes).getOrThrow()
                }
            }
            callback(result)
        }
    }
    return { launcher.launch(arrayOf("image/png", "image/jpeg")) }
}

@Composable
internal actual fun rememberChatHardware(): kotlinx.coroutines.flow.Flow<ChatHardwareSample> {
    val context = LocalContext.current.applicationContext
    return remember(context) {
        flow {
            val battery = context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
            val power = context.getSystemService(Context.POWER_SERVICE) as PowerManager
            while (true) {
                emit(ChatHardwareSample(
                    proportionalMemoryMiB = (Debug.getPss() / 1024).toInt(),
                    batteryPercent = battery.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY).takeIf { it in 0..100 },
                    thermalStatus = if (android.os.Build.VERSION.SDK_INT >= 29) {
                        listOf("None", "Light", "Moderate", "Severe", "Critical", "Emergency", "Shutdown")
                            .getOrNull(power.currentThermalStatus)
                    } else null
                ))
                delay(1_000)
            }
        }.flowOn(Dispatchers.IO)
    }
}

