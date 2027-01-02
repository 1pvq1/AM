package com.example.androidmaiden.presentation.ui.screens.settings.llm

import androidx.compose.foundation.layout.*
import com.example.androidmaiden.presentation.ui.screens.settings.llm.sections.*
import com.example.androidmaiden.presentation.ui.screens.settings.appearance.*
import com.example.androidmaiden.domain.models.Review
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.LayoutDirection
import com.example.androidmaiden.domain.hardware.model.DesktopResources
import com.example.androidmaiden.domain.model.*
import com.example.androidmaiden.domain.service.ConnectionCheckResult.FailureKind
import com.example.androidmaiden.presentation.ui.components.LocalSettingsHeaderProvided
import com.example.androidmaiden.presentation.ui.screens.settings.general.NetworkSettingsContent
import com.example.androidmaiden.presentation.ui.screens.settings.llm.components.*
import com.example.androidmaiden.presentation.ui.theme.AppTheme
import com.example.androidmaiden.presentation.ui.views.OnlineProviderFields
import org.jetbrains.skia.EncodedImageFormat
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.*

@OptIn(ExperimentalComposeUiApi::class)
class AdvancedSettingsRenderingTest {
    private val model = LocalAiModel("model", "Gemma 4 E4B", "/Volumes/Models/Downloads/long-folder-name/AI Edge Gallery/gemma-4-e4b-it.litertlm",
        format = ModelFileFormat.LITERT_LM, sizeBytes = 3659530240L, sourceTag = "AI Edge Gallery",
        supportsSpeculativeDecoding = true)
    private val ready = LocalInferenceStatus(backend = LocalBackend.GPU, modelId = model.id, modelName = model.name)
    private val selected = LocalModelUiState(availableModels = listOf(model), activeModel = model,
        canImportFile = true, hasDesktopRuntime = true, logicalProcessors = 8, profile = LocalModelProfile(cpuThreads = 4))

    @Test
    fun distinguishesSelectedLoadedAndBusy() {
        assertTrue(selected.canRun)
        assertFalse(selected.selectedLoaded)
        assertTrue(selected.copy(runtimeStatus = ready).selectedLoaded)
        assertFalse(selected.copy(runtimeStatus = ready.copy(modelId = "other")).selectedLoaded)
        assertFalse(selected.copy(runtimeCommand = RuntimeCommand.LOAD).canRun)
        assertFalse(selected.copy(activeModel = model.copy(isAvailable = false)).canRun)
        assertFalse(selected.copy(runtimeStatus = ready.copy(activity = LocalInferenceActivity.GENERATING)).canRun)
    }

    private fun capture(name: String, width: Int, height: Int, rtl: Boolean = false, content: @Composable () -> Unit) {
        val report = Files.createDirectories(Path.of("build/reports/settings"))
        val scene = ImageComposeScene(width, height, density = Density(1f, if (rtl) 1.3f else 1f)) {
            AppTheme(themeMode = if (width > 600) ThemeMode.DARK else ThemeMode.LIGHT) {
                CompositionLocalProvider(LocalSettingsHeaderProvided provides true,
                    LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr) {
                    Surface(Modifier.fillMaxSize()) { Column { content() } }
                }
            }
        }
        try {
            scene.render().close()
            if (name == "markdown-sample") {
                // The rich renderer parses the sample asynchronously.
                for (attempt in 1..60) {
                    Thread.sleep(25)
                    val ready = scene.render().use { frame ->
                        frame.encodeToData(EncodedImageFormat.PNG)!!.use { it.size > 18000 }
                    }
                    if (ready) break
                }
            }
            scene.render().use { image ->
                requireNotNull(image.encodeToData(EncodedImageFormat.PNG)).use {
                    assertTrue(it.size > if (name == "markdown-sample") 18000 else 4000, name)
                    Files.write(report.resolve("$name.png"), it.bytes)
                }
            }
        } finally {
            scene.close()
        }
    }

    @Test
    fun androidDownloadFolderAndAccessRecovery() {
        val folder = "/storage/emulated/0/AI_models"
        val shared = model.copy(id = "document", path = "content://provider/model", sourceTag = "Previous download",
            displayPath = "$folder/.androidmaiden-models/example/gemma.litertlm")
        val state = LocalModelUiState(availableModels = listOf(shared), grantedFolders = setOf(folder))
        capture("android-model-folder", 360, 300) {
            LocalModelPickerSection(state, {}, {}, {}, {})
            Spacer(Modifier.height(12.dp))
            DownloadFolderLabel(folder)
        }
        capture("android-folder-reconnect", 340, 225) {
            val label = "Shared storage / AI_models"
            LocalModelPickerSection(LocalModelUiState(grantedFolders = setOf(label),
                discoveryIssue = "Shared folder unavailable. Choose the folder again."), {}, {}, {}, {})
            Spacer(Modifier.height(12.dp))
            DownloadFolderLabel(label)
        }
    }

