package com.example.androidmaiden.platform.litert

import com.example.androidmaiden.data.repository.*
import com.example.androidmaiden.domain.model.*
import com.example.androidmaiden.domain.repository.*
import com.example.androidmaiden.domain.service.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.*

/** Rebuilds the desktop catalog from Gallery and persisted registrations. */
internal class DesktopLocalModelRepository(
    private val scanner: ModelScanner,
    private val settings: SettingsRepository
) : LocalModelRepository {
    private data class Catalog(
        val models: List<LocalAiModel> = emptyList(),
        val active: LocalAiModel? = null,
        val issue: String? = null
    )

    private val lock = Mutex()
    private val catalog = MutableStateFlow(Catalog())
    override val availableModels = catalog.map { it.models }.distinctUntilChanged()
    override val activeModel = catalog.map { it.active }.distinctUntilChanged()
    override val discoveryIssue = catalog.map { it.issue }.distinctUntilChanged()
    override val grantedFolderUris = settings.grantedModelFolderUris

    /** Refreshes registrations and resolves the active model together. */
    override suspend fun discoverLocalModels(): List<LocalAiModel> = lock.withLock { refresh() }

    /** Registers an individual file by canonical path and selects it. */
    override suspend fun registerModelUri(uriString: String, sourceTag: String): Result<LocalAiModel> = lock.withLock {
        scanner.parseModelFromUri(uriString, sourceTag).mapCatching { model ->
            settings.saveDesktopModelFile(model.path)
            refresh()
            model
        }.onFailure { if (it is CancellationException) throw it }
    }

    /** Persists an accessible folder and refreshes its models. */
    override suspend fun addGrantedFolderUri(uriString: String) = lock.withLock {
        scanner.scanFolderTree(uriString)
        settings.addGrantedModelFolderUri(uriString)
        refresh()
        Unit
    }

    /** Removes a folder registration and updates the visible catalog. */
    override suspend fun removeGrantedFolderUri(uriString: String) = lock.withLock {
        settings.removeGrantedModelFolderUri(uriString)
        refresh()
        Unit
    }

    /** Selects a model from the current catalog and stores its stable ID. */
    override suspend fun setActiveModel(modelId: String) = lock.withLock {
        val model = catalog.value.models.firstOrNull { it.id == modelId } ?: return@withLock
        if (model.path.startsWith("content:")) {
            val imported = scanner.parseModelFromUri(model.path, model.sourceTag).getOrThrow()
            settings.saveDesktopModelFile(imported.path)
            refresh()
            return@withLock
        }
        settings.saveDesktopModelId(model.id)
        catalog.update { it.copy(active = model, issue = null) }
    }

    /** Deletes the desktop registration while leaving the source file in place. */
    override suspend fun unregisterModel(modelId: String) = lock.withLock {
        settings.removeDesktopModelFile(modelId)
        refresh()
        Unit
    }

    /** Collects models and reports registrations that no longer resolve. Call with the catalog lock. */
    private suspend fun refresh(): List<LocalAiModel> {
        val models = linkedMapOf<String, LocalAiModel>()
        val unavailable = mutableListOf<String>()

        /** Adds one source without allowing an unavailable folder to hide the remaining catalog. */
        suspend fun scan(source: String, read: suspend () -> List<LocalAiModel>) {
            try {
                read().forEach { models.putIfAbsent(it.id, it) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                unavailable += source
            }
        }

        scan("AI Edge Gallery") { scanner.scanForModels() }
        for (path in settings.desktopModelFiles.first().sorted()) {
            scan(path) { listOf(scanner.parseModelFromUri(path).getOrThrow()) }
        }
        for (path in grantedFolderUris.first().sorted()) {
            scan(path) { scanner.scanFolderTree(path) }
        }
        val selected = settings.desktopModelId.first()
        val active = if (selected == null) models.values.firstOrNull { !it.path.startsWith("content:") } else models[selected]
        if (selected != null && active == null && selected !in unavailable) unavailable += selected
        val issue = unavailable.takeIf { it.isNotEmpty() }?.joinToString(
            prefix = "Model locations unavailable. Check access and rescan.\n", separator = "\n"
        )
        val snapshot = models.values.toList()
        catalog.value = Catalog(snapshot, active, issue)
        return snapshot
    }
}
