package com.lanline.app

import com.lanline.app.service.ReplyNotificationFormatter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReplyNotificationFormatterTest {

    @Test
    fun formatOngoingBody_prefersExplicitWorkingLabel() {
        assertEquals(
            "Mac Mini Hermes \u00B7 Running web search\u2026",
            ReplyNotificationFormatter.formatOngoingBody(
                workingLabel = "Running web search\u2026",
                nodeName = "Mac Mini Hermes",
                contentChars = 0,
            ),
        )
        assertEquals(
            "5090 Desktop \u00B7 Writing reply\u2026",
            ReplyNotificationFormatter.formatOngoingBody(
                workingLabel = null,
                nodeName = "5090 Desktop",
                contentChars = 120,
            ),
        )
        assertEquals(
            "5090 Desktop \u00B7 Generating reply\u2026",
            ReplyNotificationFormatter.formatOngoingBody(
                workingLabel = null,
                nodeName = "5090 Desktop",
                contentChars = 0,
            ),
        )
    }

    @Test
    fun formatCompletedTitle_reflectsSuccessAndError() {
        assertEquals(
            "Reply ready \u00B7 NAS Backup Plan",
            ReplyNotificationFormatter.formatCompletedTitle("NAS Backup Plan", isError = false),
        )
        assertEquals(
            "Reply failed \u00B7 NAS Backup Plan",
            ReplyNotificationFormatter.formatCompletedTitle("NAS Backup Plan", isError = true),
        )
    }

    @Test
    fun formatCompletedPreview_stripsMarkdownCleanlyAndClipsLongReplies() {
        val md = """
            ## Summary
            - **Step 1:** Check [Tailscale Docs](https://tailscale.com)
            - Run `rsync -av`
            ```bash
            echo "done"
            ```
        """.trimIndent()
        val preview = ReplyNotificationFormatter.formatCompletedPreview(
            content = md,
            errorMessage = null,
            isError = false,
        )
        assertFalse(preview.contains("##"))
        assertFalse(preview.contains("**"))
        assertFalse(preview.contains("```"))
        assertTrue(preview.contains("Summary"))
        assertTrue(preview.contains("Tailscale Docs"))
        assertFalse(preview.contains("https://tailscale.com"))
    }

    @Test
    fun formatCompletedPreview_handlesErrorsAndEmptyReplies() {
        assertEquals(
            "Could not reach server over Tailscale.",
            ReplyNotificationFormatter.formatCompletedPreview(
                content = "",
                errorMessage = "Could not reach server over Tailscale.",
                isError = true,
            ),
        )
        assertEquals(
            "Tap to read your reply in LANline.",
            ReplyNotificationFormatter.formatCompletedPreview(
                content = "   ",
                errorMessage = null,
                isError = false,
            ),
        )
    }
}
