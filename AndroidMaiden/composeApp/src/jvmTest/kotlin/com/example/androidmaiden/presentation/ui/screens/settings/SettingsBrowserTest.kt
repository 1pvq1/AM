package com.example.androidmaiden.presentation.ui.screens.settings

import androidx.compose.foundation.layout.fillMaxSize
import com.example.androidmaiden.presentation.ui.screens.settings.appearance.ControlAppearanceSettingsContentPreview
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.example.androidmaiden.presentation.ui.adaptive.WindowSizeCategory
import com.example.androidmaiden.presentation.ui.adaptive.WindowSizeCategory.*
import com.example.androidmaiden.presentation.ui.adaptive.WindowSizeClass
import androidx.compose.ui.unit.LayoutDirection
import com.example.androidmaiden.domain.model.ThemeMode
import com.example.androidmaiden.domain.service.TodoReminderDelivery
import com.example.androidmaiden.presentation.ui.screens.settings.appearance.PreviewAppearanceSettingsGroup
import com.example.androidmaiden.presentation.ui.screens.settings.general.NotificationsSettingsGroup
import com.example.androidmaiden.presentation.ui.screens.settings.general.NetworkSettingsGroupPreview
import com.example.androidmaiden.presentation.ui.theme.AppTheme
import org.jetbrains.skia.EncodedImageFormat
import javax.imageio.ImageIO
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.*

@OptIn(ExperimentalComposeUiApi::class)
class SettingsBrowserTest {
    @Test
    fun matchesLocalizedWordsAcrossSectionAndLabels() {
        val entry = SettingsEntry(SettingsSection.LLM, "LLM Settings", listOf("API Key", "本地模型"))
        assertTrue(entry.matches(searchWords("  ")))
        assertTrue(entry.matches(searchWords("key  llm")))
        assertTrue(entry.matches(searchWords("模型")))
        assertFalse(entry.matches(searchWords("api missing")))
    }

    @Test
    fun togglingViewPreservesOpenSectionAndAllowsCollapse() {
        var active by mutableStateOf<SettingsSection?>(null)
        val scene = ImageComposeScene(320, 700, density = Density(1f, 1.2f)) {
            AppTheme(themeMode = ThemeMode.LIGHT) {
                SettingsBrowser(Compact, active, { active = it }) { PreviewAppearanceSettingsGroup() }
            }
        }
        fun click(x: Float, y: Float) {
            val at = Offset(x, y)
            scene.sendPointerEvent(PointerEventType.Press, at, type = PointerType.Mouse,
                buttons = PointerButtons(isPrimaryPressed = true), button = PointerButton.Primary)
            scene.sendPointerEvent(PointerEventType.Release, at, type = PointerType.Mouse, button = PointerButton.Primary)
            repeat(3) { scene.render().close() }
        }
        try {
            repeat(2) { scene.render().close() }
            click(280f, 32f)
            click(240f, 90f)
            assertEquals(SettingsSection.LANGUAGE, active)
            click(280f, 32f)
            assertEquals(SettingsSection.LANGUAGE, active)
            // Switching layouts scrolls the open section directly below the toolbar.
            click(120f, 90f)
            assertNull(active)
        } finally {
            scene.close()
        }
    }

    @Test
    fun selectingReminderResultOpensSectionWithoutChangingDelivery() {
        for (category in WindowSizeCategory.entries) {
            for (layout in category.settingsLayouts) checkReminderResult(category, layout)
        }
    }

