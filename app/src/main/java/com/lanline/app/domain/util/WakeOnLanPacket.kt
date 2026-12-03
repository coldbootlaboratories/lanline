package com.lanline.app.domain.util

import java.net.URI
import java.util.Locale

/**
 * Pure-Kotlin utilities for Wake-on-LAN (MAC address validation/normalization and 102-byte
 * IEEE magic packet generation) and optional Remote Wake Webhook URL validation.
 */
object WakeOnLanPacket {

    const val DEFAULT_WOL_PORT = 9
    const val MAGIC_PACKET_SIZE_BYTES = 102

    /**
     * Normalizes a MAC address (accepting `:`, `-`, `.`, or bare hex) into canonical uppercase
     * `AA:BB:CC:DD:EE:FF` format, or returns `null` if invalid or blank.
     */
    fun normalizeMacAddress(raw: String?): String? {
        val cleaned = raw?.trim().orEmpty()
        if (cleaned.isEmpty()) return null
        val hexOnly = cleaned.filter { it != ':' && it != '-' && it != '.' && !it.isWhitespace() }
        if (hexOnly.length != 12) return null
        if (!hexOnly.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) return null
        val upper = hexOnly.uppercase(Locale.US)
        return (0 until 12 step 2).joinToString(":") { idx -> upper.substring(idx, idx + 2) }
    }

    /**
     * Returns `null` if [raw] is blank or a valid MAC address; otherwise returns a plain-English
     * validation hint.
     */
    fun validateMacAddress(raw: String): String? {
        if (raw.isBlank()) return null
        return if (normalizeMacAddress(raw) != null) {
            null
        } else {
            "Enter a 12-character MAC address (e.g. AA:BB:CC:DD:EE:FF)."
        }
    }

    /**
     * Builds the standard 102-byte Wake-on-LAN Magic Packet:
     * 6 bytes of `0xFF` followed by 16 repetitions of the 6-byte hardware MAC address.
     */
    fun buildMagicPacket(macAddress: String): ByteArray {
        val normalized = normalizeMacAddress(macAddress)
            ?: throw IllegalArgumentException("Invalid MAC address: $macAddress")
        val macBytes = normalized.split(":").map { it.toInt(16).toByte() }.toByteArray()
        val packet = ByteArray(MAGIC_PACKET_SIZE_BYTES)
        for (i in 0 until 6) {
            packet[i] = 0xFF.toByte()
        }
        var offset = 6
        repeat(16) {
            System.arraycopy(macBytes, 0, packet, offset, 6)
            offset += 6
        }
        return packet
    }

    /**
     * Normalizes a Remote Wake Webhook URL while preserving its exact path and query string
     * (never appends `/v1`). Returns `null` if blank.
     */
    fun normalizeWebhookUrl(raw: String?): String? {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        return if (trimmed.contains("://")) {
            trimmed
        } else {
            "http://$trimmed"
        }
    }

    /**
     * Returns `null` if [raw] is blank or a valid HTTP/HTTPS webhook URL; otherwise returns a
     * plain-English validation hint.
     */
    fun validateWebhookUrl(raw: String): String? {
        if (raw.isBlank()) return null
        val candidate = normalizeWebhookUrl(raw) ?: return null
        if (candidate.any { it.isWhitespace() }) {
            return "Webhook URL cannot contain spaces."
        }
        val uri = runCatching { URI(candidate) }.getOrNull()
            ?: return "Enter a valid http:// or https:// webhook URL."
        val scheme = uri.scheme?.lowercase(Locale.US)
        if (scheme != "http" && scheme != "https") {
            return "Webhook URL must start with http:// or https://."
        }
        val host = uri.host?.trim().orEmpty()
        val authority = uri.rawAuthority?.trim().orEmpty()
        if (host.isEmpty() && authority.isEmpty()) {
            return "Webhook URL is missing a server host or IP address."
        }
        if (uri.port != -1 && uri.port !in 1..65535) {
            return "Port number must be between 1 and 65535."
        }
        return null
    }
}
