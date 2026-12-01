package com.lanline.app.data.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import com.lanline.app.domain.util.UrlNormalizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URI
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

private val StaticNetworkChangeCountFlow: StateFlow<Long> = MutableStateFlow(0L)

/**
 * Determines whether a server's local Home Wi-Fi URL is currently reachable on the local LAN.
 */
interface LanReachabilityChecker {
    /**
     * Monotonically increasing counter bumped whenever Android reports a default network change
     * (Wi-Fi <-> cellular, reconnect, etc.).
     */
    val networkChangeCount: StateFlow<Long>
        get() = StaticNetworkChangeCountFlow

    /**
     * Returns `true` if the device is on Wi-Fi and the local host/port in [url] accepts TCP
     * connections quickly; returns `false` immediately when not on Wi-Fi or when unreachable.
     */
    suspend fun isLocalEndpointReachable(url: String): Boolean

    /**
     * Returns `true` when the device's active default network is Wi-Fi or Ethernet.
     */
    fun isWifiCurrentlyActive(): Boolean = false

    /**
     * Returns `true` when the device has any active network transport (Wi-Fi, Ethernet, Cellular,
     * or VPN). Returns `false` in Airplane mode or when all radios are disconnected.
     */
    fun hasActiveNetwork(): Boolean = true

    /**
     * Clears cached reachability state for [url], or all entries if [url] is null.
     */
    fun invalidate(url: String? = null)
}

/**
 * Pure-Kotlin cached LAN reachability checker with Wi-Fi gating and network-generation invalidation.
 * Easily unit-tested on the JVM without Android dependencies.
 */
class CachingLanReachabilityChecker(
    private val isWifiActive: () -> Boolean,
    private val networkGeneration: () -> Long,
    private val tcpProbe: suspend (host: String, port: Int, timeoutMs: Int) -> Boolean = ::defaultTcpProbe,
    private val clockMs: () -> Long = { System.currentTimeMillis() },
    private val probeTimeoutMs: Int = DEFAULT_PROBE_TIMEOUT_MS,
    private val cacheTtlMs: Long = DEFAULT_CACHE_TTL_MS,
) : LanReachabilityChecker {

    private data class CacheEntry(
        val reachable: Boolean,
        val generation: Long,
        val checkedAtMs: Long,
    )

    private val cache = ConcurrentHashMap<String, CacheEntry>()

    override suspend fun isLocalEndpointReachable(url: String): Boolean {
        if (!isWifiActive()) return false

        val hostPort = parseHostPort(url) ?: return false
        val key = "${hostPort.first}:${hostPort.second}"
        val gen = networkGeneration()
        val now = clockMs()

        val cached = cache[key]
        if (cached != null && cached.generation == gen && (now - cached.checkedAtMs) < cacheTtlMs) {
            return cached.reachable
        }

        val reachable = runCatching {
            tcpProbe(hostPort.first, hostPort.second, probeTimeoutMs)
        }.getOrDefault(false)

        cache[key] = CacheEntry(
            reachable = reachable,
            generation = networkGeneration(),
            checkedAtMs = clockMs(),
        )
        return reachable
    }

    override fun isWifiCurrentlyActive(): Boolean = isWifiActive()

    override fun invalidate(url: String?) {
        if (url == null) {
            cache.clear()
            return
        }
        val hostPort = parseHostPort(url)
        if (hostPort == null) {
            cache.clear()
        } else {
            cache.remove("${hostPort.first}:${hostPort.second}")
        }
    }

    companion object {
        const val DEFAULT_PROBE_TIMEOUT_MS = 1_200
        const val DEFAULT_CACHE_TTL_MS = 60_000L

        internal fun parseHostPort(rawUrl: String): Pair<String, Int>? {
            val normalized = UrlNormalizer.normalizeBaseUrl(rawUrl)
            if (normalized.isBlank()) return null
            val uri = runCatching { URI(normalized) }.getOrNull() ?: return null
            val host = uri.host?.trim()?.removePrefix("[")?.removeSuffix("]")
                ?.takeIf { it.isNotEmpty() } ?: return null
            val port = when {
                uri.port in 1..65535 -> uri.port
                uri.scheme.equals("https", ignoreCase = true) -> 443
                else -> 80
            }
            return host to port
        }

        private suspend fun defaultTcpProbe(host: String, port: Int, timeoutMs: Int): Boolean =
            withContext(Dispatchers.IO) {
                runCatching {
                    Socket().use { socket ->
                        socket.connect(InetSocketAddress(host, port), timeoutMs)
                        true
                    }
                }.getOrDefault(false)
            }
    }
}

