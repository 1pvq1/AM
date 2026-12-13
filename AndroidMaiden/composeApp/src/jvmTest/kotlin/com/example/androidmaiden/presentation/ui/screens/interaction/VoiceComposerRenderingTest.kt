package com.example.androidmaiden.presentation.ui.screens.interaction

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.HourglassTop
import com.example.androidmaiden.data.local.AttachmentMember
import com.example.androidmaiden.presentation.ui.screens.interaction.components.AudioVisualizer
import com.example.androidmaiden.presentation.ui.screens.interaction.components.AttachmentTray
import com.example.androidmaiden.presentation.ui.screens.interaction.components.DropNotice
import com.example.androidmaiden.presentation.ui.screens.interaction.components.ComposerNotice
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.example.androidmaiden.domain.model.ButtonDisplayStyle
import com.example.androidmaiden.domain.model.ThemeMode
import com.example.androidmaiden.domain.service.*
import com.example.androidmaiden.presentation.ui.screens.interaction.components.ChatInput
import com.example.androidmaiden.presentation.ui.screens.interaction.components.VoiceComposerContent
import com.example.androidmaiden.presentation.ui.screens.interaction.components.VoiceWaveformStyle
import com.example.androidmaiden.presentation.ui.theme.AppTheme
import org.jetbrains.skia.EncodedImageFormat
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.*

@OptIn(ExperimentalComposeUiApi::class)
class VoiceComposerRenderingTest {
    @Test
    fun capturesAttachmentStatesAndChecksForDistinctOutput() {
        val folder = File("build/reports/composer").apply { mkdirs() }
        val note = AttachmentMember(1, 0, "note", "Notes.md", "text/plain", 12, "DROP")
        val text = PreparedAttachment(note, ChatContentPart.Text("A short note"), "12 characters")
        val wave = WaveformFrame(.35f, listOf(.12f,.3f,.7f,.86f,.93f,.6f,.54f,.72f,.3f,.8f,.6f,.3f,.13f,.4f,.1f,.2f), 8000)
        val audio = PreparedAttachment(note.copy(key = "voice", name = "Voice.wav", mime = "audio/wav"),
            ChatContentPart.Audio(byteArrayOf()), "0:08", wave)
        val cases = listOf("empty", "drop", "importing", "ready", "failed", "unsupported", "recording")
        for (theme in listOf(ThemeMode.LIGHT, ThemeMode.DARK)) {
            val compact = theme == ThemeMode.LIGHT
            val width = if (compact) 360 else 720
            val hashes = mutableSetOf<Int>()
            for (case in cases) {
                val scene = ImageComposeScene(width, 280, density = Density(1f)) {
                    AppTheme(themeMode = theme, buttonDisplayStyle = if (compact) ButtonDisplayStyle.ICON_ONLY
                        else ButtonDisplayStyle.ICON_AND_TEXT) {
                        Surface(Modifier.fillMaxSize()) {
                            Column(Modifier.padding(12.dp)) {
                                when (case) {
                                    "empty" -> Unit
                                    "drop" -> DropNotice()
                                    "importing" -> ComposerNotice(Icons.Default.HourglassTop, "Importing 1/2 · Notes.md")
                                    "recording" -> VoiceComposerContent(VoiceState.Listening(SttAudioSource.MicrophoneStream),
                                        remember { mutableStateOf(wave) }, 8, 35, false, VoiceWaveformStyle.BARS,
                                        {}, {}, {}, {}, recording = true, toggleStyle = {})
                                    else -> AttachmentTray(
                                        when (case) {
                                            "failed" -> listOf(text.copy(part = null, problem = "File missing"))
                                            "unsupported" -> listOf(audio)
                                            else -> listOf(text, audio)
                                        }, case == "ready", case != "unsupported", true, {}, {}, { _, _ -> }, {}, {}, {})
                                }
                                ChatInput(if (case in listOf("empty", "ready")) "Draft text" else "", {}, {})
                            }
                        }
                    }
                }
                try {
                    scene.render().close()
                    scene.render().use { image ->
                        checkNotNull(image.encodeToData(EncodedImageFormat.PNG)).use {
                            folder.resolve("${theme.name.lowercase()}-$case.png").writeBytes(it.bytes)
                            assertTrue(hashes.add(it.bytes.contentHashCode()), case)
                        }
                    }
                } finally {
                    scene.close()
                }
            }
        }
    }

