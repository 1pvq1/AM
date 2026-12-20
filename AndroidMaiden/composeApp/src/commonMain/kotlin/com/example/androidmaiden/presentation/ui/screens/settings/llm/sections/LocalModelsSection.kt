package com.example.androidmaiden.presentation.ui.screens.settings.llm.sections

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Computer
import androidx.compose.runtime.Composable
import com.example.androidmaiden.presentation.ui.screens.settings.llm.*
import com.example.androidmaiden.presentation.ui.screens.settings.llm.components.ModelSelectionSetting
import com.example.androidmaiden.presentation.ui.screens.settings.llm.components.LocalProviderFields
import com.example.androidmaiden.presentation.ui.views.ExpandableLlmProviderItem

@Composable
internal fun LanService(
    state: AdvancedLlmSettingsUiState,
    address: (String) -> Unit,
    key: (String) -> Unit,
    connect: () -> Unit,
    manage: () -> Unit,
    choose: (String, String) -> Unit
) {
    val endpoint = state.localLlmAddress.substringBefore('?').substringBefore('#').substringAfterLast('@')
    ExpandableLlmProviderItem("LAN · LM Studio", Icons.Default.Computer,
        endpoint.ifBlank { "Local service address" }, state.status("local"), state.probe(NetworkProbe.LOCAL).unsuccessful) {
        LocalProviderFields(state.localLlmAddress, state.localApiKey, state.probe(NetworkProbe.LOCAL),
            state.isFetchingModels, state.modelRefreshFailed, address, key, connect, manage)
        ModelSelectionSetting(state, "local", choose)
    }
}
