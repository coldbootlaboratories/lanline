package com.lanline.app.domain.util

import java.net.URI

object UrlNormalizer {

    private val schemeRegex = Regex("^([a-zA-Z][a-zA-Z0-9+.-]*)://(.*)$")

    /**
     * Normalizes a user-entered OpenAI-compatible server URL:
     * - Trims surrounding whitespace and trailing slashes
     * - Prepends `http://` when no scheme is supplied
     * - Preserves `http://` and `https://` schemes (lowercased)
     * - Strips accidentally pasted endpoint tails like `/v1/chat/completions` or `/v1/models`
     * - Appends `/v1` when the path does not already end in `/v1`
     */
    fun normalizeBaseUrl(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""

        val schemeMatch = schemeRegex.matchEntire(trimmed)
        val withScheme = if (schemeMatch != null) {
            val scheme = schemeMatch.groupValues[1].lowercase()
            val rest = schemeMatch.groupValues[2]
            "$scheme://$rest"
        } else {
            "http://$trimmed"
        }

        val cleaned = withScheme.trimEnd('/')

        val uri = try {
            URI(cleaned)
        } catch (_: Exception) {
            return appendV1ToRaw(cleaned)
        }

        val scheme = uri.scheme?.lowercase() ?: return appendV1ToRaw(cleaned)
        val authority = uri.rawAuthority ?: return appendV1ToRaw(cleaned)
        if (authority.isBlank()) return cleaned

        var path = (uri.rawPath ?: "").trimEnd('/')
        path = stripKnownEndpointTails(path)

        val finalPath = when {
            path.isEmpty() -> "/v1"
            path.equals("/v1", ignoreCase = true) -> "/v1"
            path.endsWith("/v1", ignoreCase = true) -> path.dropLast(3) + "/v1"
            else -> "$path/v1"
        }

        return "$scheme://$authority$finalPath"
    }

    /**
     * Validates a raw user-entered server URL and returns a plain-English error message,
     * or `null` if the URL is valid.
     */
    fun validateBaseUrl(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) {
            return "Enter a server address, such as 192.168.1.50:1234."
        }
        if (trimmed.any { it.isWhitespace() }) {
            return "Server addresses cannot contain spaces."
        }

        val schemeMatch = schemeRegex.matchEntire(trimmed)
        if (schemeMatch != null) {
            val scheme = schemeMatch.groupValues[1].lowercase()
            if (scheme != "http" && scheme != "https") {
                return "Only http:// and https:// server addresses are supported."
            }
        }

        val normalized = normalizeBaseUrl(trimmed)
        val uri = try {
            URI(normalized)
        } catch (_: Exception) {
            return "That doesn't look like a valid address. Example: http://192.168.1.50:1234/v1"
        }

        val authority = uri.rawAuthority
        if (authority.isNullOrBlank()) {
            return "Include a server IP address or hostname (for example, 192.168.1.50:1234)."
        }

        // Reject trailing colon with missing port like "192.168.1.50:"
        if (authority.endsWith(":")) {
            return "Add a port number after the colon (LM Studio uses 1234, Hermes uses 8642)."
        }

        val host = uri.host
        if (host.isNullOrBlank()) {
            return "Check the hostname or IP address format (for example, 192.168.1.50:1234)."
        }

        if (uri.port != -1 && uri.port !in 1..65535) {
            return "Port number must be between 1 and 65535 (LM Studio uses 1234, Hermes uses 8642)."
        }

        return null
    }

    /**
     * Returns a compact host:port label for display in compact UI badges.
     */
    fun shortHostLabel(baseUrl: String): String {
        return try {
            val uri = URI(baseUrl)
            uri.rawAuthority?.takeIf { it.isNotBlank() } ?: baseUrl
        } catch (_: Exception) {
            baseUrl
        }
    }

    private fun stripKnownEndpointTails(path: String): String {
        val lower = path.lowercase()
        return when {
            lower.endsWith("/v1/chat/completions") -> path.dropLast("/chat/completions".length)
            lower.endsWith("/v1/models") -> path.dropLast("/models".length)
            else -> path
        }
    }

    private fun appendV1ToRaw(url: String): String {
        val noTrailing = url.trimEnd('/')
        return if (noTrailing.endsWith("/v1", ignoreCase = true)) {
            noTrailing
        } else {
            "$noTrailing/v1"
        }
    }
}
