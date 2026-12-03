package com.lanline.app.data.network

import com.lanline.app.data.local.UserPreferences
import com.lanline.app.domain.model.ActiveRoute
import com.lanline.app.domain.model.ModelLoadState
import com.lanline.app.domain.model.ModelRuntimeInfo
import com.lanline.app.domain.model.ServerNode
import com.lanline.app.domain.model.StreamEvent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okio.BufferedSource
import java.io.IOException
import java.net.SocketTimeoutException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class ModelsFetchResult(
    val models: List<String>,
    val activeRoute: ActiveRoute,
    val modelRuntimeById: Map<String, ModelRuntimeInfo> = emptyMap(),
)

data class NodePingResult(
    val activeRoute: ActiveRoute,
    val latencyMs: Long,
    val modelCount: Int,
)

/**
 * OpenAI-compatible HTTP + SSE client for LM Studio (`:1234/v1`) and Hermes Agent (`:8642/v1`).
 *
 * All network calls flow exclusively through the injected [TransportClient].
 */
class OpenAiApiClient(
    private val transportClient: TransportClient,
) {

    val activeRouteByNodeId: StateFlow<Map<String, ActiveRoute>>
        get() = transportClient.activeRouteByNodeId

    /**
     * Fetches the list of available model IDs from `GET <baseUrl>/models`.
     */
    suspend fun fetchModels(
        node: ServerNode,
        apiKey: String?,
    ): Result<List<String>> = fetchModelsWithRoute(node, apiKey).map { it.models }

    /**
     * Fetches available models and reports which concrete [ActiveRoute] (`Home Wi-Fi` or `Tailscale`)
     * served the request. Automatically fails over once to Tailscale if a dual-paired node's direct
     * Wi-Fi connection fails before receiving a response.
     *
     * Also performs an optional, best-effort probe against LM Studio's `GET /api/v0/models` on the
     * exact same resolved endpoint to enrich loaded-model status and context window lengths; non-LM
     * Studio servers (404 / unsupported) are silently ignored.
     */
    suspend fun fetchModelsWithRoute(
        node: ServerNode,
        apiKey: String?,
    ): Result<ModelsFetchResult> = withContext(Dispatchers.IO) {
        try {
            var endpoint = transportClient.resolveEndpoint(node)
            val response = try {
                executeModelsCall(endpoint, apiKey)
            } catch (ioEx: IOException) {
                val fallback = transportClient.resolveFallbackEndpoint(node, endpoint)
                    ?: throw ioEx
                endpoint = fallback
                executeModelsCall(endpoint, apiKey)
            }

            response.use { resp ->
                val bodyString = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(
                        ApiException(
                            message = NetworkErrorMapper.fromHttpStatus(resp.code, bodyString),
                            isConnectivityError = NetworkErrorMapper.isConnectivityHttpStatus(resp.code),
                            shortReason = NetworkErrorMapper.shortReasonForHttpStatus(resp.code, bodyString),
                        ),
                    )
                }

                val parsed = OpenAiJson.instance.decodeFromString<ModelsResponseDto>(bodyString)
                val models = parsed.data
                    .map { it.id.trim() }
                    .filter { it.isNotEmpty() }
                    .distinct()

                val baseHints = buildMap<String, ModelRuntimeInfo> {
                    parsed.data.forEach { item ->
                        val cleanId = item.id.trim()
                        val ctx = item.parsedContextLength()
                        if (cleanId.isNotEmpty() && ctx != null) {
                            put(
                                cleanId,
                                ModelRuntimeInfo(
                                    id = cleanId,
                                    loadState = ModelLoadState.UNKNOWN,
                                    maxContextLength = ctx,
                                ),
                            )
                        }
                    }
                }
                val lmStudioRuntime = probeLmStudioModelsOnEndpoint(endpoint, apiKey)
                val mergedRuntime = if (lmStudioRuntime.isEmpty()) {
                    baseHints
                } else {
                    baseHints + lmStudioRuntime
                }

                Result.success(
                    ModelsFetchResult(
                        models = models,
                        activeRoute = endpoint.activeRoute,
                        modelRuntimeById = mergedRuntime,
                    ),
                )
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (apiEx: ApiException) {
            Result.failure(apiEx)
        } catch (t: Throwable) {
            Result.failure(
                ApiException(
                    message = NetworkErrorMapper.fromThrowable(t),
                    cause = t,
                    isConnectivityError = true,
                    shortReason = NetworkErrorMapper.shortReasonForThrowable(t),
                ),
            )
        }
    }

    /**
     * Lightweight, optional probe for LM Studio model runtime status (`loaded` / `not-loaded`,
     * allocated context length). Never throws and returns an empty map on non-LM-Studio servers.
     */
    suspend fun probeModelRuntime(
        node: ServerNode,
        apiKey: String?,
    ): Map<String, ModelRuntimeInfo> = withContext(Dispatchers.IO) {
        try {
            val endpoint = transportClient.resolveHealthCheckEndpoint(node)
            probeLmStudioModelsOnEndpoint(endpoint, apiKey)
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            emptyMap()
        }
    }

    private suspend fun probeLmStudioModelsOnEndpoint(
        endpoint: ResolvedEndpoint,
        apiKey: String?,
    ): Map<String, ModelRuntimeInfo> {
        val url = deriveLmStudioModelsUrl(endpoint.baseUrl) ?: return emptyMap()
        return try {
            val requestBuilder = Request.Builder()
                .url(url)
                .get()
                .header("Accept", "application/json")
                .header("Connection", "close")
            applyHeaders(requestBuilder, endpoint.extraHeaders, apiKey)
            val call = transportClient.healthCheckHttpClient(endpoint.activeRoute)
                .newCall(requestBuilder.build())
            call.await().use { resp ->
                if (!resp.isSuccessful) return emptyMap()
                val body = resp.body?.string().orEmpty()
                if (body.isBlank()) return emptyMap()
                parseLmStudioModelsResponse(body)
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            emptyMap()
        }
    }

    /**
     * Lightweight, fast-timeout reachability ping against `GET <baseUrl>/models`.
     * Flows strictly through [TransportClient], forces fresh non-keep-alive connections, and
     * supports bidirectional failover on dual-paired Auto nodes.
     */
    suspend fun pingNode(
        node: ServerNode,
        apiKey: String?,
    ): Result<NodePingResult> = withContext(Dispatchers.IO) {
        val startedAtMs = System.currentTimeMillis()
        try {
            var endpoint = transportClient.resolveHealthCheckEndpoint(node)
            var response = try {
                executeModelsCall(
                    endpoint = endpoint,
                    apiKey = apiKey,
                    useHealthCheckClient = true,
                )
            } catch (ioEx: IOException) {
                val fallback = transportClient.resolveHealthCheckFallbackEndpoint(node, endpoint)
                    ?: throw ioEx
                endpoint = fallback
                executeModelsCall(
                    endpoint = endpoint,
                    apiKey = apiKey,
                    useHealthCheckClient = true,
                )
            }

            // If the Tailscale loopback proxy returned 502/504 (connectivity/timeout), try the
            // alternate route once if one is available (e.g. Home Wi-Fi on a dual-paired server).
            if (!response.isSuccessful && (response.code == 502 || response.code == 504)) {
                val fallback = transportClient.resolveHealthCheckFallbackEndpoint(node, endpoint)
                if (fallback != null) {
                    response.close()
                    endpoint = fallback
                    response = executeModelsCall(
                        endpoint = endpoint,
                        apiKey = apiKey,
                        useHealthCheckClient = true,
                    )
                }
            }

            response.use { resp ->
                val bodyString = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(
                        ApiException(
                            message = NetworkErrorMapper.fromHttpStatus(resp.code, bodyString),
                            isConnectivityError = NetworkErrorMapper.isConnectivityHttpStatus(resp.code),
                            shortReason = NetworkErrorMapper.shortReasonForHttpStatus(resp.code, bodyString),
                            isTransient = NetworkErrorMapper.isTransientHttpStatus(resp.code, bodyString),
                        ),
                    )
                }

                val modelCount = runCatching {
                    OpenAiJson.instance.decodeFromString<ModelsResponseDto>(bodyString).data
                        .count { it.id.isNotBlank() }
                }.getOrDefault(0)
                val latencyMs = (System.currentTimeMillis() - startedAtMs).coerceAtLeast(1L)
                Result.success(
                    NodePingResult(
                        activeRoute = endpoint.activeRoute,
                        latencyMs = latencyMs,
                        modelCount = modelCount,
                    ),
                )
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (apiEx: ApiException) {
            Result.failure(apiEx)
        } catch (t: Throwable) {
            Result.failure(
                ApiException(
                    message = NetworkErrorMapper.fromThrowable(t),
                    cause = t,
                    isConnectivityError = true,
                    shortReason = NetworkErrorMapper.shortReasonForThrowable(t),
                    isTransient = NetworkErrorMapper.isTransientThrowable(t),
                ),
            )
        }
    }

    private suspend fun executeModelsCall(
        endpoint: ResolvedEndpoint,
        apiKey: String?,
        useHealthCheckClient: Boolean = false,
    ): Response {
        val requestBuilder = Request.Builder()
            .url("${endpoint.baseUrl}/models")
            .get()
            .header("Accept", "application/json")
        if (useHealthCheckClient) {
            // Avoid reusing half-open keep-alive sockets closed by LM Studio (~5s) or Android Doze.
            requestBuilder.header("Connection", "close")
        }
        applyHeaders(requestBuilder, endpoint.extraHeaders, apiKey)
        val client = if (useHealthCheckClient) {
            transportClient.healthCheckHttpClient(endpoint.activeRoute)
        } else {
            transportClient.standardHttpClient()
        }
        val call = client.newCall(requestBuilder.build())
        return call.await()
    }

    /**
     * Streams a chat completion from `POST <baseUrl>/chat/completions` with `"stream": true`.
     *
     * Handles standard `text/event-stream` SSE responses (including Hermes custom event types)
     * as well as `application/json` fallback responses if a backend ignores `stream: true`.
     * Automatically fails over once to Tailscale if a dual-paired node's direct Wi-Fi connect
     * fails before receiving a response. Cancelling collection immediately cancels the active call.
     */
    fun streamChatCompletion(
        node: ServerNode,
        apiKey: String?,
        model: String,
        messages: List<ApiChatMessage>,
        temperature: Double? = null,
        maxTokens: Int? = null,
        readTimeoutSeconds: Int = UserPreferences.DEFAULT_STREAM_READ_TIMEOUT_SECONDS,
    ): Flow<StreamEvent> = flow {
        val payload = OpenAiJson.instance.encodeToString(
            ChatCompletionRequestDto(
                model = model,
                messages = messages,
                stream = true,
                temperature = temperature,
                maxTokens = maxTokens,
            ),
        )

        val streamClient = transportClient.streamingHttpClient(readTimeoutSeconds)

        fun buildCall(endpoint: ResolvedEndpoint): Call {
            val requestBuilder = Request.Builder()
                .url("${endpoint.baseUrl}/chat/completions")
                .post(payload.toRequestBody(JSON_MEDIA_TYPE))
                .header("Accept", "text/event-stream, application/json")
                .header("Cache-Control", "no-cache")
            applyHeaders(requestBuilder, endpoint.extraHeaders, apiKey)
            return streamClient.newCall(requestBuilder.build())
        }

        val activeCallRef = AtomicReference<Call?>(null)
        val streamCompleted = AtomicBoolean(false)
        var receivedResponseHeaders = false
        var activeCallStartedAtMs = 0L

        coroutineScope {
            // Runs on a separate IO thread the moment coroutine cancellation begins (unlike
            // Job.invokeOnCompletion, which waits until blocking socket reads finish).
            val cancelWatcher = launch(start = CoroutineStart.UNDISPATCHED) {
                try {
                    awaitCancellation()
                } finally {
                    if (!streamCompleted.get()) {
                        activeCallRef.get()?.cancel()
                    }
                }
            }

            try {
                val primaryEndpoint = transportClient.resolveEndpoint(node)
                val primaryCall = buildCall(primaryEndpoint)
                activeCallRef.set(primaryCall)
                activeCallStartedAtMs = System.currentTimeMillis()

                val response = try {
                    primaryCall.await()
                } catch (ioEx: IOException) {
                    if (!currentCoroutineContext().isActive || primaryCall.isCanceled()) {
                        throw CancellationException("Stream cancelled", ioEx)
                    }
                    if (isSilenceReadTimeout(ioEx, receivedResponseHeaders, activeCallStartedAtMs, readTimeoutSeconds)) {
                        throw ioEx
                    }
                    val fallbackEndpoint = transportClient.resolveFallbackEndpoint(node, primaryEndpoint)
                        ?: throw ioEx
                    emit(StreamEvent.WorkingStatus("Switching to Tailscale\u2026"))
                    val fallbackCall = buildCall(fallbackEndpoint)
                    activeCallRef.set(fallbackCall)
                    activeCallStartedAtMs = System.currentTimeMillis()
                    fallbackCall.await()
                }

                receivedResponseHeaders = true

                response.use { resp ->
                    if (!resp.isSuccessful) {
                        val errorBody = runCatching { resp.body?.string() }.getOrNull()
                        emit(
                            StreamEvent.Error(
                                message = NetworkErrorMapper.fromHttpStatus(resp.code, errorBody),
                                isConnectivityError = NetworkErrorMapper.isConnectivityHttpStatus(resp.code),
                                shortReason = NetworkErrorMapper.shortReasonForHttpStatus(resp.code, errorBody),
                            ),
                        )
                        return@use
                    }

                    val body = resp.body
                    if (body == null) {
                        emit(StreamEvent.Error("The server returned an empty response."))
                        return@use
                    }

                    val contentType = resp.header("Content-Type").orEmpty().lowercase()
                    if (contentType.contains("application/json")) {
                        emitJsonCompletion(body.string()) { emit(it) }
                    } else {
                        readSseOrJsonSource(body.source()) { event ->
                            emit(event)
                        }
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (apiEx: ApiException) {
                emit(
                    StreamEvent.Error(
                        message = apiEx.message,
                        isConnectivityError = apiEx.isConnectivityError,
                        shortReason = apiEx.shortReason,
                    ),
                )
            } catch (t: Throwable) {
                val currentCall = activeCallRef.get()
                if (!currentCoroutineContext().isActive || currentCall?.isCanceled() == true) {
                    throw CancellationException("Stream cancelled", t)
                }
                if (isSilenceReadTimeout(t, receivedResponseHeaders, activeCallStartedAtMs, readTimeoutSeconds)) {
                    emit(
                        StreamEvent.Error(
                            message = NetworkErrorMapper.forStreamSilenceTimeout(readTimeoutSeconds),
                            isConnectivityError = true,
                            shortReason = "Timed out",
                        ),
                    )
                } else {
                    emit(
                        StreamEvent.Error(
                            message = NetworkErrorMapper.fromThrowable(t),
                            isConnectivityError = true,
                            shortReason = NetworkErrorMapper.shortReasonForThrowable(t),
                        ),
                    )
                }
            } finally {
                streamCompleted.set(true)
                cancelWatcher.cancel()
                activeCallRef.get()?.cancel()
            }
        }
    }.flowOn(Dispatchers.IO)

    private fun isSilenceReadTimeout(
        throwable: Throwable,
        receivedResponseHeaders: Boolean,
        callStartedAtMs: Long,
        readTimeoutSeconds: Int,
    ): Boolean {
        if (readTimeoutSeconds <= 0) return false
        var current: Throwable? = throwable
        var isSocketTimeout = false
        var depth = 0
        while (current != null && depth < 6) {
            if (current is SocketTimeoutException) {
                isSocketTimeout = true
                break
            }
            current = if (current.cause === current) null else current.cause
            depth++
        }
        if (!isSocketTimeout) return false
        if (receivedResponseHeaders) return true
        val msg = current?.message?.lowercase().orEmpty()
        if (msg.contains("connect")) return false
        val elapsedMs = (System.currentTimeMillis() - callStartedAtMs).coerceAtLeast(0L)
        val timeoutMs = readTimeoutSeconds * 1_000L
        return elapsedMs >= (timeoutMs - 1_000L).coerceAtLeast(500L)
    }

    private fun applyHeaders(
        builder: Request.Builder,
        extraHeaders: Map<String, String>,
        apiKey: String?,
    ) {
        extraHeaders.forEach { (key, value) ->
            builder.header(key, value)
        }
        val cleanKey = apiKey?.trim().orEmpty()
        if (cleanKey.isNotEmpty()) {
            builder.header("Authorization", "Bearer $cleanKey")
        }
    }

    private suspend fun Call.await(): Response = suspendCancellableCoroutine { cont ->
        cont.invokeOnCancellation {
            cancel()
        }
        enqueue(
            object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (cont.isActive) {
                        cont.resumeWithException(e)
                    }
                }

                override fun onResponse(call: Call, response: Response) {
                    if (cont.isActive) {
                        cont.resume(response)
                    } else {
                        response.close()
                    }
                }
            },
        )
    }

    class ApiException(
        override val message: String,
        cause: Throwable? = null,
        val isConnectivityError: Boolean = true,
        val shortReason: String? = null,
        val isTransient: Boolean = false,
    ) : Exception(message, cause)

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        /**
         * Derives LM Studio's `GET /api/v0/models` URL from a resolved OpenAI `/v1` endpoint URL.
         * Preserves embedded Tailscale loopback proxy paths (`http://127.0.0.1:<port>/proxy/v1` ->
         * `http://127.0.0.1:<port>/proxy/api/v0/models`) as well as reverse-proxy subpaths.
         */
        internal fun deriveLmStudioModelsUrl(endpointBaseUrl: String): String? {
            val trimmed = endpointBaseUrl.trim().trimEnd('/')
            if (trimmed.isEmpty()) return null
            if (!trimmed.endsWith("/v1", ignoreCase = true)) return null
            return trimmed.dropLast(3) + "/api/v0/models"
        }

        internal fun parseLmStudioModelsResponse(rawJson: String): Map<String, ModelRuntimeInfo> {
            val parsed = runCatching {
                OpenAiJson.instance.decodeFromString<LmStudioModelsResponseDto>(rawJson)
            }.getOrNull() ?: return emptyMap()

            return buildMap {
                parsed.data.forEach { item ->
                    val cleanId = item.id.trim()
                    if (cleanId.isEmpty()) return@forEach
                    val state = when (item.state?.trim()?.lowercase()) {
                        "loaded" -> ModelLoadState.LOADED
                        "not-loaded", "unloaded" -> ModelLoadState.NOT_LOADED
                        else -> ModelLoadState.UNKNOWN
                    }
                    put(
                        cleanId,
                        ModelRuntimeInfo(
                            id = cleanId,
                            loadState = state,
                            loadedContextLength = OpenAiJson.parseFlexiblePositiveInt(item.loadedContextLength),
                            maxContextLength = OpenAiJson.parseFlexiblePositiveInt(item.maxContextLength),
                            quantization = item.quantization?.trim()?.takeIf { it.isNotEmpty() },
                            modelType = item.type?.trim()?.takeIf { it.isNotEmpty() },
                        ),
                    )
                }
            }
        }

        internal suspend fun emitJsonCompletion(
            rawJson: String,
            emit: suspend (StreamEvent) -> Unit,
        ) {
            val events = SseChunkParser.parseEvents(eventType = null, rawData = rawJson)
            var terminalEmitted = false
            for (event in events) {
                emit(event)
                if (event is StreamEvent.Done || event is StreamEvent.Error) {
                    terminalEmitted = true
                    break
                }
            }
            if (!terminalEmitted) {
                emit(StreamEvent.Done)
            }
        }

        /**
         * Reads a W3C Server-Sent Events stream line-by-line from [source] and invokes [emit]
         * for each parsed [StreamEvent]. Also falls back cleanly to single-object JSON parsing
         * if a server sends raw JSON without an `application/json` Content-Type header.
         */
        internal suspend fun readSseOrJsonSource(
            source: BufferedSource,
            emit: suspend (StreamEvent) -> Unit,
        ) {
            var currentEventType: String? = null
            val dataLines = mutableListOf<String>()
            var sawAnySseLine = false
            var finished = false

            suspend fun dispatchPendingEvent(): Boolean {
                if (dataLines.isEmpty()) {
                    currentEventType = null
                    return false
                }
                val payload = dataLines.joinToString("\n")
                val type = currentEventType
                currentEventType = null
                dataLines.clear()

                val parsedEvents = SseChunkParser.parseEvents(eventType = type, rawData = payload)
                if (parsedEvents.isEmpty()) return false
                for (event in parsedEvents) {
                    emit(event)
                    if (event is StreamEvent.Done || event is StreamEvent.Error) {
                        return true
                    }
                }
                return false
            }

            while (true) {
                val line = source.readUtf8Line() ?: break

                // Fallback: if the very first non-blank line is raw JSON rather than SSE,
                // read the rest of the body and parse it as a non-streaming JSON completion.
                if (!sawAnySseLine && line.isNotBlank() && line.trimStart().startsWith("{")) {
                    val remaining = source.readUtf8()
                    emitJsonCompletion(line + "\n" + remaining, emit)
                    finished = true
                    break
                }

                if (line.isEmpty()) {
                    if (dispatchPendingEvent()) {
                        finished = true
                        break
                    }
                    continue
                }

                sawAnySseLine = true

                // SSE comment line
                if (line.startsWith(":")) continue

                val colonIndex = line.indexOf(':')
                val fieldName: String
                val fieldValue: String
                if (colonIndex >= 0) {
                    fieldName = line.substring(0, colonIndex)
                    val afterColon = line.substring(colonIndex + 1)
                    fieldValue = if (afterColon.startsWith(" ")) afterColon.substring(1) else afterColon
                } else {
                    fieldName = line
                    fieldValue = ""
                }

                when (fieldName) {
                    "event" -> currentEventType = fieldValue
                    "data" -> dataLines.add(fieldValue)
                    // "id", "retry", or unknown SSE fields are safely ignored.
                }
            }

            if (!finished) {
                finished = dispatchPendingEvent()
            }
            if (!finished) {
                emit(StreamEvent.Done)
            }
        }
    }
}
