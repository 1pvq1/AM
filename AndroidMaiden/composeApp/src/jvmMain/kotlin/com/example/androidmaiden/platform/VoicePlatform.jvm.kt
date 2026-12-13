package com.example.androidmaiden.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

@Composable
internal actual fun rememberDictationAction(onStart: (String) -> Unit): (String) -> Unit = onStart

@Composable
internal actual fun limitVoiceMotion(): Boolean = produceState(false) {
    if (System.getProperty("os.name").startsWith("Mac")) {
        value = withContext(Dispatchers.IO) {
            macSetting("/usr/bin/defaults", "read", "com.apple.universalaccess", "reduceMotion").trim() == "1" ||
                Regex("lowpowermode\\s+1").containsMatchIn(macSetting("/usr/bin/pmset", "-g"))
        }
    }
}.value

private fun macSetting(vararg arguments: String): String = runCatching {
    val process = ProcessBuilder(*arguments).redirectError(ProcessBuilder.Redirect.DISCARD).start()
    try {
        if (process.waitFor(1, TimeUnit.SECONDS)) process.inputStream.bufferedReader().use { it.readText() } else ""
    } finally {
        process.destroyForcibly()
    }
}.getOrDefault("")
