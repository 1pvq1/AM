package com.example.androidmaiden.presentation.ui.screens.interaction

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.layout.*
import androidx.compose.ui.unit.*
import com.example.androidmaiden.data.network.*
import com.example.androidmaiden.domain.model.*
import com.example.androidmaiden.domain.models.*
import com.example.androidmaiden.presentation.ui.components.AdaptiveActionButton
import com.example.androidmaiden.presentation.ui.screens.interaction.components.*
import com.example.androidmaiden.presentation.ui.theme.AppTheme
import com.example.androidmaiden.presentation.ui.theme.core.*
import java.io.File
import kotlin.test.*
import org.jetbrains.skia.EncodedImageFormat

@OptIn(ExperimentalComposeUiApi::class)
class ComposerModelPickerTest {
    private val device = LlmProvider("on_device", "On-device", LlmProviderType.ON_DEVICE)
    private val lan = LlmProvider("local", "LM Studio (LAN)", LlmProviderType.LOCAL_LM_STUDIO, baseUrl = "http://localhost")
    private val cloud = LlmProvider("gemini", "Gemini (Online)", LlmProviderType.GEMINI)
    private val name = "gemma-4-12B-it-long-quantized-model-name"
    private val sources = listOf(SourceOption(device, "Unloaded", true),
        SourceOption(lan, "Ready", true), SourceOption(cloud, "Unavailable", false))
    private val rows = PickerList.Content(listOf(ModelOption("1", name, ChatReadiness.Unloaded, "Quality"),
        ModelOption("2", "Gemma E2B", ChatReadiness.Ready, "Fast"),
        ModelOption("3", "Imported model", ChatReadiness.Unverified)))

    @Test
    fun verificationAndRuntimeMustMatchTheActualTarget() {
        val item = LocalAiModel("1", name, "/model")
        val models = ChatModels(listOf(item), Tiers(quality = item.id, mode = DispatchMode.Quality),
            LocalInferenceStatus(backend = LocalBackend.CPU, modelId = "other"))
        assertEquals("1", models.target("other"))
        assertEquals(ChatReadiness.Unverified, models.state("1"))
        val verified = models.copy(checks = mapOf("1" to ModelIntegrity.Verified))
        assertEquals(ChatReadiness.Unloaded, verified.state("1"))
        val loaded = verified.copy(runtime = models.runtime.copy(modelId = "1"))
        assertEquals(ChatReadiness.Ready, loaded.state("1"))
        assertEquals(ChatReadiness.Corrupted, loaded.copy(checks = mapOf("1" to ModelIntegrity.Corrupted)).state("1"))
        assertEquals(ChatReadiness.Unverified, loaded.copy(checks = mapOf("1" to ModelIntegrity.Changed)).state("1"))
    }

    @Test
    fun singleLineWithLongNamesAndLabelledButtons() {
        for (width in listOf(248, 280, 360, 520, 840)) {
            val positions = mutableMapOf<String, Rect>()
            fun measure(id: String) = Modifier.onGloballyPositioned { positions[id] = it.boundsInRoot() }
            val scene = ImageComposeScene(width, 148, density = Density(1f)) {
                AppTheme(themeMode = if (width == 360) ThemeMode.LIGHT else ThemeMode.DARK,
                    buttonDisplayStyle = ButtonDisplayStyle.ICON_AND_TEXT) {
                    Surface(Modifier.fillMaxSize()) {
                        Column {
                            ModelDispatchBar(ChatReadiness.Unloaded, name, true, {}, {}, {}, {})
                            ComposerDock(
                                add = { AdaptiveActionButton(Icons.Default.Add, "Add", {}, measure("add")) },
                                model = { Box(measure("model")) { ModelPill(device, name, ChatReadiness.Unloaded) {} } },
                                thinking = { AdaptiveActionButton(Icons.Default.Psychology, "Thinking", {}, measure("thinking")) },
                                actions = {
                                    Box(measure("gauge")) {
                                        ContextGauge(ChatTurnMetrics(contextLimit = 100,
                                            usage = com.example.androidmaiden.domain.service.LlmUsage(contextUsed = 87)),
                                            "1", emptyList(), false) {}
                                    }
                                    AdaptiveActionButton(Icons.Default.Mic, "Microphone", {}, measure("mic"))
                                    AdaptiveActionButton(Icons.AutoMirrored.Filled.Send, "Send", {}, measure("send"), prominent = true)
                                })
                        }
                    }
                }
            }
            try {
                scene.capture("toolbar-$width")
                val bounds = listOf("add", "model", "thinking", "gauge", "mic", "send").map { positions.getValue(it) }
                assertTrue(bounds.all { it.width > 0 && kotlin.math.abs(it.center.y - bounds.first().center.y) < 1f })
                assertTrue(bounds.zipWithNext().all { (a,b) -> a.right <= b.left })
                assertTrue(bounds.last().right >= width - 8)
            } finally { scene.close() }
        }
    }

