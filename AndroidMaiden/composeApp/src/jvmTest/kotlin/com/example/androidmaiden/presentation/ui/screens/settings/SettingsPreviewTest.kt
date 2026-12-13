package com.example.androidmaiden.presentation.ui.screens.settings

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.example.androidmaiden.domain.model.*
import com.example.androidmaiden.domain.service.SpeechEngineOption
import com.example.androidmaiden.presentation.ui.components.LocalSettingsHeaderProvided
import com.example.androidmaiden.presentation.ui.screens.settings.appearance.*
import com.example.androidmaiden.presentation.ui.screens.settings.general.LanguageSettingsGroup
import com.example.androidmaiden.presentation.ui.theme.AppTheme
import kotlinx.coroutines.awaitCancellation
import org.jetbrains.skia.EncodedImageFormat
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.*

@OptIn(ExperimentalComposeUiApi::class)
class SettingsPreviewTest {
    private fun show(
        width: Int = 360,
        height: Int = 760,
        rtl: Boolean = false,
        theme: ThemeMode = ThemeMode.LIGHT,
        content: @Composable () -> Unit
    ) = ImageComposeScene(width, height, density = Density(1f, if (rtl) 1.3f else 1f)) {
        CompositionLocalProvider(LocalSettingsHeaderProvided provides true,
            LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr) {
            AppTheme(themeMode = theme) { Surface(Modifier.fillMaxSize()) { content() } }
        }
    }

    private var frameTime = System.nanoTime()
    private fun ImageComposeScene.settle() = repeat(5) {
        frameTime += 100_000_000
        render(frameTime).close()
    }

    private fun ImageComposeScene.click(x: Float, y: Float) {
        val point = Offset(x, y)
        sendPointerEvent(PointerEventType.Press, point, type = PointerType.Mouse,
            buttons = PointerButtons(isPrimaryPressed = true), button = PointerButton.Primary)
        sendPointerEvent(PointerEventType.Release, point, type = PointerType.Mouse, button = PointerButton.Primary)
        settle()
    }

    private fun ImageComposeScene.capture(name: String): ByteArray {
        settle()
        val report = Files.createDirectories(Path.of("build/reports/settings"))
        return render(frameTime + 10_000_000).use { image ->
            requireNotNull(image.encodeToData(EncodedImageFormat.PNG)).use {
                val data = it.bytes
                Files.write(report.resolve("$name.png"), data)
                data
            }
        }
    }

    @Test
    fun nativeLanguagePickerSelectsOnceAndCollapses() {
        val choices = mutableListOf<Language>()
        var current by mutableStateOf(Language.CHINESE)
        for (rtl in listOf(false, true)) {
            val scene = show(rtl = rtl, height = 580) {
                LanguageSettingsGroup(current) { choices.add(it); current = it }
            }
            try {
                scene.settle()
                scene.click(128f, 36f)
                scene.capture(if (rtl) "languages-rtl" else "languages")
                if (!rtl) {
                    scene.click(120f, 150f)
                    assertEquals(listOf(Language.ENGLISH), choices)
                }
            } finally {
                scene.close()
            }
        }
    }

    @Test
    fun paletteAndStyleReactToSelections() {
        var palette by mutableStateOf(AppThemeType.DEFAULT)
        var style by mutableStateOf(ButtonDisplayStyle.ICON_AND_TEXT)
        val scene = show(height = 760) {
            AppTheme(themeType = palette, themeMode = ThemeMode.LIGHT) {
                AppearanceSettingsGroup(ThemeMode.LIGHT, {}, palette, { palette = it }, false, {}, style, { style = it })
            }
        }
        try {
            scene.settle()
            scene.click(100f, 120f)
            scene.capture("palettes")
            scene.click(120f, 230f)
            assertEquals(AppThemeType.MAIDEN, palette)
            val both = scene.capture("palette-maiden")
            style = ButtonDisplayStyle.TEXT_ONLY
            assertFalse(both.contentEquals(scene.capture("palette-text")))
        } finally {
            scene.close()
        }
    }

    @Test
    fun chatRespondsToEachDisplayPreference() {
        var settings by mutableStateOf(ChatDisplaySettings())
        val scene = show(theme = ThemeMode.DARK, height = 670) {
            ChatPersonalizationSettingsGroup(settings, speechEngines = listOf(SpeechEngineOption("system")),
                playSample = { _, _ -> error("No autoplay") })
        }
        try {
            var before = scene.capture("chat-regular")
            fun update(name: String, value: ChatDisplaySettings) {
                settings = value
                val after = scene.capture("chat-$name")
                assertFalse(before.contentEquals(after), name)
                before = after
            }
            update("accent", settings.copy(background = ChatBackground.ACCENT))
            update("rich", settings.copy(richMarkdown = true))
            update("anchored", settings.copy(anchoredParagraphs = true))
            update("virtual", settings.copy(viewMode = ChatViewMode.VIRTUAL))
        } finally {
            scene.close()
        }
    }

    @Test
    fun previewWorksWithoutSpeechAndShowsPlaybackFailure() {
        val silent = show(width = 640, height = 560) {
            ChatPersonalizationSettingsGroup(settings = ChatDisplaySettings(background = ChatBackground.COMPANION))
        }
        try {
            silent.capture("chat-no-engine")
        } finally {
            silent.close()
        }
        var calls = 0
        val failure = show(height = 300) {
            ChatSample(ChatDisplaySettings(), "test") { _, _ ->
                calls++
                error("Test failure")
            }
        }
        try {
            failure.settle()
            failure.click(305f, 40f)
            failure.capture("chat-retry")
            failure.click(305f, 40f)
            assertEquals(2, calls)
        } finally {
            failure.close()
        }
    }

    @Test
    fun speechIsExplicitAndCancelsOnStopEngineChangeAndDisposal() {
        var id by mutableStateOf("first")
        val opened = mutableListOf<String>()
        var closed = 0
        val scene = show(height = 280) {
            ChatSample(ChatDisplaySettings(), id) { engine, text ->
                assertEquals("Take a walk. Try the path by the river.", text)
                opened.add(engine)
                try { awaitCancellation() } finally { closed++ }
            }
        }
        try {
            scene.settle()
            assertTrue(opened.isEmpty())
            scene.click(305f, 40f)
            scene.capture("chat-stop")
            scene.click(305f, 40f)
            assertEquals(1, closed)
            scene.click(305f, 40f)
            id = "second"
            scene.settle()
            assertEquals(2, closed)
            scene.click(305f, 40f)
            assertEquals(listOf("first", "first", "second"), opened)
        } finally {
            scene.close()
        }
        assertEquals(3, closed)
    }
}
