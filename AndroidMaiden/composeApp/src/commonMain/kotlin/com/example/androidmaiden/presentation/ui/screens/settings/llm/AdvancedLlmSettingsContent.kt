package com.example.androidmaiden.presentation.ui.screens.settings.llm

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.saveable.rememberSaveable
import com.example.androidmaiden.presentation.ui.theme.core.AppSpacing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.androidmaiden.platform.rememberFolderPicker
import com.example.androidmaiden.platform.modelDocumentPicker
import com.example.androidmaiden.platform.stringResource
import com.example.androidmaiden.presentation.ui.screens.pages.AppBarType
import com.example.androidmaiden.presentation.ui.screens.pages.BasePage
import com.example.androidmaiden.presentation.ui.screens.settings.llm.components.*
import com.example.androidmaiden.presentation.ui.screens.settings.llm.sections.LanService
import com.example.androidmaiden.presentation.ui.screens.settings.llm.sections.OnlineModelsSection
import org.koin.compose.viewmodel.koinViewModel

/**
 * Stateless content of the Advanced LLM Settings page.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdvancedLlmSettingsContent(
    uiState: AdvancedLlmSettingsUiState,
    onNavigateBack: () -> Unit,
    onLocalLlmAddressChange: (String) -> Unit,
    onLocalApiKeyChange: (String) -> Unit,
    onConnect: () -> Unit,
    onGeminiKeyChange: (String) -> Unit,
    onOpenAiKeyChange: (String) -> Unit,
    onCustomUrlChange: (String) -> Unit,
    onCustomKeyChange: (String) -> Unit,
    onToggleModelEnabled: (String) -> Unit,
    onUpdateModelOrder: (Int, Int) -> Unit,
    check: (String) -> Unit = {},
    choose: (String, String) -> Unit = { _, _ -> },
    onOpenHardware: () -> Unit = {}
) {
    var showModelsList by remember { mutableStateOf(false) }

    val localModelViewModel: LocalModelViewModel = koinViewModel()
    val localModelUiState by localModelViewModel.uiState.collectAsState()
    val resources by localModelViewModel.resources.collectAsState()

    val documentPicker = modelDocumentPicker {
        localModelViewModel.router?.library?.importSource(it) ?: localModelViewModel.registerModelFromUri(it)
    }
    val folderPicker = rememberFolderPicker { uriString ->
        localModelViewModel.addGrantedFolder(uriString)
    }

    if (showModelsList) {
        ModelsListDialog(
            models = uiState.discoveredModels,
            onDismiss = { showModelsList = false },
            onToggleEnabled = onToggleModelEnabled,
            onMove = onUpdateModelOrder
        )
    }

    BasePage(
        title = stringResource(id = "settings_advanced_llm_title"),
        navigationIcon = Icons.AutoMirrored.Filled.ArrowBack,
        onNavigationIconClick = onNavigateBack,
        appBarType = AppBarType.SMALL,
    ) { paddingValues ->
        var catalog by remember { mutableStateOf(false) }
        val router = localModelViewModel.router
        if (catalog && router != null) CatalogDialog(router, localModelUiState, localModelViewModel::loadInstalled) { catalog = false }
        AdvancedTabs(Modifier.padding(paddingValues)) { tab ->
            when (tab) {
                ModelTab.LOCAL -> {
                    if (localModelUiState.canDiscoverModels) LocalModelPickerSection(
                        localModelUiState.copy(canImportFile = documentPicker != null || localModelUiState.canImportFile),
                        localModelViewModel::discoverModels, localModelViewModel::selectModel,
                        documentPicker ?: localModelViewModel::importModel, folderPicker,
                        library = router?.library, openCatalog = if (router == null) null else ({ catalog = true })
                    )
                    if (router != null) {
                        VersionControls(router)
                        ModelLibraryPanel(router)
                    }
                    if (localModelUiState.hasDesktopRuntime) {
                        LocalInferenceSettings(
                            uiState = localModelUiState,
                            resources = resources,
                            onSaveProfile = localModelViewModel::saveProfile,
                            onBenchmark = localModelViewModel::runBenchmark,
                            onCancelBenchmark = localModelViewModel::cancelBenchmark,
                            onUnload = localModelViewModel::unloadModel,
                            onLoad = localModelViewModel::loadModel,
                            onOpenHardware = onOpenHardware
                        )
                    }
                    LanService(uiState, onLocalLlmAddressChange, onLocalApiKeyChange, onConnect, { showModelsList = true }, choose)
                }
                ModelTab.ONLINE -> OnlineModelsSection(uiState, onGeminiKeyChange, onOpenAiKeyChange,
                    onCustomUrlChange, onCustomKeyChange, check, choose)
            }
        }
    }
}

internal enum class ModelTab(val label: String) {
    LOCAL("Local Models"), ONLINE("Online Models")
}

@Composable
internal fun AdvancedTabs(modifier: Modifier = Modifier, body: @Composable (ModelTab) -> Unit) {
    val stateHolder = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
    val tabs = ModelTab.entries
    val online = com.example.androidmaiden.presentation.ui.components.LocalNavigation.current?.openOnlineModels == true
    var selected by rememberSaveable { mutableStateOf(if (online) ModelTab.ONLINE else ModelTab.LOCAL) }
    Column(modifier.fillMaxSize()) {
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = AppSpacing.large)) {
            tabs.forEachIndexed { index, tab ->
                SegmentedButton(selected = selected == tab, onClick = { selected = tab },
                    shape = SegmentedButtonDefaults.itemShape(index, tabs.size)) {
                    Text(tab.label)
                }
            }
        }
        stateHolder.SaveableStateProvider(selected.name) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(AppSpacing.large),
                verticalArrangement = Arrangement.spacedBy(AppSpacing.large)) {
                body(selected)
            }
        }
    }
}
