package com.lanline.app.data.repository

import com.lanline.app.data.network.NetworkErrorMapper
import com.lanline.app.data.network.OpenAiApiClient
import com.lanline.app.domain.model.ActiveRoute
import com.lanline.app.domain.model.NodeHealth
import com.lanline.app.domain.model.NodeHealthReducer
import com.lanline.app.domain.model.NodeReachability
import com.lanline.app.domain.model.RoutingMode
import com.lanline.app.domain.model.ServerNode
import com.lanline.app.domain.model.TailscaleState
import com.lanline.app.domain.util.TailscaleAddressDetector
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

data class NodePingOutcome(
    val activeRoute: ActiveRoute? = null,
    val latencyMs: Long? = null,
)

/**
 * Foreground-only reachability monitor for saved LANline servers.
 *
 * - Sends an initial ping wave when LANline opens or returns to the foreground (after a short
 *   settle pause when waking from background/Doze so radios and sockets wake cleanly).
 * - Confirms transient glitches (timeouts, dropped sockets) with one quick fresh-connection retry
 *   (and a rate-limited Tailscale socket nudge if applicable) before flipping a healthy server red,
 *   while still marking definitive failures (connection refused, API key errors, airplane mode)
 *   offline immediately.
 * - Uses gentle 60-second heartbeats for healthy servers and faster stepped recovery checks
 *   (15s -> 30s -> 60s) for offline servers while in the foreground and not streaming.
 * - Cancels all polling immediately when LANline moves to the background (zero battery drain).
 */
