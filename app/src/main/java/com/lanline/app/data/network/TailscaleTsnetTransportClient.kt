package com.lanline.app.data.network

import com.lanline.app.domain.model.ActiveRoute
import com.lanline.app.domain.model.ServerNode
import com.lanline.app.domain.util.UrlNormalizer
import com.lanline.app.domain.util.WakeOnLanPacket
import okhttp3.OkHttpClient
import java.net.URI
import java.util.concurrent.TimeUnit

/**
 * Milestone 2 [TransportClient] implementation that routes requests through LANline's
 * embedded Go `tsnet` loopback proxy (`127.0.0.1:<ephemeral-port>`), secured with a
 * per-launch 256-bit token.
 */
class TailscaleTsnetTransportClient(
    private val proxyProvider: TailscaleProxyProvider,
    sharedBaseClient: OkHttpClient = OkHttpClient(),
) : TransportClient {

    override val transportName: String = "Embedded Tailscale (tsnet)"

    private val standardClient: OkHttpClient = sharedBaseClient.newBuilder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .callTimeout(20, TimeUnit.SECONDS)
        .build()

    private val healthCheckClient: OkHttpClient = sharedBaseClient.newBuilder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .writeTimeout(5, TimeUnit.SECONDS)
        .callTimeout(11, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    private val streamingClient: OkHttpClient = sharedBaseClient.newBuilder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .callTimeout(0, TimeUnit.MILLISECONDS)
        .retryOnConnectionFailure(false)
        .build()

    override suspend fun resolveEndpoint(node: ServerNode): ResolvedEndpoint {
        val proxy = proxyProvider.ensureConnected().getOrElse { err ->
            if (err is OpenAiApiClient.ApiException) throw err
            throw OpenAiApiClient.ApiException(
                message = err.message ?: "Could not connect to embedded Tailscale.",
                cause = err,
                isConnectivityError = true,
                shortReason = "Tailscale offline",
            )
        }
        return buildProxyEndpoint(node, proxy)
    }

    override suspend fun resolveRawHttpUrl(rawUrl: String): ResolvedEndpoint {
        val validationError = WakeOnLanPacket.validateWebhookUrl(rawUrl)
        if (validationError != null) {
            throw OpenAiApiClient.ApiException(validationError, isConnectivityError = false)
        }
        val normalized = WakeOnLanPacket.normalizeWebhookUrl(rawUrl)
            ?: throw OpenAiApiClient.ApiException("Missing webhook URL.", isConnectivityError = false)
        val proxy = proxyProvider.ensureConnected().getOrElse { err ->
            if (err is OpenAiApiClient.ApiException) throw err
            throw OpenAiApiClient.ApiException(
                message = err.message ?: "Could not connect to embedded Tailscale.",
                cause = err,
                isConnectivityError = true,
                shortReason = "Tailscale offline",
            )
        }
        return buildRawProxyEndpoint(normalized, proxy)
    }

    private fun buildRawProxyEndpoint(
        normalizedUrl: String,
        proxy: ProxyConnectionInfo,
    ): ResolvedEndpoint {
        val uri = runCatching { URI(normalizedUrl) }.getOrNull()
            ?: throw OpenAiApiClient.ApiException("Invalid webhook URL: $normalizedUrl", isConnectivityError = false)
        val scheme = uri.scheme?.lowercase()
            ?.takeIf { it == "http" || it == "https" }
            ?: throw OpenAiApiClient.ApiException("Unsupported URL scheme in $normalizedUrl", isConnectivityError = false)
        val authority = uri.rawAuthority?.takeIf { it.isNotBlank() }
            ?: throw OpenAiApiClient.ApiException("Missing server host in $normalizedUrl", isConnectivityError = false)
        val path = uri.rawPath.orEmpty().ifEmpty { "/" }
        val querySuffix = uri.rawQuery?.takeIf { it.isNotEmpty() }?.let { "?$it" }.orEmpty()
        val targetOrigin = "$scheme://$authority"

        val headers = mapOf(
            PROXY_TOKEN_HEADER to proxy.token,
            TARGET_ORIGIN_HEADER to targetOrigin,
        )
        return ResolvedEndpoint(
            baseUrl = "http://127.0.0.1:${proxy.port}/proxy$path$querySuffix",
            extraHeaders = headers,
            activeRoute = ActiveRoute.TAILSCALE,
        )
    }

    override suspend fun resolveHealthCheckEndpoint(node: ServerNode): ResolvedEndpoint {
        val proxy = proxyProvider.getProxyForHealthCheck().getOrElse { err ->
            if (err is OpenAiApiClient.ApiException) throw err
            throw OpenAiApiClient.ApiException(
                message = err.message ?: "Tailscale is not connected.",
                cause = err,
                isConnectivityError = true,
                shortReason = "Tailscale off",
                isTransient = false,
            )
        }
        return buildProxyEndpoint(node, proxy, isHealthCheck = true)
    }

    private fun buildProxyEndpoint(
        node: ServerNode,
        proxy: ProxyConnectionInfo,
        isHealthCheck: Boolean = false,
    ): ResolvedEndpoint {
        val normalized = UrlNormalizer.normalizeBaseUrl(node.baseUrl).trimEnd('/')
        val uri = runCatching { URI(normalized) }.getOrNull()
            ?: throw OpenAiApiClient.ApiException("Invalid server URL: ${node.baseUrl}")

        val scheme = uri.scheme?.lowercase()
            ?.takeIf { it == "http" || it == "https" }
            ?: throw OpenAiApiClient.ApiException("Unsupported URL scheme in ${node.baseUrl}")
        val authority = uri.rawAuthority?.takeIf { it.isNotBlank() }
            ?: throw OpenAiApiClient.ApiException("Missing server host in ${node.baseUrl}")
        val path = (uri.rawPath ?: "/v1").trimEnd('/').ifEmpty { "/v1" }
        val targetOrigin = "$scheme://$authority"

        val headers = buildMap {
            put(PROXY_TOKEN_HEADER, proxy.token)
            put(TARGET_ORIGIN_HEADER, targetOrigin)
            if (isHealthCheck) {
                put(HEALTH_CHECK_HEADER, "1")
            }
        }

        return ResolvedEndpoint(
            baseUrl = "http://127.0.0.1:${proxy.port}/proxy$path",
            extraHeaders = headers,
            activeRoute = ActiveRoute.TAILSCALE,
        )
    }

    override fun standardHttpClient(): OkHttpClient = standardClient

    override fun healthCheckHttpClient(): OkHttpClient = healthCheckClient

    override fun streamingHttpClient(): OkHttpClient = streamingClient

    companion object {
        const val PROXY_TOKEN_HEADER = "X-LANline-Proxy-Token"
        const val TARGET_ORIGIN_HEADER = "X-LANline-Target-Origin"
        const val HEALTH_CHECK_HEADER = "X-LANline-Health-Check"
    }
}
