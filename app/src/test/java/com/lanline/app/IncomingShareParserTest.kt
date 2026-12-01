package com.lanline.app

import com.lanline.app.domain.util.IncomingShareParser
import org.junit.Assert.assertEquals
import org.junit.Test

class IncomingShareParserTest {

    @Test
    fun combineSubjectAndText_handlesSingleValues() {
        assertEquals("https://example.com", IncomingShareParser.combineSubjectAndText(null, "  https://example.com  "))
        assertEquals("Meeting Notes", IncomingShareParser.combineSubjectAndText("  Meeting Notes ", null))
        assertEquals("", IncomingShareParser.combineSubjectAndText("   ", "  "))
    }

    @Test
    fun combineSubjectAndText_joinsDistinctSubjectAndUrl() {
        val result = IncomingShareParser.combineSubjectAndText(
            subject = "Tailscale Docs",
            text = "https://tailscale.com/kb",
        )
        assertEquals("Tailscale Docs\nhttps://tailscale.com/kb", result)
    }

    @Test
    fun combineSubjectAndText_avoidsDuplicatingSubjectAlreadyInText() {
        val result = IncomingShareParser.combineSubjectAndText(
            subject = "Tailscale Docs",
            text = "Check out tailscale docs at https://tailscale.com/kb",
        )
        assertEquals("Check out tailscale docs at https://tailscale.com/kb", result)
    }

    @Test
    fun mergeWithDraft_preservesExistingTextCleanly() {
        assertEquals(
            "Summarize this",
            IncomingShareParser.mergeWithDraft("", "  Summarize this  "),
        )
        assertEquals(
            "Please summarize:\n\nhttps://example.com",
            IncomingShareParser.mergeWithDraft("Please summarize:   ", "https://example.com"),
        )
        assertEquals(
            "Keep my draft",
            IncomingShareParser.mergeWithDraft("Keep my draft", "   "),
        )
    }
}
