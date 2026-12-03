package com.lanline.app.ui.chat

/**
 * Pure-Kotlin, streaming-safe Markdown parser designed for real-time LLM chat output.
 * Handles headings, paragraphs, nested bullet/numbered lists, GFM tables, blockquotes,
 * horizontal rules, inline formatting (bold, italic, bold-italic, strikethrough, inline code,
 * links), and fenced code blocks — including unclosed code blocks still actively streaming in.
 */
sealed interface MarkdownBlock {
    data class Heading(val level: Int, val text: String) : MarkdownBlock
    data class Paragraph(val text: String) : MarkdownBlock
    data class BulletList(val items: List<BulletItem>) : MarkdownBlock
    data class NumberedList(val items: List<NumberedItem>) : MarkdownBlock
    data class Table(
        val headers: List<String>,
        val alignments: List<TableAlignment>,
        val rows: List<List<String>>,
    ) : MarkdownBlock

    data class Blockquote(val text: String) : MarkdownBlock
    data class CodeBlock(
        val language: String?,
        val code: String,
        val isClosed: Boolean,
    ) : MarkdownBlock

    data object HorizontalRule : MarkdownBlock
}

enum class TableAlignment {
    LEFT,
    CENTER,
    RIGHT,
}

data class BulletItem(
    val text: String,
    val indentLevel: Int = 0,
)

data class NumberedItem(
    val number: String,
    val text: String,
    val indentLevel: Int = 0,
)

sealed interface InlineSpan {
    data class Plain(val text: String) : InlineSpan
    data class Bold(val text: String) : InlineSpan
    data class Italic(val text: String) : InlineSpan
    data class BoldItalic(val text: String) : InlineSpan
    data class Strikethrough(val text: String) : InlineSpan
    data class Code(val text: String) : InlineSpan
    data class Link(val label: String, val url: String) : InlineSpan
}

object MarkdownParser {

    private val fenceOpenRegex = Regex("^ {0,3}(`{3,}|~{3,})\\s*([^`~\\s]*)?.*$")
    private val headingRegex = Regex("^ {0,3}(#{1,6})\\s+(.+)$")
    private val hrRegex = Regex("^ {0,3}([-*_])(\\s*\\1){2,}\\s*$")
    private val bulletRegex = Regex("^([ \\t]*)[-*•]\\s+(.+)$")
    private val numberedRegex = Regex("^([ \\t]*)(\\d+)[.)]\\s+(.+)$")
    private val blockquoteRegex = Regex("^ {0,3}>\\s?(.*)$")
    private val tableDelimiterCellRegex = Regex("^:?-{1,}:?$")

