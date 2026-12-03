package com.lanline.app.data.network

import com.lanline.app.data.local.UserPreferences
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.io.EOFException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.ProtocolException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

/**
 * Translates low-level HTTP status codes and OkHttp/Java network exceptions into
 * clear, actionable plain-English messages.
 */
object NetworkErrorMapper {

    fun fromHttpStatus(code: Int, rawBody: String? = null): String {
        val serverDetail = extractServerDetail(rawBody)
        val lowerDetail = serverDetail?.lowercase().orEmpty()
        val isTailscaleProxyError = lowerDetail.contains("tailscale tunnel")

        if (isTailscaleProxyError && (code == 502 || code == 504)) {
            return when {
                code == 504 || lowerDetail.contains("timed out") || lowerDetail.contains("deadline exceeded") ->
                    "Couldn't reach this server over Tailscale (timed out). Make sure your computer is awake and LM Studio or Hermes is running."

                lowerDetail.contains("connection refused") ->
                    "Connection refused over Tailscale. Your computer is awake — check that LM Studio or Hermes is running on the right port."

                else ->
                    "Couldn't reach this server over Tailscale. Make sure your computer is awake and LM Studio or Hermes is running."
            }
        }

        val base = when (code) {
            400 -> "The server rejected the request (400). Make sure the selected model is loaded."
            401, 403 -> "Authentication failed ($code). Check the API key saved for this server."
            404 -> "Endpoint not found (404). Make sure the server address ends with /v1."
            408 -> "The server took too long to respond (408). Try again in a moment."
            429 -> "The server is busy right now (429). Wait a moment and try again."
            502, 503, 504 -> "The server isn't responding right now ($code). Make sure your computer is awake and LM Studio or Hermes is running."
            in 500..599 -> "The server ran into an error ($code). Check LM Studio or Hermes on your computer."
            else -> "Unexpected server response (HTTP $code)."
        }
        return if (serverDetail != null) "$base\nDetails: $serverDetail" else base
    }

    fun isConnectivityHttpStatus(code: Int): Boolean = code == 502 || code == 503 || code == 504

    /**
     * Returns `true` when an HTTP status during a health check may be a temporary glitch
     * (tunnel wakeup timeout, momentarily busy server, transient bad gateway) that merits a
     * quick confirmation retry before flipping a healthy node red.
     */
    fun isTransientHttpStatus(code: Int, rawBody: String? = null): Boolean {
        val lowerDetail = extractServerDetail(rawBody)?.lowercase().orEmpty()
        if (lowerDetail.contains("connection refused")) return false
        return code == 408 || code == 502 || code == 503 || code == 504
    }

    /**
     * Returns `true` for transport errors that commonly occur on stale sockets, Doze wakeups,
     * or brief Wi-Fi/WireGuard hiccups, and `false` for definitive failures (connection refused,
     * DNS failure, no network route, TLS error).
     */
    fun isTransientThrowable(throwable: Throwable): Boolean {
        val root = unwrapCause(throwable)
        return when (root) {
            is SocketTimeoutException,
            is EOFException,
            is ProtocolException,
            -> true

            is ConnectException,
            is UnknownHostException,
            is NoRouteToHostException,
            is SSLException,
            -> false

            is SocketException -> {
                val msg = root.message?.lowercase().orEmpty()
                !msg.contains("network is unreachable") &&
                    !msg.contains("enetunreach") &&
                    !msg.contains("ehostunreach") &&
                    !msg.contains("connection refused")
            }

            else -> true
        }
    }

    fun shortReasonForHttpStatus(code: Int, rawBody: String? = null): String {
        val lowerDetail = extractServerDetail(rawBody)?.lowercase().orEmpty()
        return when {
            code == 401 || code == 403 -> "Check API key"
            code == 404 -> "Wrong URL path"
            code == 504 || lowerDetail.contains("timed out") -> "Timed out"
            lowerDetail.contains("connection refused") -> "App not running"
            code == 502 || code == 503 -> "Offline"
            else -> "HTTP $code"
        }
    }

    fun shortReasonForThrowable(throwable: Throwable): String {
        val root = unwrapCause(throwable)
        return when (root) {
            is ConnectException -> "App not running"
            is SocketTimeoutException -> "Timed out"
            is UnknownHostException -> "Host not found"
            is NoRouteToHostException -> "Unreachable"
            is SSLException -> "TLS error"
            is SocketException -> {
                val msg = root.message?.lowercase().orEmpty()
                if (msg.contains("network is unreachable") || msg.contains("enetunreach")) {
                    "No network"
                } else {
                    "Offline"
                }
            }
            else -> "Offline"
        }
    }

    fun forStreamSilenceTimeout(timeoutSeconds: Int): String {
        val label = UserPreferences.formatStreamTimeoutLabel(timeoutSeconds)
        return "The server didn't send anything for $label, so LANline stopped waiting. Tap Retry to try again, or increase Reply Timeout in Server Nodes."
    }

    fun fromThrowable(throwable: Throwable): String {
        val root = unwrapCause(throwable)
        return when (root) {
            is UnknownHostException ->
                "Couldn't find that server address. Double-check the IP/hostname and make sure your phone is on the same Wi-Fi."

            is ConnectException ->
                "Connection refused. Check that LM Studio or Hermes is running, the port is right, and \"Serve on Local Network\" is enabled."

            is NoRouteToHostException ->
                "Can't reach that server on your network. Check that both devices are on the same Wi-Fi."

            is SocketTimeoutException ->
                "Connection timed out. Check that your phone is on the same Wi-Fi and your computer is awake."

            is SSLException ->
                "Secure HTTPS handshake failed. For home Wi-Fi servers, try using http:// instead of https://."

            else -> {
                val msg = root.message?.trim()
                if (!msg.isNullOrEmpty() && msg.length <= 200) {
                    "Connection error: $msg"
                } else {
                    "Couldn't connect to the server. Check your Wi-Fi and server address."
                }
            }
        }
    }

    private fun unwrapCause(t: Throwable): Throwable {
        var current: Throwable = t
        var depth = 0
        while (current.cause != null && current.cause !== current && depth < 6) {
            val next = current.cause!!
            if (current is UnknownHostException ||
                current is ConnectException ||
                current is NoRouteToHostException ||
                current is SocketTimeoutException ||
                current is SSLException
            ) {
                return current
            }
            current = next
            depth++
        }
        return current
    }

    private fun extractServerDetail(rawBody: String?): String? {
        if (rawBody.isNullOrBlank()) return null
        val parsed = runCatching {
            OpenAiJson.instance.parseToJsonElement(rawBody.trim()) as? JsonObject
        }.getOrNull()

        if (parsed != null) {
            val errorElem = parsed["error"]
            val extracted = when (errorElem) {
                is JsonPrimitive -> errorElem.contentOrNull
                is JsonObject -> (errorElem["message"] as? JsonPrimitive)?.contentOrNull
                    ?: (errorElem["detail"] as? JsonPrimitive)?.contentOrNull
                else -> (parsed["detail"] as? JsonPrimitive)?.contentOrNull
                    ?: (parsed["message"] as? JsonPrimitive)?.contentOrNull
            }
            if (!extracted.isNullOrBlank()) {
                return extracted.trim().take(180)
            }
        }
        return null
    }
}
