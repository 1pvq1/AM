package com.example.androidmaiden.platform

import androidx.compose.runtime.Composable
import platform.Foundation.*
import platform.UIKit.UIAccessibilityIsReduceMotionEnabled

@Composable
internal actual fun rememberDictationAction(onStart: (String) -> Unit): (String) -> Unit = onStart

@Composable
internal actual fun limitVoiceMotion(): Boolean =
    UIAccessibilityIsReduceMotionEnabled() || NSProcessInfo.processInfo.lowPowerModeEnabled
