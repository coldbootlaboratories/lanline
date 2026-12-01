package com.lanline.app

import com.lanline.app.domain.util.SpeechTextSanitizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeechTextSanitizerTest {

    @Test
    fun `strips markdown formatting and replaces code blocks cleanly`() {
        val md = """
            # Quick Guide

            Run this command to start **LM Studio**:

            ```bash
            python3 -m http.server 8000
            ```

            - Check [the docs](https://example.com/docs) for `port` flags.
            - Visit https://localhost:1234 for status.
        """.trimIndent()

        val spoken = SpeechTextSanitizer.sanitizeForSpeech(md)

        assertFalse("Must remove heading hashes", spoken.contains("#"))
        assertFalse("Must remove bold asterisks", spoken.contains("**"))
        assertFalse("Must remove backticks", spoken.contains("`"))
        assertFalse("Must remove raw bash snippet", spoken.contains("http.server"))
        assertTrue("Must mention code snippet", spoken.contains("Code snippet."))
        assertTrue("Must preserve link label", spoken.contains("the docs"))
        assertFalse("Must not read raw markdown URL", spoken.contains("https://example.com"))
    }

    @Test
    fun `returns empty string for blank input`() {
        assertEquals("", SpeechTextSanitizer.sanitizeForSpeech("   \n\t  "))
        assertTrue(SpeechTextSanitizer.splitIntoChunks("   ").isEmpty())
    }

    @Test
    fun `splits long replies cleanly at sentence boundaries without losing content`() {
        val sentence = "This is a clear sentence about self-hosted models. "
        val longText = sentence.repeat(12).trim()

        val chunks = SpeechTextSanitizer.splitIntoChunks(longText, maxChunkChars = 160)

        assertTrue("Expected multiple chunks", chunks.size >= 4)
        chunks.forEach { chunk ->
            assertTrue("Chunk exceeded max length: ${chunk.length}", chunk.length <= 160)
            assertTrue("Chunk should end cleanly at sentence end: $chunk", chunk.endsWith("."))
        }
        assertEquals(longText, chunks.joinToString(" "))
    }
}
