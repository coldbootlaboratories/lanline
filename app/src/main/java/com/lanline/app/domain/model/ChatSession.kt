package com.lanline.app.domain.model

data class ChatSession(
    val id: String,
    val title: String,
    val nodeId: String?,
    val nodeNameSnapshot: String,
    val modelName: String,
    val systemPromptOverride: String? = null,
    val temperatureOverride: Double? = null,
    val maxTokensOverride: Int? = null,
    val folderId: String? = null,
    val isPinned: Boolean = false,
    val pinnedAt: Long? = null,
    val createdAt: Long,
    val updatedAt: Long,
) {
    val tuningOverrides: GenerationSettings
        get() = GenerationSettings(
            systemPrompt = systemPromptOverride,
            temperature = temperatureOverride,
            maxTokens = maxTokensOverride,
        )
}
