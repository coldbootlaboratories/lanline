package com.lanline.app.data.network

import com.lanline.app.domain.model.ActiveRoute
import com.lanline.app.domain.model.ServerNode
import com.lanline.app.domain.util.UrlNormalizer
import com.lanline.app.domain.util.WakeOnLanPacket
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/**
 * Milestone 1 [TransportClient] implementation for direct home Wi-Fi / LAN HTTP and HTTPS
 * connections to self-hosted endpoints (LM Studio `:1234/v1`, Hermes Agent `:8642/v1`, etc.).
 */
class DirectLanTransportClient : TransportClient {

    override val transportName: String = "Direct LAN"

    private val sharedBaseClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .build()

    private val standardClient: OkHttpClient = sharedBaseClient.newBuilder()
        .connectTimeout(CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .readTimeout(STANDARD_READ_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .writeTimeout(STANDARD_WRITE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .callTimeout(STANDARD_CALL_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .build()

    private val healthCheckClient: OkHttpClient = sharedBaseClient.newBuilder()
        .connectTimeout(HEALTH_CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .readTimeout(HEALTH_READ_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .writeTimeout(HEALTH_WRITE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .callTimeout(HEALTH_CALL_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    private val streamingClient: OkHttpClient = sharedBaseClient.newBuilder()
        .connectTimeout(CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .writeTimeout(STREAM_WRITE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .callTimeout(0, TimeUnit.MILLISECONDS)
        .retryOnConnectionFailure(false)
        .build()

    override suspend fun resolveEndpoint(node: ServerNode): ResolvedEndpoint {
        val normalized = UrlNormalizer.normalizeBaseUrl(node.baseUrl).trimEnd('/')
        return ResolvedEndpoint(
            baseUrl = normalized,
            activeRoute = ActiveRoute.DIRECT_WIFI,
        )
    }

    override suspend fun resolveRawHttpUrl(rawUrl: String): ResolvedEndpoint {
        val error = WakeOnLanPacket.validateWebhookUrl(rawUrl)
        if (error != null) {
            throw OpenAiApiClient.ApiException(error, isConnectivityError = false)
        }
        val normalized = WakeOnLanPacket.normalizeWebhookUrl(rawUrl)
            ?: throw OpenAiApiClient.ApiException("Missing webhook URL.", isConnectivityError = false)
        return ResolvedEndpoint(
            baseUrl = normalized,
            activeRoute = ActiveRoute.DIRECT_WIFI,
        )
    }

    override fun standardHttpClient(): OkHttpClient = standardClient

    override fun healthCheckHttpClient(): OkHttpClient = healthCheckClient

    override fun streamingHttpClient(): OkHttpClient = streamingClient

    companion object {
        private const val CONNECT_TIMEOUT_SECONDS = 6L
        private const val STANDARD_READ_TIMEOUT_SECONDS = 12L
        private const val STANDARD_WRITE_TIMEOUT_SECONDS = 12L
        private const val STANDARD_CALL_TIMEOUT_SECONDS = 20L
        private const val HEALTH_CONNECT_TIMEOUT_SECONDS = 4L
        private const val HEALTH_READ_TIMEOUT_SECONDS = 6L
        private const val HEALTH_WRITE_TIMEOUT_SECONDS = 5L
        private const val HEALTH_CALL_TIMEOUT_SECONDS = 7L
        private const val STREAM_WRITE_TIMEOUT_SECONDS = 30L
    }
}
