package com.lanline.app.data.network

import com.lanline.app.domain.model.StreamEvent
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/**
 * Resilient SSE payload parser supporting both standard OpenAI / LM Studio streaming deltas
 * (including structured reasoning fields) and Hermes Agent custom SSE event types (e.g.
 * `tool_progress`, `tool_start`, `tool_result`, `tool_calls`).
 *
 * Never throws on unrecognized events or malformed JSON frames.
 */
object SseChunkParser {

    private val keepAliveEventTypes = setOf("ping", "heartbeat", "keepalive", "keep-alive")

    /**
     * Convenience single-event entrypoint retained for callers and tests expecting at most one event.
     */
    fun parse(eventType: String?, rawData: String): StreamEvent? =
        parseEvents(eventType, rawData).firstOrNull()

    /**
     * Parses a single SSE frame (or complete JSON fallback payload) into zero or more [StreamEvent]s.
     * Multiple events are returned when a single chunk or JSON message contains both reasoning/tool
     * metadata and visible answer text.
     */
    fun parseEvents(eventType: String?, rawData: String): List<StreamEvent> {
        val data = rawData.trim()
        if (data.isEmpty()) return emptyList()
        if (data == "[DONE]") return listOf(StreamEvent.Done)

        val normalizedType = eventType?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }

        if (normalizedType != null && normalizedType != "message") {
            return parseCustomEvent(normalizedType, data)
        }

        val jsonObject = parseJsonObjectOrNull(data) ?: return emptyList()

        extractErrorMessage(jsonObject)?.let { errorMsg ->
            return listOf(StreamEvent.Error(errorMsg))
        }

        val choices = jsonObject["choices"] as? JsonArray
        if (choices != null && choices.isNotEmpty()) {
            val firstChoice = choices[0] as? JsonObject ?: return emptyList()
            val events = mutableListOf<StreamEvent>()

            val delta = firstChoice["delta"] as? JsonObject
            if (delta != null) {
                val reasoning = delta.stringOrNull("reasoning_content")
                    ?: delta.stringOrNull("reasoning")
                if (!reasoning.isNullOrEmpty()) {
                    events.add(StreamEvent.ReasoningToken(reasoning))
                }

                val toolCalls = delta["tool_calls"] as? JsonArray
                if (toolCalls != null && toolCalls.isNotEmpty()) {
                    val toolEvents = extractToolCallEvents(toolCalls)
                    if (toolEvents.isNotEmpty()) {
                        events.addAll(toolEvents)
                    } else {
                        events.add(StreamEvent.WorkingStatus("Running tool\u2026"))
                    }
                }

                val content = delta.stringOrNull("content")
                if (!content.isNullOrEmpty()) {
                    events.add(StreamEvent.Token(content))
                }

                return events
            }

            // Fallback in case a server returns a complete `message` object (non-streaming JSON
            // or a server emitting full messages inside SSE frames).
            val message = firstChoice["message"] as? JsonObject
            if (message != null) {
                val reasoning = message.stringOrNull("reasoning_content")
                    ?: message.stringOrNull("reasoning")
                if (!reasoning.isNullOrEmpty()) {
                    events.add(StreamEvent.ReasoningToken(reasoning))
                }

                val toolCalls = message["tool_calls"] as? JsonArray
                if (toolCalls != null && toolCalls.isNotEmpty()) {
                    events.addAll(extractToolCallEvents(toolCalls))
                }

                val fallbackContent = message.stringOrNull("content")
                if (!fallbackContent.isNullOrEmpty()) {
                    events.add(StreamEvent.Token(fallbackContent))
                }
                return events
            }
            return emptyList()
        }

        // Handle Hermes / custom JSON status frames sent on the default SSE event channel.
        val bodyType = jsonObject.stringOrNull("type")?.lowercase()
        if (bodyType != null) {
            if (bodyType in keepAliveEventTypes) return emptyList()
            if (bodyType.contains("error")) {
                val msg = extractErrorMessage(jsonObject) ?: "The server reported an error."
                return listOf(StreamEvent.Error(msg))
            }
            if (bodyType.contains("thinking") || bodyType.contains("reasoning")) {
                val reasoningText = extractReasoningText(jsonObject)
                if (!reasoningText.isNullOrEmpty()) {
                    return listOf(StreamEvent.ReasoningToken(reasoningText))
                }
                return listOf(StreamEvent.WorkingStatus("Thinking\u2026"))
            }
            if (bodyType.contains("tool") || bodyType.contains("progress") || bodyType.contains("status")) {
                val activity = extractToolActivity(bodyType, jsonObject)
                return listOf(activity ?: StreamEvent.WorkingStatus())
            }
        }

