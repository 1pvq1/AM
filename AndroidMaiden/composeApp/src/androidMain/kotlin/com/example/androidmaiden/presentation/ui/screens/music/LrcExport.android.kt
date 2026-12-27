package com.example.androidmaiden.presentation.ui.screens.music

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.*

@Composable
internal actual fun rememberLrcExport(done: (Boolean) -> Unit): (String) -> Unit {
    val resolver = LocalContext.current.contentResolver
    val scope = rememberCoroutineScope()
    var pending by remember { mutableStateOf<String?>(null) }
    val create = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val payload = pending
        pending = null
        if (uri != null && payload != null) scope.launch {
            done(withContext(Dispatchers.IO) {
                runCatching { checkNotNull(resolver.openOutputStream(uri)).use { it.write(payload.encodeToByteArray()) } }.isSuccess
            })
        }
    }
    return { text -> pending = text; create.launch("lyrics.lrc") }
}