    @Test
    fun providerAndPreviewSurfaces() {
        val state = AdvancedLlmSettingsUiState(geminiApiKey = "example", selected = "example-model",
            checks = mapOf("openai" to ProbeState.Http(401, 24)),
            probes = mapOf(NetworkProbe.LOCAL to ProbeState.Http(200, 12)))
        assertEquals("Invalid key", state.status("openai"))
        assertEquals("Not set", state.status("custom"))
        assertEquals("On-device", state.copy(provider = "on_device").source)
        assertEquals("LAN service", state.copy(provider = "local").source)
        assertEquals("default", state.copy(defaults = mapOf("gemini" to "default")).currentModel)
        assertEquals(DeviceReadiness.Available, selected.readiness)
        assertEquals(DeviceReadiness.Ready, selected.copy(runtimeStatus = ready).readiness)
        assertEquals(DeviceReadiness.Error, selected.copy(runtimeError = "Failed").readiness)
        capture("llm-presets", 520, 350) {
            PromptPresetLibrary(listOf(PromptPreset("1", "Summarize", "Three short lines", PromptPresetType.COMPOSER)),
                { _, _, _, _ -> }, {})
        }
        capture("llm-fingerprint", 720, 360) {
            LocalModelItemRow(model, true, true, {}) {
                Fingerprint(model.id, Review(model, "0123456789abcdef".repeat(4), true), false, {}, trust = {})
            }
        }
        capture("llm-accordion", 960, 580) {
            OnlineModelsSection(state, {}, {}, {}, {}, {}, { _, _ -> })
            LanService(state, {}, {}, {}, {}, { _, _ -> })
        }
        capture("llm-parent", 720, 440) {
            LlmSettingsContent("example", {}, state.localLlmAddress, {}, {}, state)
        }
        capture("llm-lan-parent", 360, 600) {
            LlmSettingsContent("example", {}, state.localLlmAddress, {}, {}, state.copy(provider = "local"))
        }
        capture("llm-tabs", 1080, 800) {
            AdvancedTabs {
                LocalModelPickerSection(selected, {}, {}, {}, {}, openCatalog = {})
                RoutingFields(listOf(model), com.example.androidmaiden.domain.models.Tiers(model.id)) { _, _ -> }
                LocalInferenceSettings(selected, null, { _, _ -> }, {}, {}, {}, {})
                LanService(state, {}, {}, {}, {}, { _, _ -> })
            }
        }
        capture("markdown-sample", 760, 880) { MarkdownSamplePage {} }
        capture("chat-voice", 720, 340) { ChatSample(ChatDisplaySettings(), "sample", "bars") { _, _ -> } }
    }

    @Test
    fun rendersProbesAndRuntimeAcrossWidths() {
        capture("provider-fields", 360, 630) {
            OnlineProviderFields("example-only", {}, "Provider API key", "Key")
            LocalProviderFields("http://localhost:1234/v1", "example-only", ProbeState.Http(401, 90),
                false, false, {}, {}, {}, {})
        }
        capture("runtime-error", 900, 760) {
            LocalInferenceSettings(selected.copy(runtimeError = "Model unavailable. Check its location and rescan."),
                null, { _, _ -> }, {}, {}, {}, {})
        }
        capture("runtime-loading", 900, 760) {
            LocalInferenceSettings(selected.copy(runtimeCommand = RuntimeCommand.LOAD),
                null, { _, _ -> }, {}, {}, {}, {})
        }
        val checks = AdvancedLlmSettingsUiState(probes = mapOf(
            NetworkProbe.GOOGLE to ProbeState.Http(200, 97),
            NetworkProbe.HUGGING_FACE to ProbeState.Checking,
            NetworkProbe.CIVITAI to ProbeState.Http(403, 206),
            NetworkProbe.GITHUB to ProbeState.Failed(FailureKind.DNS, 130),
            NetworkProbe.LOCAL to ProbeState.Failed(FailureKind.CONNECTION_REFUSED, 6)
        ))
        for (width in listOf(328, 720, 1024)) {
            capture("probes-$width", width, 850) { NetworkSettingsContent(checks, {}, {}, {}) }
        }
        capture("probes-rtl", 328, 1400, true) { NetworkSettingsContent(checks, {}, {}, {}) }
        for (width in listOf(360, 1152)) {
            val state = if (width == 360) selected else selected.copy(runtimeStatus = ready)
            capture("runtime-$width", width, if (width == 360) 1500 else 910) {
                LocalModelPickerSection(state, {}, {}, {}, {})
                Spacer(Modifier.height(16.dp))
                LocalInferenceSettings(state, DesktopResources(8, appCpu = 0.124, appRss = 201326592L), { _, _ -> }, {}, {}, {}, {})
            }
        }
    }
}
