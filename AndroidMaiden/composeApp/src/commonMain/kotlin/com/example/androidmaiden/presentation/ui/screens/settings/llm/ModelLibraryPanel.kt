package com.example.androidmaiden.presentation.ui.screens.settings.llm

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import com.example.androidmaiden.domain.model.*
import com.example.androidmaiden.domain.models.*
import com.example.androidmaiden.presentation.ui.theme.core.*
import org.jetbrains.compose.ui.tooling.preview.*

/** Presents the same library in advanced settings and the chat recovery dialog. */
@Composable
internal fun ModelLibraryPanel(router: TierRouter, routingOnly: Boolean = false) {
    val library = router.library
    val models by library.repository.availableModels.collectAsState(emptyList())
    val selected by library.repository.activeModel.collectAsState(null)
    val status by router.snapshot.collectAsState()
    val tiers by router.tiers.collectAsState()
    val review by library.review.collectAsState()
    val catalog by library.catalog.collectAsState()
    val jobs by library.jobs.collectAsState()
    var expanded by remember { mutableStateOf(models.isEmpty()) }
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(MaterialTheme.colorScheme.surfaceContainer)) {
        Column(Modifier.padding(AppSpacing.large), verticalArrangement = Arrangement.spacedBy(AppSpacing.small)) {
            Text("On-device routing", style = MaterialTheme.typography.titleMedium)
            Text(listOfNotNull(status.stateLabel, status.tier?.name, status.model).joinToString(" · "), style = MaterialTheme.typography.bodyMedium.withTabularFigures())
            status.notice?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
            TierChoices(tiers) { router.select(it) }
            Text("Auto uses Fast for short requests and Quality for complex tasks. Selected uses your current model.",
                style = MaterialTheme.typography.bodySmall)
            val installed = models.filter { it.isAvailable && !it.path.startsWith("content:") }
            RoutingFields(installed, tiers) { tier, id -> router.assign(tier, id) }
            if (!routingOnly) {
                CopyApproval(library)
                selected?.let { model ->
                    TextButton({ library.review(model) }, enabled = !catalog.busy) { Text("Check fingerprint · " + model.name) }
                }
                review?.let { pending ->
                    HorizontalDivider()
                    Text(if (pending.changed) "Fingerprint changed" else "First use · verify the source",
                        style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.error)
                    SelectionContainer { Text(pending.model.path + "\nSHA-256\n" + pending.digest, style = MaterialTheme.typography.bodySmall) }
                    Text("Only approve a file you trust. Compare the digest with its publisher when available.")
                    Button({ library.trust(pending) }, enabled = !catalog.busy) { Text("Trust this fingerprint") }
                }
                if (!expanded && catalog.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (!expanded) catalog.notice?.let { Text(it) }
                HorizontalDivider()
                if (!expanded) jobs.filter { it.phase != Transfer.Cancelled }.forEach {
                    Text(it.entry, style = MaterialTheme.typography.titleSmall.withTabularFigures())
                    TransferPanel(it, router)
                }
                TextButton({ expanded = !expanded }) { Text(if (expanded) "Hide catalog" else "Browse and download models") }
                if (expanded) CatalogBrowser(catalog, jobs, library::search, library::credential, library::inspect,
                    { library.download(it) }, router)
            }
        }
    }
}

@Composable
internal fun RoutingFields(installed: List<LocalAiModel>, tiers: Tiers, assign: (DispatchMode, String?) -> Unit) {
    FieldGrid { field ->
        for (type in listOf(DispatchMode.Fast, DispatchMode.Quality)) {
            val id = if (type == DispatchMode.Fast) tiers.fast else tiers.quality
            var menu by remember { mutableStateOf(false) }
            Box(field) {
                Surface(onClick = { menu = true }, modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.surfaceContainerHighest, shape = MaterialTheme.shapes.small) {
                    Row(Modifier.padding(horizontal = AppSpacing.medium, vertical = AppSpacing.small), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(type.name, style = MaterialTheme.typography.labelMedium)
                            Text(installed.find { it.id == id }?.name ?: if (id == null) "Unassigned" else "Unavailable",
                                style = MaterialTheme.typography.bodyMedium.withTabularFigures())
                        }
                        Text("▾")
                    }
                }
                DropdownMenu(menu, { menu = false }) {
                    DropdownMenuItem({ Text("Unassigned") }, { assign(type, null); menu = false })
                    installed.forEach { model ->
                        DropdownMenuItem({ Text(model.name + " · " + model.getFormattedSize(), style = MaterialTheme.typography.bodyMedium.withTabularFigures()) },
                            { assign(type, model.id); menu = false })
                    }
                }
            }
        }
    }
}

/** Wraps override controls when labels need more space. */
@Composable
internal fun TierChoices(tiers: Tiers, choose: (DispatchMode) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(AppSpacing.small)) {
        DispatchMode.entries.forEach { mode ->
            FilterChip(tiers.mode == mode, { choose(mode) }, { Text(mode.name) }, enabled = when (mode) {
                DispatchMode.Fast -> tiers.fast != null
                DispatchMode.Quality -> tiers.quality != null
                else -> true
            })
        }
    }
}

/** Shows sizes with fixed precision even on platforms without locale formatters. */
internal fun sizeLabel(bytes: Long): String = if (bytes == 0L) "0 MiB" else if (bytes < 1073741824L) ((bytes shr 20).coerceAtLeast(1)).toString() + " MiB"
    else (bytes shr 30).toString() + "." + ((bytes * 10 shr 30) % 10) + " GiB"

/** Exercises narrow widths, partial progress and recovery. */
@Preview
@Composable
internal fun ModelLibraryPreview() {
    val bundle = ModelManifest("example/lite", "a1234567", "gemma-4-E4B-it.litertlm",
        listOf(Artifact("bundle", "", 3L shl 30, "", bytes = 1L shl 30)),
        BundleCapabilities(listOf("text", "image", "audio"), listOf("text"), tools = true, context = 131072))
    Column(Modifier.padding(AppSpacing.large), verticalArrangement = Arrangement.spacedBy(AppSpacing.small)) {
        Text("On-device routing", style = MaterialTheme.typography.titleMedium)
        com.example.androidmaiden.presentation.ui.screens.interaction.components.DispatchPreview()
        TierChoices(Tiers("a", "b")) {}
        Text(bundle.entry)
        HorizontalDivider()
        TransferPanel(bundle.copy(phase = Transfer.Downloading, bytesPerSecond = 16L shl 20, elapsedSeconds = 64))
        TransferPanel(bundle.copy(phase = Transfer.Failed, issue = "SHA-256 mismatch. Re-download this model."))
    }
}
