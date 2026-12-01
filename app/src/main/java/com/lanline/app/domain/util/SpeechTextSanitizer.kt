package com.lanline.app.domain.util

/**
 * Cleans Markdown formatting so Android's built-in Text-to-Speech reads assistant replies
 * naturally instead of pronouncing asterisks, backticks, URLs, or raw code syntax.
 */
object SpeechTextSanitizer {

    private val FENCED_CODE_REGEX = Regex("```[\\s\\S]*?```")
    private val UNCLOSED_FENCE_REGEX = Regex("```[\\s\\S]*$")
    private val IMAGE_REGEX = Regex("!\\[([^\\]]*)]\\([^)]*\\)")
    private val LINK_REGEX = Regex("\\[([^\\]]+)]\\([^)]*\\)")
    private val INLINE_CODE_REGEX = Regex("`([^`]+)`")
    private val HEADING_REGEX = Regex("(?m)^#{1,6}\\s+")
    private val BLOCKQUOTE_REGEX = Regex("(?m)^>\\s?")
    private val HR_REGEX = Regex("(?m)^\\s*([-*_]\\s*){3,}$")
    private val LIST_BULLET_REGEX = Regex("(?m)^\\s*[-*+]\\s+")
    private val EMPHASIS_REGEX = Regex("(\\*\\*|__|~~|\\*|_)")
    private val RAW_URL_REGEX = Regex("https?://\\S+")
    private val MULTI_SPACE_REGEX = Regex("[ \\t]+")

    fun sanitizeForSpeech(markdown: String): String {
        if (markdown.isBlank()) return ""

        var text = markdown.replace("\r\n", "\n").replace('\r', '\n')
        text = FENCED_CODE_REGEX.replace(text, "\nCode snippet.\n")
        text = UNCLOSED_FENCE_REGEX.replace(text, "\nCode snippet.\n")
        text = IMAGE_REGEX.replace(text) { it.groupValues[1] }
        text = LINK_REGEX.replace(text) { it.groupValues[1] }
        text = INLINE_CODE_REGEX.replace(text) { it.groupValues[1] }
        text = HR_REGEX.replace(text, "\n")
        text = HEADING_REGEX.replace(text, "")
        text = BLOCKQUOTE_REGEX.replace(text, "")
        text = LIST_BULLET_REGEX.replace(text, "")
        text = EMPHASIS_REGEX.replace(text, "")
        text = RAW_URL_REGEX.replace(text, "link")
        text = text.replace("|", ", ")

        val lines = text.split('\n')
            .map { MULTI_SPACE_REGEX.replace(it, " ").trim() }
            .filter { it.isNotEmpty() }

        if (lines.isEmpty()) return ""

        val out = StringBuilder()
        lines.forEachIndexed { idx, line ->
            out.append(line)
            if (idx < lines.lastIndex) {
                val lastChar = line.last()
                if (lastChar == '.' || lastChar == '!' || lastChar == '?' || lastChar == ':' || lastChar == ';') {
                    out.append(' ')
                } else {
                    out.append(". ")
                }
            }
        }
        return out.toString().trim()
    }

    /**
     * Splits sanitized text into chunks at most [maxChunkChars] long so Android TTS never
     * truncates long replies past `TextToSpeech.getMaxSpeechInputLength()`.
     */
    fun splitIntoChunks(text: String, maxChunkChars: Int = 3_500): List<String> {
        val cleaned = text.trim()
        if (cleaned.isEmpty()) return emptyList()
        val limit = maxChunkChars.coerceAtLeast(100)
        if (cleaned.length <= limit) return listOf(cleaned)

        val chunks = mutableListOf<String>()
        var cursor = 0
        while (cursor < cleaned.length) {
            val remaining = cleaned.length - cursor
            if (remaining <= limit) {
                val tail = cleaned.substring(cursor).trim()
                if (tail.isNotEmpty()) chunks += tail
                break
            }

            val windowEnd = cursor + limit
            val slice = cleaned.substring(cursor, windowEnd)
            val splitOffset = findBestSplitOffset(slice)
            val piece = cleaned.substring(cursor, cursor + splitOffset).trim()
            if (piece.isNotEmpty()) {
                chunks += piece
            }
            cursor += splitOffset
            while (cursor < cleaned.length && cleaned[cursor].isWhitespace()) {
                cursor++
            }
        }
        return chunks
    }

    private fun findBestSplitOffset(slice: String): Int {
        val minPreferred = slice.length / 2
        // Prefer sentence end.
        for (i in slice.lastIndex downTo minPreferred) {
            val ch = slice[i]
            if ((ch == '.' || ch == '!' || ch == '?') &&
                (i == slice.lastIndex || slice[i + 1].isWhitespace())
            ) {
                return i + 1
            }
        }
        // Fallback to word boundary.
        val lastSpace = slice.lastIndexOf(' ')
        if (lastSpace >= minPreferred) {
            return lastSpace
        }
        return slice.length
    }
}