class NodeHealthMonitor(
    private val nodesFlow: Flow<List<ServerNode>>,
    private val isInForeground: StateFlow<Boolean>,
    private val isStreamRunning: StateFlow<Boolean>,
    private val tailscaleState: StateFlow<TailscaleState>,
    private val networkChangeCount: StateFlow<Long>,
    private val pingNode: suspend (ServerNode) -> Result<NodePingOutcome>,
    private val hasActiveNetwork: () -> Boolean = { true },
    private val onTransientTailscaleTimeout: () -> Unit = {},
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    private val clockMs: () -> Long = { System.currentTimeMillis() },
    private val pollIntervalMs: Long = DEFAULT_POLL_INTERVAL_MS,
    private val offlineInitialRetryMs: Long = DEFAULT_OFFLINE_INITIAL_RETRY_MS,
    private val offlineSecondRetryMs: Long = DEFAULT_OFFLINE_SECOND_RETRY_MS,
    private val transientConfirmDelayMs: Long = DEFAULT_TRANSIENT_CONFIRM_DELAY_MS,
    private val foregroundResumeSettleDelayMs: Long = FOREGROUND_RESUME_SETTLE_DELAY_MS,
    private val foregroundResumeDebounceMs: Long = FOREGROUND_RESUME_DEBOUNCE_MS,
    private val networkSettleDelayMs: Long = NETWORK_SETTLE_DELAY_MS,
) {

    private data class NodeConnectionSignature(
        val baseUrl: String,
        val localWifiUrl: String?,
        val routingMode: RoutingMode,
        val hasApiKey: Boolean,
    )

    private val started = AtomicBoolean(false)
    private val latestNodes = MutableStateFlow<List<ServerNode>>(emptyList())
    private val _healthByNodeId = MutableStateFlow<Map<String, NodeHealth>>(emptyMap())
    val healthByNodeId: StateFlow<Map<String, NodeHealth>> = _healthByNodeId.asStateFlow()

    private val inFlightNodeIds = ConcurrentHashMap.newKeySet<String>()
    private val lastSignatures = ConcurrentHashMap<String, NodeConnectionSignature>()

    @Volatile
    private var hasEnteredForegroundOnce = false
    @Volatile
    private var hasBeenBackgrounded = false
    private var foregroundLoopJob: Job? = null
    private var networkReprobeJob: Job? = null

    fun start() {
        if (!started.compareAndSet(false, true)) return

        scope.launch {
            nodesFlow.collect { nodes ->
                handleNodesUpdated(nodes)
            }
        }

        scope.launch {
            isInForeground.collect { inForeground ->
                if (inForeground) {
                    val resumeFromBackground = hasBeenBackgrounded
                    hasEnteredForegroundOnce = true
                    startForegroundLoop(settleBeforePing = resumeFromBackground)
                } else {
                    if (hasEnteredForegroundOnce) {
                        hasBeenBackgrounded = true
                    }
                    stopForegroundLoop()
                }
            }
        }

        scope.launch {
            tailscaleState
                .map { state ->
                    when (state) {
                        is TailscaleState.Connected -> 1
                        is TailscaleState.Disconnected -> 2
                        is TailscaleState.NeedsLogin -> 3
                        is TailscaleState.Error -> 4
                        is TailscaleState.Starting -> 5
                    }
                }
                .distinctUntilChanged()
                .drop(1)
                .collect { stateCode ->
                    // Ignore transient Starting transitions; re-ping once Tailscale settles.
                    if (stateCode != 5 && isInForeground.value && !isStreamRunning.value) {
                        pingNodesAsync(latestNodes.value, onlyIfStaleMs = null)
                    }
                }
        }

        scope.launch {
            networkChangeCount
                .drop(1)
                .collect {
                    if (!isInForeground.value) return@collect
                    networkReprobeJob?.cancel()
                    // If all network radios just dropped (Airplane mode / Wi-Fi + data off),
                    // reflect offline promptly without waiting for a settle delay.
                    if (!hasActiveNetwork()) {
                        if (!isStreamRunning.value) {
                            pingNodesAsync(latestNodes.value, onlyIfStaleMs = null)
                        }
                        return@collect
                    }
                    networkReprobeJob = scope.launch {
                        delay(networkSettleDelayMs)
                        if (isInForeground.value && !isStreamRunning.value) {
                            pingNodesAsync(latestNodes.value, onlyIfStaleMs = null)
                        }
                    }
                }
        }
    }

    /**
     * Triggers a ping wave for saved nodes whose health status is unknown or stale.
     * Offline nodes use a shorter stale window ([offlineMaxAgeMs]) and show a brief checking
     * indicator so opening the Server Picker or Server Nodes screen immediately re-verifies them.
     */
    fun pingAllIfStale(
        maxAgeMs: Long = DEFAULT_STALE_AGE_MS,
        offlineMaxAgeMs: Long = DEFAULT_OFFLINE_STALE_AGE_MS,
    ) {
        val nodes = latestNodes.value
        if (nodes.isEmpty()) return
        scope.launch {
            val now = clockMs()
            val currentHealth = _healthByNodeId.value
            val targets = nodes.mapNotNull { node ->
                val existing = currentHealth[node.id]
                val effectiveMaxAge = if (existing?.status == NodeReachability.OFFLINE) {
                    offlineMaxAgeMs
                } else {
                    maxAgeMs
                }
                val isStale = existing == null || existing.isStale(nowMs = now, maxAgeMs = effectiveMaxAge)
                if (isStale) {
                    Triple(node, effectiveMaxAge, existing?.status == NodeReachability.OFFLINE)
                } else {
                    null
                }
            }
            if (targets.isEmpty()) return@launch

            coroutineScope {
                targets.forEach { (node, effectiveMaxAge, showChecking) ->
                    launch {
                        pingSingleNode(
                            node = node,
                            forceCheckingState = showChecking,
                            onlyIfStaleMs = effectiveMaxAge,
                        )
                    }
                }
            }
        }
    }

    /**
     * Records an immediate live ONLINE observation from a real request (e.g., manual model
     * refresh or active chat stream response).
     */
    fun recordOnline(
        nodeId: String,
        activeRoute: ActiveRoute? = null,
        latencyMs: Long? = null,
    ) {
        if (nodeId.isBlank()) return
        val now = clockMs()
        _healthByNodeId.update { current ->
            current + (
                nodeId to NodeHealthReducer.onCheckSucceeded(
                    nowMs = now,
                    latencyMs = latencyMs,
                    activeRoute = activeRoute,
                )
                )
        }
    }

    /**
     * Records an immediate live OFFLINE observation from a connectivity failure.
     */
    fun recordOffline(
        nodeId: String,
        detail: String? = null,
    ) {
        if (nodeId.isBlank()) return
        val now = clockMs()
        _healthByNodeId.update { current ->
            current + (
                nodeId to NodeHealthReducer.onCheckFailed(
                    nowMs = now,
                    detail = detail,
                    previous = current[nodeId],
                )
                )
        }
    }

    internal fun nextPollIntervalFor(health: NodeHealth?): Long {
        if (health == null || health.status != NodeReachability.OFFLINE) {
            return pollIntervalMs
        }
        return when {
            health.consecutiveFailures <= 1 -> minOf(offlineInitialRetryMs, pollIntervalMs)
            health.consecutiveFailures == 2 -> minOf(offlineSecondRetryMs, pollIntervalMs)
            else -> pollIntervalMs
        }
    }

    private fun handleNodesUpdated(nodes: List<ServerNode>) {
        latestNodes.value = nodes
        val validIds = nodes.mapTo(HashSet(nodes.size)) { it.id }

        // Remove stale entries for deleted servers.
        _healthByNodeId.update { current ->
            if (current.keys.all { it in validIds }) current else current.filterKeys { it in validIds }
        }
        lastSignatures.keys.retainAll(validIds)

        val nodesToPing = mutableListOf<ServerNode>()
        val changedConfigIds = hashSetOf<String>()

        for (node in nodes) {
            val sig = NodeConnectionSignature(
                baseUrl = node.baseUrl,
                localWifiUrl = node.localWifiUrl,
                routingMode = node.routingMode,
                hasApiKey = node.hasApiKey,
            )
            val prev = lastSignatures.put(node.id, sig)
            if (prev == null) {
                nodesToPing += node
            } else if (prev != sig) {
                nodesToPing += node
                changedConfigIds += node.id
            }
        }

        if (nodesToPing.isNotEmpty() && isInForeground.value && !isStreamRunning.value) {
            scope.launch {
                coroutineScope {
                    nodesToPing.forEach { node ->
                        val configChanged = node.id in changedConfigIds
                        launch {
                            pingSingleNode(
                                node = node,
                                forceCheckingState = configChanged,
                                onlyIfStaleMs = if (configChanged) null else foregroundResumeDebounceMs,
                            )
                        }
                    }
                }
            }
        }
    }

    private fun startForegroundLoop(settleBeforePing: Boolean) {
        foregroundLoopJob?.cancel()
        foregroundLoopJob = scope.launch {
            // Brief settle pause when waking from background/Doze so Android radios settle.
            if (settleBeforePing && foregroundResumeSettleDelayMs > 0L) {
                delay(foregroundResumeSettleDelayMs)
            }
            if (!isInForeground.value) return@launch

            if (!isStreamRunning.value) {
                pingNodesSuspending(
                    nodes = latestNodes.value,
                    onlyIfStaleMs = foregroundResumeDebounceMs,
                )
            }

            while (isActive && isInForeground.value) {
                val waitMs = computeNextWakeDelayMs()
                delay(waitMs)
                if (!isInForeground.value) break
                if (!isStreamRunning.value) {
                    pingDueNodesSuspending(latestNodes.value)
                }
            }
        }
    }

    private fun stopForegroundLoop() {
        foregroundLoopJob?.cancel()
        foregroundLoopJob = null
        networkReprobeJob?.cancel()
        networkReprobeJob = null
    }

    private fun computeNextWakeDelayMs(): Long {
        if (isStreamRunning.value) {
            return minOf(offlineInitialRetryMs, pollIntervalMs).coerceAtLeast(MIN_POLL_WAIT_MS)
        }
        val nodes = latestNodes.value
        if (nodes.isEmpty()) return pollIntervalMs.coerceAtLeast(MIN_POLL_WAIT_MS)

        val now = clockMs()
        val currentHealth = _healthByNodeId.value
        var minDelay = pollIntervalMs

        for (node in nodes) {
            val health = currentHealth[node.id]
            val interval = nextPollIntervalFor(health)
            val remaining = if (health == null || health.checkedAtMs <= 0L) {
                interval
            } else {
                val elapsed = (now - health.checkedAtMs).coerceAtLeast(0L)
                (interval - elapsed).coerceAtLeast(MIN_POLL_WAIT_MS)
            }
            if (remaining < minDelay) {
                minDelay = remaining
            }
        }
        return minDelay.coerceAtLeast(MIN_POLL_WAIT_MS)
    }

    private suspend fun pingDueNodesSuspending(nodes: List<ServerNode>) {
        if (nodes.isEmpty()) return
        val now = clockMs()
        val currentHealth = _healthByNodeId.value
        val dueNodes = nodes.filter { node ->
            val existing = currentHealth[node.id]
            val interval = nextPollIntervalFor(existing)
            existing == null || existing.isStale(nowMs = now, maxAgeMs = interval)
        }
        if (dueNodes.isEmpty()) return

        coroutineScope {
            dueNodes.forEach { node ->
                launch {
                    pingSingleNode(
                        node = node,
                        forceCheckingState = false,
                        onlyIfStaleMs = null,
                    )
                }
            }
        }
    }

    private fun pingNodesAsync(
        nodes: List<ServerNode>,
        onlyIfStaleMs: Long?,
    ) {
        if (nodes.isEmpty()) return
        scope.launch {
            pingNodesSuspending(nodes = nodes, onlyIfStaleMs = onlyIfStaleMs)
        }
    }

    private suspend fun pingNodesSuspending(
        nodes: List<ServerNode>,
        onlyIfStaleMs: Long?,
    ) {
        if (nodes.isEmpty()) return
        val now = clockMs()
        val currentHealth = _healthByNodeId.value
        val targets = if (onlyIfStaleMs == null) {
            nodes
        } else {
            nodes.filter { node ->
                val existing = currentHealth[node.id]
                existing == null || existing.isStale(nowMs = now, maxAgeMs = onlyIfStaleMs)
            }
        }
        if (targets.isEmpty()) return

        coroutineScope {
            targets.forEach { node ->
                launch {
                    pingSingleNode(
                        node = node,
                        forceCheckingState = false,
                        onlyIfStaleMs = onlyIfStaleMs,
                    )
                }
            }
        }
    }

    private suspend fun pingSingleNode(
        node: ServerNode,
        forceCheckingState: Boolean,
        onlyIfStaleMs: Long? = null,
    ) {
        if (!inFlightNodeIds.add(node.id)) return
        val startedAtMs = clockMs()
        try {
            if (onlyIfStaleMs != null) {
                val existing = _healthByNodeId.value[node.id]
                if (existing != null && !existing.isStale(nowMs = startedAtMs, maxAgeMs = onlyIfStaleMs)) {
                    return
                }
            }

            // If all radios are off (Airplane mode / no Wi-Fi or cellular), mark offline immediately.
            if (!hasActiveNetwork()) {
                commitOfflineIfNotSuperseded(
                    nodeId = node.id,
                    startedAtMs = startedAtMs,
                    finishedAtMs = clockMs(),
                    detail = "No network",
                )
                return
            }

            val priorHealth = _healthByNodeId.value[node.id]
            _healthByNodeId.update { current ->
                val next = NodeHealthReducer.onCheckStarted(
                    previous = current[node.id],
                    forceCheckingState = forceCheckingState,
                )
                if (current[node.id] == next) current else current + (node.id to next)
            }

            var result = pingNode(node)

            // Confirm transient glitches (timeouts, dropped sockets, Doze wakeups) once on a fresh
            // connection before flipping a healthy or initializing node red. Already-offline nodes
            // and definitive errors (connection refused, auth errors, Tailscale off) skip retries.
            if (result.isFailure && shouldConfirmTransientFailure(node, priorHealth, startedAtMs, result.exceptionOrNull())) {
                if (mayUseTailscale(node) && tailscaleState.value is TailscaleState.Connected) {
                    runCatching { onTransientTailscaleTimeout() }
                }
                if (transientConfirmDelayMs > 0L) {
                    delay(transientConfirmDelayMs)
                }
                if (!isInForeground.value || isStreamRunning.value || latestNodes.value.none { it.id == node.id }) {
                    return
                }
                val midCheck = _healthByNodeId.value[node.id]
                if (midCheck != null && midCheck.checkedAtMs > startedAtMs) {
                    return
                }
                if (!hasActiveNetwork()) {
                    commitOfflineIfNotSuperseded(
                        nodeId = node.id,
                        startedAtMs = startedAtMs,
                        finishedAtMs = clockMs(),
                        detail = "No network",
                    )
                    return
                }
                result = pingNode(node)
            }

            // Skip committing if the node was deleted while this ping was in flight.
            if (latestNodes.value.none { it.id == node.id }) return

            val finishedAtMs = clockMs()
            result.onSuccess { outcome ->
                _healthByNodeId.update { current ->
                    current + (
                        node.id to NodeHealthReducer.onCheckSucceeded(
                            nowMs = finishedAtMs,
                            latencyMs = outcome.latencyMs,
                            activeRoute = outcome.activeRoute,
                        )
                        )
                }
            }.onFailure { err ->
                val shortReason = (err as? OpenAiApiClient.ApiException)?.shortReason ?: "Offline"
                commitOfflineIfNotSuperseded(
                    nodeId = node.id,
                    startedAtMs = startedAtMs,
                    finishedAtMs = finishedAtMs,
                    detail = shortReason,
                )
            }
        } catch (ce: CancellationException) {
            throw ce
        } finally {
            inFlightNodeIds.remove(node.id)
        }
    }

    private fun shouldConfirmTransientFailure(
        node: ServerNode,
        priorHealth: NodeHealth?,
        startedAtMs: Long,
        error: Throwable?,
    ): Boolean {
        // Don't double-ping servers already known to be offline (avoids hammering sleeping PCs).
        if (priorHealth?.status == NodeReachability.OFFLINE) return false
        if (!hasActiveNetwork()) return false
        if (!isInForeground.value || isStreamRunning.value) return false
        val current = _healthByNodeId.value[node.id]
        if (current != null && current.checkedAtMs > startedAtMs) return false

        return when (error) {
            is OpenAiApiClient.ApiException -> error.isTransient
            null -> false
            else -> NetworkErrorMapper.isTransientThrowable(error)
        }
    }

    private fun commitOfflineIfNotSuperseded(
        nodeId: String,
        startedAtMs: Long,
        finishedAtMs: Long,
        detail: String?,
    ) {
        _healthByNodeId.update { current ->
            val existing = current[nodeId]
            // Never overwrite a newer live result (e.g. a real reply that succeeded mid-ping).
            if (existing != null && existing.checkedAtMs > startedAtMs) {
                current
            } else {
                current + (
                    nodeId to NodeHealthReducer.onCheckFailed(
                        nowMs = finishedAtMs,
                        detail = detail,
                        previous = existing,
                    )
                    )
            }
        }
    }

    private fun mayUseTailscale(node: ServerNode): Boolean = when (node.routingMode) {
        RoutingMode.DIRECT_LAN -> false
        RoutingMode.TAILSCALE -> true
        RoutingMode.AUTO -> node.isDualPaired || TailscaleAddressDetector.isTailscaleAddress(node.baseUrl)
    }

    companion object {
        const val DEFAULT_POLL_INTERVAL_MS = 60_000L
        const val DEFAULT_OFFLINE_INITIAL_RETRY_MS = 15_000L
        const val DEFAULT_OFFLINE_SECOND_RETRY_MS = 30_000L
        const val DEFAULT_TRANSIENT_CONFIRM_DELAY_MS = 1_500L
        const val FOREGROUND_RESUME_SETTLE_DELAY_MS = 350L
        const val FOREGROUND_RESUME_DEBOUNCE_MS = 8_000L
        const val NETWORK_SETTLE_DELAY_MS = 1_500L
        const val DEFAULT_STALE_AGE_MS = 10_000L
        const val DEFAULT_OFFLINE_STALE_AGE_MS = 2_000L
        private const val MIN_POLL_WAIT_MS = 1_000L
    }
}
