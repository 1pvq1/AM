package com.example.androidmaiden

import androidx.compose.ui.window.ComposeUIViewController
import com.example.androidmaiden.di.commonModule
import com.example.androidmaiden.di.platformModule
import org.koin.core.context.startKoin
import platform.UIKit.UIViewController

private val appKoin by lazy { startKoin { modules(commonModule, platformModule) } }

fun MainViewController(): UIViewController {
    appKoin
    return ComposeUIViewController { App() }
}
