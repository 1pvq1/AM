package com.example.androidmaiden.platform

import android.Manifest
import android.animation.ValueAnimator
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext

@Composable
internal actual fun rememberDictationAction(onStart: (String) -> Unit): (String) -> Unit {
    val context = LocalContext.current
    val action by rememberUpdatedState(onStart)
    var pending by rememberSaveable { mutableStateOf<String?>(null) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        pending?.let(action)
        pending = null
    }
    return { sessionId ->
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            action(sessionId)
        } else if (pending == null) {
            pending = sessionId
            permission.launch(Manifest.permission.RECORD_AUDIO)
        }
    }
}

@Composable
internal actual fun limitVoiceMotion(): Boolean {
    val context = LocalContext.current
    return context.getSystemService(PowerManager::class.java)?.isPowerSaveMode == true ||
        (Build.VERSION.SDK_INT >= 26 && !ValueAnimator.areAnimatorsEnabled())
}