    fun parseBlocks(markdown: String): List<MarkdownBlock> {
        if (markdown.isEmpty()) return emptyList()
        val lines = markdown.replace("\r\n", "\n").replace("\r", "\n").split("\n")
        val blocks = mutableListOf<MarkdownBlock>()
        var i = 0

        while (i < lines.size) {
            val line = lines[i]

            if (line.isBlank()) {
                i++
                continue
            }

            // 1. Fenced code block (closed or still streaming/unclosed)
            val fenceMatch = fenceOpenRegex.matchEntire(line)
            if (fenceMatch != null) {
                val fence = fenceMatch.groupValues[1]
                val fenceChar = fence[0]
                val fenceLen = fence.length
                val language = fenceMatch.groupValues[2].trim().ifEmpty { null }
                val codeLines = mutableListOf<String>()
                var isClosed = false
                i++
                while (i < lines.size) {
                    val candidate = lines[i]
                    if (isClosingFence(candidate, fenceChar, fenceLen)) {
                        isClosed = true
                        i++
                        break
                    }
                    codeLines.add(candidate)
                    i++
                }
                blocks.add(
                    MarkdownBlock.CodeBlock(
                        language = language,
                        code = codeLines.joinToString("\n"),
                        isClosed = isClosed,
                    ),
                )
                continue
            }

            // 2. Heading
            val headingMatch = headingRegex.matchEntire(line)
            if (headingMatch != null) {
                blocks.add(
                    MarkdownBlock.Heading(
                        level = headingMatch.groupValues[1].length,
                        text = headingMatch.groupValues[2].trim().trimEnd('#').trim(),
                    ),
                )
                i++
                continue
            }

            // 3. Horizontal rule
            if (hrRegex.matches(line)) {
                blocks.add(MarkdownBlock.HorizontalRule)
                i++
                continue
            }

            // 4. GFM Pipe Table (header row + delimiter row + optional body rows)
            val tableStart = tryParseTableHeader(lines, i)
            if (tableStart != null) {
                val (headers, alignments) = tableStart
                val rows = mutableListOf<List<String>>()
                i += 2
                while (i < lines.size) {
                    val rowLine = lines[i]
                    if (rowLine.isBlank() || !rowLine.contains('|')) break
                    if (fenceOpenRegex.matches(rowLine) || headingRegex.matches(rowLine) || hrRegex.matches(rowLine)) {
                        break
                    }
                    val parsedCells = splitTableRow(rowLine)
                    if (parsedCells.isEmpty()) break
                    rows.add(normalizeTableRow(parsedCells, headers.size))
                    i++
                }
                blocks.add(
                    MarkdownBlock.Table(
                        headers = headers,
                        alignments = alignments,
                        rows = rows,
                    ),
                )
                continue
            }

            // 5. Blockquote
            if (blockquoteRegex.matches(line)) {
                val quoteLines = mutableListOf<String>()
                while (i < lines.size) {
                    val qMatch = blockquoteRegex.matchEntire(lines[i]) ?: break
                    quoteLines.add(qMatch.groupValues[1])
                    i++
                }
                blocks.add(MarkdownBlock.Blockquote(quoteLines.joinToString("\n").trim()))
                continue
            }

            // 6. Bullet list (supports nested indentation levels)
            if (bulletRegex.matches(line)) {
                val items = mutableListOf<BulletItem>()
                while (i < lines.size) {
                    if (hrRegex.matches(lines[i])) break
                    val bMatch = bulletRegex.matchEntire(lines[i]) ?: break
                    items.add(
                        BulletItem(
                            text = bMatch.groupValues[2].trim(),
                            indentLevel = computeIndentLevel(bMatch.groupValues[1]),
                        ),
                    )
                    i++
                }
                blocks.add(MarkdownBlock.BulletList(items))
                continue
            }

            // 7. Numbered list (supports nested indentation levels)
            if (numberedRegex.matches(line)) {
                val items = mutableListOf<NumberedItem>()
                while (i < lines.size) {
                    val nMatch = numberedRegex.matchEntire(lines[i]) ?: break
                    items.add(
                        NumberedItem(
                            number = nMatch.groupValues[2],
                            text = nMatch.groupValues[3].trim(),
                            indentLevel = computeIndentLevel(nMatch.groupValues[1]),
                        ),
                    )
                    i++
                }
                blocks.add(MarkdownBlock.NumberedList(items))
                continue
            }

            // 8. Paragraph (stops before blank lines or any new block construct)
            val paragraphLines = mutableListOf<String>()
            while (i < lines.size) {
                val current = lines[i]
                if (current.isBlank()) break
                if (paragraphLines.isNotEmpty() && (isBlockStart(current) || tryParseTableHeader(lines, i) != null)) {
                    break
                }
                paragraphLines.add(current)
                i++
            }
            blocks.add(MarkdownBlock.Paragraph(paragraphLines.joinToString("\n")))
        }

        return blocks
    }

