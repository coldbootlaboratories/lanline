package com.lanline.app.domain.util

import com.lanline.app.domain.model.AttachmentType
import com.lanline.app.domain.model.ChatAttachment
import com.lanline.app.domain.model.ChatMessage
import com.lanline.app.domain.model.ChatSession
import com.lanline.app.domain.model.MessageRole
import com.lanline.app.domain.model.MessageStatus
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Pure Kotlin formatter that converts a LANline conversation into clean, portable Markdown.
 */
object ChatMarkdownExporter {

    private val DATE_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.US)
    private val TIMESTAMP_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.US)

    fun hasThinkingOrActivity(messages: List<ChatMessage>): Boolean =
        messages.any { !it.reasoningContent.isNullOrBlank() || it.activityLog.isNotEmpty() }

    fun suggestFilename(
        title: String,
        exportedAtMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): String {
        val slug = title
            .lowercase(Locale.US)
            .replace(Regex("[^a-z0-9]+"), "-")
            .trim('-')
            .take(48)
            .trimEnd('-')
            .ifEmpty { "chat" }
        val dateStamp = DATE_FORMATTER.format(Instant.ofEpochMilli(exportedAtMillis).atZone(zoneId))
        return "lanline-$slug-$dateStamp.md"
    }

    fun formatSession(
        session: ChatSession,
        messages: List<ChatMessage>,
        includeThinking: Boolean = true,
        exportedAtMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): String {
        val sb = StringBuilder()
        val safeTitle = session.title.trim().ifEmpty { "LANline Chat" }
        val formattedTime = TIMESTAMP_FORMATTER.format(Instant.ofEpochMilli(exportedAtMillis).atZone(zoneId))

        sb.append("# ").append(safeTitle).append("\n\n")
        sb.append("> **Server:** ").append(session.nodeNameSnapshot.ifBlank { "Unknown" }).append("  \n")
        sb.append("> **Model:** `").append(session.modelName.ifBlank { "Unknown" }).append("`  \n")
        sb.append("> **Exported:** ").append(formattedTime).append("\n")

        val customPrompt = session.systemPromptOverride?.trim().orEmpty()
        if (customPrompt.isNotEmpty()) {
            sb.append("\n### Custom Instructions\n\n")
            customPrompt.lines().forEach { line ->
                sb.append("> ").append(line).append("\n")
            }
        }

        val ordered = messages.sortedWith(compareBy<ChatMessage> { it.orderIndex }.thenBy { it.createdAt })
        if (ordered.isEmpty()) {
            sb.append("\n---\n\n*No messages in this conversation.*\n")
            return sb.toString()
        }

        ordered.forEach { message ->
            sb.append("\n---\n\n")
            val roleHeading = when (message.role) {
                MessageRole.USER -> "## You"
                MessageRole.ASSISTANT -> "## Assistant"
                MessageRole.SYSTEM -> "## System"
            }
            sb.append(roleHeading).append("\n\n")

            if (message.attachments.isNotEmpty()) {
                val summary = message.attachments.joinToString(", ") { formatAttachmentLabel(it) }
                sb.append("*Attachments: ").append(summary).append("*\n\n")
            }

            if (includeThinking && message.role == MessageRole.ASSISTANT) {
                val reasoning = message.reasoningContent?.trim().orEmpty()
                val activity = message.activityLog.map { it.trim() }.filter { it.isNotEmpty() }
                if (reasoning.isNotEmpty() || activity.isNotEmpty()) {
                    val summaryLabel = buildThinkingSummaryLabel(
                        hasReasoning = reasoning.isNotEmpty(),
                        activityCount = activity.size,
                        durationMs = message.thinkingDurationMs,
                    )
                    sb.append("<details>\n")
                    sb.append("<summary>").append(summaryLabel).append("</summary>\n\n")
                    if (activity.isNotEmpty()) {
                        activity.forEach { step ->
                            sb.append("- ").append(step).append("\n")
                        }
                        if (reasoning.isNotEmpty()) {
                            sb.append("\n")
                        }
                    }
                    if (reasoning.isNotEmpty()) {
                        sb.append(reasoning).append("\n")
                    }
                    sb.append("\n</details>\n\n")
                }
            }

            val body = message.content.trim()
            when {
                body.isNotEmpty() -> {
                    sb.append(body).append("\n")
                    if (message.status == MessageStatus.STOPPED) {
                        sb.append("\n*Stopped early.*\n")
                    } else if (message.status == MessageStatus.ERROR && !message.errorMessage.isNullOrBlank()) {
                        sb.append("\n> *Error: ").append(message.errorMessage.trim()).append("*\n")
                    }
                }

                !message.errorMessage.isNullOrBlank() -> {
                    sb.append("> *Error: ").append(message.errorMessage.trim()).append("*\n")
                }

                message.status == MessageStatus.STOPPED -> {
                    sb.append("*Response stopped.*\n")
                }

                else -> {
                    sb.append("*(Empty message)*\n")
                }
            }
        }

        return sb.toString().trimEnd() + "\n"
    }

    private fun formatAttachmentLabel(attachment: ChatAttachment): String {
        val isPdf = attachment.mimeType.equals("application/pdf", ignoreCase = true) ||
            attachment.displayName.endsWith(".pdf", ignoreCase = true)
        val kind = when {
            attachment.type == AttachmentType.IMAGE -> "Photo"
            isPdf && attachment.pageCount != null -> "PDF \u00B7 ${attachment.pageCount}p"
            isPdf -> "PDF"
            else -> "Text"
        }
        return "${attachment.displayName} ($kind)"
    }

    private fun buildThinkingSummaryLabel(
        hasReasoning: Boolean,
        activityCount: Int,
        durationMs: Long?,
    ): String {
        val base = when {
            hasReasoning && activityCount > 0 -> "Thinking &amp; Tool Activity"
            activityCount > 0 -> "Tool Activity ($activityCount)"
            else -> "Thinking"
        }
        val seconds = durationMs?.takeIf { it >= 500L }?.let {
            String.format(Locale.US, "%.1fs", it / 1000.0)
        }
        return if (seconds != null) "$base ($seconds)" else base
    }
}