    private fun checkReminderResult(category: WindowSizeCategory, layout: SettingsLayout) {
        var selected by mutableStateOf<SettingsSection?>(null)
        var manageCalls = 0
        val width = when (category) {
            Compact -> 360
            Medium -> 700
            Expanded -> 960
        }
        val scene = ImageComposeScene(width, 700, density = Density(1f)) {
            AppTheme(themeMode = ThemeMode.LIGHT) {
                SettingsBrowser(category, selected, { selected = it }, "reminders", layout) {
                    if (it == SettingsSection.NOTIFICATIONS) {
                        NotificationsSettingsGroup(TodoReminderDelivery.BLOCKED) { manageCalls++ }
                    } else {
                        androidx.compose.foundation.layout.Spacer(Modifier.fillMaxSize())
                    }
                }
            }
        }
        try {
            repeat(2) { scene.render().close() }
            val result = Offset(width / 2f, 100f)
            scene.sendPointerEvent(PointerEventType.Press, result, type = PointerType.Mouse,
                buttons = PointerButtons(isPrimaryPressed = true), button = PointerButton.Primary)
            scene.sendPointerEvent(PointerEventType.Release, result, type = PointerType.Mouse,
                button = PointerButton.Primary)
            repeat(3) { scene.render().close() }
            assertEquals(SettingsSection.NOTIFICATIONS, selected)
            assertEquals(0, manageCalls)
        } finally {
            scene.close()
        }
    }

    @Test
    fun expandedSelectorKeepsExplicitSelectionButDoesNotCommitFallback() {
        var selected by mutableStateOf<SettingsSection?>(null)
        val scene = ImageComposeScene(960, 700, density = Density(1f)) {
            AppTheme(themeMode = ThemeMode.LIGHT) {
                SettingsBrowser(Expanded, selected, { selected = it }) { PreviewAppearanceSettingsGroup() }
            }
        }
        fun click(x: Float, y: Float) {
            val at = Offset(x, y)
            scene.sendPointerEvent(PointerEventType.Press, at, type = PointerType.Mouse,
                buttons = PointerButtons(isPrimaryPressed = true), button = PointerButton.Primary)
            scene.sendPointerEvent(PointerEventType.Release, at, type = PointerType.Mouse, button = PointerButton.Primary)
            repeat(3) { scene.render().close() }
        }
        try {
            repeat(3) { scene.render().close() }
            assertNull(selected)
            click(824f, 32f) // List in the expanded toolbar
            assertNull(selected)
            click(920f, 32f) // Restore List–Detail
            click(100f, 148f)
            assertEquals(SettingsSection.LANGUAGE, selected)
            click(872f, 32f)
            assertEquals(SettingsSection.LANGUAGE, selected)
            click(920f, 32f)
            assertEquals(SettingsSection.LANGUAGE, selected)
        } finally {
            scene.close()
        }
    }

    @Test
    fun revealsOffscreenControlThenClearsOnlyItsHighlight() {
        val report = Files.createDirectories(Path.of("build/reports/settings"))
        for ((category, layout, width) in listOf(
            Triple(Compact, SettingsLayout.LIST, 360),
            Triple(Medium, SettingsLayout.GRID, 700),
            Triple(Expanded, SettingsLayout.LIST_DETAIL, 960)
        )) {
            var selected by mutableStateOf<SettingsSection?>(null)
            val scene = ImageComposeScene(width, 340, density = Density(1f)) {
                AppTheme(themeMode = if (category == Expanded) ThemeMode.DARK else ThemeMode.LIGHT) {
                    Surface(Modifier.fillMaxSize()) {
                        SettingsBrowser(category, selected, { selected = it }, "control appearance", layout) {
                            PreviewAppearanceSettingsGroup()
                        }
                    }
                }
            }
            var time = 0L
            fun frame() = scene.render(time.also { time += 16_000_000L })
            fun capture(phase: String): java.awt.image.BufferedImage {
                val path = report.resolve("search-$layout-$phase.png")
                frame().use { image ->
                    requireNotNull(image.encodeToData(EncodedImageFormat.PNG)).use { Files.write(path, it.bytes) }
                }
                return ImageIO.read(path.toFile())
            }
            try {
                repeat(3) { frame().close() }
                val at = Offset(width / 2f, 105f)
                scene.sendPointerEvent(PointerEventType.Press, at, type = PointerType.Mouse,
                    buttons = PointerButtons(isPrimaryPressed = true), button = PointerButton.Primary)
                scene.sendPointerEvent(PointerEventType.Release, at, type = PointerType.Mouse, button = PointerButton.Primary)
                repeat(56) { frame().close() }
                assertEquals(SettingsSection.APPEARANCE, selected)
                val shown = capture("highlight")
                repeat(110) { frame().close() }
                val after = capture("rest")
                val changedRows = (0 until shown.height).filter { y ->
                    (0 until width step 4).count { x -> shown.getRGB(x, y) != after.getRGB(x, y) } > width / 10
                }
                assertTrue(changedRows.size in 48..140, "$layout changed ${changedRows.size} rows")
                assertTrue(changedRows.first() > 64, "$layout changed the toolbar")
            } finally {
                scene.close()
            }
        }
    }