    fun parseInline(text: String): List<InlineSpan> {
        if (text.isEmpty()) return emptyList()

        val spans = mutableListOf<InlineSpan>()
        val plain = StringBuilder()
        var i = 0

        fun flushPlain() {
            if (plain.isNotEmpty()) {
                spans.add(InlineSpan.Plain(plain.toString()))
                plain.clear()
            }
        }

        while (i < text.length) {
            val ch = text[i]

            // Escaped character
            if (ch == '\\' && i + 1 < text.length && text[i + 1] in "\\`*_{}[]()#+-.!~") {
                plain.append(text[i + 1])
                i += 2
                continue
            }

            // Inline code: `code`
            if (ch == '`') {
                val close = text.indexOf('`', startIndex = i + 1)
                if (close > i + 1) {
                    flushPlain()
                    spans.add(InlineSpan.Code(text.substring(i + 1, close)))
                    i = close + 1
                    continue
                }
            }

            // Bold-italic: ***text***
            if (text.startsWith("***", i)) {
                val close = text.indexOf("***", startIndex = i + 3)
                if (close > i + 3) {
                    flushPlain()
                    spans.add(InlineSpan.BoldItalic(text.substring(i + 3, close)))
                    i = close + 3
                    continue
                }
            }

            // Bold: **text** or __text__
            if (text.startsWith("**", i)) {
                val close = text.indexOf("**", startIndex = i + 2)
                if (close > i + 2) {
                    flushPlain()
                    spans.add(InlineSpan.Bold(text.substring(i + 2, close)))
                    i = close + 2
                    continue
                }
            }
            if (text.startsWith("__", i) && isWordBoundaryBefore(text, i)) {
                val close = findClosingMarker(text, "__", i + 2, requireWordBoundaryAfter = true)
                if (close > i + 2) {
                    flushPlain()
                    spans.add(InlineSpan.Bold(text.substring(i + 2, close)))
                    i = close + 2
                    continue
                }
            }

            // Strikethrough: ~~text~~
            if (text.startsWith("~~", i)) {
                val close = text.indexOf("~~", startIndex = i + 2)
                if (close > i + 2) {
                    flushPlain()
                    spans.add(InlineSpan.Strikethrough(text.substring(i + 2, close)))
                    i = close + 2
                    continue
                }
            }

            // Italic: *text*
            if (ch == '*' && !text.startsWith("**", i) && i + 1 < text.length && !text[i + 1].isWhitespace()) {
                val close = findSingleItalicClose(text, '*', i + 1)
                if (close > i + 1) {
                    flushPlain()
                    spans.add(InlineSpan.Italic(text.substring(i + 1, close)))
                    i = close + 1
                    continue
                }
            }

            // Italic: _text_ (respecting word boundaries so snake_case_identifiers stay intact)
            if (ch == '_' && !text.startsWith("__", i) && isWordBoundaryBefore(text, i) &&
                i + 1 < text.length && !text[i + 1].isWhitespace()
            ) {
                val close = findSingleUnderscoreItalicClose(text, i + 1)
                if (close > i + 1) {
                    flushPlain()
                    spans.add(InlineSpan.Italic(text.substring(i + 1, close)))
                    i = close + 1
                    continue
                }
            }

            // Markdown link: [label](url)
            if (ch == '[') {
                val closeBracket = text.indexOf(']', startIndex = i + 1)
                if (closeBracket > i + 1 && closeBracket + 1 < text.length && text[closeBracket + 1] == '(') {
                    val closeParen = text.indexOf(')', startIndex = closeBracket + 2)
                    if (closeParen > closeBracket + 2) {
                        val label = text.substring(i + 1, closeBracket)
                        val url = text.substring(closeBracket + 2, closeParen)
                        if (url.none { it.isWhitespace() }) {
                            flushPlain()
                            spans.add(InlineSpan.Link(label = label, url = url))
                            i = closeParen + 1
                            continue
                        }
                    }
                }
            }

            plain.append(ch)
            i++
        }

        flushPlain()
        return spans
    }

    fun sanitizeClickableUrl(rawUrl: String): String? {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return null
        val lower = trimmed.lowercase()
        return if (lower.startsWith("https://") || lower.startsWith("http://") || lower.startsWith("mailto:")) {
            trimmed
        } else {
            null
        }
    }

    private fun computeIndentLevel(leadingWhitespace: String): Int {
        if (leadingWhitespace.isEmpty()) return 0
        var spaces = 0
        for (ch in leadingWhitespace) {
            spaces += if (ch == '\t') 2 else 1
        }
        return (spaces / 2).coerceAtMost(4)
    }

