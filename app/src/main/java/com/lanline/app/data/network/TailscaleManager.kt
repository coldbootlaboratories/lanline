package com.lanline.app.data.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.os.Build
import com.lanline.app.data.local.UserPrefsStore
import com.lanline.app.domain.model.TailscalePeer
import com.lanline.app.domain.model.TailscaleState
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import lanlinetsnet.Lanlinetsnet
import lanlinetsnet.StatusCallback
import java.io.File
import java.net.NetworkInterface
import java.util.concurrent.atomic.AtomicLong

data class ProxyConnectionInfo(
    val port: Int,
    val token: String,
)

interface TailscaleProxyProvider {
    /**
     * Non-blocking snapshot of whether embedded Tailscale is currently connected.
     */
    val isConnectedNow: Boolean
        get() = false

    suspend fun ensureConnected(timeoutMs: Long = 25_000L): Result<ProxyConnectionInfo>

    /**
     * Resolves an active Tailscale proxy for passive health-check pings without force-starting
     * Tailscale if the user explicitly disconnected it. If Tailscale is still starting up on app
     * launch, waits up to [waitIfStartingMs] for it to connect.
     */
    suspend fun getProxyForHealthCheck(waitIfStartingMs: Long = 10_000L): Result<ProxyConnectionInfo> =
        ensureConnected(timeoutMs = waitIfStartingMs)
}

@Serializable
private data class AndroidInterfaceSnapshotDto(
    @SerialName("name") val name: String,
    @SerialName("index") val index: Int,
    @SerialName("mtu") val mtu: Int,
    @SerialName("up") val up: Boolean,
    @SerialName("loopback") val loopback: Boolean,
    @SerialName("pointToPoint") val pointToPoint: Boolean,
    @SerialName("multicast") val multicast: Boolean,
    @SerialName("addrs") val addrs: List<String>,
)

private data class AndroidNetworkSnapshot(
    val dnsCsv: String,
    val defaultInterface: String,
    val defaultGateway: String,
    val interfacesJson: String,
)

/**
 * Manages the lifecycle of LANline's embedded Go `tsnet` node (`tsnet-bridge.aar`),
 * keeps its DNS resolver and `netmon` interface list synchronized with Android's
 * `ConnectivityManager` (avoiding Android 11+ SELinux netlink blocks), and exposes
 * reactive Tailscale connection status and tailnet peer discovery.
 */
