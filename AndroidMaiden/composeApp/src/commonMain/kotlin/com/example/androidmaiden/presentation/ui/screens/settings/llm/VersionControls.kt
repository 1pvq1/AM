package com.example.androidmaiden.presentation.ui.screens.settings.llm

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.style.*
import com.example.androidmaiden.domain.model.*
import com.example.androidmaiden.domain.models.*
import com.example.androidmaiden.platform.rememberFolderPicker
import com.example.androidmaiden.presentation.ui.theme.core.*
import org.jetbrains.compose.ui.tooling.preview.*

/** Presents the chosen target and checks only linked sources on entry. */
@Composable
internal fun VersionControls(router: TierRouter) {
    val library = router.library
    val versions = library.versions
    val root by versions.root.collectAsState()
    val busy by versions.busy.collectAsState()
    val issues by versions.issues.collectAsState()
    val jobs by library.jobs.collectAsState()
    val choose = rememberFolderPicker(library::chooseRoot)
    LaunchedEffect(library) { library.checkUpdates() }
    Text("Download folder", style = MaterialTheme.typography.titleSmall)
    SelectionContainer {
        Text(root.ifEmpty { "Select a shared folder to enable downloads." }, style = MaterialTheme.typography.bodySmall)
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(AppSpacing.small)) {
        OutlinedButton(choose) { Text("Choose folder") }
        TextButton({ library.checkUpdates(true) }, enabled = !busy) { Text("Check for updates") }
    }
    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
    issues.values.forEach { Text(it, color = MaterialTheme.colorScheme.error) }
    jobs.filter { it.phase == Transfer.StagedReady }.forEach { job ->
        key(job.id) { PendingVersion(job, router) }
    }
    RuntimeCopies(router, jobs)
    CopyApproval(library)
}

/** Reclaims inactive local copies and offers verified restoration from the shared folder. */
@Composable
private fun RuntimeCopies(router: TierRouter, jobs: List<ModelManifest>) {
    val library = router.library
    if (!library.files.sharedStorage) return
    val models by library.repository.availableModels.collectAsState(emptyList())
    for (model in models) {
        val job = jobs.find { it.rootId.startsWith("content:") && it.installedAt == model.path && it.phase == Transfer.Ready }
        if (job != null || "/files/imports/" in model.path) {
            TextButton({ router.reclaim(model, job) }) { Text("Remove runtime copy · " + model.name) }
        }
    }
    jobs.filter { it.copyRemoved && it.phase == Transfer.Ready }.forEach { job ->
        TextButton({ library.change(job, Transfer.Queued, verify = true) }) {
            Text("Restore runtime copy · " + job.entry + " · " + sizeLabel(job.total))
        }
    }
}

/** Provides an explicit opt-in for provider documents and managed shared downloads. */
@Composable
internal fun CopyApproval(library: ModelLibrary) {
    val source by library.importPrompt.collectAsState()
    source?.let { item ->
        AlertDialog(onDismissRequest = { library.allowImport(false) },
            title = { Text("Import a runtime copy?") },
            text = { Text("This document needs " + sizeLabel(item.size) +
                " of private storage for LiteRT. The shared original stays in place.") },
            confirmButton = { Button({ library.allowImport(true) }) { Text("Create copy") } },
            dismissButton = { TextButton({ library.allowImport(false) }) { Text("Cancel") } })
    }
    val copy by library.runtimeCopy.collectAsState()
    copy?.let { item ->
        AlertDialog(onDismissRequest = { library.allowCopy(false) },
            title = { Text("Create a runtime copy?") },
            text = { Text("LiteRT needs a local path. Keep the original in " + item.rootId +
                " and use an additional " + sizeLabel(item.total) + " of private storage. You can remove this copy later.") },
            confirmButton = { Button({ library.allowCopy(true) }) { Text("Allow and download") } },
            dismissButton = { TextButton({ library.allowCopy(false) }) { Text("Cancel") } })
    }
}

