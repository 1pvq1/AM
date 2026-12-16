package com.example.androidmaiden.presentation.ui.screens.interaction

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.example.androidmaiden.domain.model.ButtonDisplayStyle
import com.example.androidmaiden.domain.model.ThemeMode
import com.example.androidmaiden.domain.service.*
import com.example.androidmaiden.presentation.ui.screens.interaction.components.*
import com.example.androidmaiden.presentation.ui.theme.AppTheme
import org.jetbrains.skia.EncodedImageFormat
import java.io.File
import kotlin.test.*

@OptIn(ExperimentalComposeUiApi::class)
class AudioProgressRenderingTest {
    @Test
    fun rendersProgressAndRecoveryAcrossWidthsAndThemes() {
        val dir = File("build/reports/audio").apply { mkdirs() }
        val rows = listOf("The train arrives at the station.", "Please use the north exit.", "Next stop…")
            .mapIndexed { index, words ->
                AudioSegment("clip", index, index * 19000L, index * 19000L + 20000,
                    if (index == 2) SegmentStatus.ACTIVE else SegmentStatus.DONE, words)
            }
        val audio = AudioProcessingState(AudioIntent.TRANSCRIBE, rows, 20, 366942)
        val base = ChatTurnProgress("session", 7L, "Gemma 4 E4B")
        for (theme in listOf(ThemeMode.LIGHT, ThemeMode.DARK)) for (width in listOf(360, 720)) {
            val outputs = mutableSetOf<Int>()
            for (case in listOf("actions", "loading", "thinking", "segments", "manual", "complete", "interrupted", "coarse")) {
                val scene = ImageComposeScene(width, 310, density = Density(1f)) {
                    AppTheme(themeMode = theme, buttonDisplayStyle = if (width == 360) ButtonDisplayStyle.ICON_ONLY
                        else ButtonDisplayStyle.ICON_AND_TEXT) {
                        Surface(Modifier.fillMaxSize()) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                when (case) {
                                    "loading" -> TurnIndicator(base.copy(phase = TurnPhase.LOADING), true)
                                    "thinking" -> TurnIndicator(base.copy(phase = TurnPhase.PROCESSING), true)
                                    "segments" -> TurnIndicator(base.copy(phase = TurnPhase.SEGMENTS, audio = audio), true)
                                    "manual" -> AudioSegmentProgress(audio, true, initiallyFollowing = false)
                                    "coarse" -> TurnIndicator(base.copy(phase = TurnPhase.SEGMENTS,
                                        audio = audio.copy(total = null, segments = emptyList())), true)
                                    "actions" -> {
                                        Text("Choose an editable instruction, then press Send.")
                                        FlowRow { AudioActions(AudioIntent.TRANSCRIBE.name, true) {} }
                                    }
                                    else -> {
                                        if (case == "interrupted") InterruptedStatus()
                                        AudioSegmentProgress(audio.copy(total = 3, segments = rows.map {
                                            it.copy(status = if (it.index == 2 && case == "interrupted")
                                                SegmentStatus.INTERRUPTED else SegmentStatus.DONE)
                                        }), true)
                                    }
                                }
                            }
                        }
                    }
                }
                try {
                    scene.render().close()
                    scene.render().use { image ->
                        checkNotNull(image.encodeToData(EncodedImageFormat.PNG)).use {
                            dir.resolve("${theme.name.lowercase()}-$width-$case.png").writeBytes(it.bytes)
                            assertTrue(outputs.add(it.bytes.contentHashCode()), case)
                        }
                    }
                } finally {
                    scene.close()
                }
            }
        }
    }
}
