package com.example.androidmaiden.presentation.ui.screens.settings.llm

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import com.example.androidmaiden.domain.model.LocalAiModel
import com.example.androidmaiden.domain.models.*
import com.example.androidmaiden.presentation.ui.theme.core.*

/** Shows staging separately from native activation and installed actions. */
@Composable
internal fun TransferPanel(job: ModelManifest, router: TierRouter? = null, local: LocalModelUiState? = null,
    load: ((LocalAiModel) -> Unit)? = null, registrationMissing: Boolean = false) {
    val library = router?.library
    val numeric = MaterialTheme.typography.labelLarge.withTabularFigures()
    val percent = (job.received * 100 / job.total.coerceAtLeast(1)).coerceIn(0, 100)
    if (job.phase == Transfer.StagedReady) {
        if (router != null) PendingVersion(job, router) else Text("Verified · awaiting confirmation")
        return
    }
    if (job.phase == Transfer.Ready && job.copyRemoved) {
        TextButton({ library?.change(job, Transfer.Queued, verify = true) }) {
            Text("Restore runtime copy · " + sizeLabel(job.total))
        }
        return
    }
    if (job.phase == Transfer.Ready) {
        val integrity = if (registrationMissing && job.integrity == ModelIntegrity.Verified)
            ModelIntegrity.Unavailable else job.integrity
        IntegrityLabel(integrity)
        job.issue?.let { Text(it, style = numeric) }
        if (router != null && integrity == ModelIntegrity.Verified) {
            val models by router.library.repository.availableModels.collectAsState(emptyList())
            val model = router.library.installed(job, models)
            if (model != null) {
                val tiers by router.tiers.collectAsState()
                InstalledActions(model, local, load, tiers) { router.assign(it, model.id) }
            }
            else Text(catalogText("unavailable"))
        }
        if (router != null) ModelRollback(job, router)
    } else {
        if (job.phase == Transfer.Failed && job.corrupt) IntegrityLabel(ModelIntegrity.Corrupted)
        Text(catalogText(job.phase.name) + " · $percent% · " + sizeLabel(job.received) + " / " + sizeLabel(job.total), style = numeric)
        if (job.phase == Transfer.Downloading && job.bytesPerSecond > 0) {
            val rate = job.bytesPerSecond
            val eta = ((job.total - job.received).coerceAtLeast(0) + rate - 1) / rate
            val speed = if (rate < 1048576) (rate / 1024).toString() + " KiB/s" else sizeLabel(rate) + "/s"
            Text("$speed · ETA ~$eta s", style = numeric)
        }
        if (job.phase == Transfer.Verifying) LinearProgressIndicator(Modifier.fillMaxWidth())
        else LinearProgressIndicator({ percent / 100f }, Modifier.fillMaxWidth())
        job.issue?.let { Text(it, style = numeric, color = MaterialTheme.colorScheme.error) }
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(AppSpacing.small)) {
        when (job.phase) {
            Transfer.Ready -> TextButton({ library?.change(job, Transfer.Queued, verify = true) }) {
                if (registrationMissing && job.rootId.startsWith("content:")) {
                    Text("Verify and restore runtime copy · " + sizeLabel(job.total))
                } else Text(catalogText("verify"))
            }
            Transfer.Queued, Transfer.Downloading, Transfer.Verifying ->
                TextButton({ library?.change(job, Transfer.Paused) }) { Text(catalogText("pause")) }
            else -> TextButton({ library?.change(job, Transfer.Queued, verify = job.verifyOnly) }) {
                Text(catalogText(if (job.phase == Transfer.Paused) "resume" else "retry"))
            }
        }
        if (!job.verifyOnly && job.phase in listOf(Transfer.Failed, Transfer.Ready)) {
            TextButton({ library?.change(job, Transfer.Queued, reset = true) }) {
                Text(if (job.phase == Transfer.Ready) "Download a separate copy" else catalogText("again"))
            }
        }
        if (job.phase !in listOf(Transfer.Ready, Transfer.Cancelled)) {
            TextButton({ library?.change(job, Transfer.Cancelled) }) { Text(catalogText("cancel")) }
        }
    }
}

@Composable
internal fun InstalledActions(
    model: LocalAiModel, local: LocalModelUiState?, load: ((LocalAiModel) -> Unit)?,
    tiers: Tiers, assign: (DispatchMode) -> Unit
) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(AppSpacing.small)) {
        if (local?.hasDesktopRuntime == true && load != null) {
            val loaded = local.runtimeStatus.backend != null && local.runtimeStatus.modelId == model.id
            Button({ load(model) }, enabled = !loaded && !local.runtimeBusy && !local.isScanning) {
                Text(catalogText(if (loaded) "loaded" else if (local.runtimeBusy) "busy" else "load"))
            }
        }
        for ((tier, id) in listOf(DispatchMode.Fast to tiers.fast, DispatchMode.Quality to tiers.quality)) {
            FilterChip(id == model.id, { assign(tier) },
                { Text(catalogText(tier.name)) }, enabled = id != model.id)
        }
    }
    Text(catalogText("routing"), style = MaterialTheme.typography.bodySmall)
}
