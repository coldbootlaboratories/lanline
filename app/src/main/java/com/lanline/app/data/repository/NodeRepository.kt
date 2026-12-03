package com.lanline.app.data.repository

import com.lanline.app.data.local.ApiKeyStore
import com.lanline.app.data.local.ServerNodeDao
import com.lanline.app.data.local.ServerNodeEntity
import com.lanline.app.data.network.ModelsFetchResult
import com.lanline.app.data.network.OpenAiApiClient
import com.lanline.app.data.network.OpenAiJson
import com.lanline.app.domain.model.ActiveRoute
import com.lanline.app.domain.model.GenerationSettings
import com.lanline.app.domain.model.ModelLoadState
import com.lanline.app.domain.model.ModelRuntimeInfo
import com.lanline.app.domain.model.RoutingMode
import com.lanline.app.domain.model.ServerNode
import com.lanline.app.domain.util.TailscaleAddressDetector
import com.lanline.app.domain.util.UrlNormalizer
import com.lanline.app.domain.util.WakeOnLanPacket
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.encodeToString
import java.util.UUID

sealed interface ApiKeyUpdate {
    data object KeepExisting : ApiKeyUpdate
    data class Replace(val apiKey: String) : ApiKeyUpdate
    data object Clear : ApiKeyUpdate
}

data class RouteProbeStatus(
    val ok: Boolean,
    val errorMessage: String? = null,
)

data class DualConnectionTestOutcome(
    val models: List<String>,
    val activeRoute: ActiveRoute,
    val wifiStatus: RouteProbeStatus? = null,
    val tailscaleStatus: RouteProbeStatus? = null,
)

