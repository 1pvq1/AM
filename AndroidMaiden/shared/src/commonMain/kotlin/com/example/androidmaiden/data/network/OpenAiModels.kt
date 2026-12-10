package com.example.androidmaiden.data.network

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

@Serializable
internal data class OpenAiChatRequest(
    val model: String,
    val messages: List<OpenAiMessage>,
    val stream: Boolean,
    val tools: List<JsonObject>? = null,
    @SerialName("stream_options") val streamOptions: OpenAiStreamOptions? = null,
    @SerialName("max_tokens") val maxTokens: Int? = null
)

@Serializable
internal data class OpenAiStreamOptions(@SerialName("include_usage") val includeUsage: Boolean)

@Serializable
internal data class OpenAiMessage(
    val role: String,
    val content: JsonElement? = null,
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
internal data class OpenAiResponse(
    val choices: List<OpenAiChoice> = emptyList(),
    val usage: OpenAiUsage? = null,
    val stats: OpenAiStats? = null,
    val error: JsonElement? = null
)

@Serializable
internal data class OpenAiUsage(
    @SerialName("prompt_tokens") val promptTokens: Int? = null,
    @SerialName("completion_tokens") val completionTokens: Int? = null,
    @SerialName("prompt_tokens_details") val promptDetails: OpenAiPromptDetails? = null
)

@Serializable
internal data class OpenAiPromptDetails(@SerialName("cached_tokens") val cachedTokens: Int? = null)

@Serializable
internal data class OpenAiStats(
    @SerialName("generation_time") val generationSeconds: Double? = null,
    @SerialName("tokens_per_second") val tokensPerSecond: Double? = null
)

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
