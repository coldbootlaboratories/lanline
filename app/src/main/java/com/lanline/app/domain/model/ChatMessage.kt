package com.lanline.app.domain.model

enum class MessageRole {
    USER,
    ASSISTANT,
    SYSTEM,
    ;

    fun toApiRole(): String = when (this) {
        USER -> "user"
        ASSISTANT -> "assistant"
        SYSTEM -> "system"
    }
}

enum class MessageStatus {
    COMPLETE,
    STREAMING,
    STOPPED,
    ERROR,
}

data class ChatMessage(
    val id: String,
    val sessionId: String,
    val role: MessageRole,
    val content: String,
    val reasoningContent: String? = null,
    val activityLog: List<String> = emptyList(),
    val thinkingDurationMs: Long? = null,
    val finishReason: String? = null,
    val promptTokens: Int? = null,
    val completionTokens: Int? = null,
    val generationDurationMs: Long? = null,
    val attachments: List<ChatAttachment> = emptyList(),
    val status: MessageStatus = MessageStatus.COMPLETE,
    val errorMessage: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val orderIndex: Int = 0,
) {
    val hasThinkingOrActivity: Boolean
        get() = !reasoningContent.isNullOrBlank() || activityLog.isNotEmpty()

    val wasTruncatedByLength: Boolean
        get() = finishReason.equals("length", ignoreCase = true)
}
