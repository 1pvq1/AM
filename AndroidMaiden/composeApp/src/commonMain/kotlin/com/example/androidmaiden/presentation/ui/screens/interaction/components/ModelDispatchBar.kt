package com.example.androidmaiden.presentation.ui.screens.interaction.components

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.*
import com.example.androidmaiden.domain.models.*
import com.example.androidmaiden.presentation.ui.screens.settings.llm.*
import org.jetbrains.compose.ui.tooling.preview.*

/** Opens routing and download recovery without leaving the composer or changing its draft. */
@Composable
internal fun ModelDispatchBar(router: TierRouter) {
    val status by router.snapshot.collectAsState()
    val tiers by router.tiers.collectAsState()
    var open by remember { mutableStateOf(false) }
    DispatchLabel(tiers, status) { open = true }
    if (open) Dialog(onDismissRequest = { open = false }) {
        Surface(shape = MaterialTheme.shapes.large) {
            Column(Modifier.fillMaxWidth().heightIn(max = 640.dp)) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Local models", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    TextButton({ open = false }) { Text("Done") }
                }
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                    ModelLibraryPanel(router)
                }
            }
        }
    }
}

/** Shows the actual tier alongside the requested override and offers recovery. */
@Composable
private fun DispatchLabel(tiers: Tiers, status: ModelSnapshot, open: () -> Unit) {
    TextButton(open, Modifier.fillMaxWidth()) {
        Text(listOfNotNull(tiers.mode.name, status.stateLabel, status.tier?.name, status.model,
            status.notice, "Switch or download").distinct().joinToString(" · "), style = MaterialTheme.typography.labelMedium)
    }
}

/** Exercises a fallback notice at phone width. */
@Composable
@Preview(widthDp = 360)
internal fun DispatchPreview() {
    DispatchLabel(Tiers(), ModelSnapshot(Residency.FallbackActive, "Gemma", DispatchMode.Fast, "Limited memory")) {}
}
