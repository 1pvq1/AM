package com.example.androidmaiden.platform

import androidx.compose.runtime.Composable

@Composable
internal expect fun rememberDictationAction(onStart: (String) -> Unit): (String) -> Unit

@Composable
internal expect fun limitVoiceMotion(): Boolean