class NodeRepository(
    private val serverNodeDao: ServerNodeDao,
    private val apiKeyStore: ApiKeyStore,
    private val apiClient: OpenAiApiClient,
) {

    @Volatile
    private var healthMonitor: NodeHealthMonitor? = null

    fun attachHealthMonitor(monitor: NodeHealthMonitor) {
        healthMonitor = monitor
    }

    val activeRouteByNodeId: StateFlow<Map<String, ActiveRoute>> = apiClient.activeRouteByNodeId

    private val _modelRuntimeByNodeId =
        MutableStateFlow<Map<String, Map<String, ModelRuntimeInfo>>>(emptyMap())
    val modelRuntimeByNodeId: StateFlow<Map<String, Map<String, ModelRuntimeInfo>>> =
        _modelRuntimeByNodeId.asStateFlow()

    fun getModelRuntimeInfo(nodeId: String, modelId: String): ModelRuntimeInfo? =
        _modelRuntimeByNodeId.value[nodeId]?.get(modelId)

    /**
     * Optimistically marks [modelId] as [ModelLoadState.LOADED] once a real stream begins
     * producing tokens, keeping LM Studio badges fresh without extra network traffic.
     */
    fun markModelLoadedOptimistically(nodeId: String, modelId: String) {
        if (nodeId.isBlank() || modelId.isBlank()) return
        _modelRuntimeByNodeId.update { current ->
            val nodeMap = current[nodeId] ?: return@update current
            val existing = nodeMap[modelId] ?: return@update current
            if (existing.loadState == ModelLoadState.LOADED) return@update current
            current + (nodeId to (nodeMap + (modelId to existing.copy(loadState = ModelLoadState.LOADED))))
        }
    }

    /**
     * Quietly probes optional LM Studio runtime metadata (`loaded` / `not-loaded` and context size)
     * for [nodeId]. Non-LM-Studio servers safely return nothing.
     */
    suspend fun refreshModelRuntimeQuietly(nodeId: String) {
        val node = getNode(nodeId) ?: return
        val apiKey = apiKeyStore.getKey(nodeId)
        val runtime = apiClient.probeModelRuntime(node, apiKey)
        if (runtime.isNotEmpty()) {
            _modelRuntimeByNodeId.update { current ->
                current + (nodeId to runtime)
            }
        }
    }

    val nodes: Flow<List<ServerNode>> = combine(
        serverNodeDao.observeAll(),
        apiKeyStore.storedKeyNodeIds,
    ) { entities, keyNodeIds ->
        entities.map { entity -> entity.toDomain(hasApiKey = entity.id in keyNodeIds) }
    }

    suspend fun getNode(id: String): ServerNode? {
        val entity = serverNodeDao.getById(id) ?: return null
        val hasKey = id in apiKeyStore.storedKeyNodeIds.first()
        return entity.toDomain(hasApiKey = hasKey)
    }

    suspend fun getApiKey(nodeId: String): String? = apiKeyStore.getKey(nodeId)

    suspend fun saveNode(
        existingId: String?,
        name: String,
        rawTailscaleUrl: String,
        rawLocalWifiUrl: String = "",
        routingMode: RoutingMode = RoutingMode.AUTO,
        defaultSystemPrompt: String? = null,
        defaultTemperature: Double? = null,
        defaultMaxTokens: Int? = null,
        wakeMacAddress: String? = null,
        wakeWebhookUrl: String? = null,
        apiKeyUpdate: ApiKeyUpdate,
        cachedModels: List<String>? = null,
        lastCheckedAt: Long? = null,
    ): ServerNode {
        val now = System.currentTimeMillis()
        val existing = existingId?.let { serverNodeDao.getById(it) }
        val nodeId = existing?.id ?: UUID.randomUUID().toString()

        val (primaryUrl, secondaryWifiUrl) = resolveStoredUrls(
            rawTailscaleUrl = rawTailscaleUrl,
            rawLocalWifiUrl = rawLocalWifiUrl,
        )
        val effectiveRoutingMode = resolveEffectiveRoutingMode(
            rawTailscaleUrl = rawTailscaleUrl,
            rawLocalWifiUrl = rawLocalWifiUrl,
            requestedMode = routingMode,
        )
        val cleanName = name.trim().ifEmpty { UrlNormalizer.shortHostLabel(primaryUrl) }
        val normalizedDefaults = GenerationSettings(
            systemPrompt = defaultSystemPrompt,
            temperature = defaultTemperature,
            maxTokens = defaultMaxTokens,
        ).normalized()
        val normalizedMac = WakeOnLanPacket.normalizeMacAddress(wakeMacAddress)
        val normalizedWebhook = WakeOnLanPacket.normalizeWebhookUrl(wakeWebhookUrl)

        val finalModels = cachedModels ?: existing?.decodeModels().orEmpty()
        val finalCheckedAt = lastCheckedAt ?: existing?.lastCheckedAt

        val entity = ServerNodeEntity(
            id = nodeId,
            name = cleanName,
            baseUrl = primaryUrl,
            localWifiUrl = secondaryWifiUrl,
            routingMode = effectiveRoutingMode.name,
            defaultSystemPrompt = normalizedDefaults.systemPrompt,
            defaultTemperature = normalizedDefaults.temperature,
            defaultMaxTokens = normalizedDefaults.maxTokens,
            wakeMacAddress = normalizedMac,
            wakeWebhookUrl = normalizedWebhook,
            cachedModelsJson = encodeModels(finalModels),
            lastCheckedAt = finalCheckedAt,
            createdAt = existing?.createdAt ?: now,
            updatedAt = now,
        )
        serverNodeDao.upsert(entity)

        when (apiKeyUpdate) {
            ApiKeyUpdate.KeepExisting -> Unit
            ApiKeyUpdate.Clear -> apiKeyStore.deleteKey(nodeId)
            is ApiKeyUpdate.Replace -> apiKeyStore.saveKey(nodeId, apiKeyUpdate.apiKey)
        }

        val hasKey = when (apiKeyUpdate) {
            ApiKeyUpdate.KeepExisting -> nodeId in apiKeyStore.storedKeyNodeIds.first()
            ApiKeyUpdate.Clear -> false
            is ApiKeyUpdate.Replace -> apiKeyUpdate.apiKey.trim().isNotEmpty()
        }

        return entity.toDomain(hasApiKey = hasKey)
    }

    /**
     * Tests connectivity and fetches models for the editor form.
     *
     * When both a Tailscale address and a Home Wi-Fi address are filled in under [RoutingMode.AUTO],
     * tests both paths concurrently so you can verify your dual-paired setup immediately.
     */
    suspend fun testConnection(
        name: String,
        rawTailscaleUrl: String,
        rawLocalWifiUrl: String = "",
        routingMode: RoutingMode = RoutingMode.AUTO,
        apiKey: String?,
    ): Result<DualConnectionTestOutcome> {
        val normalizedTs = rawTailscaleUrl.trim().takeIf { it.isNotEmpty() }
            ?.let(UrlNormalizer::normalizeBaseUrl)
        val normalizedWifi = rawLocalWifiUrl.trim().takeIf { it.isNotEmpty() }
            ?.let(UrlNormalizer::normalizeBaseUrl)
        val label = name.trim().ifEmpty { "Test Server" }

        if (normalizedTs != null && normalizedWifi != null && routingMode == RoutingMode.AUTO) {
            return coroutineScope {
                val wifiDeferred = async {
                    withTimeoutOrNull(DUAL_TEST_WIFI_TIMEOUT_MS) {
                        apiClient.fetchModelsWithRoute(
                            node = ServerNode(
                                id = "probe-wifi",
                                name = label,
                                baseUrl = normalizedWifi,
                                routingMode = RoutingMode.DIRECT_LAN,
                            ),
                            apiKey = apiKey,
                        )
                    } ?: Result.failure(
                        OpenAiApiClient.ApiException("Home Wi-Fi unreachable from this network"),
                    )
                }
                val tsDeferred = async {
                    apiClient.fetchModelsWithRoute(
                        node = ServerNode(
                            id = "probe-ts",
                            name = label,
                            baseUrl = normalizedTs,
                            routingMode = RoutingMode.TAILSCALE,
                        ),
                        apiKey = apiKey,
                    )
                }

                val wifiResult = wifiDeferred.await()
                val tsResult = tsDeferred.await()

                val wifiStatus = RouteProbeStatus(
                    ok = wifiResult.isSuccess,
                    errorMessage = wifiResult.exceptionOrNull()?.message,
                )
                val tsStatus = RouteProbeStatus(
                    ok = tsResult.isSuccess,
                    errorMessage = tsResult.exceptionOrNull()?.message,
                )

                when {
                    wifiResult.isSuccess -> {
                        val models = wifiResult.getOrThrow().models.ifEmpty {
                            tsResult.getOrNull()?.models.orEmpty()
                        }
                        Result.success(
                            DualConnectionTestOutcome(
                                models = models,
                                activeRoute = ActiveRoute.DIRECT_WIFI,
                                wifiStatus = wifiStatus,
                                tailscaleStatus = tsStatus,
                            ),
                        )
                    }

                    tsResult.isSuccess -> {
                        Result.success(
                            DualConnectionTestOutcome(
                                models = tsResult.getOrThrow().models,
                                activeRoute = ActiveRoute.TAILSCALE,
                                wifiStatus = wifiStatus,
                                tailscaleStatus = tsStatus,
                            ),
                        )
                    }

                    else -> {
                        val wifiErr = wifiStatus.errorMessage ?: "Home Wi-Fi unreachable"
                        val tsErr = tsStatus.errorMessage ?: "Tailscale unreachable"
                        Result.failure(
                            OpenAiApiClient.ApiException(
                                "Neither route could connect.\nHome Wi-Fi: $wifiErr\nTailscale: $tsErr",
                            ),
                        )
                    }
                }
            }
        }

        val (primaryUrl, secondaryWifiUrl) = resolveStoredUrls(
            rawTailscaleUrl = rawTailscaleUrl,
            rawLocalWifiUrl = rawLocalWifiUrl,
        )
        val effectiveRoutingMode = resolveEffectiveRoutingMode(
            rawTailscaleUrl = rawTailscaleUrl,
            rawLocalWifiUrl = rawLocalWifiUrl,
            requestedMode = routingMode,
        )
        val probeNode = ServerNode(
            id = "probe",
            name = label,
            baseUrl = primaryUrl,
            localWifiUrl = secondaryWifiUrl,
            routingMode = effectiveRoutingMode,
        )
        return apiClient.fetchModelsWithRoute(probeNode, apiKey).map { res ->
            DualConnectionTestOutcome(
                models = res.models,
                activeRoute = res.activeRoute,
            )
        }
    }

    suspend fun pingNode(node: ServerNode): Result<NodePingOutcome> {
        val apiKey = apiKeyStore.getKey(node.id)
        return apiClient.pingNode(node, apiKey).map { res ->
            NodePingOutcome(
                activeRoute = res.activeRoute,
                latencyMs = res.latencyMs,
            )
        }
    }

    suspend fun refreshModels(nodeId: String): Result<List<String>> =
        refreshModelsWithRoute(nodeId).map { it.models }

    suspend fun refreshModelsWithRoute(nodeId: String): Result<ModelsFetchResult> {
        val node = getNode(nodeId)
            ?: return Result.failure(IllegalStateException("Server node no longer exists."))
        val apiKey = apiKeyStore.getKey(nodeId)
        val startedAtMs = System.currentTimeMillis()
        val result = apiClient.fetchModelsWithRoute(node, apiKey)
        result.onSuccess { fetch ->
            val now = System.currentTimeMillis()
            val latencyMs = (now - startedAtMs).coerceAtLeast(1L)
            healthMonitor?.recordOnline(
                nodeId = nodeId,
                activeRoute = fetch.activeRoute,
                latencyMs = latencyMs,
            )
            _modelRuntimeByNodeId.update { current ->
                if (fetch.modelRuntimeById.isEmpty()) {
                    current - nodeId
                } else {
                    current + (nodeId to fetch.modelRuntimeById)
                }
            }
            serverNodeDao.updateCachedModels(
                id = nodeId,
                modelsJson = encodeModels(fetch.models),
                checkedAt = now,
                updatedAt = now,
            )
        }.onFailure { err ->
            val shortReason = (err as? OpenAiApiClient.ApiException)?.shortReason ?: "Offline"
            healthMonitor?.recordOffline(nodeId = nodeId, detail = shortReason)
        }
        return result
    }

    suspend fun deleteNode(nodeId: String) {
        serverNodeDao.deleteById(nodeId)
        apiKeyStore.deleteKey(nodeId)
        _modelRuntimeByNodeId.update { it - nodeId }
    }

    private fun ServerNodeEntity.toDomain(hasApiKey: Boolean): ServerNode = ServerNode(
        id = id,
        name = name,
        baseUrl = baseUrl,
        localWifiUrl = localWifiUrl,
        routingMode = runCatching { RoutingMode.valueOf(routingMode) }.getOrDefault(RoutingMode.AUTO),
        defaultSystemPrompt = defaultSystemPrompt,
        defaultTemperature = defaultTemperature,
        defaultMaxTokens = defaultMaxTokens,
        wakeMacAddress = wakeMacAddress,
        wakeWebhookUrl = wakeWebhookUrl,
        cachedModels = decodeModels(),
        hasApiKey = hasApiKey,
        lastCheckedAt = lastCheckedAt,
        createdAt = createdAt,
        updatedAt = updatedAt,
    )

    private fun ServerNodeEntity.decodeModels(): List<String> = runCatching {
        OpenAiJson.instance.decodeFromString<List<String>>(cachedModelsJson)
    }.getOrDefault(emptyList())

    private fun encodeModels(models: List<String>): String =
        OpenAiJson.instance.encodeToString(models)

    companion object {
        private const val DUAL_TEST_WIFI_TIMEOUT_MS = 2_500L

        internal fun resolveStoredUrls(
            rawTailscaleUrl: String,
            rawLocalWifiUrl: String,
        ): Pair<String, String?> {
            val ts = rawTailscaleUrl.trim().takeIf { it.isNotEmpty() }
                ?.let(UrlNormalizer::normalizeBaseUrl)
            val wifi = rawLocalWifiUrl.trim().takeIf { it.isNotEmpty() }
                ?.let(UrlNormalizer::normalizeBaseUrl)
            return when {
                ts != null && wifi != null -> ts to wifi
                ts != null -> ts to null
                wifi != null -> wifi to null
                else -> "" to null
            }
        }

        /**
         * Preserves explicit Tailscale intent when a user enters a short MagicDNS machine name
         * (e.g. `desktop:1234`) or custom tailnet domain solely in the Tailscale Address box
         * while leaving Routing Mode on [RoutingMode.AUTO].
         */
        internal fun resolveEffectiveRoutingMode(
            rawTailscaleUrl: String,
            rawLocalWifiUrl: String,
            requestedMode: RoutingMode,
        ): RoutingMode {
            if (requestedMode != RoutingMode.AUTO) return requestedMode
            val ts = rawTailscaleUrl.trim().takeIf { it.isNotEmpty() }
                ?.let(UrlNormalizer::normalizeBaseUrl)
            val wifi = rawLocalWifiUrl.trim().takeIf { it.isNotEmpty() }
                ?.let(UrlNormalizer::normalizeBaseUrl)
            return if (
                ts != null &&
                wifi == null &&
                !TailscaleAddressDetector.isTailscaleAddress(ts) &&
                !isPrivateLanIpAddress(ts)
            ) {
                RoutingMode.TAILSCALE
            } else {
                requestedMode
            }
        }

        private fun isPrivateLanIpAddress(normalizedUrl: String): Boolean {
            val host = runCatching { java.net.URI(normalizedUrl).host?.trim().orEmpty() }
                .getOrDefault("")
            val parts = host.split('.')
            if (parts.size != 4) return false
            val octets = parts.map { it.toIntOrNull() ?: return false }
            if (octets.any { it !in 0..255 }) return false
            return when {
                octets[0] == 10 -> true
                octets[0] == 127 -> true
                octets[0] == 192 && octets[1] == 168 -> true
                octets[0] == 172 && octets[1] in 16..31 -> true
                else -> false
            }
        }
    }
}