class TailscaleManager(
    context: Context,
    private val userPrefsStore: UserPrefsStore,
) : TailscaleProxyProvider {

    private val appContext = context.applicationContext
    private val exceptionHandler = CoroutineExceptionHandler { _, throwable ->
        _state.value = TailscaleState.Error(
            message = throwable.message ?: "Embedded Tailscale encountered an unexpected error.",
            deviceName = DEFAULT_HOSTNAME,
        )
    }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO + exceptionHandler)
    private val lifecycleMutex = Mutex()

    // App-private directory excluded from Android cloud backups to protect tailnet keys.
    private val stateDir: File = File(appContext.noBackupFilesDir, "lanline_tsnet")

    private val connectivityManager =
        appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager

    private val _state = MutableStateFlow<TailscaleState>(TailscaleState.Disconnected)
    val state: StateFlow<TailscaleState> = _state.asStateFlow()

    override val isConnectedNow: Boolean
        get() = _state.value is TailscaleState.Connected

    @Volatile
    private var networkCallbackRegistered = false
    private val lastNudgeAtMs = AtomicLong(0L)

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            pushNetworkSnapshotToBridge(connectivityManager?.getLinkProperties(network))
        }

        override fun onLinkPropertiesChanged(network: Network, linkProperties: LinkProperties) {
            pushNetworkSnapshotToBridge(linkProperties)
        }

        override fun onLost(network: Network) {
            pushNetworkSnapshotToBridge(null)
        }
    }

    private val bridgeCallback = StatusCallback { rawState, authUrl, tailscaleIp, deviceName, errorMsg ->
        runCatching {
            val safeHost = deviceName.orEmpty().ifBlank { DEFAULT_HOSTNAME }
            val mapped = when (rawState) {
                Lanlinetsnet.StateStarting -> TailscaleState.Starting(deviceName = safeHost)
                Lanlinetsnet.StateNeedsLogin -> TailscaleState.NeedsLogin(
                    authUrl = authUrl.orEmpty(),
                    deviceName = safeHost,
                )

                Lanlinetsnet.StateConnected -> TailscaleState.Connected(
                    deviceName = safeHost,
                    tailscaleIp = tailscaleIp.orEmpty(),
                )

                Lanlinetsnet.StateError -> TailscaleState.Error(
                    message = errorMsg.orEmpty().ifBlank { "Tailscale connection error." },
                    deviceName = safeHost,
                )

                else -> TailscaleState.Disconnected
            }

            _state.value = mapped

            if (mapped is TailscaleState.Connected) {
                scope.launch {
                    userPrefsStore.setTailscaleEnabled(true)
                    userPrefsStore.setTailscaleSignedIn(true)
                }
            }
        }
    }

    fun hasPersistedSession(): Boolean {
        val stateFile = File(stateDir, "tailscaled.state")
        return stateFile.isFile && stateFile.length() > 0
    }

    /**
     * Automatically reconnects in the background when the user has already signed in
     * and left Tailscale enabled.
     */
    fun autoStartIfEnabled() {
        scope.launch {
            val prefs = userPrefsStore.preferences.first()
            if (prefs.tailscaleEnabled && prefs.tailscaleSignedIn && hasPersistedSession()) {
                startInternal(hostname = prefs.tailscaleHostname, authKey = "")
            }
        }
    }

    fun connect(hostname: String, authKey: String = "") {
        scope.launch {
            val cleanHost = hostname.trim().ifEmpty { DEFAULT_HOSTNAME }
            userPrefsStore.setTailscaleHostname(cleanHost)
            userPrefsStore.setTailscaleEnabled(true)
            startInternal(hostname = cleanHost, authKey = authKey.trim())
        }
    }

    /**
     * Refreshes the Android network snapshot and asks the embedded `tsnet` backend to rebind
     * its UDP/DERP sockets after an idle timeout or Android Doze wake. Rate-limited so rapid
     * bursts never churn an active tunnel.
     */
    fun nudgeNetworkIfConnected() {
        if (_state.value !is TailscaleState.Connected) return
        val now = System.currentTimeMillis()
        val prev = lastNudgeAtMs.get()
        if (now - prev < NUDGE_COOLDOWN_MS) return
        if (!lastNudgeAtMs.compareAndSet(prev, now)) return
        scope.launch {
            pushNetworkSnapshotToBridge(null)
            runCatching { Lanlinetsnet.nudgeNetwork() }
        }
    }

    fun disconnect() {
        scope.launch {
            lifecycleMutex.withLock {
                userPrefsStore.setTailscaleEnabled(false)
                unregisterNetworkCallback()
                runCatching { Lanlinetsnet.stop() }
                _state.value = TailscaleState.Disconnected
            }
        }
    }

    suspend fun logout(): Result<Unit> = withContext(Dispatchers.IO) {
        lifecycleMutex.withLock {
            userPrefsStore.setTailscaleEnabled(false)
            userPrefsStore.setTailscaleSignedIn(false)
            unregisterNetworkCallback()
            val result = runCatching {
                Lanlinetsnet.logout(stateDir.absolutePath)
            }
            _state.value = TailscaleState.Disconnected
            result
        }
    }

    suspend fun listPeers(): Result<List<TailscalePeer>> = withContext(Dispatchers.IO) {
        if (_state.value !is TailscaleState.Connected) {
            return@withContext Result.failure(
                OpenAiApiClient.ApiException("Connect to Tailscale first to browse your tailnet machines."),
            )
        }
        runCatching {
            val rawJson = Lanlinetsnet.listPeersJson()
            OpenAiJson.instance.decodeFromString<List<TailscalePeer>>(rawJson)
        }
    }

    override suspend fun ensureConnected(timeoutMs: Long): Result<ProxyConnectionInfo> {
        currentProxyInfoIfConnected()?.let { return Result.success(it) }

        val current = _state.value
        if (current is TailscaleState.NeedsLogin) {
            return Result.failure(
                OpenAiApiClient.ApiException(
                    "Tailscale sign-in isn't finished yet. Open Server Nodes and tap Open Tailscale Sign-In.",
                ),
            )
        }

        val prefs = userPrefsStore.preferences.first()
        if (current is TailscaleState.Disconnected || current is TailscaleState.Error) {
            val blockError = resolveDisconnectedEnsureError(
                isDisconnected = current is TailscaleState.Disconnected,
                isSignedIn = prefs.tailscaleSignedIn,
                hasPersistedSession = hasPersistedSession(),
                isEnabled = prefs.tailscaleEnabled,
            )
            if (blockError != null) {
                return Result.failure(blockError)
            }
            startInternal(hostname = prefs.tailscaleHostname, authKey = "")
        }

        val terminal = withTimeoutOrNull(timeoutMs) {
            state.first {
                it is TailscaleState.Connected ||
                    it is TailscaleState.NeedsLogin ||
                    it is TailscaleState.Error
            }
        }

        return when (terminal) {
            is TailscaleState.Connected -> {
                currentProxyInfoIfConnected()?.let { Result.success(it) }
                    ?: Result.failure(
                        OpenAiApiClient.ApiException("Tailscale connected, but the local proxy wasn't ready."),
                    )
            }

            is TailscaleState.NeedsLogin -> Result.failure(
                OpenAiApiClient.ApiException(
                    "Tailscale needs sign-in. Open Server Nodes and tap Open Tailscale Sign-In.",
                ),
            )

            is TailscaleState.Error -> Result.failure(
                OpenAiApiClient.ApiException("Tailscale error: ${terminal.message}"),
            )

            null -> Result.failure(
                OpenAiApiClient.ApiException(
                    "Connecting to Tailscale timed out. Check your internet connection and try again.",
                ),
            )

            else -> Result.failure(
                OpenAiApiClient.ApiException("Tailscale is not connected."),
            )
        }
    }

    override suspend fun getProxyForHealthCheck(waitIfStartingMs: Long): Result<ProxyConnectionInfo> {
        currentProxyInfoIfConnected()?.let { return Result.success(it) }

        return when (val current = _state.value) {
            is TailscaleState.Starting -> {
                val settled = withTimeoutOrNull(waitIfStartingMs) {
                    state.first { it !is TailscaleState.Starting }
                }
                when (settled) {
                    is TailscaleState.Connected -> {
                        currentProxyInfoIfConnected()?.let { Result.success(it) }
                            ?: Result.failure(
                                OpenAiApiClient.ApiException(
                                    message = "Tailscale proxy not ready.",
                                    isConnectivityError = true,
                                    shortReason = "Tailscale starting",
                                ),
                            )
                    }

                    is TailscaleState.NeedsLogin -> Result.failure(
                        OpenAiApiClient.ApiException(
                            message = "Tailscale needs sign-in.",
                            isConnectivityError = true,
                            shortReason = "Tailscale sign-in needed",
                        ),
                    )

                    is TailscaleState.Error -> Result.failure(
                        OpenAiApiClient.ApiException(
                            message = "Tailscale error: ${settled.message}",
                            isConnectivityError = true,
                            shortReason = "Tailscale offline",
                        ),
                    )

                    null -> Result.failure(
                        OpenAiApiClient.ApiException(
                            message = "Tailscale is still connecting.",
                            isConnectivityError = true,
                            shortReason = "Tailscale connecting",
                        ),
                    )

                    else -> Result.failure(
                        OpenAiApiClient.ApiException(
                            message = "Tailscale is disconnected.",
                            isConnectivityError = true,
                            shortReason = "Tailscale off",
                        ),
                    )
                }
            }

            is TailscaleState.NeedsLogin -> Result.failure(
                OpenAiApiClient.ApiException(
                    message = "Tailscale needs sign-in.",
                    isConnectivityError = true,
                    shortReason = "Tailscale sign-in needed",
                ),
            )

            is TailscaleState.Error -> Result.failure(
                OpenAiApiClient.ApiException(
                    message = "Tailscale error: ${current.message}",
                    isConnectivityError = true,
                    shortReason = "Tailscale offline",
                ),
            )

            else -> Result.failure(
                OpenAiApiClient.ApiException(
                    message = "Tailscale is disconnected.",
                    isConnectivityError = true,
                    shortReason = "Tailscale off",
                ),
            )
        }
    }

    private suspend fun startInternal(hostname: String, authKey: String) {
        lifecycleMutex.withLock {
            val current = _state.value
            if (current is TailscaleState.Connected && authKey.isEmpty() && current.deviceName == hostname) {
                return
            }

            _state.value = TailscaleState.Starting(deviceName = hostname)
            registerNetworkCallback()
            val snapshot = collectNetworkSnapshot(activeOverride = null)

            runCatching {
                stateDir.mkdirs()
                Lanlinetsnet.updateNetworkState(
                    snapshot.dnsCsv,
                    snapshot.defaultInterface,
                    snapshot.defaultGateway,
                    snapshot.interfacesJson,
                )
                Lanlinetsnet.start(
                    stateDir.absolutePath,
                    hostname,
                    authKey,
                    snapshot.dnsCsv,
                    bridgeCallback,
                )
            }.onFailure { err ->
                _state.value = TailscaleState.Error(
                    message = err.message ?: "Failed to start embedded Tailscale.",
                    deviceName = hostname,
                )
            }
        }
    }

    private fun currentProxyInfoIfConnected(): ProxyConnectionInfo? {
        if (_state.value !is TailscaleState.Connected) return null
        val port = runCatching { Lanlinetsnet.getProxyPort().toInt() }.getOrDefault(0)
        val token = runCatching { Lanlinetsnet.getProxyToken().orEmpty() }.getOrDefault("")
        if (port <= 0 || token.isEmpty()) return null
        return ProxyConnectionInfo(port = port, token = token)
    }

    private fun pushNetworkSnapshotToBridge(activeOverride: LinkProperties?) {
        runCatching {
            val snapshot = collectNetworkSnapshot(activeOverride)
            Lanlinetsnet.updateNetworkState(
                snapshot.dnsCsv,
                snapshot.defaultInterface,
                snapshot.defaultGateway,
                snapshot.interfacesJson,
            )
        }
    }

    private fun collectNetworkSnapshot(activeOverride: LinkProperties?): AndroidNetworkSnapshot =
        runCatching {
            collectNetworkSnapshotUnsafe(activeOverride)
        }.getOrElse {
            AndroidNetworkSnapshot(
                dnsCsv = "",
                defaultInterface = "",
                defaultGateway = "",
                interfacesJson = "[]",
            )
        }

    private fun collectNetworkSnapshotUnsafe(activeOverride: LinkProperties?): AndroidNetworkSnapshot {
        val cm = connectivityManager
        val activeLinkProps = activeOverride ?: cm?.activeNetwork?.let { cm.getLinkProperties(it) }

        val dnsCsv = activeLinkProps?.dnsServers.orEmpty()
            .mapNotNull { it.hostAddress?.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .joinToString(",")

        val defaultInterface = activeLinkProps?.interfaceName.orEmpty()
        val defaultGateway = activeLinkProps?.routes.orEmpty()
            .firstOrNull { route -> route.isDefaultRoute && route.gateway != null }
            ?.gateway
            ?.hostAddress
            .orEmpty()

        val byName = linkedMapOf<String, AndroidInterfaceSnapshotDto>()

        // 1. Collect active LinkProperties from Android's ConnectivityManager (always permitted).
        val linkPropSources = buildList {
            if (activeLinkProps != null) add(activeLinkProps)
            runCatching {
                @Suppress("DEPRECATION")
                cm?.allNetworks?.forEach { net ->
                    cm.getLinkProperties(net)?.let { add(it) }
                }
            }
        }

        var syntheticIdx = 10
        for (lp in linkPropSources) {
            val ifName = lp.interfaceName?.trim().orEmpty()
            if (ifName.isEmpty() || ifName in byName) continue

            val cidrs = lp.linkAddresses.mapNotNull { la ->
                val host = la.address?.hostAddress?.trim() ?: return@mapNotNull null
                "$host/${la.prefixLength}"
            }

            val javaIf = runCatching { NetworkInterface.getByName(ifName) }.getOrNull()
            val javaMtu = runCatching { javaIf?.mtu ?: 0 }.getOrDefault(0)
            val mtu = when {
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && lp.mtu > 0 -> lp.mtu
                javaMtu > 0 -> javaMtu
                else -> 1500
            }

            byName[ifName] = AndroidInterfaceSnapshotDto(
                name = ifName,
                index = runCatching { javaIf?.index }.getOrNull()?.takeIf { it > 0 } ?: syntheticIdx++,
                mtu = mtu,
                up = true,
                loopback = false,
                pointToPoint = runCatching { javaIf?.isPointToPoint == true }.getOrDefault(false),
                multicast = runCatching { javaIf?.supportsMulticast() == true }.getOrDefault(true),
                addrs = cidrs,
            )
        }

        // 2. Supplement with any remaining interfaces visible to Java's NetworkInterface API.
        runCatching {
            val enumeration = NetworkInterface.getNetworkInterfaces()
            while (enumeration != null && enumeration.hasMoreElements()) {
                val nif = enumeration.nextElement()
                val name = nif.name?.trim().orEmpty()
                if (name.isEmpty() || name in byName) continue
                val isUp = runCatching { nif.isUp }.getOrDefault(false)
                if (!isUp) continue
                val addrs = runCatching {
                    nif.interfaceAddresses.mapNotNull { ia ->
                        val host = ia.address?.hostAddress?.trim() ?: return@mapNotNull null
                        "$host/${ia.networkPrefixLength}"
                    }
                }.getOrDefault(emptyList())

                byName[name] = AndroidInterfaceSnapshotDto(
                    name = name,
                    index = runCatching { nif.index }.getOrNull()?.takeIf { it > 0 } ?: syntheticIdx++,
                    mtu = runCatching { nif.mtu }.getOrNull()?.takeIf { it > 0 } ?: 1500,
                    up = true,
                    loopback = runCatching { nif.isLoopback }.getOrDefault(name == "lo"),
                    pointToPoint = runCatching { nif.isPointToPoint }.getOrDefault(false),
                    multicast = runCatching { nif.supportsMulticast() }.getOrDefault(false),
                    addrs = addrs,
                )
            }
        }

        val interfacesJson = OpenAiJson.instance.encodeToString(byName.values.toList())
        return AndroidNetworkSnapshot(
            dnsCsv = dnsCsv,
            defaultInterface = defaultInterface,
            defaultGateway = defaultGateway,
            interfacesJson = interfacesJson,
        )
    }

    private fun registerNetworkCallback() {
        if (networkCallbackRegistered) return
        val cm = connectivityManager ?: return
        runCatching {
            cm.registerDefaultNetworkCallback(networkCallback)
            networkCallbackRegistered = true
        }
    }

    private fun unregisterNetworkCallback() {
        if (!networkCallbackRegistered) return
        val cm = connectivityManager ?: return
        runCatching {
            cm.unregisterNetworkCallback(networkCallback)
        }
        networkCallbackRegistered = false
    }

    companion object {
        private const val DEFAULT_HOSTNAME = "lanline-android"
        private const val NUDGE_COOLDOWN_MS = 20_000L

        internal fun resolveDisconnectedEnsureError(
            isDisconnected: Boolean,
            isSignedIn: Boolean,
            hasPersistedSession: Boolean,
            isEnabled: Boolean,
        ): OpenAiApiClient.ApiException? = when {
            !isSignedIn || !hasPersistedSession -> OpenAiApiClient.ApiException(
                message = "Tailscale isn't connected yet. Open Server Nodes to sign in to Tailscale.",
                isConnectivityError = true,
                shortReason = "Tailscale sign-in needed",
            )

            isDisconnected && !isEnabled -> OpenAiApiClient.ApiException(
                message = "Tailscale is disconnected. Open Server Nodes and tap Reconnect Tailscale.",
                isConnectivityError = true,
                shortReason = "Tailscale off",
            )

            else -> null
        }
    }
}
