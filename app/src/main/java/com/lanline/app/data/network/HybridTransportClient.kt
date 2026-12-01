package com.lanline.app.data.network

import com.lanline.app.domain.model.ActiveRoute
import com.lanline.app.domain.model.RoutingMode
import com.lanline.app.domain.model.ServerNode
import com.lanline.app.domain.util.TailscaleAddressDetector
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import okhttp3.OkHttpClient

/**
 * Combines [DirectLanTransportClient] and [TailscaleTsnetTransportClient] behind the single
 * [TransportClient] contract with automatic Home Wi-Fi / Tailscale switching for dual-paired nodes.
 *
 * Dual-paired servers (both Tailscale primary [ServerNode.baseUrl] and [ServerNode.localWifiUrl]):
 * - [RoutingMode.AUTO]: Prefers direct Home Wi-Fi whenever on Wi-Fi and reachable (~2–15 ms on
 *   home LAN), and automatically switches to Tailscale when away from home or on cellular.
 * - [RoutingMode.DIRECT_LAN]: Always uses [ServerNode.localWifiUrl] directly over local Wi-Fi.
 * - [RoutingMode.TAILSCALE]: Always uses [ServerNode.baseUrl] through embedded `tsnet`.
 *
 * Single-address servers keep full Milestone 2 behavior:
 * - [RoutingMode.AUTO]: Routes Tailscale IPs (`100.64.0.0/10`, `fd7a:115c:a1e0::/48`) and
 *   `*.ts.net` hostnames through `tsnet`, and all other URLs directly over LAN.
 * - [RoutingMode.DIRECT_LAN] / [RoutingMode.TAILSCALE]: Forces the selected transport.
 */
