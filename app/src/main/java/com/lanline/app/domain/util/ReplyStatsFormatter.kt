package com.lanline.app.domain.util

import com.lanline.app.domain.model.AttachmentType
import com.lanline.app.domain.model.ChatAttachment
import com.lanline.app.domain.model.ChatMessage
import com.lanline.app.domain.model.MessageRole
import com.lanline.app.domain.model.MessageStatus
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt

data class ConversationContextSummary(
    val estimatedTokens: Int = 0,
    val isExactServerCount: Boolean = false,
    val messageCount: Int = 0,
    val attachmentCount: Int = 0,
    val contextWindowTokens: Int? = null,
    val isLoadedContextWindow: Boolean = false,
    val isLargeContext: Boolean = false,
) {
    val isEmpty: Boolean get() = estimatedTokens <= 0 && messageCount == 0 && attachmentCount == 0

    val fillRatio: Float?
        get() = contextWindowTokens?.takeIf { it > 0 }?.let { limit ->
            (estimatedTokens.toFloat() / limit.toFloat()).coerceIn(0f, 1f)
        }

    val percentFull: Int?
        get() = contextWindowTokens?.takeIf { it > 0 }?.let { limit ->
            ((estimatedTokens * 100.0) / limit.toDouble()).roundToInt().coerceAtLeast(0)
        }
}

/**
 * Pure-Kotlin formatter and estimator for reply generation speed, token counts, and conversation
 * context size across OpenAI-compatible servers (LM Studio, Hermes Agent, Ollama, llama.cpp, vLLM).
 */
object ReplyStatsFormatter {

    const val LARGE_CONTEXT_WARNING_TOKENS = 24_000
    const val LARGE_CONTEXT_WARNING_RATIO = 0.80
    private const val CHARS_PER_TOKEN_ESTIMATE = 4
    private const val IMAGE_ATTACHMENT_TOKEN_ESTIMATE = 256
    private const val MESSAGE_OVERHEAD_TOKENS = 4

    const val CONTINUE_PROMPT_TEXT = "Please continue directly from where you left off."

    /**
     * Formats a compact post-reply stats caption such as `41.2 tok/s · 284 tok · 6.9s`
     * (or `~41.2 tok/s · ~284 tok · 6.9s` when the server did not report exact `usage`).
     * Returns `null` for streaming/error messages or legacy messages without timing or token data.
     */
    fun formatReplyStats(message: ChatMessage): String? {
        if (message.role != MessageRole.ASSISTANT) return null
        if (message.status != MessageStatus.COMPLETE && message.status != MessageStatus.STOPPED) {
            return null
        }

        val durationMs = message.generationDurationMs?.takeIf { it > 0L }
        val exactTokens = message.completionTokens?.takeIf { it > 0 }

        // Avoid cluttering older chats saved before timing/usage tracking existed.
        if (exactTokens == null && durationMs == null) return null

        val outputChars = message.content.length + (message.reasoningContent?.length ?: 0)
        val isExact = exactTokens != null
        val tokens = exactTokens ?: estimateTextTokens(outputChars).takeIf { outputChars > 0 }

        val parts = mutableListOf<String>()
        if (tokens != null && durationMs != null && durationMs >= 200L) {
            val tps = tokens / (durationMs / 1000.0)
            if (tps.isFinite() && tps > 0.0) {
                val prefix = if (isExact) "" else "~"
                val speedText = if (tps >= 100.0) {
                    String.format(Locale.US, "%s%.0f tok/s", prefix, tps)
                } else {
                    String.format(Locale.US, "%s%.1f tok/s", prefix, tps)
                }
                parts.add(speedText)
            }
        }
        if (tokens != null) {
            val prefix = if (isExact) "" else "~"
            parts.add("$prefix${formatTokenCount(tokens)} tok")
        }
        if (durationMs != null) {
            parts.add(formatDuration(durationMs))
        }

        return parts.takeIf { it.isNotEmpty() }?.joinToString(" \u00B7 ")
    }

