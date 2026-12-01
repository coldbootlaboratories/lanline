package com.lanline.app.domain.model

import kotlin.math.roundToInt

/**
 * Optional per-chat or per-server generation controls.
 *
 * A `null` field means "inherit from the next level down" (chat -> server -> server/model default),
 * and any field that remains `null` after resolution is omitted from the OpenAI JSON payload.
 */
data class GenerationSettings(
    val systemPrompt: String? = null,
    val temperature: Double? = null,
    val maxTokens: Int? = null,
) {
    val hasAnyOverride: Boolean
        get() = !systemPrompt.isNullOrBlank() || temperature != null || maxTokens != null

    fun normalized(): GenerationSettings = GenerationSettings(
        systemPrompt = systemPrompt?.trim()?.takeIf { it.isNotEmpty() },
        temperature = temperature?.let(::sanitizeTemperature),
        maxTokens = maxTokens?.let(::sanitizeMaxTokens),
    )

    companion object {
        const val MIN_TEMPERATURE: Double = 0.0
        const val MAX_TEMPERATURE: Double = 2.0
        const val DEFAULT_TEMPERATURE_SLIDER: Double = 0.7
        const val MIN_MAX_TOKENS: Int = 64
        const val MAX_TOKENS_LIMIT: Int = 131_072

        fun sanitizeTemperature(value: Double): Double {
            val clamped = value.coerceIn(MIN_TEMPERATURE, MAX_TEMPERATURE)
            return (clamped * 100.0).roundToInt() / 100.0
        }

        fun sanitizeMaxTokens(value: Int): Int? =
            if (value <= 0) null else value.coerceIn(MIN_MAX_TOKENS, MAX_TOKENS_LIMIT)

        fun describeTemperature(temperature: Double): String = when {
            temperature <= 0.35 -> "Precise"
            temperature <= 0.85 -> "Balanced"
            temperature <= 1.35 -> "Creative"
            else -> "Experimental"
        }
    }
}

/**
 * Effective settings ready to send to the OpenAI-compatible server after merging
 * per-chat overrides over per-server defaults.
 */
data class ResolvedGenerationSettings(
    val systemPrompt: String? = null,
    val temperature: Double? = null,
    val maxTokens: Int? = null,
) {
    val hasAnyValue: Boolean
        get() = !systemPrompt.isNullOrBlank() || temperature != null || maxTokens != null

    companion object {
        fun resolve(
            node: ServerNode?,
            chatOverrides: GenerationSettings?,
        ): ResolvedGenerationSettings {
            val cleanChat = chatOverrides?.normalized()
            val prompt = cleanChat?.systemPrompt
                ?: node?.defaultSystemPrompt?.trim()?.takeIf { it.isNotEmpty() }
            val temp = cleanChat?.temperature
                ?: node?.defaultTemperature?.let(GenerationSettings::sanitizeTemperature)
            val tokens = cleanChat?.maxTokens
                ?: node?.defaultMaxTokens?.let(GenerationSettings::sanitizeMaxTokens)
            return ResolvedGenerationSettings(
                systemPrompt = prompt,
                temperature = temp,
                maxTokens = tokens,
            )
        }
    }
}

data class SystemPromptPreset(
    val id: String,
    val label: String,
    val prompt: String?,
)

object SystemPromptPresets {
    val all: List<SystemPromptPreset> = listOf(
        SystemPromptPreset(
            id = "default",
            label = "Default",
            prompt = null,
        ),
        SystemPromptPreset(
            id = "concise",
            label = "Concise",
            prompt = "Be concise, direct, and clear. Skip filler and get straight to the answer.",
        ),
        SystemPromptPreset(
            id = "coder",
            label = "Coding Helper",
            prompt = "You are an expert software engineer. Provide clean, working code with clear, brief explanations.",
        ),
        SystemPromptPreset(
            id = "simple",
            label = "Explain Simply",
            prompt = "Explain things in plain, everyday English without unnecessary jargon. Use short examples when helpful.",
        ),
    )
}