/** Associates an import with one known variant and keeps update availability separate from trust. */
@Composable
internal fun InstalledVersion(model: LocalAiModel, library: ModelLibrary) {
    val versions = library.versions
    val links by versions.links.collectAsState()
    val sources by versions.releases.collectAsState()
    val jobs by library.jobs.collectAsState()
    val hashes by library.hashes.collectAsState()
    val catalog by library.catalog.collectAsState()
    if (model.path.startsWith("content:")) {
        Text("Shared document · select to check access", style = MaterialTheme.typography.labelMedium)
        return
    }
    val existing = jobs.find { it.installedAt == model.path && it.phase == Transfer.Ready ||
        library.installed(it, listOf(model)) != null }
    val link = existing?.modelId ?: links[model.id]
    val builds = (sources.values.flatMap { it.builds } + catalog.bundles).distinctBy { it.modelId }
    val latest = builds.find { it.modelId == link }
    val hash = hashes[model.id] ?: existing?.hash
    val update = latest != null && latest.id != existing?.id && if (existing != null)
        latest.revision != existing.revision && latest.differsFrom(existing) else hash != null && latest.hash != hash
    var show by remember(model.id) { mutableStateOf(false) }
    val numeric = MaterialTheme.typography.labelMedium.withTabularFigures()
    val scope = when {
        existing == null && "/files/imports/" in model.path -> "Runtime copy"
        existing == null -> "External"
        existing.rootId.startsWith("content:") -> "Shared · runtime copy"
        else -> "Managed"
    }
    val badge = when {
        existing?.corrupt == true -> "Corrupted"
        update -> "Update available"
        latest != null && hash != null && latest.hash == hash -> "Up to date"
        link != null && hash == null -> "Check fingerprint"
        else -> null
    }
    Text(listOfNotNull(scope, existing?.revision?.take(10), badge)
        .joinToString(" · "), style = numeric, color = MaterialTheme.colorScheme.primary)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(AppSpacing.small)) {
        TextButton({ show = !show }) { Text(if (show) "Hide version" else "Source and version") }
        if (update && latest != null && jobs.none { it.id == latest.id && it.phase != Transfer.Cancelled }) {
            FilledTonalButton({ library.download(latest, model.id) }) { Text("Download " + sizeLabel(latest.total)) }
        }
    }
    if (show) {
        Text(link ?: "No update source. Inspect a repository in the catalog and check SHA-256 to match it.",
            style = numeric)
        existing?.rootId?.takeIf { it.isNotBlank() }?.let { Text(it, style = numeric) }
        if (hash != null) DigestText(hash)
        if (existing?.corrupt == true) {
            TextButton({ library.change(existing, Transfer.Queued, reset = true) }) { Text("Re-download") }
        }
        if (existing == null) {
            builds.forEach { build ->
                TextButton({ library.link(model, build) }) { Text("Link to " + build.modelId) }
            }
        }
    }
}

/** Keeps all 64 digits accessible at narrow widths. */
@Composable
@Suppress("DEPRECATION")
internal fun DigestText(hash: String) {
    val clipboard = LocalClipboardManager.current
    SelectionContainer { Text(hash, style = MaterialTheme.typography.bodySmall.withTabularFigures()) }
    TextButton({ clipboard.setText(AnnotatedString(hash)) }) { Text("Copy SHA-256") }
}

/** Builds the choice list from current bindings, invalidating stale choices on a role change. */
@Composable
internal fun PendingVersion(job: ModelManifest, router: TierRouter) {
    val library = router.library
    val models by library.repository.availableModels.collectAsState(emptyList())
    val active by library.repository.activeModel.collectAsState(null)
    val tiers by router.tiers.collectAsState()
    val jobs by library.jobs.collectAsState()
    val states by library.swaps.collectAsState()
    val old = models.find { it.id == job.replaces }
    val previous = jobs.firstOrNull { old != null && library.installed(it, models)?.id == old.id }
    val bindings = SwitchChoice(active?.id == job.replaces, tiers.fast == job.replaces, tiers.quality == job.replaces)
    VersionReview(job, old, previous, bindings, states[job.id],
        { choice, stop -> router.confirm(job, choice, stop) }, { library.reject(job) })
}

/** Describes publisher metadata without treating omissions as unsupported features. */
private fun BundleCapabilities.summary() = listOf(
    "Input " + (inputs?.joinToString() ?: "unknown"), "output " + (outputs?.joinToString() ?: "unknown"),
    "tools " + (tools ?: "unknown"), "thinking " + (thinking ?: "unknown"),
    "structured " + (structured ?: "unknown"), "context " + (context ?: "unknown"),
    "quantization " + (quantization ?: "unknown")
).joinToString(" · ")

