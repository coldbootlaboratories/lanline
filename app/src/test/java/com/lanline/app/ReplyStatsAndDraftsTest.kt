package com.lanline.app

import com.lanline.app.domain.model.AttachmentType
import com.lanline.app.domain.model.ChatAttachment
import com.lanline.app.domain.model.ChatMessage
import com.lanline.app.domain.model.MessageRole
import com.lanline.app.domain.model.MessageStatus
import com.lanline.app.domain.util.ChatDraftStore
import com.lanline.app.domain.util.ReplyStatsFormatter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReplyStatsAndDraftsTest {

    @Test
    fun `formats exact server reply stats with tokens per second and duration`() {
        val msg = ChatMessage(
            id = "m1",
            sessionId = "s1",
            role = MessageRole.ASSISTANT,
            content = "Hello world",
            completionTokens = 284,
            generationDurationMs = 6_900L,
            status = MessageStatus.COMPLETE,
        )

        val formatted = ReplyStatsFormatter.formatReplyStats(msg)
        assertEquals("41.2 tok/s \u00B7 284 tok \u00B7 6.9s", formatted)
    }

    @Test
    fun `falls back cleanly to estimated token count when server omits usage`() {
        val msg = ChatMessage(
            id = "m2",
            sessionId = "s1",
            role = MessageRole.ASSISTANT,
            content = "a".repeat(400), // ~100 estimated tokens
            generationDurationMs = 2_000L,
            status = MessageStatus.COMPLETE,
        )

        val formatted = ReplyStatsFormatter.formatReplyStats(msg)
        assertEquals("~50.0 tok/s \u00B7 ~100 tok \u00B7 2.0s", formatted)
    }

    @Test
    fun `omits reply stats for streaming, error, user, and legacy messages without timing or usage`() {
        val legacy = ChatMessage(
            id = "legacy",
            sessionId = "s1",
            role = MessageRole.ASSISTANT,
            content = "Old reply",
            status = MessageStatus.COMPLETE,
        )
        val streaming = legacy.copy(status = MessageStatus.STREAMING, generationDurationMs = 1_500L)
        val errored = legacy.copy(status = MessageStatus.ERROR, generationDurationMs = 1_500L)
        val user = legacy.copy(role = MessageRole.USER, generationDurationMs = 1_500L)

        assertNull(ReplyStatsFormatter.formatReplyStats(legacy))
        assertNull(ReplyStatsFormatter.formatReplyStats(streaming))
        assertNull(ReplyStatsFormatter.formatReplyStats(errored))
        assertNull(ReplyStatsFormatter.formatReplyStats(user))
    }

    @Test
    fun `estimates conversation context using exact server totals when up to date and flags large chats`() {
        val exactMessages = listOf(
            ChatMessage(id = "u1", sessionId = "s1", role = MessageRole.USER, content = "Explain Raft"),
            ChatMessage(
                id = "a1",
                sessionId = "s1",
                role = MessageRole.ASSISTANT,
                content = "Raft is a consensus protocol...",
                promptTokens = 1_800,
                completionTokens = 450,
                status = MessageStatus.COMPLETE,
            ),
        )
        val exactSummary = ReplyStatsFormatter.estimateConversationContext(
            messages = exactMessages,
            systemPrompt = "Be concise.",
        )
        assertTrue(exactSummary.isExactServerCount)
        assertEquals(2_250, exactSummary.estimatedTokens)
        assertEquals("2,250 tokens", ReplyStatsFormatter.formatContextSummaryLabel(exactSummary))
        assertFalse(exactSummary.isLargeContext)

        // Adding a large extracted PDF pushes the estimate over the large-context threshold.
        val largePdf = ChatAttachment(
            id = "att1",
            type = AttachmentType.TEXT_FILE,
            displayName = "spec.pdf",
            mimeType = "application/pdf",
            localPath = "/tmp/spec.txt",
            byteSize = 120_000L,
            charCount = 100_000, // ~25,000 tokens
        )
        val largeSummary = ReplyStatsFormatter.estimateConversationContext(
            messages = exactMessages,
            systemPrompt = "Be concise.",
            pendingAttachments = listOf(largePdf),
        )
        assertFalse(largeSummary.isExactServerCount)
        assertTrue(largeSummary.isLargeContext)
        assertEquals(1, largeSummary.attachmentCount)
    }

    @Test
    fun `chat draft store isolates unsent drafts per session and new chat`() {
        val store = ChatDraftStore()
        assertEquals("", store.get(null))
        assertEquals("", store.get("s1"))

        store.set(null, "New chat idea")
        store.set("s1", "Follow-up for chat 1")
        store.set("s2", "Half typed in chat 2")

        assertEquals("New chat idea", store.get(null))
        assertEquals("Follow-up for chat 1", store.get("s1"))
        assertEquals("Half typed in chat 2", store.get("s2"))

        // Clearing one chat leaves others intact.
        store.clear("s1")
        assertEquals("", store.get("s1"))
        assertEquals("Half typed in chat 2", store.get("s2"))
        assertEquals("New chat idea", store.get(null))

        // Removing a deleted session removes only its draft.
        store.removeSession("s2")
        assertEquals("", store.get("s2"))
        assertEquals(1, store.size())
    }
}
