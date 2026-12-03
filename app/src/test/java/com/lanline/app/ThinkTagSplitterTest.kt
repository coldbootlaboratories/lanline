package com.lanline.app

import com.lanline.app.domain.util.ThinkTagSplitter
import com.lanline.app.ui.chat.buildThinkingHeaderLabel
import com.lanline.app.ui.chat.formatThinkingDuration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ThinkTagSplitterTest {

    @Test
    fun `passes plain text through immediately without buffering`() {
        val splitter = ThinkTagSplitter()
        val r1 = splitter.feed("Hello ")
        val r2 = splitter.feed("world!")
        val tail = splitter.flush()

        assertEquals("Hello ", r1.content)
        assertEquals("", r1.reasoning)
        assertEquals("world!", r2.content)
        assertEquals("", tail.content)
        assertFalse(splitter.isInsideThinkBlock)
    }

    @Test
    fun `splits inline think block across arbitrary 1-character chunks`() {
        val splitter = ThinkTagSplitter()
        val input = "\n<think>Step 1: analyze.\nStep 2: verify.</think>\n\nFinal answer: 42."
        val content = StringBuilder()
        val reasoning = StringBuilder()

        for (ch in input) {
            val res = splitter.feed(ch.toString())
            content.append(res.content)
            reasoning.append(res.reasoning)
        }
        val tail = splitter.flush()
        content.append(tail.content)
        reasoning.append(tail.reasoning)

        assertEquals("Step 1: analyze.\nStep 2: verify.", reasoning.toString())
        assertEquals("Final answer: 42.", content.toString())
        assertFalse(splitter.isInsideThinkBlock)
    }

    @Test
    fun `supports case-insensitive thinking tag variant`() {
        val splitter = ThinkTagSplitter()
        val res1 = splitter.feed("<THINKING>Plan carefully</THINK")
        val res2 = splitter.feed("ING>\nReady!")
        val tail = splitter.flush()

        assertEquals("Plan carefully", res1.reasoning + res2.reasoning + tail.reasoning)
        assertEquals("Ready!", res1.content + res2.content + tail.content)
    }

    @Test
    fun `preserves angle brackets in code and comparisons`() {
        val splitter = ThinkTagSplitter()
        val code = "if (a < b && c <think_not> d) return <div>ok</div>"
        val res = splitter.feed(code)
        val tail = splitter.flush()

        assertEquals(code, res.content + tail.content)
        assertEquals("", res.reasoning + tail.reasoning)
    }

    @Test
    fun `preserves angle brackets inside think block and handles adjacent angle bracket before close tag`() {
        val splitter = ThinkTagSplitter()
        val res = splitter.feed("<think>check x < y and <</think>Done")
        val tail = splitter.flush()

        assertEquals("check x < y and <", res.reasoning + tail.reasoning)
        assertEquals("Done", res.content + tail.content)
    }

    @Test
    fun `does not swallow literal think tags that appear mid-reply after visible content`() {
        val splitter = ThinkTagSplitter()
        val reply = "Some reasoning models wrap thoughts in <think>tags like this</think> when answering."
        val res = splitter.feed(reply)
        val tail = splitter.flush()

        assertEquals(reply, res.content + tail.content)
        assertEquals("", res.reasoning + tail.reasoning)
        assertFalse(splitter.isInsideThinkBlock)
    }

    @Test
    fun `flushes partial reasoning cleanly if stream stops before closing think tag`() {
        val splitter = ThinkTagSplitter()
        val r1 = splitter.feed("<think>Working through options</th")
        assertTrue(splitter.isInsideThinkBlock)
        val tail = splitter.flush()

        assertEquals("Working through options</th", r1.reasoning + tail.reasoning)
        assertEquals("", r1.content + tail.content)
    }

    @Test
    fun `formats thinking duration and summary headers cleanly`() {
        assertEquals("<1s", formatThinkingDuration(450L))
        assertEquals("4s", formatThinkingDuration(4_200L))
        assertEquals("1m 5s", formatThinkingDuration(65_000L))
        assertEquals("2m", formatThinkingDuration(120_000L))

        assertEquals(
            "Using web_search\u2026",
            buildThinkingHeaderLabel(
                hasReasoning = true,
                toolStepCount = 1,
                durationMs = null,
                liveStatusLabel = "Using web_search\u2026",
            ),
        )
        assertEquals(
            "Thought for 4s",
            buildThinkingHeaderLabel(
                hasReasoning = true,
                toolStepCount = 0,
                durationMs = 4_100L,
                liveStatusLabel = null,
            ),
        )
        assertEquals(
            "Thought for 6s \u00B7 2 tool steps",
            buildThinkingHeaderLabel(
                hasReasoning = true,
                toolStepCount = 2,
                durationMs = 6_400L,
                liveStatusLabel = null,
            ),
        )
        assertEquals(
            "Used 1 tool step",
            buildThinkingHeaderLabel(
                hasReasoning = false,
                toolStepCount = 1,
                durationMs = null,
                liveStatusLabel = null,
            ),
        )
    }
}
