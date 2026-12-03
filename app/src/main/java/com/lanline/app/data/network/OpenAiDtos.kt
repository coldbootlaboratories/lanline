package com.lanline.app.data.network

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import kotlin.math.roundToInt

object OpenAiJson {
    val instance: Json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        explicitNulls = false
        encodeDefaults = true
    }

    /**
     * Safely parses a positive integer from lenient JSON metadata (integers, numeric strings,
     * or whole floats) and returns `null` for objects, arrays, booleans, or non-numeric values
     * so unexpected backend metadata never breaks model discovery.
     */
    fun parseFlexiblePositiveInt(element: JsonElement?): Int? {
        val primitive = element as? JsonPrimitive ?: return null
        val direct = primitive.intOrNull
        if (direct != null) return direct.takeIf { it > 0 }
        val asDouble = primitive.doubleOrNull
        if (asDouble != null && asDouble.isFinite() && asDouble >= 1.0 && asDouble <= Int.MAX_VALUE) {
            return asDouble.roundToInt().takeIf { it > 0 }
        }
        val text = primitive.contentOrNull?.trim().orEmpty()
        return text.toIntOrNull()?.takeIf { it > 0 }
            ?: text.toDoubleOrNull()
                ?.takeIf { it.isFinite() && it >= 1.0 && it <= Int.MAX_VALUE }
                ?.roundToInt()
                ?.takeIf { it > 0 }
    }
}

@Serializable
data class ModelsResponseDto(
    @SerialName("data") val data: List<ModelItemDto> = emptyList(),
)

@Serializable
data class ModelItemDto(
    @SerialName("id") val id: String = "",
    @SerialName("context_length") val contextLength: JsonElement? = null,
    @SerialName("max_context_length") val maxContextLength: JsonElement? = null,
) {
    fun parsedContextLength(): Int? =
        OpenAiJson.parseFlexiblePositiveInt(maxContextLength)
            ?: OpenAiJson.parseFlexiblePositiveInt(contextLength)
}

@Serializable
data class LmStudioModelsResponseDto(
    @SerialName("data") val data: List<LmStudioModelItemDto> = emptyList(),
)

@Serializable
data class LmStudioModelItemDto(
    @SerialName("id") val id: String = "",
    @SerialName("type") val type: String? = null,
    @SerialName("state") val state: String? = null,
    @SerialName("quantization") val quantization: String? = null,
    @SerialName("max_context_length") val maxContextLength: JsonElement? = null,
    @SerialName("loaded_context_length") val loadedContextLength: JsonElement? = null,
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
