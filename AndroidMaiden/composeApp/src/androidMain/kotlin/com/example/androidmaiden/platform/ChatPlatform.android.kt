package com.example.androidmaiden.platform

import android.content.ContentResolver
import android.net.Uri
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

import com.example.androidmaiden.domain.service.AttachmentInput
import com.example.androidmaiden.domain.service.AttachmentSource
import androidx.compose.ui.Modifier
import okio.source
import android.provider.OpenableColumns

internal fun ContentResolver.documentName(uri: Uri): String = runCatching {
    query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
        if (it.moveToFirst()) it.getString(0) else null
    }
}.getOrNull() ?: uri.lastPathSegment.orEmpty().substringAfterLast('/')

@Composable
internal actual fun rememberAttachmentPicker(onFiles: (List<AttachmentInput>) -> Unit): () -> Unit {
    val resolver = LocalContext.current.contentResolver
    val callback by rememberUpdatedState(onFiles)
    val scope = rememberCoroutineScope()
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        scope.launch {
            callback(withContext(Dispatchers.IO) {
                uris.map { uri ->
                    val name = resolver.documentName(uri)
                    AttachmentInput(name, AttachmentSource.PICKER) { checkNotNull(resolver.openInputStream(uri)).source() }
                }
            })
        }
    }
    return { launcher.launch(arrayOf("*/*")) }
}

@Composable
internal actual fun Modifier.composerDrop(onHover: (Boolean) -> Unit, onFiles: (List<AttachmentInput>) -> Unit): Modifier = this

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

