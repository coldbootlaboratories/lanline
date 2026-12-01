package com.lanline.app.data.repository

import com.lanline.app.data.local.ApiKeyStore
import com.lanline.app.data.local.ServerNodeDao
import com.lanline.app.data.local.ServerNodeEntity
import com.lanline.app.data.network.ModelsFetchResult
import com.lanline.app.data.network.OpenAiApiClient
import com.lanline.app.data.network.OpenAiJson
import com.lanline.app.domain.model.ActiveRoute
import com.lanline.app.domain.model.GenerationSettings
import com.lanline.app.domain.model.RoutingMode
import com.lanline.app.domain.model.ServerNode
import com.lanline.app.domain.util.UrlNormalizer
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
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
        val cleanName = name.trim().ifEmpty { UrlNormalizer.shortHostLabel(primaryUrl) }
        val normalizedDefaults = GenerationSettings(
            systemPrompt = defaultSystemPrompt,
            temperature = defaultTemperature,
            maxTokens = defaultMaxTokens,
        ).normalized()

        val finalModels = cachedModels ?: existing?.decodeModels().orEmpty()
        val finalCheckedAt = lastCheckedAt ?: existing?.lastCheckedAt

        val entity = ServerNodeEntity(
            id = nodeId,
            name = cleanName,
            baseUrl = primaryUrl,
            localWifiUrl = secondaryWifiUrl,
            routingMode = routingMode.name,
            defaultSystemPrompt = normalizedDefaults.systemPrompt,
            defaultTemperature = normalizedDefaults.temperature,
            defaultMaxTokens = normalizedDefaults.maxTokens,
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
        val probeNode = ServerNode(
            id = "probe",
            name = label,
            baseUrl = primaryUrl,
            localWifiUrl = secondaryWifiUrl,
            routingMode = routingMode,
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
    }
}