    private fun tryParseTableHeader(
        lines: List<String>,
        headerIndex: Int,
    ): Pair<List<String>, List<TableAlignment>>? {
        if (headerIndex + 1 >= lines.size) return null
        val headerLine = lines[headerIndex]
        val delimiterLine = lines[headerIndex + 1]
        if (!headerLine.contains('|') || !delimiterLine.contains('|')) return null

        val headers = splitTableRow(headerLine)
        val delimiters = splitTableRow(delimiterLine)
        if (headers.isEmpty() || delimiters.isEmpty()) return null
        if (headers.size != delimiters.size) return null
        if (!delimiters.all { tableDelimiterCellRegex.matches(it) }) return null

        val alignments = delimiters.map { cell ->
            val left = cell.startsWith(':')
            val right = cell.endsWith(':')
            when {
                left && right -> TableAlignment.CENTER
                right -> TableAlignment.RIGHT
                else -> TableAlignment.LEFT
            }
        }
        return headers to alignments
    }

    private fun splitTableRow(rawLine: String): List<String> {
        var line = rawLine.trim()
        if (line.startsWith('|')) line = line.substring(1)
        if (line.endsWith('|') && !line.endsWith("\\|")) {
            line = line.dropLast(1)
        }
        if (line.isEmpty()) return emptyList()

        val cells = mutableListOf<String>()
        val current = StringBuilder()
        var inInlineCode = false
        var i = 0
        while (i < line.length) {
            val ch = line[i]
            if (ch == '\\' && i + 1 < line.length && line[i + 1] == '|') {
                current.append('|')
                i += 2
                continue
            }
            if (ch == '`') {
                inInlineCode = !inInlineCode
                current.append(ch)
                i++
                continue
            }
            if (ch == '|' && !inInlineCode) {
                cells.add(current.toString().trim())
                current.clear()
                i++
                continue
            }
            current.append(ch)
            i++
        }
        cells.add(current.toString().trim())
        return cells
    }

    private fun normalizeTableRow(cells: List<String>, columnCount: Int): List<String> = when {
        cells.size == columnCount -> cells
        cells.size > columnCount -> cells.take(columnCount)
        else -> cells + List(columnCount - cells.size) { "" }
    }

    private fun isClosingFence(line: String, fenceChar: Char, minLen: Int): Boolean {
        val trimmedStart = line.trimStart(' ')
        if (line.length - trimmedStart.length > 3) return false
        val trimmed = trimmedStart.trimEnd()
        return trimmed.length >= minLen && trimmed.all { it == fenceChar }
    }

    private fun isBlockStart(line: String): Boolean =
        fenceOpenRegex.matches(line) ||
            headingRegex.matches(line) ||
            hrRegex.matches(line) ||
            blockquoteRegex.matches(line) ||
            bulletRegex.matches(line) ||
            numberedRegex.matches(line)

    private fun isWordBoundaryBefore(text: String, index: Int): Boolean =
        index == 0 || !text[index - 1].isLetterOrDigit()

    private fun isWordBoundaryAfter(text: String, endExclusive: Int): Boolean =
        endExclusive >= text.length || !text[endExclusive].isLetterOrDigit()

    private fun findClosingMarker(
        text: String,
        marker: String,
        start: Int,
        requireWordBoundaryAfter: Boolean,
    ): Int {
        var pos = start
        while (pos < text.length) {
            val found = text.indexOf(marker, startIndex = pos)
            if (found < 0) return -1
            if (!requireWordBoundaryAfter || isWordBoundaryAfter(text, found + marker.length)) {
                return found
            }
            pos = found + marker.length
        }
        return -1
    }

    private fun findSingleItalicClose(text: String, marker: Char, start: Int): Int {
        var pos = start
        while (pos < text.length) {
            val found = text.indexOf(marker, startIndex = pos)
            if (found < 0) return -1
            val isDouble = (found + 1 < text.length && text[found + 1] == marker) ||
                (found > start && text[found - 1] == marker)
            if (!isDouble && !text[found - 1].isWhitespace()) {
                return found
            }
            pos = found + 1
        }
        return -1
    }

    private fun findSingleUnderscoreItalicClose(text: String, start: Int): Int {
        var pos = start
        while (pos < text.length) {
            val found = text.indexOf('_', startIndex = pos)
            if (found < 0) return -1
            val isDouble = (found + 1 < text.length && text[found + 1] == '_') ||
                (found > start && text[found - 1] == '_')
            if (!isDouble && !text[found - 1].isWhitespace() && isWordBoundaryAfter(text, found + 1)) {
                return found
            }
            pos = found + 1
        }
        return -1
    }
}