    @Test
    fun widthBoundariesSelectOnlySupportedModes() {
        val expected = mapOf(360 to Compact, 599 to Compact, 600 to Medium, 700 to Medium,
            839 to Medium, 840 to Expanded, 1200 to Expanded)
        for ((width, category) in expected) {
            assertEquals(category, WindowSizeClass.calculate(width.dp, 700.dp).widthCategory)
            val modes = listOf(SettingsLayout.LIST, SettingsLayout.GRID)
            assertEquals(if (category == Expanded) modes + SettingsLayout.LIST_DETAIL else modes, category.settingsLayouts)
        }
        assertEquals(SettingsLayout.LIST, Compact.defaultSettingsLayout)
        assertEquals(SettingsLayout.GRID, Medium.defaultSettingsLayout)
        assertEquals(SettingsLayout.LIST_DETAIL, Expanded.defaultSettingsLayout)
        assertEquals(3, settingsColumns(800f, 1f, Medium))
    }

    @Test
    fun resizeRetainsSeparateChoicesUntilLeavingSettings() {
        var category by mutableStateOf(Compact)
        var open by mutableStateOf(true)
        lateinit var choice: MutableState<SettingsLayout>
        val scene = ImageComposeScene(360, 700, density = Density(1f)) {
            if (open) choice = rememberSettingsLayout(category)
        }
        try {
            val overrides = mapOf(Compact to SettingsLayout.GRID, Medium to SettingsLayout.LIST,
                Expanded to SettingsLayout.GRID)
            repeat(3) { visit ->
                for ((width, override) in overrides) {
                    category = width
                    repeat(3) { scene.render().close() }
                    assertEquals(if (visit == 1) override else width.defaultSettingsLayout, choice.value, "$width visit $visit")
                    choice.value = override
                }
                if (visit == 1) {
                    open = false
                    repeat(3) { scene.render().close() }
                    open = true
                }
            }
        } finally {
            scene.close()
        }
    }

    @Test
    fun columnsAdaptToAvailableWidthAndFontSize() {
        assertEquals(2, settingsColumns(264f, 1.1f, Compact))
        assertEquals(2, settingsColumns(288f, 1.2f, Compact))
        assertEquals(2, settingsColumns(328f, 1.3f, Compact))
        assertEquals(2, settingsColumns(328f, 1f, Compact))
        assertEquals(1, settingsColumns(328f, 1.4f, Compact))
        assertEquals(2, settingsColumns(540f, 1f, Compact))
        assertEquals(4, settingsColumns(960f, 1f, Expanded))
    }

