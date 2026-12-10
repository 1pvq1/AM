package com.example.androidmaiden.presentation.ui.features.character

import androidmaiden.composeapp.generated.resources.Res
import com.example.androidmaiden.domain.character.ActionId
import com.example.androidmaiden.domain.character.ActionRegistry
import com.example.androidmaiden.domain.character.CharacterActionCatalog
import com.example.androidmaiden.domain.character.CharacterBackend
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.ExperimentalResourceApi

internal const val CharacterManifestResource = "files/character-actions.v2.json"

internal class BundledCharacterActionCatalog : CharacterActionCatalog {
    private val lock = Mutex()
    private var loaded: Result<ActionRegistry>? = null

    @OptIn(ExperimentalResourceApi::class)
    override suspend fun load(): ActionRegistry? = lock.withLock {
        val result = loaded ?: try {
            val text = Res.readBytes(CharacterManifestResource).decodeToString()
            Result.success(withContext(Dispatchers.Default) {
                ActionRegistry.decode(text).also { catalog ->
                    check(catalog[CharacterBackend.PIXEL_ATLAS, ActionId.Idle] != null)
                    check(catalog[CharacterBackend.ILLUSTRATION_FRAMES, ActionId.Idle] != null)
                    check(catalog[CharacterBackend.LAYERED, ActionId.Idle] != null)
                }
            })
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Result.failure(error)
        }
        loaded = result
        result.getOrNull()
    }
}
