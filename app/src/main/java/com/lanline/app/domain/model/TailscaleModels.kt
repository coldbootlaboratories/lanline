package com.lanline.app.domain.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

sealed interface TailscaleState {
    data object Disconnected : TailscaleState
    data class Starting(val deviceName: String) : TailscaleState
    data class NeedsLogin(val authUrl: String, val deviceName: String) : TailscaleState
    data class Connected(val deviceName: String, val tailscaleIp: String) : TailscaleState
    data class Error(val message: String, val deviceName: String) : TailscaleState
}

@Serializable
data class TailscalePeer(
    @SerialName("id") val id: String = "",
    @SerialName("hostName") val hostName: String = "",
    @SerialName("dnsName") val dnsName: String = "",
    @SerialName("tailscaleIp") val tailscaleIp: String = "",
    @SerialName("os") val os: String = "",
    @SerialName("online") val online: Boolean = false,
)
