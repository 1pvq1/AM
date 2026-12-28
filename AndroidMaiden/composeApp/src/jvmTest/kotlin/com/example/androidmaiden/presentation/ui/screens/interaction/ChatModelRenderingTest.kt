package com.example.androidmaiden.presentation.ui.screens.interaction

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.example.androidmaiden.domain.model.*
import com.example.androidmaiden.domain.service.LlmUsage
import com.example.androidmaiden.presentation.ui.screens.interaction.components.*
import com.example.androidmaiden.presentation.ui.screens.settings.llm.components.LocalModelProfileEditor
import com.example.androidmaiden.presentation.ui.theme.AppTheme
import org.jetbrains.skia.EncodedImageFormat
import java.io.File
import kotlin.test.*

@OptIn(ExperimentalComposeUiApi::class)
class ChatModelRenderingTest {
    @Test
    fun noticesRequireTwoKnownDifferentModels() {
        val first = ChatMessage("Hi", Sender.CHARACTER, runtimeModel = "E4B")
        val rows = listOf(first, ChatMessage("Hi", Sender.USER))
        assertNull(modelChange(rows + first, 2))
        assertNull(modelChange(rows + first.copy(runtimeModel = null), 2))
        assertEquals("E4B" to "12B", modelChange(rows + first.copy(runtimeModel = "12B"), 2))
    }

    @Test
    fun rendersControlsAndContext() {
        val output = File("build/reports/chat-model").apply { mkdirs() }
        for (width in listOf(360, 760)) for (theme in listOf(ThemeMode.LIGHT, ThemeMode.DARK)) {
            val metrics = ChatTurnMetrics(contextLimit = 4096, replyLimit = 512, passes = 2,
                usage = LlmUsage(620, 105, estimatedPrompt = width == 360, contextUsed = if (width == 360) null else 725))
            assertEquals((if (width == 360) 620f else 725f) / 4096, metrics.promptContextFraction)
            for (profile in listOf(false, true)) {
                val scene = ImageComposeScene(width, if (width == 360) 880 else if (profile) 620 else 720, density = Density(1f)) {
                    AppTheme(themeMode = theme, buttonDisplayStyle = if (width == 360) ButtonDisplayStyle.ICON_ONLY
                        else ButtonDisplayStyle.ICON_AND_TEXT) {
                        Surface(Modifier.fillMaxSize()) {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (profile) LocalModelProfileEditor(LocalAiModel("id", "gemma-4-12B-it", ""),
                                    LocalModelProfile(preset = "BALANCED", sampling = LocalSampling()),
                                    emptyList(), 8, true) { _, _ -> }
                                else {
                                    ContextWindowCard(metrics)
                                    TokenCard(metrics, Modifier.fillMaxWidth())
                                    ModelChangeNotice(listOf(ChatMessage("", Sender.CHARACTER, runtimeModel = "E4B"),
                                        ChatMessage("", Sender.CHARACTER, runtimeModel = "12B")), 1)
                                    val preference = ThinkingPreference(ThinkingMode.CUSTOM, 96)
                                    val targets = listOf(
                                        ThinkingTarget("small", "gemma-4-E4B-it", null, ThinkingPreference(), 256),
                                        ThinkingTarget("large", "gemma-4-12B-it", preference, ThinkingPreference(), 512)
                                    )
                                    ThinkingControl(targets, true) { _, _ -> }
                                    ThinkingOptions(targets, "large", preference.mode, "96", preference, true,
                                        onTarget = {}, onMode = {}, onCustom = {})
                                }
                            }
                        }
                    }
                }
                try {
                    scene.render().close()
                    scene.render().use { frame ->
                        checkNotNull(frame.encodeToData(EncodedImageFormat.PNG)).use {
                            assertTrue(it.bytes.size > 4000)
                            output.resolve("$theme-$width-$profile.png").writeBytes(it.bytes)
                        }
                    }
                } finally { scene.close() }
            }
        }
    }
}
