package com.lanline.app.domain.model

import java.text.NumberFormat
import java.util.Locale

enum class ModelLoadState {
    LOADED,
    NOT_LOADED,
    UNKNOWN,
}

/**
 * Optional runtime metadata reported by servers such as LM Studio (`GET /api/v0/models`).
 * Servers that do not implement extended model endpoints simply omit this metadata.
 */
data class ModelRuntimeInfo(
    val id: String,
    val loadState: ModelLoadState = ModelLoadState.UNKNOWN,
    val loadedContextLength: Int? = null,
    val maxContextLength: Int? = null,
    val quantization: String? = null,
    val modelType: String? = null,
) {
    /**
     * Prefers the actively allocated `loaded_context_length` when loaded in RAM/VRAM,
     * falling back to the model's `max_context_length`.
     */
    val effectiveContextLength: Int?
        get() = loadedContextLength?.takeIf { it > 0 } ?: maxContextLength?.takeIf { it > 0 }

    val isLoadedContextExact: Boolean
        get() = (loadedContextLength ?: 0) > 0

    fun formatCompactMeta(): String? {
        val parts = buildList {
            effectiveContextLength?.let { add(formatCompactContextLength(it)) }
            quantization?.trim()?.takeIf { it.isNotEmpty() }?.let { add(it) }
        }
        return parts.takeIf { it.isNotEmpty() }?.joinToString(" \u00B7 ")
    }

    companion object {
        fun formatCompactContextLength(tokens: Int): String {
            if (tokens <= 0) return ""
            return when {
                tokens >= 1_024 && tokens % 1_024 == 0 -> "${tokens / 1_024}k ctx"
                tokens >= 1_000 && tokens % 1_000 == 0 -> "${tokens / 1_000}k ctx"
                tokens >= 10_000 -> "${tokens / 1_000}k ctx"
                else -> "${NumberFormat.getIntegerInstance(Locale.US).format(tokens)} ctx"
            }
        }
    }
}
