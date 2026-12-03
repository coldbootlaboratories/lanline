package com.lanline.app

import com.lanline.app.data.network.OpenAiApiClient
import com.lanline.app.domain.model.ChatMessage
import com.lanline.app.domain.model.MessageRole
import com.lanline.app.domain.model.MessageStatus
import com.lanline.app.domain.model.ModelLoadState
import com.lanline.app.domain.model.ModelRuntimeInfo
import com.lanline.app.domain.util.ReplyStatsFormatter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LmStudioModelMetadataTest {

    @Test
    fun `derives LM Studio v0 models URL for Direct LAN, Tailscale loopback proxy, and subpaths`() {
        assertEquals(
            "http://192.168.1.50:1234/api/v0/models",
            OpenAiApiClient.deriveLmStudioModelsUrl("http://192.168.1.50:1234/v1"),
        )
        assertEquals(
            "http://127.0.0.1:43210/proxy/api/v0/models",
            OpenAiApiClient.deriveLmStudioModelsUrl("http://127.0.0.1:43210/proxy/v1/"),
        )
        assertEquals(
            "https://ai.home.ts.net/lmstudio/api/v0/models",
            OpenAiApiClient.deriveLmStudioModelsUrl("https://ai.home.ts.net/lmstudio/v1"),
        )
        assertNull(OpenAiApiClient.deriveLmStudioModelsUrl("http://192.168.1.50:8080/custom"))
    }

    @Test
    fun `parses LM Studio v0 models JSON preferring loaded_context_length over max_context_length`() {
        val raw = """
            {
              "object": "list",
              "data": [
                {
                  "id": "meta-llama-3.1-8b-instruct",
                  "type": "llm",
                  "quantization": "Q4_K_M",
                  "state": "loaded",
                  "max_context_length": 131072,
                  "loaded_context_length": 8192
                },
                {
                  "id": "qwen2.5-32b-instruct",
                  "type": "llm",
                  "quantization": "Q6_K",
                  "state": "not-loaded",
                  "max_context_length": 32768
                }
              ]
            }
        """.trimIndent()

        val map = OpenAiApiClient.parseLmStudioModelsResponse(raw)
        assertEquals(2, map.size)

        val llama = map["meta-llama-3.1-8b-instruct"]
        assertNotNull(llama)
        assertEquals(ModelLoadState.LOADED, llama!!.loadState)
        assertEquals(8_192, llama.effectiveContextLength)
        assertTrue(llama.isLoadedContextExact)
        assertEquals("8k ctx \u00B7 Q4_K_M", llama.formatCompactMeta())

        val qwen = map["qwen2.5-32b-instruct"]
        assertNotNull(qwen)
        assertEquals(ModelLoadState.NOT_LOADED, qwen!!.loadState)
        assertEquals(32_768, qwen.effectiveContextLength)
        assertFalse(qwen.isLoadedContextExact)
        assertEquals("32k ctx \u00B7 Q6_K", qwen.formatCompactMeta())
    }

    @Test
    fun `invalid or non-LM-Studio JSON safely returns empty runtime map`() {
        assertTrue(OpenAiApiClient.parseLmStudioModelsResponse("not json").isEmpty())
        assertTrue(OpenAiApiClient.parseLmStudioModelsResponse("""{"error":"not found"}""").isEmpty())
    }

    @Test
    fun `models response defensively parses non-integer context_length metadata without failing`() {
        val raw = """
            {
              "object": "list",
              "data": [
                {"id": "bionic-float", "context_length": 32768.0},
                {"id": "bionic-string", "max_context_length": "16384"},
                {"id": "bionic-object", "context_length": {"tokens": 8192}},
                {"id": "bionic-null", "context_length": null}
              ]
            }
        """.trimIndent()
        val parsed = com.lanline.app.data.network.OpenAiJson.instance
            .decodeFromString<com.lanline.app.data.network.ModelsResponseDto>(raw)
        assertEquals(4, parsed.data.size)
        assertEquals(32_768, parsed.data[0].parsedContextLength())
        assertEquals(16_384, parsed.data[1].parsedContextLength())
        assertNull(parsed.data[2].parsedContextLength())
        assertNull(parsed.data[3].parsedContextLength())
    }

    @Test
    fun `context summary computes fill percentage and triggers warning at 80 percent of model window`() {
        val messages = listOf(
            ChatMessage(
                id = "m1",
                sessionId = "s1",
                role = MessageRole.USER,
                content = "Hello",
                status = MessageStatus.COMPLETE,
                orderIndex = 0,
            ),
            ChatMessage(
                id = "m2",
                sessionId = "s1",
                role = MessageRole.ASSISTANT,
                content = "Hi there",
                promptTokens = 6_000,
                completionTokens = 800,
                status = MessageStatus.COMPLETE,
                orderIndex = 1,
            ),
        )

        val healthySummary = ReplyStatsFormatter.estimateConversationContext(
            messages = messages,
            systemPrompt = null,
            contextWindowTokens = 32_768,
            isLoadedContextWindow = true,
        )
        assertEquals(6_800, healthySummary.estimatedTokens)
        assertEquals(32_768, healthySummary.contextWindowTokens)
        assertEquals(21, healthySummary.percentFull)
        assertFalse(healthySummary.isLargeContext)
        assertEquals("6,800 / 32,768 (21%)", ReplyStatsFormatter.formatContextSummaryLabel(healthySummary))

        val tightWindowSummary = ReplyStatsFormatter.estimateConversationContext(
            messages = messages,
            systemPrompt = null,
            contextWindowTokens = 8_192,
            isLoadedContextWindow = true,
        )
        assertEquals(83, tightWindowSummary.percentFull)
        assertTrue(tightWindowSummary.isLargeContext)
        assertEquals("6,800 / 8,192 (83%)", ReplyStatsFormatter.formatContextSummaryLabel(tightWindowSummary))
    }
}
