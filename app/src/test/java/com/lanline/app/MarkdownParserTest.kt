package com.lanline.app

import com.lanline.app.ui.chat.BulletItem
import com.lanline.app.ui.chat.InlineSpan
import com.lanline.app.ui.chat.MarkdownBlock
import com.lanline.app.ui.chat.MarkdownParser
import com.lanline.app.ui.chat.NumberedItem
import com.lanline.app.ui.chat.TableAlignment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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
                MarkdownBlock.BulletList(
                    listOf(
                        BulletItem("First bullet", indentLevel = 0),
                        BulletItem("Second bullet", indentLevel = 0),
                    ),
                ),
                MarkdownBlock.NumberedList(
                    listOf(
                        NumberedItem("1", "Step one", indentLevel = 0),
                        NumberedItem("2", "Step two", indentLevel = 0),
                    ),
                ),
            ),
            blocks,
        )
    }

    @Test
    fun `parses nested bullet and numbered list indentation levels`() {
        val md = """
            - Top item
              - Child item
                - Grandchild item
            - Back to top

            1. Outer step
              1. Inner step
        """.trimIndent()

        val blocks = MarkdownParser.parseBlocks(md)
        assertEquals(
            listOf(
                MarkdownBlock.BulletList(
                    listOf(
                        BulletItem("Top item", indentLevel = 0),
                        BulletItem("Child item", indentLevel = 1),
                        BulletItem("Grandchild item", indentLevel = 2),
                        BulletItem("Back to top", indentLevel = 0),
                    ),
                ),
                MarkdownBlock.NumberedList(
                    listOf(
                        NumberedItem("1", "Outer step", indentLevel = 0),
                        NumberedItem("1", "Inner step", indentLevel = 1),
                    ),
                ),
            ),
            blocks,
        )
    }

    @Test
    fun `parses GFM pipe tables with alignments, escaped pipes, and partial streaming rows`() {
        val md = """
            | Model | Speed | Notes |
            | :--- | :---: | ---: |
            | Qwen 2.5 | 45 tok/s | Fast \| crisp |
            | DeepSeek R1 | 28 tok/s
        """.trimIndent()

        val blocks = MarkdownParser.parseBlocks(md)
        assertEquals(1, blocks.size)
        val table = blocks.single() as MarkdownBlock.Table
        assertEquals(listOf("Model", "Speed", "Notes"), table.headers)
        assertEquals(
            listOf(TableAlignment.LEFT, TableAlignment.CENTER, TableAlignment.RIGHT),
            table.alignments,
        )
        assertEquals(
            listOf(
                listOf("Qwen 2.5", "45 tok/s", "Fast | crisp"),
                listOf("DeepSeek R1", "28 tok/s", ""),
            ),
            table.rows,
        )
    }

    @Test
    fun `sanitizes clickable URLs to allow only safe web and mailto schemes`() {
        assertEquals("https://example.com/docs", MarkdownParser.sanitizeClickableUrl("https://example.com/docs"))
        assertEquals("http://192.168.1.10:1234", MarkdownParser.sanitizeClickableUrl("  http://192.168.1.10:1234  "))
        assertEquals("mailto:d@coldbootlabs.dev", MarkdownParser.sanitizeClickableUrl("mailto:d@coldbootlabs.dev"))
        assertNull(MarkdownParser.sanitizeClickableUrl("javascript:alert(1)"))
        assertNull(MarkdownParser.sanitizeClickableUrl("file:///etc/passwd"))
        assertNull(MarkdownParser.sanitizeClickableUrl("intent://foo#Intent;end"))
        assertNull(MarkdownParser.sanitizeClickableUrl("   "))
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