    @Test
    fun rendersSearchAndReminderStates() {
        val report = Files.createDirectories(Path.of("build/reports/settings"))
        fun capture(
            name: String,
            width: Int,
            delivery: TodoReminderDelivery,
            query: String? = null,
            rtl: Boolean = false,
            section: SettingsSection? = SettingsSection.NOTIFICATIONS,
            layout: SettingsLayout? = null,
            theme: ThemeMode = if (width > 500) ThemeMode.DARK else ThemeMode.LIGHT,
            controls: Boolean = false
        ) {
            val scene = ImageComposeScene(width, if (controls) 2000 else 700, density = Density(1f, if (rtl) 1.3f else 1f)) {
                CompositionLocalProvider(LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr) {
                    AppTheme(themeMode = theme) {
                        Surface(Modifier.fillMaxSize()) {
                            if (controls) ControlAppearanceSettingsContentPreview()
                            else SettingsBrowser(WindowSizeClass.calculate(width.dp, 700.dp).widthCategory, section, {}, query, layout, summary = {
                                when (it) {
                                    SettingsSection.APPEARANCE -> "System · Default"
                                    SettingsSection.LANGUAGE -> "System"
                                    SettingsSection.CHAT -> "Regular"
                                    SettingsSection.NETWORK -> "Check Connectivity"
                                    SettingsSection.LLM -> "Default Model"
                                    SettingsSection.FILES -> "180 days"
                                    SettingsSection.NOTIFICATIONS -> "Unavailable"
                                    SettingsSection.DEVELOPER -> "Off"
                                    SettingsSection.ABOUT -> "App Version"
                                }
                            }) {
                                when (it) {
                                    SettingsSection.NOTIFICATIONS -> NotificationsSettingsGroup(delivery) {}
                                    SettingsSection.APPEARANCE -> PreviewAppearanceSettingsGroup()
                                    SettingsSection.ABOUT -> AboutSettingsGroup()
                                    SettingsSection.NETWORK -> NetworkSettingsGroupPreview()
                                    else -> Unit
                                }
                            }
                        }
                    }
                }
            }
            try {
                scene.render().close()
                scene.render().use { image ->
                    requireNotNull(image.encodeToData(EncodedImageFormat.PNG)).use { data ->
                        assertTrue(data.size > 4000, name)
                        Files.write(report.resolve("$name.png"), data.bytes)
                    }
                }
            } finally {
                scene.close()
            }
        }
        for (width in listOf(360, 700, 1200)) {
            val category = WindowSizeClass.calculate(width.dp, 700.dp).widthCategory
            for (mode in category.settingsLayouts) {
                for (theme in listOf(ThemeMode.LIGHT, ThemeMode.DARK)) {
                    capture("$width-$mode-$theme", width, TodoReminderDelivery.UNSUPPORTED, section = null,
                        layout = mode.takeUnless { it == category.defaultSettingsLayout }, theme = theme)
                }
            }
        }
        capture("detail-rtl", 840, TodoReminderDelivery.BLOCKED, rtl = true)
        capture("controls", 360, TodoReminderDelivery.UNSUPPORTED, controls = true)
        capture("list", 360, TodoReminderDelivery.UNSUPPORTED, section = null)
        capture("narrow-grid", 320, TodoReminderDelivery.UNSUPPORTED, section = null, layout = SettingsLayout.GRID)
        capture("rtl-grid", 360, TodoReminderDelivery.UNSUPPORTED, rtl = true, section = null, layout = SettingsLayout.GRID, theme = ThemeMode.DARK)
        capture("grid", 360, TodoReminderDelivery.UNSUPPORTED, section = null, layout = SettingsLayout.GRID)
        capture("desktop", 1060, TodoReminderDelivery.UNSUPPORTED, section = null, layout = SettingsLayout.GRID)
        capture("phone", 340, TodoReminderDelivery.UNSUPPORTED, section = SettingsSection.APPEARANCE)
        capture("compact", 360, TodoReminderDelivery.AVAILABLE)
        capture("rtl", 360, TodoReminderDelivery.BLOCKED, rtl = true)
        capture("wide", 960, TodoReminderDelivery.UNSUPPORTED)
        capture("medium", 680, TodoReminderDelivery.AVAILABLE, section = SettingsSection.APPEARANCE)
        capture("network", 720, TodoReminderDelivery.UNSUPPORTED, section = SettingsSection.NETWORK)
        capture("results", 360, TodoReminderDelivery.UNSUPPORTED, "model")
        capture("empty", 360, TodoReminderDelivery.UNSUPPORTED, "zzz")
    }
}
