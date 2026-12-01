package com.lanline.app.domain.model

enum class NodeReachability {
    UNKNOWN,
    CHECKING,
    ONLINE,
    OFFLINE,
}

data class NodeHealth(
    val status: NodeReachability = NodeReachability.UNKNOWN,
    val checkedAtMs: Long = 0L,
    val latencyMs: Long? = null,
    val activeRoute: ActiveRoute? = null,
    val detail: String? = null,
    val consecutiveFailures: Int = 0,
) {
    val isOnline: Boolean
        get() = status == NodeReachability.ONLINE

    val isOffline: Boolean
        get() = status == NodeReachability.OFFLINE

    val isChecking: Boolean
        get() = status == NodeReachability.CHECKING

    fun isStale(nowMs: Long, maxAgeMs: Long): Boolean {
        if (status == NodeReachability.UNKNOWN || checkedAtMs <= 0L) return true
        return (nowMs - checkedAtMs) >= maxAgeMs
    }
}

/**
 * Pure state transitions for live server reachability.
 *
 * Keeps the last known ONLINE/OFFLINE state steady during periodic background checks so
 * status dots do not flicker on every heartbeat.
 */
object NodeHealthReducer {

    fun onCheckStarted(
        previous: NodeHealth?,
        forceCheckingState: Boolean = false,
    ): NodeHealth {
        if (previous == null || previous.status == NodeReachability.UNKNOWN || forceCheckingState) {
            return (previous ?: NodeHealth()).copy(
                status = NodeReachability.CHECKING,
                detail = null,
            )
        }
        return previous
    }

    fun onCheckSucceeded(
        nowMs: Long,
        latencyMs: Long? = null,
        activeRoute: ActiveRoute? = null,
    ): NodeHealth = NodeHealth(
        status = NodeReachability.ONLINE,
        checkedAtMs = nowMs,
        latencyMs = latencyMs,
        activeRoute = activeRoute,
        detail = null,
        consecutiveFailures = 0,
    )

    fun onCheckFailed(
        nowMs: Long,
        detail: String? = null,
        previous: NodeHealth? = null,
    ): NodeHealth = NodeHealth(
        status = NodeReachability.OFFLINE,
        checkedAtMs = nowMs,
        latencyMs = null,
        activeRoute = null,
        detail = detail?.trim()?.takeIf { it.isNotEmpty() },
        consecutiveFailures = ((previous?.consecutiveFailures ?: 0) + 1).coerceAtMost(10),
    )
}
