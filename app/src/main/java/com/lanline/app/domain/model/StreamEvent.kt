package com.lanline.app.domain.model

sealed interface StreamEvent {
    data class Token(val text: String) : StreamEvent
    data class ReasoningToken(val text: String) : StreamEvent
    data class ToolActivity(
        val label: String,
        val summary: String,
    ) : StreamEvent
    data class WorkingStatus(val label: String = "Working\u2026") : StreamEvent
    data class Metadata(
        val finishReason: String? = null,
        val promptTokens: Int? = null,
        val completionTokens: Int? = null,
        val totalTokens: Int? = null,
        val tokensPerSecond: Double? = null,
    ) : StreamEvent
    data object Done : StreamEvent
    data class Error(
        val message: String,
        val isConnectivityError: Boolean = false,
        val shortReason: String? = null,
    ) : StreamEvent
}
