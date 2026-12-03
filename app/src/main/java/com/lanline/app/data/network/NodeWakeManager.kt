package com.lanline.app.data.network

import com.lanline.app.data.repository.NodeHealthMonitor
import com.lanline.app.data.repository.NodeRepository
import com.lanline.app.domain.model.ServerNode
import com.lanline.app.domain.util.WakeOnLanPacket
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.util.concurrent.ConcurrentHashMap

enum class WakePhase {
    SENDING,
    WAITING,
    AWAKE,
    FAILED,
}

enum class WakeStrategy {
    LOCAL_WOL,
    WEBHOOK,
    NEEDS_WIFI_OR_WEBHOOK,
    NOT_CONFIGURED,
}

data class NodeWakeProgress(
    val nodeId: String,
    val phase: WakePhase,
    val methodLabel: String = "",
    val elapsedSeconds: Int = 0,
    val detail: String? = null,
) {
    val isInProgress: Boolean
        get() = phase == WakePhase.SENDING || phase == WakePhase.WAITING
}

/**
 * Coordinates waking sleeping AI servers via local Home Wi-Fi Wake-on-LAN UDP magic packets
 * and/or an optional Remote Wake Webhook routed cleanly through [TransportClient] (so Tailscale
 * webhooks work seamlessly away from home), then polls until the server responds Online.
 */
