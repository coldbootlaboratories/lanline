package com.lanline.app

import com.lanline.app.domain.model.GenerationSettings
import com.lanline.app.domain.model.ResolvedGenerationSettings
import com.lanline.app.domain.model.ServerNode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GenerationSettingsTest {

    @Test
    fun `resolves chat overrides over server defaults and falls back cleanly`() {
        val node = ServerNode(
            id = "n1",
            name = "5090 Desktop",
            baseUrl = "http://192.168.1.50:1234/v1",
            defaultSystemPrompt = "Server default prompt",
            defaultTemperature = 0.6,
            defaultMaxTokens = 2048,
        )

        // Inherit everything from server when chat overrides are empty
        val inherited = ResolvedGenerationSettings.resolve(node, GenerationSettings())
        assertEquals("Server default prompt", inherited.systemPrompt)
        assertEquals(0.6, inherited.temperature!!, 0.001)
        assertEquals(2048, inherited.maxTokens)

        // Chat override wins field-by-field
        val overridden = ResolvedGenerationSettings.resolve(
            node,
            GenerationSettings(
                systemPrompt = "  Chat-specific prompt  ",
                temperature = 1.2,
                maxTokens = null,
            ),
        )
        assertEquals("Chat-specific prompt", overridden.systemPrompt)
        assertEquals(1.2, overridden.temperature!!, 0.001)
        assertEquals(2048, overridden.maxTokens)
    }

    @Test
    fun `clamps out-of-range temperature and max tokens safely`() {
        val normalized = GenerationSettings(
            systemPrompt = "   ",
            temperature = 3.5,
            maxTokens = 10,
        ).normalized()

        assertNull(normalized.systemPrompt)
        assertEquals(2.0, normalized.temperature!!, 0.001)
        assertEquals(GenerationSettings.MIN_MAX_TOKENS, normalized.maxTokens)

        val negativeTemp = GenerationSettings(temperature = -0.4, maxTokens = 0).normalized()
        assertEquals(0.0, negativeTemp.temperature!!, 0.001)
        assertNull(negativeTemp.maxTokens)
    }

    @Test
    fun `empty node and empty chat produce completely unset settings`() {
        val node = ServerNode(
            id = "n2",
            name = "Hermes",
            baseUrl = "http://100.64.1.10:8642/v1",
        )
        val resolved = ResolvedGenerationSettings.resolve(node, GenerationSettings())
        assertFalse(resolved.hasAnyValue)
        assertNull(resolved.systemPrompt)
        assertNull(resolved.temperature)
        assertNull(resolved.maxTokens)
        assertTrue(GenerationSettings.describeTemperature(0.2) == "Precise")
        assertTrue(GenerationSettings.describeTemperature(0.7) == "Balanced")
        assertTrue(GenerationSettings.describeTemperature(1.2) == "Creative")
    }
}
