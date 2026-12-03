package com.lanline.app

import com.lanline.app.data.network.ApiChatMessage
import com.lanline.app.data.network.ChatCompletionRequestDto
import com.lanline.app.data.network.OpenAiApiClient
import com.lanline.app.data.network.OpenAiJson
import com.lanline.app.data.network.SseChunkParser
import com.lanline.app.domain.model.StreamEvent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.encodeToString
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SseChunkParserTest {

    @Test
    fun `parses standard LM Studio OpenAI token delta`() {
        val data = """{"id":"chatcmpl-1","object":"chat.completion.chunk","choices":[{"index":0,"delta":{"content":"Hello, world!"},"finish_reason":null}]}"""
        val event = SseChunkParser.parse(eventType = null, rawData = data)
        assertEquals(StreamEvent.Token("Hello, world!"), event)
    }

    @Test
    fun `parses DONE sentinel`() {
        assertEquals(StreamEvent.Done, SseChunkParser.parse(null, "[DONE]"))
        assertEquals(StreamEvent.Done, SseChunkParser.parse("message", "  [DONE]  "))
    }

    @Test
    fun `ignores role-only opening delta and empty frames`() {
        val roleOnly = """{"choices":[{"index":0,"delta":{"role":"assistant"},"finish_reason":null}]}"""
        assertNull(SseChunkParser.parse(null, roleOnly))
        assertNull(SseChunkParser.parse(null, "   "))
    }

    @Test
    fun `parses reasoning_content into ReasoningToken and named tool_calls into ToolActivity`() {
        val reasoning = """{"choices":[{"index":0,"delta":{"reasoning_content":"Thinking step 1..."}}]}"""
        val toolCalls = """{"choices":[{"index":0,"delta":{"tool_calls":[{"id":"call_1","function":{"name":"search"}}]}}]}"""
        val toolCallArgsOnly = """{"choices":[{"index":0,"delta":{"tool_calls":[{"index":0,"function":{"arguments":"{\"q\":\"lan\"}"}}]}}]}"""

        assertEquals(StreamEvent.ReasoningToken("Thinking step 1..."), SseChunkParser.parse(null, reasoning))
        assertEquals(
            StreamEvent.ToolActivity(label = "Using search\u2026", summary = "search"),
            SseChunkParser.parse(null, toolCalls),
        )
        assertTrue(SseChunkParser.parse(null, toolCallArgsOnly) is StreamEvent.WorkingStatus)
    }

    @Test
    fun `handles Hermes custom SSE event types with readable tool activity and safe fallback`() {
        val toolProgress = """{"tool":"web_search","status":"running","step":1}"""
        val event = SseChunkParser.parse(eventType = "tool_progress", rawData = toolProgress)
        assertEquals(
            StreamEvent.ToolActivity(label = "Using web_search\u2026", summary = "web_search \u00B7 running"),
            event,
        )

        val unknownCustom = SseChunkParser.parse(eventType = "hermes.custom_step", rawData = "not-even-json")
        assertTrue(unknownCustom is StreamEvent.WorkingStatus)
    }

    @Test
    fun `ignores keepalive and ping SSE events`() {
        assertNull(SseChunkParser.parse(eventType = "ping", rawData = "{}"))
        assertNull(SseChunkParser.parse(eventType = "heartbeat", rawData = "ok"))
        assertNull(SseChunkParser.parse(eventType = null, rawData = """{"type":"keepalive"}"""))
    }

    @Test
    fun `handles Hermes status JSON frame sent on default event channel`() {
        val frame = """{"type":"tool_progress","tool":"terminal","message":"Running command"}"""
        assertEquals(
            StreamEvent.ToolActivity(
                label = "Using terminal\u2026",
                summary = "terminal \u2014 Running command",
            ),
            SseChunkParser.parse(eventType = null, rawData = frame),
        )
    }

    @Test
    fun `extracts error message from error events and JSON error payloads`() {
        val jsonError = """{"error":{"message":"Model not loaded in LM Studio"}}"""
        assertEquals(
            StreamEvent.Error("Model not loaded in LM Studio"),
            SseChunkParser.parse(eventType = null, rawData = jsonError),
        )

        val customError = SseChunkParser.parse(
            eventType = "error",
            rawData = """{"error":"Unauthorized API key"}""",
        )
        assertEquals(StreamEvent.Error("Unauthorized API key"), customError)
    }

    @Test
    fun `gracefully ignores malformed JSON chunks`() {
        assertNull(SseChunkParser.parse(eventType = null, rawData = "{truncated json"))
        assertNull(SseChunkParser.parse(eventType = "message", rawData = "plain unexpected text"))
    }

    @Test
    fun `chat completion request explicitly encodes stream true`() {
        val json = OpenAiJson.instance.encodeToString(
            ChatCompletionRequestDto(
                model = "qwen2.5-32b-instruct",
                messages = listOf(ApiChatMessage.text(role = "user", text = "Hello")),
                stream = true,
            ),
        )
        assertTrue("Expected payload to contain \"stream\":true, got: $json", json.contains("\"stream\":true"))
    }

    @Test
    fun `reads mixed LM Studio and Hermes SSE stream line by line`() = runTest {
        val sse = buildString {
            append(": keep-alive comment\n\n")
            append("event: tool_progress\n")
            append("data: {\"tool\":\"web_search\",\"status\":\"running\"}\n\n")
            append("data: {\"choices\":[{\"delta\":{\"reasoning_content\":\"Checking results\"}}]}\n\n")
            append("data: {\"choices\":[{\"delta\":{\"content\":\"Hello\"}}]}\n\n")
            append("data: {\"choices\":[{\"delta\":{\"content\":\" world\"}}]}\n\n")
            append("data: [DONE]\n\n")
        }
        val events = mutableListOf<StreamEvent>()
        OpenAiApiClient.readSseOrJsonSource(Buffer().writeUtf8(sse)) { events.add(it) }

        assertEquals(
            listOf(
                StreamEvent.ToolActivity(label = "Using web_search\u2026", summary = "web_search \u00B7 running"),
                StreamEvent.ReasoningToken("Checking results"),
                StreamEvent.Token("Hello"),
                StreamEvent.Token(" world"),
                StreamEvent.Done,
            ),
            events,
        )
    }

    @Test
    fun `handles non-streaming application json fallback with reasoning, content, and finish metadata`() = runTest {
        val jsonBody = """{"id":"chatcmpl-1","choices":[{"index":0,"message":{"role":"assistant","reasoning_content":"Quick check","content":"Hi from JSON!"},"finish_reason":"stop"}]}"""
        val events = mutableListOf<StreamEvent>()
        OpenAiApiClient.emitJsonCompletion(jsonBody) { events.add(it) }

        assertEquals(
            listOf(
                StreamEvent.ReasoningToken("Quick check"),
                StreamEvent.Token("Hi from JSON!"),
                StreamEvent.Metadata(finishReason = "stop"),
                StreamEvent.Done,
            ),
            events,
        )
    }

    @Test
    fun `parses finish_reason length, usage-only final chunk, and llama cpp timings`() {
        val truncatedChunk = """{"choices":[{"index":0,"delta":{"content":"tail"},"finish_reason":"length"}]}"""
        assertEquals(
            listOf(
                StreamEvent.Token("tail"),
                StreamEvent.Metadata(finishReason = "length"),
            ),
            SseChunkParser.parseEvents(null, truncatedChunk),
        )

        val finalUsageChunk = """{"choices":[],"usage":{"prompt_tokens":1240,"completion_tokens":512,"total_tokens":1752}}"""
        assertEquals(
            listOf(
                StreamEvent.Metadata(
                    finishReason = null,
                    promptTokens = 1240,
                    completionTokens = 512,
                    totalTokens = 1752,
                ),
            ),
            SseChunkParser.parseEvents(null, finalUsageChunk),
        )

        val llamaTimingsChunk = """{"choices":[{"index":0,"delta":{},"finish_reason":"stop"}],"timings":{"prompt_n":300,"predicted_n":128,"predicted_per_second":42.5}}"""
        assertEquals(
            listOf(
                StreamEvent.Metadata(
                    finishReason = "stop",
                    promptTokens = 300,
                    completionTokens = 128,
                    totalTokens = 428,
                    tokensPerSecond = 42.5,
                ),
            ),
            SseChunkParser.parseEvents(null, llamaTimingsChunk),
        )
    }

    @Test
    fun `falls back cleanly when raw json arrives without sse framing`() = runTest {
        val rawJson = """{"choices":[{"message":{"role":"assistant","content":"Fallback reply"}}]}"""
        val events = mutableListOf<StreamEvent>()
        OpenAiApiClient.readSseOrJsonSource(Buffer().writeUtf8(rawJson)) { events.add(it) }

        assertEquals(
            listOf(StreamEvent.Token("Fallback reply"), StreamEvent.Done),
            events,
        )
    }
}
