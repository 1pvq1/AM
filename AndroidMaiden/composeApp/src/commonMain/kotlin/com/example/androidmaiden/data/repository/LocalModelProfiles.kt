package com.example.androidmaiden.data.repository

import androidx.datastore.core.*
import androidx.datastore.preferences.core.*
import com.example.androidmaiden.domain.model.*
import kotlinx.coroutines.flow.*
import kotlinx.serialization.*
import kotlinx.serialization.json.*
import kotlin.uuid.*

/** Shares per-model profiles and prompts through one atomic DataStore preference. */
@OptIn(ExperimentalUuidApi::class)
class LocalModelProfiles(
    private val dataStore: DataStore<Preferences>,
    settings: SettingsRepository
) {
    private val key = stringPreferencesKey("local_model_configuration")
    private val json = Json { ignoreUnknownKeys = true }

    /** Resolves existing installations' default backend and speculative preference. */
    val defaults = settings.localInferenceOptions.map {
        LocalModelProfile(backend = it.backend, speculativeDecoding = it.speculativeDecoding)
    }
    val configuration = dataStore.data.map(::decode).distinctUntilChanged()

    /** Returns one consistent profile and system instruction for the next model request. */
    suspend fun snapshot(modelId: String): LocalRequestProfile =
        combine(configuration, defaults) { config, fallback ->
            val profile = config.profiles[modelId] ?: fallback
            LocalRequestProfile(profile, config.instruction(profile.instructionId)?.text)
        }.first()

    /** Stores a validated profile and clears any instruction removed during editing. */
    suspend fun saveProfile(modelId: String, profile: LocalModelProfile, processors: Int) {
        require(profile.validationError(processors) == null) { profile.validationError(processors).orEmpty() }
        update { config ->
            val checked = profile.copy(instructionId = config.instruction(profile.instructionId)?.id)
            config.copy(profiles = config.profiles + (modelId to checked))
        }
    }

    /** Adds a prompt or edits its name and text while retaining its ID and type. */
    suspend fun savePreset(id: String?, name: String, text: String, type: PromptPresetType) {
        require(name.isNotBlank() && text.isNotBlank()) { "Enter both a preset name and its text." }
        update { config ->
            val previous = config.presets.firstOrNull { it.id == id }
            if (id != null && previous == null) return@update config
            val preset = PromptPreset(id ?: Uuid.random().toString(), name.trim(), text.trim(), previous?.type ?: type)
            config.copy(presets = if (previous == null) config.presets + preset else
                config.presets.map { if (it.id == id) preset else it })
        }
    }

    /** Removes the prompt and every reference to its instruction in one write. */
    suspend fun deletePreset(id: String) {
        update {
            it.copy(
                presets = it.presets.filterNot { preset -> preset.id == id },
                profiles = it.profiles.mapValues { (_, profile) ->
                    if (profile.instructionId == id) profile.copy(instructionId = null) else profile
                }
            )
        }
    }

    /** Reads stored settings, using defaults if no valid configuration is available. */
    private fun decode(preferences: Preferences): LocalModelConfiguration =
        preferences[key]?.let { runCatching { json.decodeFromString<LocalModelConfiguration>(it) }.getOrNull() }
            ?: LocalModelConfiguration()

    /** Applies the transform to the latest persisted snapshot. */
    private suspend fun update(transform: (LocalModelConfiguration) -> LocalModelConfiguration) {
        dataStore.edit { it[key] = json.encodeToString(transform(decode(it))) }
    }
}
