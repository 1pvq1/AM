package com.example.androidmaiden.presentation.ui.screens.interaction.components

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.semantics.*
import androidx.compose.ui.window.Dialog
import com.example.androidmaiden.domain.model.*
import com.example.androidmaiden.domain.models.*
import com.example.androidmaiden.presentation.ui.screens.interaction.*
import com.example.androidmaiden.presentation.ui.screens.settings.llm.*
import com.example.androidmaiden.presentation.ui.screens.settings.llm.components.Fingerprint
import com.example.androidmaiden.presentation.ui.theme.core.*
import kotlinx.coroutines.CancellationException

internal enum class ChatReadiness(val label: String) {
    Ready("Ready"), Unloaded("Unloaded"), Unverified("Unverified"), Checking("Checking"),
    Loading("Loading"), Failed("Load failed"), Corrupted("Corrupted"), Unavailable("Unavailable"),
    Empty("No model"), Offline("No models reachable"), Unconfigured("Not configured")
}

internal enum class ComposerPanel { Closed, Add, Context, Routing, Review }

internal data class ChatModels(
    val local: List<LocalAiModel> = emptyList(),
    val tiers: Tiers = Tiers(),
    val runtime: LocalInferenceStatus = LocalInferenceStatus(),
    val checks: Map<String, ModelIntegrity> = emptyMap(),
    val jobs: List<ModelManifest> = emptyList(),
    val loading: String? = null,
    val failed: String? = null
) {
    fun target(selected: String?): String? = when (tiers.mode) {
        DispatchMode.Selected -> selected
        DispatchMode.Fast -> tiers.fast ?: selected
        DispatchMode.Quality -> tiers.quality ?: selected
        DispatchMode.Auto -> runtime.modelId?.takeIf { it == tiers.fast || it == tiers.quality }
            ?: tiers.fast ?: tiers.quality ?: selected
    }

    fun state(id: String): ChatReadiness {
        val model = local.find { it.id == id && it.isAvailable } ?: return ChatReadiness.Unavailable
        val job = jobs.find { it.installedAt == model.path && it.phase != Transfer.Cancelled }
        if (job?.phase == Transfer.StagedReady) return ChatReadiness.Unavailable
        val integrity = job?.integrity ?: checks[id]
        return when {
            integrity == ModelIntegrity.Corrupted -> ChatReadiness.Corrupted
            integrity == ModelIntegrity.Removed || (job != null && integrity == ModelIntegrity.Unavailable) ->
                ChatReadiness.Unavailable
            loading == id || runtime.modelId == id && runtime.activity == LocalInferenceActivity.LOADING ->
                ChatReadiness.Loading
            integrity == ModelIntegrity.Checking -> ChatReadiness.Checking
            integrity != ModelIntegrity.Verified -> ChatReadiness.Unverified
            runtime.modelId == id && runtime.backend != null -> ChatReadiness.Ready
            failed == id -> ChatReadiness.Failed
            else -> ChatReadiness.Unloaded
        }
    }
}

@Composable
internal fun chatModels(workspace: CharacterInteractionViewModel?): ChatModels {
    val router = workspace?.router
    val library = router?.library
    return ChatModels(
        library?.repository?.availableModels?.collectAsState(emptyList())?.value.orEmpty(),
        router?.tiers?.collectAsState()?.value ?: Tiers(),
        workspace?.encoderStatus?.collectAsState()?.value ?: LocalInferenceStatus(),
        library?.integrity?.collectAsState()?.value.orEmpty(),
        library?.jobs?.collectAsState()?.value.orEmpty(),
        workspace?.loadingModel, workspace?.failedModel
    )
}

