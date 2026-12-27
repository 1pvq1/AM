package com.example.androidmaiden.presentation.ui.screens.settings

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Arrangement
import com.example.androidmaiden.presentation.ui.theme.core.AppSpacing
import com.example.androidmaiden.presentation.ui.screens.settings.llm.*
import com.example.androidmaiden.presentation.ui.screens.settings.llm.sections.*
import java.io.ByteArrayInputStream
import javax.imageio.ImageIO
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.example.androidmaiden.domain.model.*
import com.example.androidmaiden.domain.models.*
import androidx.compose.foundation.layout.Column
import com.example.androidmaiden.presentation.ui.screens.settings.llm.components.LocalModelPickerSection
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
    @Test
    fun skillsLandingScreenOpensAtPhoneWidth() {
        val scene = show(360, 800) {
            com.example.androidmaiden.presentation.ui.screens.skills.SkillsScreen()
        }
        try {
            assertTrue(scene.capture("skills-startup").isNotEmpty())
        } finally {
            scene.close()
        }
    }

    /** Renders the same model controls at mobile and desktop widths. */
    @Test
    fun modelLibraryStates() {
        for (width in listOf(360, 800)) {
            val scene = show(width, 900, theme = ThemeMode.DARK) {
                com.example.androidmaiden.presentation.ui.screens.settings.llm.ModelLibraryPreview()
            }
            try {
                assertTrue(scene.capture("model-library-$width").isNotEmpty())
            } finally {
                scene.close()
            }
        }
    }

    /** Includes routing in the sampled application resource view. */
    @Test
    fun modelActivity() {
        val scene = show(720, 940) {
            com.example.androidmaiden.presentation.ui.screens.hardware.DesktopAppPreview()
        }
        try {
            assertTrue(scene.capture("model-activity").isNotEmpty())
        } finally {
            scene.close()
        }
    }

    @Test
    fun modelRecovery() {
        val model = LocalAiModel("gallery", "Gallery", "/gallery/file.litertlm")
        val job = ModelManifest("org/model", "a".repeat(40), "model.litertlm", emptyList(),
            phase = Transfer.Ready, replaces = model.path, corrupt = true)
        for (width in listOf(360, 800)) {
            val scene = show(width, 840, theme = if (width == 360) ThemeMode.LIGHT else ThemeMode.DARK) {
                Column(Modifier.padding(AppSpacing.large), verticalArrangement = Arrangement.spacedBy(AppSpacing.small)) {
                    ReleaseLabel("Managed", job.revision, ReleaseState.UpdateAvailable)
                    TransferPanel(job)
                    RollbackControl(job, setOf("tier.fast"), null) {}
                    androidx.compose.material3.HorizontalDivider()
                    IntegrityLabel(ModelIntegrity.Unavailable)
                    IntegrityLabel(ModelIntegrity.Interrupted)
                    androidx.compose.material3.HorizontalDivider()
                    com.example.androidmaiden.presentation.ui.screens.settings.llm.components.Fingerprint(
                        model.id, Review(model, "b".repeat(64), true, "a".repeat(64)), false, {}, trust = {})
                }
            }
            try {
                assertTrue(scene.capture("model-recovery-$width").isNotEmpty())
            } finally { scene.close() }
        }
    }

    /** Exercises update review at compact and expanded widths. */
    @Test
    fun reviewReplacement() {
        for (width in listOf(360, 800)) {
            val scene = show(width, 860, theme = ThemeMode.DARK) {
                com.example.androidmaiden.presentation.ui.screens.settings.llm.VersionPreview()
            }
            try {
                assertTrue(scene.capture("replacement-$width").isNotEmpty())
            } finally {
                scene.close()
            }
        }
    }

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
    fun stickyChatPreviewRemainsVisibleWhenVoiceControlsScrollIntoView() {
        var playing = false
        val scene = show(width = 800, height = 580, theme = ThemeMode.DARK) {
            ChatPersonalizationSettingsGroup(speechEngines = listOf(SpeechEngineOption("system")),
                playSample = { _, _ ->
                    playing = true
                    try { awaitCancellation() } finally { playing = false }
                })
        }
        try {
            val before = ImageIO.read(ByteArrayInputStream(scene.capture("chat-before-scroll")))
            scene.sendPointerEvent(PointerEventType.Scroll, Offset(400f, 480f), scrollDelta = Offset(0f, 15f))
            scene.settle()
            val after = ImageIO.read(ByteArrayInputStream(scene.capture("chat-after-scroll")))
            fun pixels(image: java.awt.image.BufferedImage, y: Int) = image.getRGB(0, y, 800, 120, null, 0, 800)
            assertContentEquals(pixels(before, 10), pixels(after, 10))
            assertFalse(pixels(before, 350).contentEquals(pixels(after, 350)))
            assertFalse(playing)
            scene.click(680f, 400f)
            assertTrue(playing)
            val voice = ImageIO.read(ByteArrayInputStream(scene.capture("chat-voice-focus")))
            assertFalse(pixels(before, 10).contentEquals(pixels(voice, 10)))
            scene.click(700f, 40f)
            assertFalse(playing)
            val restored = ImageIO.read(ByteArrayInputStream(scene.capture("chat-conversation-return")))
            assertContentEquals(pixels(before, 10), pixels(restored, 10))
        } finally { scene.close() }
    }

    @Test
    fun downloadCenterGroupsFiltersAndCompares() {
        val repos = Catalog().repos
        val revision = "b".repeat(40)
        val builds = repos.flatMapIndexed { index, repo ->
            listOf("", "-gpu", "_Google_Tensor_G5", "_Google_Tensor_G6").mapIndexed { order, suffix ->
                val entry = "gemma-4-E${2 + index * 2}B-it$suffix.litertlm"
                val size = (listOf(2400L, 2300L, 3000L, 3300L)[order] + 1000L * index) shl 20
                ModelManifest(repo, revision, entry, listOf(Artifact(entry,
                    "https://huggingface.co/$repo/resolve/$revision/$entry", size, "a".repeat(64))),
                    BundleCapabilities(listOf("text", "image", "audio"), listOf("text"), tools = true, context = 131072))
            }
        }
        val catalog = Catalog(repos, builds, DeviceFit(17L shl 30, 16L shl 30, true, "Metering unknown", "macOS · arm64"))
        val base = builds.first()
        val vendorBuilds = listOf("NPU_Uncompiled", "Qualcomm_QCS8275", "intel_LNL", "intel_PTL", "CoreAI").map { target ->
            val file = "gemma-4-E2B-it_$target.litertlm"
            base.copy(entry = file, files = listOf(base.files.single().copy(name = file,
                url = "https://huggingface.co/${base.repo}/resolve/$revision/$file")))
        }
        val desktop = catalog.copy(bundles = builds + vendorBuilds, fit = catalog.fit?.copy(host = ModelHost.AppleSilicon))
        val hardware = show(1040, 900) {
            CatalogBrowser(desktop, emptyList(), {}, {}, {}, {})
        }
        try {
            val hidden = hardware.capture("download-hidden")
            hardware.click(145f, 191f)
            val revealed = hardware.capture("download-revealed")
            assertFalse(hidden.contentEquals(revealed))
            hardware.click(50f, 139f)
            hardware.capture("download-sizes")
            hardware.click(45f, 240f)
            val tier = hardware.capture("download-e2b")
            assertFalse(revealed.contentEquals(tier))
            hardware.click(437f, 138f)
            hardware.capture("download-e2b-gpu")
        } finally { hardware.close() }
        val active = builds.first().copy(phase = Transfer.Downloading, bytesPerSecond = 8L shl 20,
            files = listOf(builds.first().files.single().copy(bytes = 840L shl 20)))
        for ((name, width) in listOf("light" to 1040, "dark" to 840, "rtl" to 360, "compare" to 960,
            "gated" to 840, "ready" to 920)) {
            val pins = if (name == "compare") Comparison(listOf(builds[0], builds[1], builds[4])) else Comparison()
            val state = if (name == "gated") catalog.copy(bundles = builds.drop(4),
                issues = mapOf(repos.first() to SourceIssue.Access)) else catalog
            val jobs = when (name) {
                "dark" -> listOf(active)
                "ready" -> listOf(active.copy(phase = Transfer.Ready, files = active.files.map { it.copy(verified = true, bytes = it.size) }))
                else -> emptyList()
            }
            var opened: String? = null
            var download: ModelManifest? = null
            val opener = object : UriHandler {
                override fun openUri(uri: String) { opened = uri }
            }
            val scene = show(width, 850, rtl = name == "rtl",
                theme = if (name in listOf("dark", "compare")) ThemeMode.DARK else ThemeMode.LIGHT) {
                CompositionLocalProvider(LocalUriHandler provides opener) {
                    CatalogBrowser(state, jobs, {}, {}, {}, { download = it }, initialComparison = pins)
                }
            }
            try {
                val before = scene.capture("download-$name")
                assertTrue(before.size > 10000)
                if (name == "compare") {
                    scene.click(320f, 250f)
                    val two = scene.capture("download-two")
                    assertFalse(before.contentEquals(two))
                    scene.sendPointerEvent(PointerEventType.Scroll, Offset(440f, 695f), scrollDelta = Offset(0f, 12f))
                    scene.settle()
                    fun pixels(data: ByteArray, y: Int) = ImageIO.read(ByteArrayInputStream(data))
                        .getRGB(0, y, width, 80, null, 0, width)
                    val after = scene.capture("download-scroll")
                    assertContentEquals(pixels(two, 74), pixels(after, 74))
                    assertFalse(pixels(two, 315).contentEquals(pixels(after, 315)))
                }
                if (name == "light") {
                    scene.click(250f, 266f)
                    scene.click(720f, 378f)
                    assertEquals(builds[1].filePage(), opened)
                    scene.click(925f, 378f)
                    assertEquals(builds[1].id, download?.id)
                    scene.click(420f, 135f)
                    assertFalse(before.contentEquals(scene.capture("download-filter")))
                }
            } finally { scene.close() }
        }
    }

    @Test
    fun verifiedActionsTargetTheInstalledModel() {
        val model = LocalAiModel("verified", "Gemma", "/models/gemma.litertlm")
        var loaded: LocalAiModel? = null
        var assigned: DispatchMode? = null
        val scene = show(720, 130) {
            Column {
                InstalledActions(model, LocalModelUiState(hasDesktopRuntime = true,
                    activeModel = model.copy(id = "other")), { loaded = it }, Tiers()) { assigned = it }
            }
        }
        try {
            scene.capture("download-actions")
            scene.click(55f, 25f)
            assertEquals(model, loaded)
            scene.click(165f, 25f)
            assertEquals(DispatchMode.Fast, assigned)
            scene.click(310f, 25f)
            assertEquals(DispatchMode.Quality, assigned)
        } finally { scene.close() }
    }

    @Test
    fun catalogOpensFromTheHeaderAndSupportsAccessAndSearch() {
        var open by mutableStateOf(false)
        var search: String? = null
        val scene = show(width = 720, height = 480, theme = ThemeMode.DARK) {
            Column {
                if (!open) LocalModelPickerSection(LocalModelUiState(canImportFile = true),
                    {}, {}, {}, {}, openCatalog = { open = true })
                else CatalogBrowser(Catalog(), emptyList(), { search = it }, {}, {}, {})
            }
        }
        try {
            scene.settle()
            scene.click(680f, 40f)
            assertTrue(open)
            val before = scene.capture("catalog-browser")
            scene.click(420f, 34f)
            assertEquals("", search)
            scene.click(610f, 34f)
            assertFalse(before.contentEquals(scene.capture("catalog-access")))
        } finally { scene.close() }
    }

    @Test
    fun advancedTabsSwitchAndExpandProviders() {
        val state = AdvancedLlmSettingsUiState(customProviderUrl = "https://example.test/v1",
            options = mapOf("custom" to listOf("demo")), defaults = mapOf("custom" to "demo"))
        var active = ModelTab.LOCAL
        val scene = show(width = 960, height = 640, theme = ThemeMode.DARK) {
            AdvancedTabs { tab ->
                SideEffect { active = tab }
                when (tab) {
                    ModelTab.ONLINE -> OnlineModelsSection(state, {}, {}, {}, {}, {}, { _, _ -> })
                    ModelTab.LOCAL -> LanService(state, {}, {}, {}, {}, { _, _ -> })
                }
            }
        }
        try {
            scene.settle()
            scene.click(160f, 92f)
            scene.capture("lan-expanded")
            scene.click(695f, 22f)
            assertEquals(ModelTab.ONLINE, active)
            val before = scene.capture("online-collapsed")
            scene.click(160f, 245f)
            assertFalse(before.contentEquals(scene.capture("online-expanded")))
            scene.click(175f, 22f)
            assertEquals(ModelTab.LOCAL, active)
        } finally { scene.close() }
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
