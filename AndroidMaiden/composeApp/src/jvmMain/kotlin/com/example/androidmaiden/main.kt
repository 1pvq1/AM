package com.example.androidmaiden

import androidx.compose.runtime.*
import androidx.compose.ui.window.*
import com.example.androidmaiden.di.*
import com.example.androidmaiden.data.repository.*
import com.example.androidmaiden.domain.model.*
import com.example.androidmaiden.domain.usbtransfer.*
import com.example.androidmaiden.platform.*
import com.example.androidmaiden.presentation.ui.components.*
import com.example.androidmaiden.platform.litert.*
import kotlinx.coroutines.*
import org.koin.core.context.*
import org.jetbrains.compose.resources.*

/** Starts the desktop window and releases the USB session and native inference before closing the app. */
fun main() {
    val koin = startKoin { modules(sharedModule, networkModule, platformModule, presentationModule, desktopPresentationModule) }.koin
    val inference = koin.get<DesktopInferenceEngine>()
    val settings = koin.get<SettingsRepository>()
    application {
        val icon by settings.appIcon.collectAsState(AppIcon.ORIGINAL)
        val iconPainter = painterResource(icon.artwork())
        LaunchedEffect(iconPainter) { applyDockIcon(iconPainter) }
        val scope = rememberCoroutineScope()
        var closing by remember { mutableStateOf(false) }
        Window(
            onCloseRequest = {
                if (!closing) {
                    closing = true
                    scope.launch {
                        try {
                            try {
                                inference.shutdown()
                            } finally {
                                withTimeoutOrNull(2_000) { koin.getOrNull<UsbTransferGateway>()?.disconnect() }
                            }
                        } finally {
                            exitApplication()
                        }
                    }
                }
            },
            title = "AndroidMaiden",
            icon = iconPainter,
        ) {
            App(canChangeAppIcon = true)
        }
    }
}