        return emptyList()
    }

    private fun parseCustomEvent(eventType: String, data: String): List<StreamEvent> {
        if (eventType in keepAliveEventTypes) return emptyList()

        val jsonObject = parseJsonObjectOrNull(data)
        if (eventType == "error") {
            val msg = jsonObject?.let(::extractErrorMessage)
                ?: data.takeIf { it.isNotBlank() && it.length < 300 }
                ?: "The server reported a streaming error."
            return listOf(StreamEvent.Error(msg))
        }

        if (jsonObject != null) {
            extractErrorMessage(jsonObject)?.let { return listOf(StreamEvent.Error(it)) }

            if (eventType.contains("thinking") || eventType.contains("reasoning")) {
                val reasoningText = extractReasoningText(jsonObject)
                if (!reasoningText.isNullOrEmpty()) {
                    return listOf(StreamEvent.ReasoningToken(reasoningText))
                }
                return listOf(StreamEvent.WorkingStatus("Thinking\u2026"))
            }

            extractToolActivity(eventType, jsonObject)?.let { activity ->
                return listOf(activity)
            }
        }

        // Unrecognized custom SSE events (such as Hermes custom steps or non-JSON status frames)
        // never crash the stream and gently surface the pulsing "Working..." indicator.
        return listOf(StreamEvent.WorkingStatus())
    }

    private fun extractToolCallEvents(toolCalls: JsonArray): List<StreamEvent> {
        val events = mutableListOf<StreamEvent>()
        val seenNames = mutableSetOf<String>()
        for (item in toolCalls) {
            val obj = item as? JsonObject ?: continue
            val fnObj = obj["function"] as? JsonObject
            val rawName = fnObj?.stringOrNull("name")
                ?: obj.stringOrNull("name")
                ?: continue
            val cleanName = rawName.trim().take(MAX_TOOL_NAME_LENGTH)
            if (cleanName.isNotEmpty() && seenNames.add(cleanName)) {
                events.add(
                    StreamEvent.ToolActivity(
                        label = "Using $cleanName\u2026",
                        summary = cleanName,
                    ),
                )
            }
        }
        return events
    }

    private fun extractToolActivity(eventType: String, obj: JsonObject): StreamEvent.ToolActivity? {
        val fnObj = obj["function"] as? JsonObject
        val toolName = (
            obj.stringOrNull("tool")
                ?: obj.stringOrNull("tool_name")
                ?: obj.stringOrNull("name")
                ?: fnObj?.stringOrNull("name")
            )?.trim()?.takeIf { it.isNotEmpty() }?.take(MAX_TOOL_NAME_LENGTH)

        val message = (
            obj.stringOrNull("message")
                ?: obj.stringOrNull("summary")
                ?: obj.stringOrNull("title")
                ?: obj.stringOrNull("detail")
            )?.trim()?.takeIf { it.isNotEmpty() }?.take(MAX_SUMMARY_DETAIL_LENGTH)

        val status = (
            obj.stringOrNull("status")
                ?: obj.stringOrNull("state")
                ?: obj.stringOrNull("phase")
            )?.trim()?.takeIf { it.isNotEmpty() }?.take(40)

        if (toolName == null && message == null && status == null) {
            return null
        }

        val label = when {
            toolName != null && status.equals("done", ignoreCase = true) -> "Finished $toolName"
            toolName != null && status.equals("completed", ignoreCase = true) -> "Finished $toolName"
            toolName != null -> "Using $toolName\u2026"
            message != null -> message.take(42).let { if (message.length > 42) "$it\u2026" else it }
            status != null -> "${status.replaceFirstChar { it.uppercase() }}\u2026"
            else -> "Working\u2026"
        }

        val summary = when {
            toolName != null && message != null -> "$toolName \u2014 $message"
            toolName != null && status != null -> "$toolName \u00B7 $status"
            toolName != null -> {
                val hint = when {
                    eventType.contains("result") || eventType.contains("end") -> "completed"
                    eventType.contains("start") -> "started"
                    else -> null
                }
                if (hint != null) "$toolName \u00B7 $hint" else toolName
            }

            message != null -> message
            status != null -> status
            else -> return null
        }

        return StreamEvent.ToolActivity(label = label, summary = summary)
    }

    private fun extractReasoningText(obj: JsonObject): String? =
        obj.stringOrNull("reasoning_content")
            ?: obj.stringOrNull("reasoning")
            ?: obj.stringOrNull("thought")
            ?: obj.stringOrNull("thinking")
            ?: obj.stringOrNull("delta")
            ?: obj.stringOrNull("text")
            ?: obj.stringOrNull("content")

    private fun parseJsonObjectOrNull(data: String): JsonObject? {
        return runCatching {
            val element = OpenAiJson.instance.parseToJsonElement(data)
            element as? JsonObject
        }.getOrNull()
    }

    private fun extractErrorMessage(obj: JsonObject): String? {
        val errorElem: JsonElement = obj["error"] ?: return null
        return when (errorElem) {
            is JsonPrimitive -> errorElem.contentOrNull?.takeIf { it.isNotBlank() }
            is JsonObject -> errorElem.stringOrNull("message")
                ?: errorElem.stringOrNull("detail")
                ?: errorElem.stringOrNull("error")

            else -> null
        }
    }

    private fun JsonObject.stringOrNull(key: String): String? =
        (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull

    private const val MAX_TOOL_NAME_LENGTH = 60
    private const val MAX_SUMMARY_DETAIL_LENGTH = 120
}