@Composable
internal fun ModelDispatchBar(
    status: ChatReadiness, name: String, enabled: Boolean,
    load: () -> Unit, review: () -> Unit, switch: () -> Unit, settings: () -> Unit
) {
    if (status == ChatReadiness.Ready) return
    val unloaded = status == ChatReadiness.Unloaded || status == ChatReadiness.Failed
    val message = when (status) {
        ChatReadiness.Unloaded -> "$name is unloaded"
        ChatReadiness.Unverified -> "Fingerprint verification required"
        ChatReadiness.Empty -> "Select a model"
        ChatReadiness.Corrupted -> "Model file corrupted"
        ChatReadiness.Unavailable -> "Model unavailable"
        ChatReadiness.Loading -> "Loading $name…"
        ChatReadiness.Checking -> "Checking SHA-256…"
        else -> status.label
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val narrow = maxWidth < ChatLayout.modelPillWidth
        Row(Modifier.fillMaxWidth().padding(horizontal = if (narrow) ChatSpacing.small else ChatSpacing.medium),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(ChatSpacing.tiny)) {
            BoxWithConstraints(Modifier.weight(1f)) {
                val short = when (status) {
                    ChatReadiness.Unverified -> "Unverified"
                    ChatReadiness.Corrupted -> "Corrupted"
                    else -> status.label
                }
                val style = MaterialTheme.typography.labelMedium.withTabularFigures()
                val measurer = rememberTextMeasurer()
                val fits = measurer.measure(message, style, softWrap = false).size.width <= constraints.maxWidth
                Text(if (fits) message else short, Modifier.semantics { contentDescription = message },
                    style = style,
                    color = if (status in setOf(ChatReadiness.Corrupted, ChatReadiness.Failed)) MaterialTheme.colorScheme.error
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            when {
                unloaded -> FilledTonalButton(load, enabled = enabled,
                    contentPadding = PaddingValues(horizontal = ChatSpacing.medium)) {
                    Text(if (status == ChatReadiness.Failed) "Retry" else "Load model", maxLines = 1)
                }
                status == ChatReadiness.Unverified -> TextButton(review) { Text("Review SHA-256", maxLines = 1) }
                status == ChatReadiness.Checking || status == ChatReadiness.Loading ->
                    CircularProgressIndicator(Modifier.size(ChatLayout.iconSize), strokeWidth = ChatSpacing.ringStroke)
                else -> TextButton(settings) { Text("Settings", maxLines = 1) }
            }
            if (status != ChatReadiness.Unverified) {
                if (narrow) IconButton(switch) { Icon(Icons.Default.SwapHoriz, "Switch") }
                else TextButton(switch) { Text("Switch", maxLines = 1) }
            }
        }
    }
}

@Composable
internal fun ModelSheet(panel: ComposerPanel, router: TierRouter, target: LocalAiModel?, dismiss: () -> Unit) {
    val library = router.library
    Dialog(onDismissRequest = dismiss) {
        Surface(shape = MaterialTheme.shapes.large) {
            Column(Modifier.widthIn(max = ChatLayout.detailWidth).verticalScroll(rememberScrollState())
                .padding(ChatSpacing.large), verticalArrangement = Arrangement.spacedBy(ChatSpacing.small)) {
                if (panel == ComposerPanel.Routing) {
                    var discovery by remember { mutableStateOf(DirectoryState.Loading) }
                    LaunchedEffect(library, discovery) {
                        if (discovery == DirectoryState.Loading) {
                            discovery = try {
                                library.repository.discoverLocalModels()
                                DirectoryState.Listed
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (_: Exception) { DirectoryState.Unavailable }
                        }
                    }
                    when (discovery) {
                        DirectoryState.Loading -> LinearProgressIndicator(Modifier.fillMaxWidth())
                        DirectoryState.Unavailable -> TextButton({ discovery = DirectoryState.Loading }) {
                            Text("Model scan failed · Retry")
                        }
                        DirectoryState.Listed -> ModelLibraryPanel(router)
                    }
                } else if (target != null) {
                    val catalog by library.catalog.collectAsState()
                    val review by library.review.collectAsState()
                    val checks by library.integrity.collectAsState()
                    val jobs by library.jobs.collectAsState()
                    val pending = review?.takeIf { it.model.id == target.id }
                    val state = jobs.find { it.installedAt == target.path && it.phase != Transfer.Cancelled }?.integrity
                        ?: checks[target.id] ?: ModelIntegrity.Unverified
                    Text("Review SHA-256", style = MaterialTheme.typography.titleMedium)
                    Text(com.example.androidmaiden.presentation.privacy.LocalPrivacy.current.name(target.id, target.name),
                        style = MaterialTheme.typography.bodyMedium.withTabularFigures())
                    LaunchedEffect(target.id) {
                        if (pending == null && !catalog.busy && state != ModelIntegrity.Checking) library.review(target)
                    }
                    Fingerprint(target.id, pending, catalog.busy, { library.review(target) }, state, library::trust)
                    catalog.notice?.let { Text(com.example.androidmaiden.presentation.privacy.LocalPrivacy.current.detail(it)) }
                } else Text("Model unavailable. Rescan in Settings.")
                TextButton(dismiss, Modifier.align(Alignment.End)) { Text("Done") }
            }
        }
    }
}
