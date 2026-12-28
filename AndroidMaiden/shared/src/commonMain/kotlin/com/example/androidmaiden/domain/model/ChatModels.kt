package com.example.androidmaiden.domain.model

/**
 * Data model for a single chat message.
 */
data class ChatMessage(
    val message: String,
    val sender: Sender,
    val timestamp: Long = 0L,
    val id: Long = 0,
    val parentId: Long? = null,
    val status: ReplyStatus = ReplyStatus.COMPLETE,
    val hasImage: Boolean = false,
    val parts: List<com.example.androidmaiden.domain.service.ChatContentPart> = emptyList(),
    val audioIntent: String? = null,
    val runtimeModel: String? = null,
    val loopStopped: Boolean = false
)

/**
 * Enum representing the sender of a chat message.
 */
enum class Sender { USER, CHARACTER, CONTEXT_BOUNDARY }

enum class ReplyStatus { COMPLETE, GENERATING, INTERRUPTED, ACTION_ONLY }

data class ChatImage(val name: String, val mimeType: String, val bytes: ByteArray)

/**
 * Enum representing different view modes for the character interaction.
 */
enum class ChatViewMode { REGULAR, VIRTUAL }

/** Display choices shared by Settings and both chat layouts. */
data class ChatDisplaySettings(
    val viewMode: ChatViewMode = ChatViewMode.REGULAR,
    val anchoredParagraphs: Boolean = false,
    val richMarkdown: Boolean = false,
    val background: ChatBackground = ChatBackground.DEFAULT
)

enum class ChatBackground { DEFAULT, MUTED, COMPANION, ACCENT }