class NodeWakeManager(
    private val transportClient: TransportClient,
    private val lanReachabilityChecker: LanReachabilityChecker,
    private val nodeRepository: NodeRepository,
    private val nodeHealthMonitor: NodeHealthMonitor,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    private val sendMagicPacket: suspend (String) -> Result<Int> = ::sendUdpMagicPacket,
    private val pollIntervalMs: Long = DEFAULT_POLL_INTERVAL_MS,
    private val maxWaitSeconds: Int = DEFAULT_MAX_WAIT_SECONDS,
) {
    private val _wakeProgressByNodeId = MutableStateFlow<Map<String, NodeWakeProgress>>(emptyMap())
    val wakeProgressByNodeId: StateFlow<Map<String, NodeWakeProgress>> =
        _wakeProgressByNodeId.asStateFlow()

    private val activeJobs = ConcurrentHashMap<String, Job>()

    fun wakeNode(node: ServerNode) {
        activeJobs.remove(node.id)?.cancel()

        val mac = WakeOnLanPacket.normalizeMacAddress(node.wakeMacAddress)
        val webhook = WakeOnLanPacket.normalizeWebhookUrl(node.wakeWebhookUrl)
        val isWifi = lanReachabilityChecker.isWifiCurrentlyActive()

        val strategy = chooseWakeStrategy(
            hasMac = mac != null,
            hasWebhook = webhook != null,
            isWifiActive = isWifi,
        )

        when (strategy) {
            WakeStrategy.NOT_CONFIGURED -> {
                updateProgress(
                    NodeWakeProgress(
                        nodeId = node.id,
                        phase = WakePhase.FAILED,
                        detail = "Add a MAC address or Remote Wake Webhook in ${node.name}'s settings first.",
                    ),
                )
                return
            }

            WakeStrategy.NEEDS_WIFI_OR_WEBHOOK -> {
                updateProgress(
                    NodeWakeProgress(
                        nodeId = node.id,
                        phase = WakePhase.FAILED,
                        detail = "Wake-on-LAN only works on Home Wi-Fi. Add an optional Remote Wake Webhook in ${node.name}'s settings to wake it over Tailscale.",
                    ),
                )
                return
            }

            WakeStrategy.LOCAL_WOL,
            WakeStrategy.WEBHOOK,
            -> Unit
        }

        val job = scope.launch {
            try {
                var methodUsed = if (strategy == WakeStrategy.LOCAL_WOL) {
                    "Wake-on-LAN"
                } else {
                    "Remote Wake Webhook"
                }
                updateProgress(
                    NodeWakeProgress(
                        nodeId = node.id,
                        phase = WakePhase.SENDING,
                        methodLabel = methodUsed,
                        detail = "Sending $methodUsed signal to ${node.name}\u2026",
                    ),
                )

                val sendResult: Result<Unit> = if (strategy == WakeStrategy.LOCAL_WOL && mac != null) {
                    val wolResult = sendMagicPacket(mac)
                    if (wolResult.isSuccess) {
                        Result.success(Unit)
                    } else if (webhook != null) {
                        methodUsed = "Remote Wake Webhook"
                        updateProgress(
                            NodeWakeProgress(
                                nodeId = node.id,
                                phase = WakePhase.SENDING,
                                methodLabel = methodUsed,
                                detail = "Trying Remote Wake Webhook\u2026",
                            ),
                        )
                        triggerWakeWebhook(webhook)
                    } else {
                        Result.failure(
                            wolResult.exceptionOrNull()
                                ?: IllegalStateException("Could not broadcast Wake-on-LAN packet."),
                        )
                    }
                } else if (webhook != null) {
                    triggerWakeWebhook(webhook)
                } else {
                    Result.failure(IllegalStateException("Wake settings are incomplete."))
                }

                if (sendResult.isFailure) {
                    updateProgress(
                        NodeWakeProgress(
                            nodeId = node.id,
                            phase = WakePhase.FAILED,
                            methodLabel = methodUsed,
                            detail = sendResult.exceptionOrNull()?.message
                                ?: "Could not send wake signal to ${node.name}.",
                        ),
                    )
                    return@launch
                }

                val startedAtMs = System.currentTimeMillis()
                var nextPingAtMs = startedAtMs + INITIAL_PING_DELAY_MS

                while (isActive) {
                    val elapsedSec = ((System.currentTimeMillis() - startedAtMs) / 1_000L).toInt()
                    if (elapsedSec >= maxWaitSeconds) {
                        updateProgress(
                            NodeWakeProgress(
                                nodeId = node.id,
                                phase = WakePhase.FAILED,
                                methodLabel = methodUsed,
                                elapsedSeconds = elapsedSec,
                                detail = "$methodUsed signal sent, but ${node.name} hasn't come online after ${maxWaitSeconds}s. Check Wake-on-LAN in BIOS/OS or tap Wake again.",
                            ),
                        )
                        return@launch
                    }

                    updateProgress(
                        NodeWakeProgress(
                            nodeId = node.id,
                            phase = WakePhase.WAITING,
                            methodLabel = methodUsed,
                            elapsedSeconds = elapsedSec,
                            detail = "Waiting for ${node.name} to wake up\u2026 (${elapsedSec}s)",
                        ),
                    )

                    val now = System.currentTimeMillis()
                    if (now >= nextPingAtMs) {
                        nextPingAtMs = now + pollIntervalMs
                        val ping = nodeRepository.pingNode(node)
                        if (ping.isSuccess) {
                            val outcome = ping.getOrThrow()
                            nodeHealthMonitor.recordOnline(
                                nodeId = node.id,
                                activeRoute = outcome.activeRoute,
                                latencyMs = outcome.latencyMs,
                            )
                            runCatching { nodeRepository.refreshModelsWithRoute(node.id) }
                            updateProgress(
                                NodeWakeProgress(
                                    nodeId = node.id,
                                    phase = WakePhase.AWAKE,
                                    methodLabel = methodUsed,
                                    elapsedSeconds = elapsedSec,
                                    detail = "${node.name} is awake and ready!",
                                ),
                            )
                            delay(AWAKE_BANNER_AUTO_CLEAR_MS)
                            clearProgressIfPhase(node.id, WakePhase.AWAKE)
                            return@launch
                        }
                    }

                    delay(TICK_INTERVAL_MS)
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                updateProgress(
                    NodeWakeProgress(
                        nodeId = node.id,
                        phase = WakePhase.FAILED,
                        detail = t.message ?: "Wake attempt failed unexpectedly.",
                    ),
                )
            } finally {
                activeJobs.remove(node.id)
            }
        }
        activeJobs[node.id] = job
    }

    fun cancelWake(nodeId: String) {
        activeJobs.remove(nodeId)?.cancel()
        _wakeProgressByNodeId.update { it - nodeId }
    }

    fun dismissWakeStatus(nodeId: String) {
        val current = _wakeProgressByNodeId.value[nodeId]
        if (current != null && !current.isInProgress) {
            _wakeProgressByNodeId.update { it - nodeId }
        }
    }

    private suspend fun triggerWakeWebhook(webhookUrl: String): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val endpoint = transportClient.resolveRawHttpUrl(webhookUrl)
            val requestBuilder = Request.Builder()
                .url(endpoint.baseUrl)
                .post("{}".toRequestBody(JSON_MEDIA_TYPE))
                .header("Accept", "*/*")
            endpoint.extraHeaders.forEach { (key, value) ->
                requestBuilder.header(key, value)
            }
            val response = transportClient.standardHttpClient()
                .newCall(requestBuilder.build())
                .execute()
            response.use { resp ->
                if (resp.isSuccessful) {
                    Result.success(Unit)
                } else {
                    Result.failure(
                        OpenAiApiClient.ApiException(
                            message = "Wake webhook returned HTTP ${resp.code}.",
                            isConnectivityError = false,
                        ),
                    )
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Result.failure(
                OpenAiApiClient.ApiException(
                    message = NetworkErrorMapper.fromThrowable(t),
                    cause = t,
                    isConnectivityError = true,
                ),
            )
        }
    }

    private fun updateProgress(progress: NodeWakeProgress) {
        _wakeProgressByNodeId.update { it + (progress.nodeId to progress) }
    }

    private fun clearProgressIfPhase(nodeId: String, expectedPhase: WakePhase) {
        _wakeProgressByNodeId.update { current ->
            if (current[nodeId]?.phase == expectedPhase) current - nodeId else current
        }
    }

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        private const val TICK_INTERVAL_MS = 1_000L
        private const val INITIAL_PING_DELAY_MS = 2_000L
        const val DEFAULT_POLL_INTERVAL_MS = 3_000L
        const val DEFAULT_MAX_WAIT_SECONDS = 60
        private const val AWAKE_BANNER_AUTO_CLEAR_MS = 4_000L

        internal fun chooseWakeStrategy(
            hasMac: Boolean,
            hasWebhook: Boolean,
            isWifiActive: Boolean,
        ): WakeStrategy = when {
            isWifiActive && hasMac -> WakeStrategy.LOCAL_WOL
            hasWebhook -> WakeStrategy.WEBHOOK
            hasMac -> WakeStrategy.NEEDS_WIFI_OR_WEBHOOK
            else -> WakeStrategy.NOT_CONFIGURED
        }

        internal suspend fun sendUdpMagicPacket(macAddress: String): Result<Int> =
            withContext(Dispatchers.IO) {
                runCatching {
                    val payload = WakeOnLanPacket.buildMagicPacket(macAddress)
                    val targets = LinkedHashSet<InetAddress>()
                    runCatching {
                        val interfaces = NetworkInterface.getNetworkInterfaces()
                        while (interfaces != null && interfaces.hasMoreElements()) {
                            val iface = interfaces.nextElement()
                            if (!iface.isUp || iface.isLoopback) continue
                            iface.interfaceAddresses.forEach { ifaceAddr ->
                                val broadcast = ifaceAddr.broadcast
                                if (broadcast is Inet4Address) {
                                    targets.add(broadcast)
                                }
                            }
                        }
                    }
                    targets.add(InetAddress.getByName("255.255.255.255"))

                    var sentCount = 0
                    DatagramSocket().use { socket ->
                        socket.broadcast = true
                        repeat(2) { burstIdx ->
                            targets.forEach { addr ->
                                runCatching {
                                    val packet = DatagramPacket(
                                        payload,
                                        payload.size,
                                        addr,
                                        WakeOnLanPacket.DEFAULT_WOL_PORT,
                                    )
                                    socket.send(packet)
                                    sentCount++
                                }
                            }
                            if (burstIdx == 0) {
                                delay(150L)
                            }
                        }
                    }
                    if (sentCount == 0) {
                        error("Could not send Wake-on-LAN broadcast on this Wi-Fi network.")
                    }
                    sentCount
                }
            }
    }
}
