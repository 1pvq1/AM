package com.example.androidmaiden.presentation.ui.screens.interaction

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.unit.Density
import com.example.androidmaiden.domain.model.ThemeMode
import com.example.androidmaiden.domain.service.LlmUsage
import com.example.androidmaiden.presentation.ui.screens.interaction.components.*
import com.example.androidmaiden.presentation.ui.theme.AppTheme
import java.io.File
import kotlin.test.*
import org.jetbrains.skia.EncodedImageFormat

@OptIn(ExperimentalComposeUiApi::class)
class ContextGaugeTest {
    private fun metrics(tokens: Int?, limit: Int = 100) =
        ChatTurnMetrics(contextLimit = limit, usage = LlmUsage(contextUsed = tokens))

    @Test
    fun occupancyAndCapacityComeFromTheSameReading() {
        assertNull(metrics(null).promptContextFraction)
        assertNull(metrics(10, 0).promptContextFraction)
        assertEquals(1f, metrics(101).promptContextFraction)
        val report = ChatTurnMetrics(contextLimit = 128, usage = LlmUsage(promptTokens = 20,
            contextUsed = 70, capacity = 100, estimatedPrompt = true))
        assertEquals(.7f, report.promptContextFraction)
        assertFalse(report.contextEstimated)
        val estimate = report.copy(usage = LlmUsage(promptTokens = 32, estimatedPrompt = true))
        assertEquals(.25f, estimate.promptContextFraction)
        assertTrue(estimate.contextEstimated)
    }

    @Test
    fun severityFaceAndMotionAreIndependent() {
        fun read(value: Int?) = ContextReading(metrics(value).promptContextFraction)
        for (empty in listOf(read(null), read(0))) {
            assertEquals(GaugeFace.Layers, empty.face(true, true))
            assertEquals(GaugeMotion.Still, empty.motion(true, true))
        }
        assertEquals(ContextSeverity.Normal, read(69).severity)
        assertEquals(GaugeMotion.Breathe, read(42).motion(true, false))
        assertEquals(GaugeMotion.Pulse, read(70).motion(false, true))
        assertEquals(GaugeMotion.Still, read(70).motion(false, false))
        assertEquals(GaugeFace.Percentage, read(42).face(true, false))
        assertEquals(GaugeFace.Percentage, read(42).face(false, true))
        assertEquals(GaugeFace.Layers, read(84).face(false, false))
        assertEquals(GaugeFace.Percentage, read(85).face(false, false))
        assertEquals(ContextSeverity.Warning, read(89).severity)
        assertEquals(ContextSeverity.Critical, read(90).severity)
        assertEquals(GaugeMotion.Breathe, read(90).motion(false, false))
        assertEquals("100%", read(110).percent)
        assertTrue("Gemma 12B" in modelLabelsByLength("gemma-4-12B-it-long-quantized-model-name"))
        assertTrue("Gemma 4 E2B" in modelLabelsByLength("gemma-4-E2B-it.litertlm"))
    }

    @Test
    fun revealFollowsMeaningfulChangesOnly() {
        val idle = GaugeEvent("one", 4096, 250, emptyList(), false)
        assertFalse(idle.revealsAfter(idle))
        assertTrue(idle.copy(used = 320).revealsAfter(idle))
        assertTrue(idle.copy(capacity = 8192).revealsAfter(idle))
        assertTrue(idle.copy(model = "two").revealsAfter(idle))
        val attached = idle.copy(attachments = listOf("file"))
        assertTrue(attached.revealsAfter(idle))
        assertTrue(idle.revealsAfter(attached))
        val streaming = idle.copy(generating = true)
        assertFalse(streaming.revealsAfter(idle))
        assertFalse(streaming.copy(used = 251).revealsAfter(streaming))
        assertTrue(idle.revealsAfter(streaming))
    }

    @Test
    fun rendersGaugeStatesAndOpensContext() {
        for (theme in listOf(ThemeMode.DARK, ThemeMode.LIGHT)) {
            val scene = ImageComposeScene(384, 96, density = Density(1f)) {
                AppTheme(themeMode = theme) {
                    Surface {
                        Column {
                            Row {
                                for (value in listOf(null, 0, 42, 70, 84, 85, 90, 100)) {
                                    ContextGauge(metrics(value), "model", emptyList(), false) {}
                                }
                            }
                            Row {
                                for (value in listOf(null, 0, 42, 70, 84, 85, 90, 100)) {
                                    val reading = ContextReading(metrics(value).promptContextFraction)
                                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                                        GaugeDial(reading, reading.face(true, false)) { 0.5f }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            try { scene.capture("context-"+theme.name) } finally { scene.close() }
        }
        val scene = ImageComposeScene(360, 720, density = Density(1f)) {
            AppTheme(themeMode = ThemeMode.LIGHT) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
                    ChatInput("Draft", {}, {})
                }
            }
        }
        try {
            val before = scene.capture("context-before")
            val point = Offset(300f, 692f)
            scene.sendPointerEvent(PointerEventType.Press, point, type = PointerType.Mouse,
                buttons = PointerButtons(isPrimaryPressed = true), button = PointerButton.Primary)
            scene.sendPointerEvent(PointerEventType.Release, point, type = PointerType.Mouse, button = PointerButton.Primary)
            assertFalse(before.contentEquals(scene.capture("context-sheet")))
        } finally { scene.close() }
    }

    private fun ImageComposeScene.capture(name: String): ByteArray {
        repeat(4) { render().close() }
        return render().use { image ->
            requireNotNull(image.encodeToData(EncodedImageFormat.PNG)).use {
                val bytes = it.bytes
                File("build/reports/composer").apply { mkdirs() }.resolve("$name.png").writeBytes(bytes)
                bytes
            }
        }
    }
}
