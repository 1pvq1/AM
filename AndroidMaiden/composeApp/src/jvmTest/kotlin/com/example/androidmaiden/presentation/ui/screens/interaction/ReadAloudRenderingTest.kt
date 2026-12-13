package com.example.androidmaiden.presentation.ui.screens.interaction

import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.example.androidmaiden.domain.model.ButtonDisplayStyle
import com.example.androidmaiden.domain.model.ChatMessage
import com.example.androidmaiden.domain.model.Sender
import com.example.androidmaiden.domain.model.ThemeMode
import com.example.androidmaiden.presentation.ui.markdown.prepareSpokenSentences
import com.example.androidmaiden.presentation.ui.markdown.MarkdownRenderer
import com.example.androidmaiden.presentation.ui.markdown.components.LocalSpokenTextViewport
import com.example.androidmaiden.presentation.ui.markdown.components.SpokenTextViewport
import com.example.androidmaiden.presentation.ui.screens.interaction.components.ChatMessageBubble
import com.example.androidmaiden.presentation.ui.screens.interaction.components.ReadAloudButton
import com.example.androidmaiden.presentation.ui.screens.interaction.components.ReadAloudDock
import com.example.androidmaiden.presentation.ui.theme.AppTheme
import org.jetbrains.compose.ui.tooling.preview.Preview
import org.jetbrains.skia.EncodedImageFormat
import java.nio.file.Files
import java.nio.file.Path
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

private val exampleReply = ChatMessage("The first sentence is idle. This **second sentence** is being read. The third sentence follows.", Sender.CHARACTER)

class ReadAloudRenderingTest {
    @OptIn(ExperimentalComposeUiApi::class)
    @Test
    fun followsTheFirstSentenceOfAnOversizedReplyInReverseLayout() = runBlocking {
        val text = "First sentence. " + List(60) { "\n\nParagraph number $it." }.joinToString("")
        val sentence = prepareSpokenSentences(text, rich = true).first()
        val list = LazyListState()
        val scene = ImageComposeScene(520, 240, density = Density(1f), coroutineContext = coroutineContext) {
            AppTheme {
                val viewport = remember { SpokenTextViewport { list.scrollBy(-it) } }
                LazyColumn(
                    Modifier.fillMaxSize()
                        .onGloballyPositioned { viewport.positioned(it.positionInRoot().y, it.size.height) },
                    state = list, reverseLayout = true
                ) {
                    item {
                        CompositionLocalProvider(LocalSpokenTextViewport provides viewport) {
                            MarkdownRenderer(text, richMarkdown = true, spokenSentence = sentence, followSpeech = true)
                        }
                    }
                }
            }
        }
        try {
            withTimeout(6_000) {
                while (list.firstVisibleItemScrollOffset < 900) {
                    scene.render().close()
                    delay(20)
                }
            }
        } finally {
            scene.close()
        }
    }

    @OptIn(ExperimentalComposeUiApi::class)
    @Test
    fun capturesAndChecksHighlightAndPlaybackControlsInBothThemes() {
        val report = Path.of("build", "reports", "read-aloud")
        Files.createDirectories(report)
        for (theme in listOf(ThemeMode.LIGHT, ThemeMode.DARK)) {
            val frames = mutableMapOf<String, IntArray>()
            for ((name, phase) in listOf("idle" to null, "playing" to SpeechPhase.PLAYING,
                "paused" to SpeechPhase.PAUSED, "offscreen" to SpeechPhase.PAUSED)) {
                var highlightColor = 0
                val scene = ImageComposeScene(560, 212, density = Density(1f)) {
                    AppTheme(themeMode = theme, buttonDisplayStyle = ButtonDisplayStyle.ICON_AND_TEXT) {
                        highlightColor = MaterialTheme.colorScheme.primaryContainer.toArgb()
                        ReadAloudPreviewContent(phase, offscreen = name == "offscreen")
                    }
                }
                try {
                    scene.render().close()
                    val path = report.resolve("${theme.name.lowercase()}-$name.png")
                    scene.render().use { image ->
                        requireNotNull(image.encodeToData(EncodedImageFormat.PNG)).use { data ->
                            Files.write(path, data.bytes)
                        }
                    }
                    val screenshot = ImageIO.read(path.toFile())
                    val pixels = screenshot.getRGB(0, 0, screenshot.width, screenshot.height, null, 0, screenshot.width)
                    frames[name] = pixels
                    if (name == "idle" || name == "offscreen") assertFalse(pixels.contains(highlightColor))
                    else assertTrue(pixels.count { it == highlightColor } > 200, "$theme $name shows a highlighted sentence")
                } finally {
                    scene.close()
                }
            }
            assertFalse(frames.getValue("playing").contentEquals(frames.getValue("paused")))
        }
    }
}

@Preview
@Composable
private fun ReadAloudPreview() {
    AppTheme { ReadAloudPreviewContent(SpeechPhase.PLAYING, offscreen = false) }
}

@Composable
private fun ReadAloudPreviewContent(phase: SpeechPhase?, offscreen: Boolean) {
    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.padding(16.dp)) {
            if (offscreen && phase != null) {
                Spacer(Modifier.weight(1f))
                ReadAloudDock(phase, toggle = {})
                TextComposerPreview()
            } else {
                val sentence = if (phase == null) null else prepareSpokenSentences(exampleReply.message, false)[1]
                ChatMessageBubble(exampleReply, spokenSentence = sentence)
                Row(Modifier.padding(start = 40.dp)) {
                    ReadAloudButton(phase, onClick = {})
                }
            }
        }
    }
}

@Composable
private fun TextComposerPreview() {
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceVariant) {
        androidx.compose.material3.Text("Message…", Modifier.padding(16.dp))
    }
}
