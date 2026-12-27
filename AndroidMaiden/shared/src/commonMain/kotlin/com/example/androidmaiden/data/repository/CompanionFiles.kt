@file:OptIn(kotlin.uuid.ExperimentalUuidApi::class)
package com.example.androidmaiden.data.repository

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okio.ByteString.Companion.encodeUtf8
import okio.FileSystem
import okio.Path
import kotlin.uuid.Uuid

@Serializable
data class LyricEdition(
    val label: String,
    val original: String,
    val translation: String? = null,
    val id: String = Uuid.random().toString()
)

@Serializable
data class LyricShelf(val editions: List<LyricEdition> = emptyList(), val choice: String? = null)

@Serializable
data class AssistantExchange(
    val screen: String,
    val boundary: String,
    val question: String,
    val answer: String = "",
    val complete: Boolean = false,
    val track: String? = null,
    val edition: LyricEdition? = null,
    val sessionId: String? = null,
    val replyId: Long? = null,
    val id: String = Uuid.random().toString()
)

fun trackKey(identity: String) = identity.encodeUtf8().sha256().hex()

/** App-private documents. Paths and playback permissions never come from generated text. */
class CompanionFiles(private val root: Path) {
    private val fs = FileSystem.SYSTEM
    private val lock = Mutex()
    private val changes = MutableStateFlow(0L)
    val revision = changes.asStateFlow()
    private val json = Json { ignoreUnknownKeys = true }

    private inline fun <reified T> read(path: Path, fallback: T): T =
        if (fs.exists(path)) fs.read(path) { json.decodeFromString<T>(readUtf8()) } else fallback

    private inline fun <reified T> write(path: Path, value: T) {
        fs.createDirectories(root)
        val temp = root / (path.name + ".tmp")
        fs.write(temp) { writeUtf8(json.encodeToString(value)) }
        fs.atomicMove(temp, path)
    }

    private fun shelf(key: String): Path {
        require(key.matches(Regex("[a-f0-9]{64}")))
        return root / "$key.json"
    }

    suspend fun lyrics(key: String) = withContext(Dispatchers.IO) { read(shelf(key), LyricShelf()) }

    suspend fun select(key: String, id: String?, add: LyricEdition? = null) = withContext(Dispatchers.IO) {
        lock.withLock {
            val path = shelf(key)
            val existing = read(path, LyricShelf())
            val items = if (add == null || existing.editions.any { it.id == add.id }) existing.editions
                else existing.editions + add
            require(id == null || id == "embedded" || items.any { it.id == id })
            write(path, LyricShelf(items, id))
            changes.update { it + 1 }
        }
    }

    suspend fun history() = withContext(Dispatchers.IO) {
        read(root / "assistant.json", emptyList<AssistantExchange>())
    }

    internal suspend fun linkSessions(ids: Map<String, String>) = withContext(Dispatchers.IO) {
        lock.withLock {
            val path = root / "assistant.json"
            val turns = read(path, emptyList<AssistantExchange>())
            write(path, turns.map { turn -> ids[turn.id]?.let { turn.copy(sessionId = it) } ?: turn })
        }
    }

    suspend fun removeSession(id: String) = withContext(Dispatchers.IO) {
        lock.withLock {
            val path = root / "assistant.json"
            val turns = read(path, emptyList<AssistantExchange>())
            if (turns.any { it.sessionId == id }) write(path, turns.filterNot { it.sessionId == id })
        }
    }

    suspend fun save(turn: AssistantExchange) = withContext(Dispatchers.IO) {
        lock.withLock {
            val path = root / "assistant.json"
            val turns = read(path, emptyList<AssistantExchange>())
            write(path, turns.filterNot { it.id == turn.id } + turn)
        }
    }
}