class HybridTransportClient(
    private val directLanTransport: TransportClient,
    private val tailscaleTransport: TransportClient,
    private val lanReachabilityChecker: LanReachabilityChecker = AlwaysUnreachableLanChecker,
) : TransportClient {

    override val transportName: String = "Hybrid (LAN + Embedded Tailscale)"

    private val _activeRouteByNodeId = MutableStateFlow<Map<String, ActiveRoute>>(emptyMap())
    override val activeRouteByNodeId: StateFlow<Map<String, ActiveRoute>> =
        _activeRouteByNodeId.asStateFlow()

    /**
     * Static check for single-address nodes (and forced modes). For dual-paired nodes in
     * [RoutingMode.AUTO], runtime reachability decides between Home Wi-Fi and Tailscale.
     */
    fun shouldUseTailscale(node: ServerNode): Boolean = when (node.routingMode) {
        RoutingMode.DIRECT_LAN -> false
        RoutingMode.TAILSCALE -> true
        RoutingMode.AUTO -> TailscaleAddressDetector.isTailscaleAddress(node.baseUrl)
    }

    override suspend fun resolveEndpoint(node: ServerNode): ResolvedEndpoint {
        val localWifi = node.localWifiUrl?.trim()?.takeIf { it.isNotEmpty() }

        val resolved = if (localWifi != null) {
            when (node.routingMode) {
                RoutingMode.DIRECT_LAN -> {
                    directLanTransport.resolveEndpoint(node.copy(baseUrl = localWifi))
                }

                RoutingMode.TAILSCALE -> {
                    tailscaleTransport.resolveEndpoint(node)
                }

                RoutingMode.AUTO -> {
                    if (lanReachabilityChecker.isLocalEndpointReachable(localWifi)) {
                        directLanTransport.resolveEndpoint(node.copy(baseUrl = localWifi))
                    } else {
                        tailscaleTransport.resolveEndpoint(node)
                    }
                }
            }
        } else {
            if (shouldUseTailscale(node)) {
                tailscaleTransport.resolveEndpoint(node)
            } else {
                directLanTransport.resolveEndpoint(node)
            }
        }

        recordActiveRoute(node.id, resolved.activeRoute)
        return resolved
    }

    override suspend fun resolveFallbackEndpoint(
        node: ServerNode,
        failedEndpoint: ResolvedEndpoint,
    ): ResolvedEndpoint? {
        val localWifi = node.localWifiUrl?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        if (node.routingMode != RoutingMode.AUTO) return null
        if (failedEndpoint.activeRoute != ActiveRoute.DIRECT_WIFI) return null

        // Local Wi-Fi dropped or became unreachable mid-transition — clear LAN cache and fail over
        // cleanly to the primary Tailscale address.
        lanReachabilityChecker.invalidate(localWifi)
        val fallback = tailscaleTransport.resolveEndpoint(node)
        recordActiveRoute(node.id, fallback.activeRoute)
        return fallback
    }

    override suspend fun resolveHealthCheckEndpoint(node: ServerNode): ResolvedEndpoint {
        val localWifi = node.localWifiUrl?.trim()?.takeIf { it.isNotEmpty() }

        val resolved = if (localWifi != null) {
            when (node.routingMode) {
                RoutingMode.DIRECT_LAN -> {
                    directLanTransport.resolveHealthCheckEndpoint(node.copy(baseUrl = localWifi))
                }

                RoutingMode.TAILSCALE -> {
                    tailscaleTransport.resolveHealthCheckEndpoint(node)
                }

                RoutingMode.AUTO -> {
                    // Refresh cached LAN reachability on periodic pings so waking up or powering
                    // off a home machine is reflected immediately on the next check.
                    lanReachabilityChecker.invalidate(localWifi)
                    if (lanReachabilityChecker.isLocalEndpointReachable(localWifi)) {
                        directLanTransport.resolveHealthCheckEndpoint(node.copy(baseUrl = localWifi))
                    } else {
                        tailscaleTransport.resolveHealthCheckEndpoint(node)
                    }
                }
            }
        } else {
            if (shouldUseTailscale(node)) {
                tailscaleTransport.resolveHealthCheckEndpoint(node)
            } else {
                directLanTransport.resolveHealthCheckEndpoint(node)
            }
        }

        recordActiveRoute(node.id, resolved.activeRoute)
        return resolved
    }

    override suspend fun resolveHealthCheckFallbackEndpoint(
        node: ServerNode,
        failedEndpoint: ResolvedEndpoint,
    ): ResolvedEndpoint? {
        val localWifi = node.localWifiUrl?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        if (node.routingMode != RoutingMode.AUTO) return null

        return when (failedEndpoint.activeRoute) {
            ActiveRoute.DIRECT_WIFI -> {
                lanReachabilityChecker.invalidate(localWifi)
                // If Tailscale is disconnected/unavailable, return null so the original Wi-Fi
                // error isn't masked behind "Tailscale off".
                val fallback = runCatching {
                    tailscaleTransport.resolveHealthCheckEndpoint(node)
                }.getOrNull() ?: return null
                recordActiveRoute(node.id, fallback.activeRoute)
                fallback
            }

            ActiveRoute.TAILSCALE -> {
                // If the initial quick LAN probe missed during Wi-Fi power-save while on Home
                // Wi-Fi and Tailscale timed out, fall back once to the direct Home Wi-Fi address.
                if (!lanReachabilityChecker.isWifiCurrentlyActive()) return null
                lanReachabilityChecker.invalidate(localWifi)
                val fallback = directLanTransport.resolveHealthCheckEndpoint(node.copy(baseUrl = localWifi))
                recordActiveRoute(node.id, fallback.activeRoute)
                fallback
            }
        }
    }

    override fun standardHttpClient(): OkHttpClient = tailscaleTransport.standardHttpClient()

    override fun healthCheckHttpClient(): OkHttpClient = tailscaleTransport.healthCheckHttpClient()

    override fun healthCheckHttpClient(route: ActiveRoute): OkHttpClient = when (route) {
        ActiveRoute.DIRECT_WIFI -> directLanTransport.healthCheckHttpClient(route)
        ActiveRoute.TAILSCALE -> tailscaleTransport.healthCheckHttpClient(route)
    }

    override fun streamingHttpClient(): OkHttpClient = tailscaleTransport.streamingHttpClient()

    private fun recordActiveRoute(nodeId: String, route: ActiveRoute) {
        if (nodeId.isBlank() || nodeId.startsWith(PROBE_NODE_ID_PREFIX)) return
        _activeRouteByNodeId.update { current ->
            if (current[nodeId] == route) current else current + (nodeId to route)
        }
    }

    companion object {
        const val PROBE_NODE_ID_PREFIX = "probe"

        private val AlwaysUnreachableLanChecker = object : LanReachabilityChecker {
            override suspend fun isLocalEndpointReachable(url: String): Boolean = false
            override fun invalidate(url: String?) = Unit
        }
    }
}
