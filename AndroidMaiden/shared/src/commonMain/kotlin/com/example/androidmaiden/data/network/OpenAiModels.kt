package com.example.androidmaiden.data.network

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

@Serializable
internal data class OpenAiChatRequest(
    val model: String,
    val messages: List<OpenAiMessage>,
    val stream: Boolean,
    val tools: List<JsonObject>? = null
)

@Serializable
internal data class OpenAiMessage(
    val role: String,
    val content: String? = null,
    @SerialName("tool_calls") val toolCalls: List<OpenAiToolCall>? = null,
    @SerialName("tool_call_id") val toolCallId: String? = null
)

@Serializable
internal data class OpenAiToolCall(
    val id: String,
    val type: String,
    val function: OpenAiFunction
)

@Serializable
internal data class OpenAiFunction(val name: String, val arguments: String)

@Serializable
internal data class OpenAiResponse(val choices: List<OpenAiChoice> = emptyList())

@Serializable
internal data class OpenAiChoice(
    val index: Int = 0,
    val message: OpenAiMessage? = null,
    val delta: OpenAiDelta? = null,
    @SerialName("finish_reason") val finishReason: String? = null
)

@Serializable
internal data class OpenAiDelta(
    val content: String? = null,
    @SerialName("tool_calls") val toolCalls: List<OpenAiToolDelta>? = null
)

@Serializable
internal data class OpenAiToolDelta(
    val index: Int = 0,
    val id: String? = null,
    val function: OpenAiFunctionDelta? = null
)

@Serializable
internal data class OpenAiFunctionDelta(val name: String? = null, val arguments: String? = null)