    @Test
    fun attentionActionsAndReadyState() {
        var state by mutableStateOf(ChatReadiness.Unloaded)
        var action = ""
        val scene = ImageComposeScene(360, 64, density = Density(1f)) {
            AppTheme(themeMode = ThemeMode.LIGHT) {
                ModelDispatchBar(state, "Gemma", true, { action = "load" }, { action = "review" },
                    { action = "switch" }, { action = "settings" })
            }
        }
        try {
            scene.capture("unloaded")
            scene.click(205f, 24f)
            assertEquals("load", action)
            scene.click(305f, 24f)
            assertEquals("switch", action)
            state = ChatReadiness.Unverified
            scene.capture("unverified")
            scene.click(280f, 24f)
            assertEquals("review", action)
            state = ChatReadiness.Ready
            scene.capture("ready")
            action = ""
            scene.click(280f, 24f)
            assertEquals("", action)
        } finally { scene.close() }
    }

    @Test
    fun anchoredPickerRendersInsideTheComposer() {
        for (width in listOf(360, 840)) {
            var open by mutableStateOf(false)
            val scene = ImageComposeScene(width, 520, density = Density(1f)) {
                AppTheme(themeMode = ThemeMode.LIGHT) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
                        ChatInput("Draft", {}, {}, selectedProvider = lan, selectedModel = name,
                            availableProviders = listOf(device, lan, cloud), availableModels = listOf(name, "small"),
                            onModelClick = { open = true }, showModelPicker = open, onDismissModelPicker = { open = false })
                    }
                }
            }
            try {
                scene.capture("resting-$width")
                scene.click(120f, 492f)
                assertTrue(open)
                val now = System.nanoTime()
                repeat(6) { scene.render(now + it * 100_000_000L).close() }
                scene.capture("popover-$width")
            } finally { scene.close() }
        }
    }

    @Test
    fun compactDrillsDownAndWideKeepsProvidersVisible() {
        for (wide in listOf(false, true)) {
            var source by mutableStateOf<LlmProvider?>(if (wide) device else null)
            var chosen = ""
            val scene = ImageComposeScene(if (wide) 620 else 320, 400, density = Density(1f)) {
                AppTheme(themeMode = if (wide) ThemeMode.DARK else ThemeMode.LIGHT) {
                    Surface(Modifier.fillMaxWidth()) {
                        Column { PickerContent(wide, sources, source, rows, "1", { source = it }, { chosen = it }, {}, {}, {}) }
                    }
                }
            }
            try {
                scene.capture(if (wide) "expanded" else "providers")
                if (!wide) {
                    scene.click(78f, 62f)
                    assertEquals(device, source)
                    assertEquals("", chosen)
                    scene.capture("models")
                }
                scene.click(if (wide) 415f else 88f, 78f)
                assertEquals("1", chosen)
            } finally { scene.close() }
        }
    }

    private fun ImageComposeScene.click(x: Float, y: Float) {
        sendPointerEvent(PointerEventType.Press, Offset(x,y), type = PointerType.Mouse,
            buttons = PointerButtons(isPrimaryPressed = true), button = PointerButton.Primary)
        sendPointerEvent(PointerEventType.Release, Offset(x,y), type = PointerType.Mouse, button = PointerButton.Primary)
        repeat(3) { render().close() }
    }

    private fun ImageComposeScene.capture(name: String) {
        repeat(3) { render().close() }
        render().use { image ->
            checkNotNull(image.encodeToData(EncodedImageFormat.PNG)).use {
                File("build/reports/composer").apply { mkdirs() }.resolve("$name.png").writeBytes(it.bytes)
            }
        }
    }
}
