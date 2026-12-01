package com.lanline.app

import com.lanline.app.ui.chat.InlineSpan
import com.lanline.app.ui.chat.MarkdownBlock
import com.lanline.app.ui.chat.MarkdownParser
import com.lanline.app.ui.chat.NumberedItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownParserTest {

    @Test
    fun `parses headings, paragraphs, bullet lists, and numbered lists`() {
        val md = """
            ## Quick Guide
            Intro paragraph here.

            - First bullet
            - Second bullet

            1. Step one
            2. Step two
        """.trimIndent()

        val blocks = MarkdownParser.parseBlocks(md)
        assertEquals(
            listOf(
                MarkdownBlock.Heading(level = 2, text = "Quick Guide"),
                MarkdownBlock.Paragraph("Intro paragraph here."),
                MarkdownBlock.BulletList(listOf("First bullet", "Second bullet")),
                MarkdownBlock.NumberedList(
                    listOf(
                        NumberedItem("1", "Step one"),
                        NumberedItem("2", "Step two"),
                    ),
                ),
            ),
            blocks,
        )
    }

    @Test
    fun `parses closed fenced code blocks with language tag`() {
        val md = """
            Run this command:

            ```kotlin
            val greeting = "Hello"
            println(greeting)
            ```
        """.trimIndent()

        val blocks = MarkdownParser.parseBlocks(md)
        assertEquals(2, blocks.size)
        val codeBlock = blocks[1] as MarkdownBlock.CodeBlock
        assertEquals("kotlin", codeBlock.language)
        assertEquals("val greeting = \"Hello\"\nprintln(greeting)", codeBlock.code)
        assertTrue(codeBlock.isClosed)
    }

    @Test
    fun `safely parses unclosed in-progress fenced code blocks while streaming`() {
        val streamingMd = """
            Here is your script:

            ```python
            import os
            print(os.getcwd())
        """.trimIndent()

        val blocks = MarkdownParser.parseBlocks(streamingMd)
        assertEquals(2, blocks.size)
        val codeBlock = blocks[1] as MarkdownBlock.CodeBlock
        assertEquals("python", codeBlock.language)
        assertEquals("import os\nprint(os.getcwd())", codeBlock.code)
        assertFalse(codeBlock.isClosed)
    }

    @Test
    fun `parses inline bold, italic, code, and links while preserving snake_case`() {
        val spans = MarkdownParser.parseInline(
            "Use **bold**, *italic*, `my_code`, snake_case_var, and [Docs](https://example.com).",
        )
        assertEquals(
            listOf(
                InlineSpan.Plain("Use "),
                InlineSpan.Bold("bold"),
                InlineSpan.Plain(", "),
                InlineSpan.Italic("italic"),
                InlineSpan.Plain(", "),
                InlineSpan.Code("my_code"),
                InlineSpan.Plain(", snake_case_var, and "),
                InlineSpan.Link("Docs", "https://example.com"),
                InlineSpan.Plain("."),
            ),
            spans,
        )
    }

    @Test
    fun `handles unclosed inline formatting markers gracefully while streaming`() {
        val spans = MarkdownParser.parseInline("Still streaming **bold text without closing")
        assertEquals(
            listOf(InlineSpan.Plain("Still streaming **bold text without closing")),
            spans,
        )
    }

    @Test
    fun `parses blockquotes and horizontal rules`() {
        val md = """
            > Local only.
            > Zero telemetry.

            ---
        """.trimIndent()

        val blocks = MarkdownParser.parseBlocks(md)
        assertEquals(
            listOf(
                MarkdownBlock.Blockquote("Local only.\nZero telemetry."),
                MarkdownBlock.HorizontalRule,
            ),
            blocks,
        )
    }
}
