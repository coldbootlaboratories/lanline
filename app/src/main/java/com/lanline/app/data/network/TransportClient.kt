package com.lanline.app.data.network

import com.lanline.app.domain.model.ActiveRoute
import com.lanline.app.domain.model.ServerNode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/**
 * Resolved network target returned by a [TransportClient] for a given [ServerNode].
 *
 * In Milestone 1 ([DirectLanTransportClient]), [baseUrl] is the node's direct LAN HTTP/HTTPS URL.
 * In Milestone 2, an embedded Go `tsnet` transport resolves Tailscale targets to a local
 * loopback proxy URL (`http://127.0.0.1:<port>/proxy/...`), and dual-paired servers automatically
 * prefer local Home Wi-Fi when reachable and fall back seamlessly to Tailscale away from home.
 */
data class ResolvedEndpoint(
    val baseUrl: String,
    val extraHeaders: Map<String, String> = emptyMap(),
    val activeRoute: ActiveRoute = ActiveRoute.DIRECT_WIFI,
)

private val EmptyActiveRouteFlow: StateFlow<Map<String, ActiveRoute>> =
    MutableStateFlow(emptyMap())

/**
 * Pluggable transport boundary through which ALL network calls in LANline must pass.
 */
interface TransportClient {
    val transportName: String

    /**
     * Live map of the most recent active route (`Home Wi-Fi` or `Tailscale`) resolved per server node ID.
     */
    val activeRouteByNodeId: StateFlow<Map<String, ActiveRoute>>
        get() = EmptyActiveRouteFlow

    /**
     * Resolves the concrete base URL and optional transport-level headers for [node].
     */
    suspend fun resolveEndpoint(node: ServerNode): ResolvedEndpoint

    /**
     * Resolves an arbitrary HTTP/HTTPS URL (such as an optional Remote Wake Webhook) through
     * the appropriate transport without appending `/v1` to the path.
     */
    suspend fun resolveRawHttpUrl(rawUrl: String): ResolvedEndpoint =
        ResolvedEndpoint(baseUrl = rawUrl.trim(), activeRoute = ActiveRoute.DIRECT_WIFI)

    /**
     * Optional failover hook invoked when a pre-response connection attempt fails on [failedEndpoint]
     * (for example, walking out of Home Wi-Fi range right as a request starts).
     * Returns an alternate [ResolvedEndpoint] to retry once, or `null` if no fallback exists.
     */
    suspend fun resolveFallbackEndpoint(
        node: ServerNode,
        failedEndpoint: ResolvedEndpoint,
    ): ResolvedEndpoint? = null

    /**
     * Resolves the concrete endpoint for a lightweight health-check ping (`GET /models`).
     * Implementations may avoid triggering expensive auto-reconnects or invalidate stale LAN
     * reachability caches before probing.
     */
    suspend fun resolveHealthCheckEndpoint(node: ServerNode): ResolvedEndpoint =
        resolveEndpoint(node)

    /**
     * Optional failover hook invoked during a health-check ping if the primary endpoint fails
     * before receiving a response.
     */
    suspend fun resolveHealthCheckFallbackEndpoint(
        node: ServerNode,
        failedEndpoint: ResolvedEndpoint,
    ): ResolvedEndpoint? = resolveFallbackEndpoint(node, failedEndpoint)

    /**
     * Returns an [OkHttpClient] tuned for fast request/response calls (such as `GET /models`).
     */
    fun standardHttpClient(): OkHttpClient

    /**
     * Returns an [OkHttpClient] tuned for lightweight background reachability pings (`GET /models`)
     * with crisp connect and total call timeouts so offline servers report status promptly.
     */
    fun healthCheckHttpClient(): OkHttpClient = standardHttpClient()

    /**
     * Route-aware overload allowing hybrid transports to apply distinct timeouts for Direct LAN
     * vs. embedded Tailscale (`tsnet`) reachability pings.
     */
    fun healthCheckHttpClient(route: ActiveRoute): OkHttpClient = healthCheckHttpClient()

    /**
     * Returns an [OkHttpClient] tuned for long-lived SSE streaming calls (`POST /chat/completions`),
     * with a short connect timeout so offline hosts fail fast and no read timeout by default.
     */
    fun streamingHttpClient(): OkHttpClient

    /**
     * Returns an [OkHttpClient] for SSE streaming with an optional per-read silence timeout in
     * seconds (`<= 0` disables the read timeout). The derived client shares the parent's
     * connection pool and dispatcher while leaving `callTimeout` unlimited so long active replies
     * never get cut off.
     */
    fun streamingHttpClient(readTimeoutSeconds: Int): OkHttpClient =
        if (readTimeoutSeconds <= 0) {
            streamingHttpClient()
        } else {
            streamingHttpClient().newBuilder()
                .readTimeout(readTimeoutSeconds.toLong(), TimeUnit.SECONDS)
                .build()
        }
}