internal data class NetworkConnectivityFingerprint(
    val networkHandle: Long,
    val hasWifi: Boolean,
    val hasEthernet: Boolean,
    val hasCellular: Boolean,
    val hasVpn: Boolean,
    val hasInternetCapability: Boolean,
    val interfaceName: String,
    val addresses: List<String>,
)

/**
 * Filters out noisy Android [ConnectivityManager.NetworkCallback] invocations (such as Wi-Fi
 * signal-strength / RSSI shifts or cellular bandwidth updates) so LANline only invalidates caches
 * and triggers health re-pings when meaningful connectivity actually changes.
 */
internal class NetworkChangeDeduplicator {
    @Volatile
    private var lastFingerprint: NetworkConnectivityFingerprint? = null

    fun onSnapshot(fingerprint: NetworkConnectivityFingerprint): Boolean {
        val previous = lastFingerprint
        if (previous == fingerprint) return false
        lastFingerprint = fingerprint
        return true
    }

    fun onNetworkLost() {
        lastFingerprint = null
    }
}

/**
 * Android-backed [LanReachabilityChecker] that observes [ConnectivityManager] network changes
 * so leaving home Wi-Fi or returning home immediately invalidates cached reachability decisions.
 */
class AndroidLanReachabilityChecker(
    context: Context,
) : LanReachabilityChecker {

    private val connectivityManager =
        context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager

    private val generation = AtomicLong(1L)
    private val _networkChangeCount = MutableStateFlow(1L)
    override val networkChangeCount: StateFlow<Long> = _networkChangeCount.asStateFlow()
    private val changeDeduplicator = NetworkChangeDeduplicator()

    private val delegate = CachingLanReachabilityChecker(
        isWifiActive = ::checkWifiActive,
        networkGeneration = { generation.get() },
    )

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            handleNetworkUpdate(
                network = network,
                capsOverride = null,
                linkPropsOverride = null,
            )
        }

        override fun onLost(network: Network) {
            changeDeduplicator.onNetworkLost()
            bumpGeneration()
        }

        override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
            handleNetworkUpdate(
                network = network,
                capsOverride = networkCapabilities,
                linkPropsOverride = null,
            )
        }

        override fun onLinkPropertiesChanged(network: Network, linkProperties: LinkProperties) {
            handleNetworkUpdate(
                network = network,
                capsOverride = null,
                linkPropsOverride = linkProperties,
            )
        }
    }

    init {
        runCatching {
            connectivityManager?.registerDefaultNetworkCallback(networkCallback)
        }
    }

    override suspend fun isLocalEndpointReachable(url: String): Boolean =
        delegate.isLocalEndpointReachable(url)

    override fun isWifiCurrentlyActive(): Boolean = checkWifiActive()

    override fun hasActiveNetwork(): Boolean = checkHasActiveNetwork()

    override fun invalidate(url: String?) = delegate.invalidate(url)

    private fun handleNetworkUpdate(
        network: Network,
        capsOverride: NetworkCapabilities?,
        linkPropsOverride: LinkProperties?,
    ) {
        val cm = connectivityManager
        val caps = capsOverride ?: runCatching { cm?.getNetworkCapabilities(network) }.getOrNull()
        val linkProps = linkPropsOverride ?: runCatching { cm?.getLinkProperties(network) }.getOrNull()
        val addresses = linkProps?.linkAddresses.orEmpty()
            .mapNotNull { it.address?.hostAddress?.trim()?.takeIf(String::isNotEmpty) }
            .distinct()
            .sorted()

        val fingerprint = NetworkConnectivityFingerprint(
            networkHandle = runCatching { network.networkHandle }.getOrDefault(0L),
            hasWifi = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true,
            hasEthernet = caps?.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) == true,
            hasCellular = caps?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true,
            hasVpn = caps?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true,
            hasInternetCapability = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true,
            interfaceName = linkProps?.interfaceName?.trim().orEmpty(),
            addresses = addresses,
        )
        if (changeDeduplicator.onSnapshot(fingerprint)) {
            bumpGeneration()
        }
    }

    private fun bumpGeneration() {
        val next = generation.incrementAndGet()
        delegate.invalidate(null)
        _networkChangeCount.value = next
    }

    private fun checkWifiActive(): Boolean {
        val cm = connectivityManager ?: return false
        return runCatching {
            val active = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(active) ?: return false
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
        }.getOrDefault(false)
    }

    private fun checkHasActiveNetwork(): Boolean {
        val cm = connectivityManager ?: return true
        return runCatching {
            val active = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(active) ?: return false
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
        }.getOrDefault(true)
    }
}