    /**
     * Estimates how full the conversation context is, preferring exact server-reported `promptTokens`
     * when available and up to date, and otherwise estimating from text + extracted attachment length.
     */
    fun estimateConversationContext(
        messages: List<ChatMessage>,
        systemPrompt: String?,
        pendingAttachments: List<ChatAttachment> = emptyList(),
        contextWindowTokens: Int? = null,
        isLoadedContextWindow: Boolean = false,
    ): ConversationContextSummary {
        val safeContextWindow = contextWindowTokens?.takeIf { it > 0 }
        val activeMessages = messages.filter { msg ->
            msg.status != MessageStatus.ERROR &&
                (msg.content.isNotBlank() || msg.attachments.isNotEmpty())
        }
        val attachmentCount = activeMessages.sumOf { it.attachments.size } + pendingAttachments.size

        // If the very last message is an assistant reply with exact server prompt/completion counts
        // and there are no pending attachments added after it, report the exact total!
        val lastMessage = activeMessages.lastOrNull()
        val exactPrompt = lastMessage?.takeIf {
            it.role == MessageRole.ASSISTANT && pendingAttachments.isEmpty()
        }?.promptTokens?.takeIf { it > 0 }

        if (exactPrompt != null) {
            val assistantOut = lastMessage.completionTokens?.takeIf { it >= 0 }
                ?: estimateTextTokens(lastMessage.content.length)
            val total = exactPrompt + assistantOut
            return ConversationContextSummary(
                estimatedTokens = total,
                isExactServerCount = lastMessage.completionTokens != null,
                messageCount = activeMessages.size,
                attachmentCount = attachmentCount,
                contextWindowTokens = safeContextWindow,
                isLoadedContextWindow = isLoadedContextWindow && safeContextWindow != null,
                isLargeContext = isContextLarge(total, safeContextWindow),
            )
        }

        var estimated = 0
        if (!systemPrompt.isNullOrBlank()) {
            estimated += MESSAGE_OVERHEAD_TOKENS + estimateTextTokens(systemPrompt.length)
        }

        activeMessages.forEach { msg ->
            estimated += MESSAGE_OVERHEAD_TOKENS + estimateTextTokens(msg.content.length)
            estimated += estimateAttachmentsTokens(msg.attachments)
        }
        estimated += estimateAttachmentsTokens(pendingAttachments)

        return ConversationContextSummary(
            estimatedTokens = estimated,
            isExactServerCount = false,
            messageCount = activeMessages.size,
            attachmentCount = attachmentCount,
            contextWindowTokens = safeContextWindow,
            isLoadedContextWindow = isLoadedContextWindow && safeContextWindow != null,
            isLargeContext = isContextLarge(estimated, safeContextWindow),
        )
    }

    private fun isContextLarge(tokens: Int, contextWindowTokens: Int?): Boolean {
        if (tokens <= 0) return false
        return if (contextWindowTokens != null && contextWindowTokens > 0) {
            tokens.toDouble() / contextWindowTokens.toDouble() >= LARGE_CONTEXT_WARNING_RATIO
        } else {
            tokens >= LARGE_CONTEXT_WARNING_TOKENS
        }
    }

    fun formatContextSummaryLabel(summary: ConversationContextSummary): String {
        val prefix = if (summary.isExactServerCount) "" else "~"
        val limit = summary.contextWindowTokens?.takeIf { it > 0 }
        return if (limit != null) {
            val pct = summary.percentFull ?: 0
            "$prefix${formatTokenCount(summary.estimatedTokens)} / ${formatTokenCount(limit)} ($pct%)"
        } else {
            "$prefix${formatTokenCount(summary.estimatedTokens)} tokens"
        }
    }

    fun formatTokenCount(tokens: Int): String =
        NumberFormat.getIntegerInstance(Locale.US).format(tokens.coerceAtLeast(0))

    fun formatDuration(durationMs: Long): String {
        val safeMs = durationMs.coerceAtLeast(0L)
        if (safeMs < 1_000L) {
            return String.format(Locale.US, "%.1fs", safeMs / 1000.0)
        }
        val totalSeconds = safeMs / 1000.0
        if (totalSeconds < 60.0) {
            return String.format(Locale.US, "%.1fs", totalSeconds)
        }
        val roundedSeconds = totalSeconds.roundToInt()
        val minutes = roundedSeconds / 60
        val seconds = roundedSeconds % 60
        return if (seconds == 0) "${minutes}m" else "${minutes}m ${seconds}s"
    }

    private fun estimateTextTokens(charLength: Int): Int {
        if (charLength <= 0) return 0
        return max(1, (charLength + CHARS_PER_TOKEN_ESTIMATE - 1) / CHARS_PER_TOKEN_ESTIMATE)
    }

    private fun estimateAttachmentsTokens(attachments: List<ChatAttachment>): Int =
        attachments.sumOf { att ->
            when (att.type) {
                AttachmentType.IMAGE -> IMAGE_ATTACHMENT_TOKEN_ESTIMATE
                AttachmentType.TEXT_FILE -> estimateTextTokens(att.charCount.coerceAtLeast(0))
            }
        }
}
