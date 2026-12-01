package com.lanline.app.domain.util

import java.net.URI

/**
 * Pure-Kotlin helper that detects whether a server URL points to a Tailscale peer
 * (CGNAT IPv4 100.64.0.0/10, Tailscale ULA IPv6 fd7a:115c:a1e0::/48, or MagicDNS *.ts.net).
 */
object TailscaleAddressDetector {

    fun isTailscaleAddress(rawUrl: String): Boolean {
        val normalized = UrlNormalizer.normalizeBaseUrl(rawUrl)
        if (normalized.isEmpty()) return false
        val host = extractHost(normalized)?.lowercase()?.trimEnd('.') ?: return false
        if (host.isEmpty()) return false

        if (host.endsWith(".ts.net") || host.endsWith(".tailscale.net")) {
            return true
        }
        if (isTailscaleIpv4(host)) {
            return true
        }
        if (isTailscaleIpv6(host)) {
            return true
        }
        return false
    }

    internal fun isTailscaleIpv4(host: String): Boolean {
        val parts = host.split('.')
        if (parts.size != 4) return false
        val octets = parts.map { it.toIntOrNull() ?: return false }
        if (octets.any { it !in 0..255 }) return false
        // Tailscale CGNAT range: 100.64.0.0/10 (100.64.0.0 - 100.127.255.255)
        return octets[0] == 100 && octets[1] in 64..127
    }

    internal fun isTailscaleIpv6(host: String): Boolean {
        val unbracketed = host.removePrefix("[").removeSuffix("]").lowercase()
        return unbracketed.startsWith("fd7a:115c:a1e0:")
    }

    private fun extractHost(url: String): String? = runCatching {
        val uri = URI(url)
        uri.host?.takeIf { it.isNotBlank() }
    }.getOrNull()
}
