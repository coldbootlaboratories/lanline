package com.lanline.app

import com.lanline.app.domain.model.AttachmentType
import com.lanline.app.domain.model.ChatAttachment
import com.lanline.app.domain.model.ChatMessage
import com.lanline.app.domain.model.ChatSession
import com.lanline.app.domain.model.MessageRole
import com.lanline.app.domain.model.MessageStatus
import com.lanline.app.domain.util.ChatMarkdownExporter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneOffset

class ChatMarkdownExporterTest {

    private val fixedTimeMs = Instant.parse("2026-11-30T14:05:00Z").toEpochMilli()

    private val sampleSession = ChatSession(
        id = "s1",
        title = "Home NAS Backup Script!",
        nodeId = "n1",
        nodeNameSnapshot = "5090 Desktop",
        modelName = "deepseek-r1-32b",
        systemPromptOverride = "Be concise and clear.",
        createdAt = fixedTimeMs,
        updatedAt = fixedTimeMs,
    )

    private val sampleMessages = listOf(
        ChatMessage(
            id = "m1",
            sessionId = "s1",
            role = MessageRole.USER,
            content = "Review this backup plan.",
            attachments = listOf(
                ChatAttachment(
                    id = "a1",
                    type = AttachmentType.TEXT_FILE,
                    displayName = "plan.pdf",
                    mimeType = "application/pdf",
                    localPath = "/data/attachments/a1.txt",
                    pageCount = 4,
                ),
            ),
            status = MessageStatus.COMPLETE,
            createdAt = fixedTimeMs,
            orderIndex = 0,
        ),
        ChatMessage(
            id = "m2",
            sessionId = "s1",
            role = MessageRole.ASSISTANT,
            content = "Looks solid! Add an integrity check.",
            reasoningContent = "Checking rsync flags and retention policy.",
            activityLog = listOf("Read plan.pdf"),
            thinkingDurationMs = 2400L,
            status = MessageStatus.COMPLETE,
            createdAt = fixedTimeMs + 3000L,
            orderIndex = 1,
        ),
    )

    @Test
    fun suggestFilename_sanitizesTitleAndAppendsDate() {
        val name = ChatMarkdownExporter.suggestFilename(
            title = "Home NAS Backup Script! (v2)",
            exportedAtMillis = fixedTimeMs,
            zoneId = ZoneOffset.UTC,
        )
        assertEquals("lanline-home-nas-backup-script-v2-2026-11-30.md", name)
    }

    @Test
    fun suggestFilename_fallsBackWhenTitleHasNoAsciiChars() {
        val name = ChatMarkdownExporter.suggestFilename(
            title = "!!!",
            exportedAtMillis = fixedTimeMs,
            zoneId = ZoneOffset.UTC,
        )
        assertEquals("lanline-chat-2026-11-30.md", name)
    }

    @Test
    fun formatSession_includesThinkingDetailsWhenEnabled() {
        val md = ChatMarkdownExporter.formatSession(
            session = sampleSession,
            messages = sampleMessages,
            includeThinking = true,
            exportedAtMillis = fixedTimeMs,
            zoneId = ZoneOffset.UTC,
        )
        assertTrue(md.startsWith("# Home NAS Backup Script!"))
        assertTrue(md.contains("> **Server:** 5090 Desktop"))
        assertTrue(md.contains("> **Model:** `deepseek-r1-32b`"))
        assertTrue(md.contains("### Custom Instructions"))
        assertTrue(md.contains("*Attachments: plan.pdf (PDF \u00B7 4p)*"))
        assertTrue(md.contains("<details>"))
        assertTrue(md.contains("Thinking &amp; Tool Activity (2.4s)"))
        assertTrue(md.contains("- Read plan.pdf"))
        assertTrue(md.contains("Checking rsync flags and retention policy."))
        assertTrue(md.contains("Looks solid! Add an integrity check."))
    }

    @Test
    fun formatSession_omitsThinkingDetailsWhenDisabled() {
        val md = ChatMarkdownExporter.formatSession(
            session = sampleSession,
            messages = sampleMessages,
            includeThinking = false,
            exportedAtMillis = fixedTimeMs,
            zoneId = ZoneOffset.UTC,
        )
        assertFalse(md.contains("<details>"))
        assertFalse(md.contains("Checking rsync flags"))
        assertTrue(md.contains("Looks solid! Add an integrity check."))
    }
}
