package com.lanline.app.data.network

import com.lanline.app.domain.model.AttachmentType
import com.lanline.app.domain.model.ChatAttachment
import com.lanline.app.domain.model.ChatMessage
import com.lanline.app.domain.model.MessageStatus

/**
 * Converts local conversation history into OpenAI-compatible [ApiChatMessage] payloads:
 * - Prepends a `system` message only when a non-blank system prompt is configured.
 * - Keeps text-only turns as plain string `"content"` for maximum LM Studio & Hermes compatibility.
 * - Uses OpenAI multimodal `"content"` arrays only for turns containing image attachments,
 *   capping inline base64 image payloads to the most recent [maxInlineImages] photos in a chat.
 * - Injects attached text/code/PDF contents cleanly into the user turn text.
 * - Never leaks assistant reasoning or tool activity logs back into prompt history.
 */
object OpenAiMessageBuilder {

    const val DEFAULT_MAX_INLINE_IMAGES = 4

    fun buildMessages(
        history: List<ChatMessage>,
        systemPrompt: String?,
        readFileText: (ChatAttachment) -> String?,
        readImageDataUrl: (ChatAttachment) -> String?,
        maxInlineImages: Int = DEFAULT_MAX_INLINE_IMAGES,
    ): List<ApiChatMessage> {
        val result = mutableListOf<ApiChatMessage>()

        val cleanSystem = systemPrompt?.trim().orEmpty()
        if (cleanSystem.isNotEmpty()) {
            result += ApiChatMessage.text(role = "system", text = cleanSystem)
        }

        val validHistory = history.filter { msg ->
            msg.status != MessageStatus.ERROR &&
                (msg.content.isNotBlank() || msg.attachments.isNotEmpty())
        }

        // Choose up to the most recent [maxInlineImages] image attachments across the thread.
        val includedImageIds = linkedSetOf<String>()
        if (maxInlineImages > 0) {
            outer@ for (msg in validHistory.asReversed()) {
                for (att in msg.attachments.asReversed()) {
                    if (att.type == AttachmentType.IMAGE) {
                        includedImageIds += att.id
                        if (includedImageIds.size >= maxInlineImages) {
                            break@outer
                        }
                    }
                }
            }
        }

        for (msg in validHistory) {
            val textParts = mutableListOf<String>()
            val baseText = msg.content.trim()
            if (baseText.isNotEmpty()) {
                textParts += baseText
            }

            val inlineImages = mutableListOf<String>()
            for (att in msg.attachments) {
                when (att.type) {
                    AttachmentType.TEXT_FILE -> {
                        val extracted = readFileText(att)?.trim().orEmpty()
                        if (extracted.isNotEmpty()) {
                            val meta = att.subtitleLabel().takeIf { it.isNotEmpty() }?.let { " ($it)" }.orEmpty()
                            textParts += buildString {
                                append("--- Attached file: ")
                                append(att.displayName)
                                append(meta)
                                append(" ---\n")
                                append(extracted)
                                append("\n--- End of ")
                                append(att.displayName)
                                append(" ---")
                            }
                        } else {
                            textParts += "[Attached file unavailable: ${att.displayName}]"
                        }
                    }

                    AttachmentType.IMAGE -> {
                        val dataUrl = if (att.id in includedImageIds) {
                            readImageDataUrl(att)
                        } else {
                            null
                        }
                        if (!dataUrl.isNullOrBlank()) {
                            inlineImages += dataUrl
                        } else {
                            textParts += "[Earlier attached image: ${att.displayName}]"
                        }
                    }
                }
            }

            val combinedText = textParts.joinToString("\n\n")
            if (inlineImages.isNotEmpty()) {
                result += ApiChatMessage.multimodal(
                    role = msg.role.toApiRole(),
                    text = combinedText,
                    imageDataUrls = inlineImages,
                )
            } else if (combinedText.isNotBlank()) {
                result += ApiChatMessage.text(
                    role = msg.role.toApiRole(),
                    text = combinedText,
                )
            }
        }

        return result
    }
}
