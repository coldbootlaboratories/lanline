package com.lanline.app.domain.util

/**
 * Incremental streaming splitter that separates inline `<think>...</think>` and
 * `<thinking>...</thinking>` blocks from visible assistant reply text, even when
 * opening or closing tags are split across arbitrary SSE token chunks.
 *
 * Pure Kotlin and allocation-light; safe for single-stream sequential use.
 */
class ThinkTagSplitter {

    data class SplitResult(
        val content: String,
        val reasoning: String,
    )

    private var inThink: Boolean = false
    private var expectedCloseTag: String = CLOSE_THINK
    private var hasEmittedContent: Boolean = false
    private var hasEmittedReasoning: Boolean = false
    private var trimLeadingAfterClose: Boolean = false

    private val pendingTag = StringBuilder()
    private val leadingWhitespace = StringBuilder()

    fun feed(chunk: String): SplitResult {
        if (chunk.isEmpty()) return EMPTY_RESULT

        val contentOut = StringBuilder()
        val reasoningOut = StringBuilder()

        for (i in 0 until chunk.length) {
            val ch = chunk[i]
            if (inThink) {
                processInThinkChar(ch, reasoningOut)
            } else {
                processNormalChar(ch, contentOut)
            }
        }

        if (contentOut.isNotEmpty()) {
            hasEmittedContent = true
        }
        if (reasoningOut.isNotEmpty()) {
            hasEmittedReasoning = true
        }

        return if (contentOut.isEmpty() && reasoningOut.isEmpty()) {
            EMPTY_RESULT
        } else {
            SplitResult(
                content = contentOut.toString(),
                reasoning = reasoningOut.toString(),
            )
        }
    }

    /**
     * Flushes any trailing buffered partial tag when the stream finishes or is stopped.
     */
    fun flush(): SplitResult {
        val contentOut = StringBuilder()
        val reasoningOut = StringBuilder()

        if (inThink) {
            if (pendingTag.isNotEmpty()) {
                reasoningOut.append(pendingTag)
                pendingTag.clear()
                hasEmittedReasoning = true
            }
        } else {
            if (pendingTag.isNotEmpty()) {
                if (leadingWhitespace.isNotEmpty()) {
                    contentOut.append(leadingWhitespace)
                    leadingWhitespace.clear()
                }
                contentOut.append(pendingTag)
                pendingTag.clear()
                hasEmittedContent = true
            } else if (leadingWhitespace.isNotEmpty() && !hasEmittedReasoning && !hasEmittedContent) {
                // Only drop orphan whitespace when reasoning already populated the turn;
                // otherwise leave empty so blank whitespace-only replies are detected cleanly.
                leadingWhitespace.clear()
            }
        }

        return if (contentOut.isEmpty() && reasoningOut.isEmpty()) {
            EMPTY_RESULT
        } else {
            SplitResult(
                content = contentOut.toString(),
                reasoning = reasoningOut.toString(),
            )
        }
    }

    val isInsideThinkBlock: Boolean
        get() = inThink

    private fun processNormalChar(ch: Char, contentOut: StringBuilder) {
        if (pendingTag.isNotEmpty()) {
            pendingTag.append(ch)
            val lower = pendingTag.toString().lowercase()
            when {
                lower == OPEN_THINK -> {
                    leadingWhitespace.clear()
                    pendingTag.clear()
                    inThink = true
                    expectedCloseTag = CLOSE_THINK
                    trimLeadingAfterClose = false
                }

                lower == OPEN_THINKING -> {
                    leadingWhitespace.clear()
                    pendingTag.clear()
                    inThink = true
                    expectedCloseTag = CLOSE_THINKING
                    trimLeadingAfterClose = false
                }

                OPEN_THINK.startsWith(lower) || OPEN_THINKING.startsWith(lower) -> {
                    // Still a valid prefix of `<think>` or `<thinking>`; keep buffering.
                }

                else -> {
                    flushLeadingWhitespace(contentOut)
                    trimLeadingAfterClose = false
                    if (ch == '<') {
                        // Emit everything before the new `<`.
                        contentOut.append(pendingTag, 0, pendingTag.length - 1)
                        pendingTag.clear()
                        if (contentOut.isEmpty() && !hasEmittedContent) {
                            pendingTag.append('<')
                        } else {
                            contentOut.append('<')
                        }
                    } else {
                        contentOut.append(pendingTag)
                        pendingTag.clear()
                    }
                    if (contentOut.isNotEmpty()) {
                        hasEmittedContent = true
                    }
                }
            }
            return
        }

        if (!hasEmittedContent && ch == '<') {
            pendingTag.append('<')
            return
        }

        if (trimLeadingAfterClose) {
            if (ch.isWhitespace()) {
                return
            }
            trimLeadingAfterClose = false
            contentOut.append(ch)
            hasEmittedContent = true
            return
        }

        if (!hasEmittedContent && ch.isWhitespace() && leadingWhitespace.length < MAX_LEADING_WS_BUFFER) {
            leadingWhitespace.append(ch)
            return
        }

        flushLeadingWhitespace(contentOut)
        contentOut.append(ch)
        hasEmittedContent = true
    }

    private fun processInThinkChar(ch: Char, reasoningOut: StringBuilder) {
        if (pendingTag.isNotEmpty()) {
            pendingTag.append(ch)
            val lower = pendingTag.toString().lowercase()
            when {
                lower == expectedCloseTag -> {
                    pendingTag.clear()
                    inThink = false
                    if (!hasEmittedContent) {
                        trimLeadingAfterClose = true
                    }
                }

                expectedCloseTag.startsWith(lower) -> {
                    // Still a valid prefix of `</think>` or `</thinking>`.
                }

                else -> {
                    if (ch == '<') {
                        reasoningOut.append(pendingTag, 0, pendingTag.length - 1)
                        pendingTag.clear()
                        pendingTag.append('<')
                    } else {
                        reasoningOut.append(pendingTag)
                        pendingTag.clear()
                    }
                }
            }
            return
        }

        if (ch == '<') {
            pendingTag.append('<')
        } else {
            reasoningOut.append(ch)
        }
    }

    private fun flushLeadingWhitespace(contentOut: StringBuilder) {
        if (leadingWhitespace.isNotEmpty()) {
            contentOut.append(leadingWhitespace)
            leadingWhitespace.clear()
        }
    }

    companion object {
        private const val OPEN_THINK = "<think>"
        private const val CLOSE_THINK = "</think>"
        private const val OPEN_THINKING = "<thinking>"
        private const val CLOSE_THINKING = "</thinking>"
        private const val MAX_LEADING_WS_BUFFER = 64
        private val EMPTY_RESULT = SplitResult(content = "", reasoning = "")
    }
}