    @Test
    fun measuresComposerEditsWithLiveWaveform() {
        val frames = mutableStateOf(WaveformFrame(0f))
        val draft = mutableStateOf("")
        for (style in VoiceWaveformStyle.entries) {
            val scene = ImageComposeScene(360, 240, density = Density(1f)) {
                AppTheme(themeMode = ThemeMode.LIGHT, buttonDisplayStyle = ButtonDisplayStyle.ICON_ONLY) {
                    Column {
                        AudioVisualizer(frames, style, false, Modifier.fillMaxWidth().height(48.dp))
                        ChatInput(draft.value, {}, {})
                    }
                }
            }
            try {
                for (edit in listOf(false, true)) {
                    val samples = List(80) { index ->
                        val start = System.nanoTime()
                        frames.value = WaveformFrame(.5f, List(16) { ((it + index) % 16) / 16f }, index * 32L)
                        if (edit) draft.value = "Draft $index"
                        scene.render().close()
                        System.nanoTime() - start
                    }.drop(20).sorted()
                    println("Headless $style editing=$edit median=${samples[30] / 1000}us p95=${samples[56] / 1000}us")
                }
            } finally {
                scene.close()
            }
        }
    }

    @Test
    fun removesRepeatedWindowWordsWithoutCuttingWordFragments() {
        assertEquals("today", trimAudioOverlap("we are sailing", "are sailing today"))
        assertEquals("standing", trimAudioOverlap("understand", "standing"))
        assertEquals("继续", trimAudioOverlap("一起出发", "一起出发继续"))
    }

    @Test
    fun recordsCompactAndDesktopPanelsInBothThemes() {
        val folder = File("build/reports/voice").apply { mkdirs() }
        val capture = SttAudioSource.MicrophoneStream
        val partial = Transcript("Add a note about the recording and send it after lunch.", 24_300, "en-US", 0.92f)
        val states = listOf(
            "preparing" to VoiceState.Initializing(capture),
            "listening" to VoiceState.Listening(capture, partial),
            "finalizing" to VoiceState.Transcribing(partial),
            "error" to VoiceState.Error(SttProblem.PERMISSION, recoverable = true)
        )
        for (theme in listOf(ThemeMode.LIGHT, ThemeMode.DARK)) {
            for ((name, state) in states) {
                val compact = name != "listening" || theme == ThemeMode.LIGHT
                val width = if (compact) 360 else 720
                val style = if (compact) ButtonDisplayStyle.ICON_ONLY else ButtonDisplayStyle.ICON_AND_TEXT
                val waveform = if (compact) VoiceWaveformStyle.BARS else VoiceWaveformStyle.RIBBON
                val illustration = listOf(.12f, .3f, .7f, .86f, .93f, .6f, .54f, .72f, .3f, .8f, .6f, .3f, .13f, .4f, .1f, .2f)
                var panelColor = 0
                val scene = ImageComposeScene(width, 280, density = Density(1f)) {
                    AppTheme(themeMode = theme, buttonDisplayStyle = style) {
                        panelColor = MaterialTheme.colorScheme.surfaceContainerHigh.toArgb()
                        Surface(Modifier.fillMaxSize()) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                val frames = remember { mutableStateOf(WaveformFrame(.35f, illustration, 24_300)) }
                                VoiceComposerContent(
                                    state, frames, 24, 35, false, waveform,
                                    retry = {}, finish = {}, discard = {}, keyboard = {}, toggleStyle = {}
                                )
                                ChatInput("", {}, {})
                            }
                        }
                    }
                }
                val output = folder.resolve("${theme.name.lowercase()}-$name.png")
                try {
                    scene.render().close()
                    scene.render().use { image ->
                        checkNotNull(image.encodeToData(EncodedImageFormat.PNG)).use { output.writeBytes(it.bytes) }
                    }
                    val image = ImageIO.read(output)
                    assertEquals(width, image.width)
                    assertTrue((0 until width).count { image.getRGB(it, 85) == panelColor } > width / 2)
                } finally {
                    scene.close()
                }
            }
        }
    }

    @Test
    fun dictatesIntoTheSelectionAndKeepsTheRestOfTheDraft() {
        assertEquals(DictationInsertion("Please add a note today", 17),
            spliceDictation("Please delete today", 13, 7, "add a note"))
        assertEquals(DictationInsertion("你好世界", 2), spliceDictation("世界", 0, 0, "你好"))
        assertEquals(DictationInsertion("Say hello", 9), spliceDictation("Say", 3, 3, "hello"))
    }
}
