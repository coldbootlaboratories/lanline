package com.lanline.app.data.network

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

object OpenAiJson {
    val instance: Json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        explicitNulls = false
        encodeDefaults = true
    }
}

@Serializable
data class ModelsResponseDto(
    @SerialName("data") val data: List<ModelItemDto> = emptyList(),
)

@Serializable
data class ModelItemDto(
    @SerialName("id") val id: String = "",
)

@Serializable
data class ChatCompletionRequestDto(
    @SerialName("model") val model: String,
    @SerialName("messages") val messages: List<ApiChatMessage>,
    @SerialName("stream") val stream: Boolean,
    @SerialName("temperature") val temperature: Double? = null,
    @SerialName("max_tokens") val maxTokens: Int? = null,
)

@Serializable
data class ApiChatMessage(
    @SerialName("role") val role: String,
    @SerialName("content") val content: JsonElement,
) {
    companion object {
        fun text(role: String, text: String): ApiChatMessage =
            ApiChatMessage(role = role, content = JsonPrimitive(text))

        fun multimodal(
            role: String,
            text: String,
            imageDataUrls: List<String>,
        ): ApiChatMessage {
            if (imageDataUrls.isEmpty()) {
                return text(role, text)
            }
            val parts = buildJsonArray {
                add(
                    buildJsonObject {
                        put("type", "text")
                        put("text", text)
                    },
                )
                imageDataUrls.forEach { dataUrl ->
                    add(
                        buildJsonObject {
                            put("type", "image_url")
                            put(
                                "image_url",
                                buildJsonObject {
                                    put("url", dataUrl)
                                },
                            )
                        },
                    )
                }
            }
            return ApiChatMessage(role = role, content = parts)
        }
    }
}
