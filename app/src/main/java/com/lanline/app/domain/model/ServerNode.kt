package com.lanline.app.domain.model

import com.lanline.app.domain.util.TailscaleAddressDetector

data class ServerNode(
    val id: String,
    val name: String,
    /**
     * Primary server URL. When a node is dual-paired with both Tailscale and Home Wi-Fi,
     * [baseUrl] holds the Tailscale address (primary) and [localWifiUrl] holds the local LAN address.
     */
    val baseUrl: String,
    val localWifiUrl: String? = null,
    val routingMode: RoutingMode = RoutingMode.AUTO,
    val defaultSystemPrompt: String? = null,
    val defaultTemperature: Double? = null,
    val defaultMaxTokens: Int? = null,
    val wakeMacAddress: String? = null,
    val wakeWebhookUrl: String? = null,
    val cachedModels: List<String> = emptyList(),
    val hasApiKey: Boolean = false,
    val lastCheckedAt: Long? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
) {
    /** True when the server has either a Wake-on-LAN MAC address or a Remote Wake Webhook URL. */
    val canWake: Boolean
        get() = !wakeMacAddress.isNullOrBlank() || !wakeWebhookUrl.isNullOrBlank()
    /** True when the server is paired to both a Tailscale address and a local Home Wi-Fi address. */
    val isDualPaired: Boolean
        get() = !localWifiUrl.isNullOrBlank()

    /** The Tailscale address if paired or configured for Tailscale; null for Wi-Fi-only nodes. */
    val tailscaleAddress: String?
        get() = when {
            isDualPaired -> baseUrl
            routingMode == RoutingMode.TAILSCALE -> baseUrl
            routingMode == RoutingMode.AUTO && TailscaleAddressDetector.isTailscaleAddress(baseUrl) -> baseUrl
            else -> null
        }

    /** The Home Wi-Fi / LAN address if paired or configured for local Wi-Fi; null for Tailscale-only nodes. */
    val wifiAddress: String?
        get() = when {
            !localWifiUrl.isNullOrBlank() -> localWifiUrl
            routingMode == RoutingMode.DIRECT_LAN -> baseUrl
            routingMode == RoutingMode.AUTO && !TailscaleAddressDetector.isTailscaleAddress(baseUrl) -> baseUrl
            else -> null
        }

    /** True when this server specifies any default instructions, temperature, or token limit. */
    val hasCustomDefaults: Boolean
        get() = !defaultSystemPrompt.isNullOrBlank() || defaultTemperature != null || defaultMaxTokens != null
}
