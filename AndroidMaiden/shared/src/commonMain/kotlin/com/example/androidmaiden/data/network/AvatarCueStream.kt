package com.example.androidmaiden.data.network

import com.example.androidmaiden.domain.character.CharacterIntent
import com.example.androidmaiden.domain.character.CharacterToolSession
import com.example.androidmaiden.domain.service.LlmTurnEvent

private const val CuePrefix = "[[avatar:"
private const val CueSuffix = "]]"
private const val MaxHeaderLength = 64

private val emojiIntents = mapOf(
    "👋" to CharacterIntent.WAVE,
    "🙇" to CharacterIntent.BOW,
    "😊" to CharacterIntent.REACT
)
private val cueCodes = CharacterIntent.entries.associateBy { it.name.lowercase() }

internal fun avatarActionInstruction(intents: Set<CharacterIntent>, nativeTools: Boolean = false): String {
    val codes = intents.joinToString(", ") { "$CuePrefix${it.name.lowercase()}$CueSuffix" }
    val aliases = emojiIntents.filterValues { it in intents }.entries.joinToString(", ") {
        "$CuePrefix${it.key}$CueSuffix for ${it.value.name.lowercase()}"
    }
    val example = if (CharacterIntent.GREET in intents) {
        "When the user greets you, request greet if it suits your reply and then greet them naturally."
    } else ""
    val protocol = if (nativeTools) {
        "Prefer the perform_character_action tool when you can call it. Otherwise use the text format below."
    } else ""
    return listOf(
        "Reply normally in the conversation's language. You may request one short avatar gesture when relevant.",
        example,
        protocol,
        "For a text cue, write one standalone cue line before the reply, then continue with the reply.",
        "Available cue lines: $codes.",
        aliases.takeIf(String::isNotEmpty)?.let { "Emoji aliases: $it." }.orEmpty(),
        "For a reply without a gesture, omit the cue line. Keep control codes out of the reply itself."
    ).filter(String::isNotEmpty).joinToString("\n")
}

/** Buffers only a possible control header. Prose is forwarded as soon as it is distinguishable. */
internal class AvatarCueStream(
    private val tools: CharacterToolSession,
    private val allowAction: Boolean = true
) {
    private val header = StringBuilder()
    private var scanning = true
    private var attempted = false

    suspend fun accept(chunk: String, report: suspend (LlmTurnEvent.ToolFinished) -> Unit): String {
        if (!scanning) return chunk
        for (index in chunk.indices) {
            val character = chunk[index]
            when {
                character == '\n' -> {
                    val token = cueToken(header.toString().removeSuffix("\r"))
                    if (token == null) return forwardRemainder(chunk, index)
                    header.clear()
                    dispatch(token, report)
                }
                else -> {
                    header.append(character)
                    if (header.length > MaxHeaderLength ||
                        header.length <= CuePrefix.length && !CuePrefix.startsWith(header.toString())
                    ) return forwardRemainder(chunk, index + 1)
                }
            }
        }
        return ""
    }

    suspend fun finish(report: suspend (LlmTurnEvent.ToolFinished) -> Unit): String {
        val pending = header.toString()
        header.clear()
        scanning = false
        val token = cueToken(pending) ?: return pending
        dispatch(token, report)
        return ""
    }

    private fun forwardRemainder(chunk: String, start: Int): String {
        scanning = false
        val text = header.toString() + chunk.substring(start)
        header.clear()
        return text
    }

    private fun cueToken(line: String): String? {
        if (!line.startsWith(CuePrefix) || !line.endsWith(CueSuffix)) return null
        val token = line.substring(CuePrefix.length, line.length - CueSuffix.length).removeSuffix("\uFE0F")
        return token.takeIf { it in emojiIntents || it.isNotEmpty() && it.all { ch -> ch in 'a'..'z' || ch == '_' } }
    }

    private suspend fun dispatch(token: String, report: suspend (LlmTurnEvent.ToolFinished) -> Unit) {
        val intent = cueCodes[token] ?: emojiIntents[token] ?: return
        if (!allowAction || attempted) return
        attempted = true
        report(LlmTurnEvent.ToolFinished("avatar-cue", tools.dispatchCue(intent)))
    }
}
