package com.example.androidmaiden

import androidx.compose.ui.window.ComposeUIViewController
import com.example.androidmaiden.di.iosPresentationModule
import com.example.androidmaiden.di.networkModule
import com.example.androidmaiden.di.platformModule
import com.example.androidmaiden.di.presentationModule
import com.example.androidmaiden.di.sharedModule
import org.koin.core.context.startKoin
import platform.UIKit.UIViewController

private val appKoin by lazy { startKoin { modules(sharedModule, networkModule, platformModule, presentationModule, iosPresentationModule) } }

fun MainViewController(): UIViewController {
    appKoin
    return ComposeUIViewController { App() }
}