/** Reviews verified bytes without changing any selection until the user confirms. */
@Composable
internal fun VersionReview(job: ModelManifest, old: LocalAiModel?, previous: ModelManifest?, bindings: SwitchChoice,
                           status: SwitchStatus?, confirm: (SwitchChoice, Boolean) -> Unit, reject: () -> Unit) {
    var choice by remember(job.id, bindings) { mutableStateOf(bindings) }
    val canRemove = previous != null && previous.rootId.isNotEmpty() && !previous.rootId.startsWith("content:") &&
        choice.copy(remove = false) == bindings
    val progress = when (status?.phase) {
        AtomicSwapState.WaitingForIdle -> "Finishing the current request…"
        AtomicSwapState.Validating -> "Testing the new model…"
        AtomicSwapState.Committing -> "Saving assignments…"
        else -> null
    }
    val numeric = MaterialTheme.typography.bodySmall.withTabularFigures()
    Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Column(Modifier.fillMaxWidth().padding(AppSpacing.medium), verticalArrangement = Arrangement.spacedBy(AppSpacing.small)) {
            Text("Verified · Review replacement", style = MaterialTheme.typography.titleMedium)
            Text(old?.name ?: "Reconnect the previous model and rescan.", style = MaterialTheme.typography.titleSmall)
            Text((previous?.revision?.take(12) ?: "External") + " · " + (old?.let { sizeLabel(it.sizeBytes) } ?: "Unavailable") +
                " → " + job.revision.take(12) + " · " + sizeLabel(job.total), style = numeric)
            SelectionContainer { Text((old?.path ?: job.replaces.orEmpty()) + "\n→ " +
                (if (job.rootId.startsWith("content:")) job.rootId + "\n" + job.variantPath
                    else job.installedAt ?: (job.rootId.ifEmpty { "App storage" } + "/" + job.entry)), style = numeric) }
            if (previous?.capabilities == job.capabilities) Text("Capabilities unchanged", style = numeric)
            else {
                Text("Before · " + (previous?.capabilities?.summary() ?: "Unknown"), style = numeric)
                Text("After · " + job.capabilities.summary(), style = numeric)
            }
            if (progress != null) {
                Text(progress)
                LinearProgressIndicator(Modifier.fillMaxWidth())
            } else {
                status?.message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                if (bindings.active) Choice("Use for active model", choice.active) { choice = choice.copy(active = it, remove = false) }
                if (bindings.fast) Choice("Move Fast", choice.fast) { choice = choice.copy(fast = it, remove = false) }
                if (bindings.quality) Choice("Move Quality", choice.quality) { choice = choice.copy(quality = it, remove = false) }
                if (canRemove) Choice("Remove old files after the test passes", choice.remove) { choice = choice.copy(remove = it) }
                else Text("Keep the previous files", style = numeric)
                Text("A short local test runs before switching. It stays out of chat history.", style = numeric)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(AppSpacing.small)) {
                    Button({ confirm(choice.copy(remove = choice.remove && canRemove), false) }, enabled = old != null) {
                        Text("Confirm and test")
                    }
                    TextButton({ confirm(choice.copy(remove = choice.remove && canRemove), true) }, enabled = old != null) {
                        Text("Stop and switch now")
                    }
                    TextButton(reject) { Text("Cancel update") }
                }
            }
        }
    }
}

/** Gives each affected selection one accessible toggle. */
@Composable
private fun Choice(label: String, checked: Boolean, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { change(!checked) }, verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked, null)
        Text(label, Modifier.padding(AppSpacing.small))
    }
}

/** Tests long paths and independent selections on the confirmation surface. */
@Preview
@Composable
internal fun VersionPreview() {
    val entry = "gemma-4-E4B-it.litertlm"
    val old = LocalAiModel("old", "Gemma 4 E4B", "/Gallery/Gemma_4_E4B_it/v2/$entry", sizeBytes = 3659530240L)
    val job = ModelManifest("example/model", "b".repeat(40), entry, listOf(Artifact(entry, "", 3L shl 30, "")),
        BundleCapabilities(listOf("text", "image"), listOf("text"), tools = true), rootId = "~/AI_Models")
    VersionReview(job, old, null, SwitchChoice(true, true, false), null, { _, _ -> }, {})
}
