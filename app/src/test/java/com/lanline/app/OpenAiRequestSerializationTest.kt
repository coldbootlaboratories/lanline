package com.lanline.app

import com.lanline.app.data.network.ApiChatMessage
import com.lanline.app.data.network.ChatCompletionRequestDto
import com.lanline.app.data.network.OpenAiJson
import com.lanline.app.data.network.OpenAiMessageBuilder
import com.lanline.app.domain.model.AttachmentType
import com.lanline.app.domain.model.ChatAttachment
import com.lanline.app.domain.model.ChatMessage
import com.lanline.app.domain.model.MessageRole
import com.lanline.app.domain.model.MessageStatus
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenAiRequestSerializationTest {

    @Test
    fun `omits temperature and max_tokens when null while keeping stream true`() {
        val dto = ChatCompletionRequestDto(
            model = "hermes-agent",
            messages = listOf(ApiChatMessage.text("user", "Hello")),
            stream = true,
            temperature = null,
            maxTokens = null,
        )

        val raw = OpenAiJson.instance.encodeToString(dto)
        val obj = OpenAiJson.instance.parseToJsonElement(raw).jsonObject

        assertEquals("hermes-agent", obj["model"]?.jsonPrimitive?.content)
        assertEquals("true", obj["stream"]?.jsonPrimitive?.content)
        assertFalse("temperature must be omitted when null", obj.containsKey("temperature"))
        assertFalse("max_tokens must be omitted when null", obj.containsKey("max_tokens"))

        val firstMsg = obj["messages"]!!.jsonArray.first().jsonObject
        assertTrue("text-only content must remain a plain JSON string", firstMsg["content"] is JsonPrimitive)
        assertEquals("Hello", firstMsg["content"]?.jsonPrimitive?.content)
    }

    @Test
    fun `includes temperature and max_tokens when explicitly set`() {
        val dto = ChatCompletionRequestDto(
            model = "qwen2.5-32b",
            messages = listOf(ApiChatMessage.text("user", "Write a haiku")),
            stream = true,
            temperature = 0.7,
            maxTokens = 1024,
        )

        val raw = OpenAiJson.instance.encodeToString(dto)
        val obj = OpenAiJson.instance.parseToJsonElement(raw).jsonObject

        assertEquals(0.7, obj["temperature"]!!.jsonPrimitive.content.toDouble(), 0.001)
        assertEquals(1024, obj["max_tokens"]!!.jsonPrimitive.content.toInt())
    }

    @Test
    fun `message builder omits blank system prompt and preserves plain text turns`() {
        val history = listOf(
            ChatMessage(
                id = "m1",
                sessionId = "s1",
                role = MessageRole.USER,
                content = "Hi",
            ),
            ChatMessage(
                id = "m2",
                sessionId = "s1",
                role = MessageRole.ASSISTANT,
                content = "Hello!",
                reasoningContent = "Secret internal reasoning that must never be sent back",
                activityLog = listOf("terminal - ls"),
            ),
        )

        val built = OpenAiMessageBuilder.buildMessages(
            history = history,
            systemPrompt = "   ",
            readFileText = { null },
            readImageDataUrl = { null },
        )

        assertEquals(2, built.size)
        assertEquals("user", built[0].role)
        assertEquals("assistant", built[1].role)
        assertEquals("Hello!", (built[1].content as JsonPrimitive).content)
    }

    @Test
    fun `message builder prepends system prompt and injects attached text files`() {
        val fileAttachment = ChatAttachment(
            id = "f1",
            type = AttachmentType.TEXT_FILE,
            displayName = "notes.pdf",
            mimeType = "application/pdf",
            localPath = "/tmp/f1.txt",
            byteSize = 2_048L,
            pageCount = 2,
        )
        val history = listOf(
            ChatMessage(
                id = "m1",
                sessionId = "s1",
                role = MessageRole.USER,
                content = "Summarize this",
                attachments = listOf(fileAttachment),
            ),
        )

        val built = OpenAiMessageBuilder.buildMessages(
            history = history,
            systemPrompt = "Be concise.",
            readFileText = { "Quarterly revenue rose 15%." },
            readImageDataUrl = { null },
        )

        assertEquals(2, built.size)
        assertEquals("system", built[0].role)
        assertEquals("Be concise.", (built[0].content as JsonPrimitive).content)
        val userContent = (built[1].content as JsonPrimitive).content
        assertTrue(userContent.contains("Summarize this"))
        assertTrue(userContent.contains("--- Attached file: notes.pdf (2 pages \u00B7 2 KB) ---"))
        assertTrue(userContent.contains("Quarterly revenue rose 15%."))
    }

    @Test
    fun `message builder encodes images as multimodal parts and caps inline history images`() {
        val messages = (1..5).flatMap { idx ->
            listOf(
                ChatMessage(
                    id = "u$idx",
                    sessionId = "s1",
                    role = MessageRole.USER,
                    content = "Photo $idx",
                    attachments = listOf(
                        ChatAttachment(
                            id = "img$idx",
                            type = AttachmentType.IMAGE,
                            displayName = "photo_$idx.jpg",
                            mimeType = "image/jpeg",
                            localPath = "/tmp/img$idx.jpg",
                        ),
                    ),
                ),
                ChatMessage(
                    id = "a$idx",
                    sessionId = "s1",
                    role = MessageRole.ASSISTANT,
                    content = "Saw photo $idx.",
                ),
            )
        }

        val built = OpenAiMessageBuilder.buildMessages(
            history = messages,
            systemPrompt = null,
            readFileText = { null },
            readImageDataUrl = { att -> "data:image/jpeg;base64,FAKE_${att.id}" },
            maxInlineImages = 2,
        )

        val userTurns = built.filter { it.role == "user" }
        assertEquals(5, userTurns.size)
        // Older 3 user turns fall back to plain string with placeholder note.
        assertTrue(userTurns[0].content is JsonPrimitive)
        assertTrue((userTurns[0].content as JsonPrimitive).content.contains("[Earlier attached image: photo_1.jpg]"))
        assertTrue(userTurns[2].content is JsonPrimitive)

        // Most recent 2 user turns carry inline OpenAI multimodal arrays.
        val fourthParts = userTurns[3].content as JsonArray
        assertEquals(2, fourthParts.size)
        assertEquals("text", (fourthParts[0] as JsonObject)["type"]?.jsonPrimitive?.content)
        assertEquals("image_url", (fourthParts[1] as JsonObject)["type"]?.jsonPrimitive?.content)
        assertEquals(
            "data:image/jpeg;base64,FAKE_img4",
            (fourthParts[1] as JsonObject)["image_url"]?.jsonObject?.get("url")?.jsonPrimitive?.content,
        )

        val fifthParts = userTurns[4].content as JsonArray
        assertEquals(
            "data:image/jpeg;base64,FAKE_img5",
            (fifthParts[1] as JsonObject)["image_url"]?.jsonObject?.get("url")?.jsonPrimitive?.content,
        )
    }

    @Test
    fun `message builder merges consecutive user turns after an errored reply`() {
        val history = listOf(
            ChatMessage(
                id = "m1",
                sessionId = "s1",
                role = MessageRole.USER,
                content = "First question",
            ),
            ChatMessage(
                id = "m2",
                sessionId = "s1",
                role = MessageRole.ASSISTANT,
                content = "Partial broken text",
                status = MessageStatus.ERROR,
                errorMessage = "Server disconnected",
            ),
            ChatMessage(
                id = "m3",
                sessionId = "s1",
                role = MessageRole.USER,
                content = "Second question",
            ),
        )

        val built = OpenAiMessageBuilder.buildMessages(
            history = history,
            systemPrompt = "Be helpful.",
            readFileText = { null },
            readImageDataUrl = { null },
        )

        assertEquals(2, built.size)
        assertEquals("system", built[0].role)
        assertEquals("user", built[1].role)
        assertEquals("First question\n\nSecond question", (built[1].content as JsonPrimitive).content)
    }

    @Test
    fun `message builder merges consecutive user turns after a thinking-only stopped reply`() {
        val history = listOf(
            ChatMessage(
                id = "m1",
                sessionId = "s1",
                role = MessageRole.USER,
                content = "Solve this puzzle",
            ),
            ChatMessage(
                id = "m2",
                sessionId = "s1",
                role = MessageRole.ASSISTANT,
                content = "",
                reasoningContent = "Let me think step by step...",
                status = MessageStatus.STOPPED,
            ),
            ChatMessage(
                id = "m3",
                sessionId = "s1",
                role = MessageRole.USER,
                content = "Actually just give me a hint",
            ),
        )

        val built = OpenAiMessageBuilder.buildMessages(
            history = history,
            systemPrompt = null,
            readFileText = { null },
            readImageDataUrl = { null },
        )

        assertEquals(1, built.size)
        assertEquals("user", built[0].role)
        assertEquals(
            "Solve this puzzle\n\nActually just give me a hint",
            (built[0].content as JsonPrimitive).content,
        )
    }

    @Test
    fun `message builder merges text and image turns from the same role without losing attachments`() {
        val img = ChatAttachment(
            id = "img1",
            type = AttachmentType.IMAGE,
            displayName = "board.jpg",
            mimeType = "image/jpeg",
            localPath = "/tmp/board.jpg",
        )
        val history = listOf(
            ChatMessage(
                id = "m1",
                sessionId = "s1",
                role = MessageRole.USER,
                content = "Check this photo",
                attachments = listOf(img),
            ),
            ChatMessage(
                id = "m2",
                sessionId = "s1",
                role = MessageRole.ASSISTANT,
                content = "",
                status = MessageStatus.ERROR,
                errorMessage = "Timed out",
            ),
            ChatMessage(
                id = "m3",
                sessionId = "s1",
                role = MessageRole.USER,
                content = "Can you read the top line?",
            ),
        )

        val built = OpenAiMessageBuilder.buildMessages(
            history = history,
            systemPrompt = null,
            readFileText = { null },
            readImageDataUrl = { "data:image/jpeg;base64,BOARD" },
        )

        assertEquals(1, built.size)
        assertEquals("user", built[0].role)
        val parts = built[0].content as JsonArray
        assertEquals(2, parts.size)
        assertEquals(
            "Check this photo\n\nCan you read the top line?",
            (parts[0] as JsonObject)["text"]?.jsonPrimitive?.content,
        )
        assertEquals(
            "data:image/jpeg;base64,BOARD",
            (parts[1] as JsonObject)["image_url"]?.jsonObject?.get("url")?.jsonPrimitive?.content,
        )
    }

    @Test
    fun `message builder preserves partial stopped assistant replies so roles stay alternating`() {
        val history = listOf(
            ChatMessage(
                id = "m1",
                sessionId = "s1",
                role = MessageRole.USER,
                content = "Write a story",
            ),
            ChatMessage(
                id = "m2",
                sessionId = "s1",
                role = MessageRole.ASSISTANT,
                content = "Once upon a time",
                status = MessageStatus.STOPPED,
            ),
            ChatMessage(
                id = "m3",
                sessionId = "s1",
                role = MessageRole.USER,
                content = "Continue",
            ),
        )

        val built = OpenAiMessageBuilder.buildMessages(
            history = history,
            systemPrompt = null,
            readFileText = { null },
            readImageDataUrl = { null },
        )

        assertEquals(3, built.size)
        assertEquals(listOf("user", "assistant", "user"), built.map { it.role })
        assertEquals("Once upon a time", (built[1].content as JsonPrimitive).content)
    }

    @Test
    fun `message builder skips errored messages and handles image-only turns`() {
        val img = ChatAttachment(
            id = "img1",
            type = AttachmentType.IMAGE,
            displayName = "snap.jpg",
            mimeType = "image/jpeg",
            localPath = "/tmp/snap.jpg",
        )
        val history = listOf(
            ChatMessage(
                id = "m1",
                sessionId = "s1",
                role = MessageRole.USER,
                content = "",
                attachments = listOf(img),
            ),
            ChatMessage(
                id = "m2",
                sessionId = "s1",
                role = MessageRole.ASSISTANT,
                content = "",
                status = MessageStatus.ERROR,
                errorMessage = "Network error",
            ),
        )

        val built = OpenAiMessageBuilder.buildMessages(
            history = history,
            systemPrompt = null,
            readFileText = { null },
            readImageDataUrl = { "data:image/jpeg;base64,SNAP" },
        )

        assertEquals(1, built.size)
        val parts = built[0].content as JsonArray
        assertEquals(2, parts.size)
        assertEquals("", (parts[0] as JsonObject)["text"]?.jsonPrimitive?.content)
        assertEquals("image_url", (parts[1] as JsonObject)["type"]?.jsonPrimitive?.content)
    }
}
