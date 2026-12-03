package com.lanline.app

import com.lanline.app.data.network.CachingLanReachabilityChecker
import com.lanline.app.data.network.DirectLanTransportClient
import com.lanline.app.data.network.HybridTransportClient
import com.lanline.app.data.network.LanReachabilityChecker
import com.lanline.app.data.network.NetworkChangeDeduplicator
import com.lanline.app.data.network.NetworkConnectivityFingerprint
import com.lanline.app.data.network.OpenAiApiClient
import com.lanline.app.data.network.ProxyConnectionInfo
import com.lanline.app.data.network.TailscaleManager
import com.lanline.app.data.network.TailscaleProxyProvider
import com.lanline.app.data.network.TailscaleTsnetTransportClient
import com.lanline.app.data.repository.NodeRepository
import com.lanline.app.domain.model.ActiveRoute
import com.lanline.app.domain.model.RoutingMode
import com.lanline.app.domain.model.ServerNode
import com.lanline.app.domain.util.TailscaleAddressDetector
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TailscaleRoutingTest {

    @Test
    fun `detects Tailscale CGNAT IPv4 boundaries accurately`() {
        assertTrue(TailscaleAddressDetector.isTailscaleAddress("100.64.0.1:1234"))
        assertTrue(TailscaleAddressDetector.isTailscaleAddress("http://100.100.100.100:8642/v1"))
        assertTrue(TailscaleAddressDetector.isTailscaleAddress("http://100.127.255.254:1234/v1"))

        assertFalse(TailscaleAddressDetector.isTailscaleAddress("http://100.63.255.255:1234/v1"))
        assertFalse(TailscaleAddressDetector.isTailscaleAddress("http://100.128.0.1:1234/v1"))
        assertFalse(TailscaleAddressDetector.isTailscaleAddress("http://192.168.1.50:1234/v1"))
        assertFalse(TailscaleAddressDetector.isTailscaleAddress("http://10.0.0.5:8642/v1"))
    }

    @Test
    fun `detects MagicDNS ts net and Tailscale IPv6 addresses`() {
        assertTrue(TailscaleAddressDetector.isTailscaleAddress("https://desktop-5090.tail1234.ts.net/v1"))
        assertTrue(TailscaleAddressDetector.isTailscaleAddress("http://[fd7a:115c:a1e0::1]:1234/v1"))

        assertFalse(TailscaleAddressDetector.isTailscaleAddress("https://llm.example.com/v1"))
        assertFalse(TailscaleAddressDetector.isTailscaleAddress("http://[fe80::1]:1234/v1"))
    }

    @Test
    fun `tsnet transport resolves through authenticated loopback proxy preserving subpath`() = runTest {
        val fakeProvider = object : TailscaleProxyProvider {
            override suspend fun ensureConnected(timeoutMs: Long): Result<ProxyConnectionInfo> =
                Result.success(ProxyConnectionInfo(port = 43210, token = "secret-hex-token"))
        }
        val tsTransport = TailscaleTsnetTransportClient(fakeProvider)

        val node = ServerNode(
            id = "ts1",
            name = "Mac Mini Hermes",
            baseUrl = "https://mac-mini.tail999.ts.net/hermes/v1",
            routingMode = RoutingMode.AUTO,
        )

        val endpoint = tsTransport.resolveEndpoint(node)
        assertEquals("http://127.0.0.1:43210/proxy/hermes/v1", endpoint.baseUrl)
        assertEquals("secret-hex-token", endpoint.extraHeaders[TailscaleTsnetTransportClient.PROXY_TOKEN_HEADER])
        assertEquals("https://mac-mini.tail999.ts.net", endpoint.extraHeaders[TailscaleTsnetTransportClient.TARGET_ORIGIN_HEADER])
    }

    @Test
    fun `hybrid transport respects AUTO, DIRECT_LAN, and TAILSCALE routing modes`() = runTest {
        val fakeProvider = object : TailscaleProxyProvider {
            override suspend fun ensureConnected(timeoutMs: Long): Result<ProxyConnectionInfo> =
                Result.success(ProxyConnectionInfo(port = 51111, token = "tok"))
        }
        val hybrid = HybridTransportClient(
            directLanTransport = DirectLanTransportClient(),
            tailscaleTransport = TailscaleTsnetTransportClient(fakeProvider),
        )

        val lanAuto = ServerNode(id = "1", name = "Home PC", baseUrl = "http://192.168.1.50:1234/v1", routingMode = RoutingMode.AUTO)
        val tsAuto = ServerNode(id = "2", name = "TS PC", baseUrl = "http://100.80.1.5:1234/v1", routingMode = RoutingMode.AUTO)
        val subnetForcedTs = ServerNode(id = "3", name = "Subnet PC", baseUrl = "http://192.168.1.50:1234/v1", routingMode = RoutingMode.TAILSCALE)
        val tsForcedLan = ServerNode(id = "4", name = "Direct Override", baseUrl = "http://100.80.1.5:1234/v1", routingMode = RoutingMode.DIRECT_LAN)

        assertFalse(hybrid.shouldUseTailscale(lanAuto))
        assertEquals("http://192.168.1.50:1234/v1", hybrid.resolveEndpoint(lanAuto).baseUrl)

        assertTrue(hybrid.shouldUseTailscale(tsAuto))
        assertEquals("http://127.0.0.1:51111/proxy/v1", hybrid.resolveEndpoint(tsAuto).baseUrl)

        assertTrue(hybrid.shouldUseTailscale(subnetForcedTs))
        assertEquals("http://127.0.0.1:51111/proxy/v1", hybrid.resolveEndpoint(subnetForcedTs).baseUrl)

        assertFalse(hybrid.shouldUseTailscale(tsForcedLan))
        assertEquals("http://100.80.1.5:1234/v1", hybrid.resolveEndpoint(tsForcedLan).baseUrl)
    }

    @Test
    fun `tsnet transport surfaces friendly ApiException when not signed in`() = runTest {
        val failingProvider = object : TailscaleProxyProvider {
            override suspend fun ensureConnected(timeoutMs: Long): Result<ProxyConnectionInfo> =
                Result.failure(OpenAiApiClient.ApiException("Tailscale isn't connected yet."))
        }
        val tsTransport = TailscaleTsnetTransportClient(failingProvider)
        val node = ServerNode(id = "ts1", name = "Remote", baseUrl = "http://100.64.0.5:1234/v1")

        var caught: OpenAiApiClient.ApiException? = null
        try {
            tsTransport.resolveEndpoint(node)
        } catch (ex: OpenAiApiClient.ApiException) {
            caught = ex
        }
        assertEquals("Tailscale isn't connected yet.", caught?.message)
    }

    @Test
    fun `dual paired node auto-switches between Home Wi-Fi and Tailscale and supports overrides`() = runTest {
        val fakeProvider = object : TailscaleProxyProvider {
            override suspend fun ensureConnected(timeoutMs: Long): Result<ProxyConnectionInfo> =
                Result.success(ProxyConnectionInfo(port = 52222, token = "dual-tok"))
        }
        var homeReachable = true
        val fakeChecker = object : LanReachabilityChecker {
            override suspend fun isLocalEndpointReachable(url: String): Boolean = homeReachable
            override fun invalidate(url: String?) = Unit
        }
        val hybrid = HybridTransportClient(
            directLanTransport = DirectLanTransportClient(),
            tailscaleTransport = TailscaleTsnetTransportClient(fakeProvider),
            lanReachabilityChecker = fakeChecker,
        )

        val dualNode = ServerNode(
            id = "desktop-5090",
            name = "5090 Desktop",
            baseUrl = "http://100.64.1.20:1234/v1",
            localWifiUrl = "http://192.168.1.50:1234/v1",
            routingMode = RoutingMode.AUTO,
        )

        // At home on Wi-Fi -> prefers direct Home Wi-Fi
        val homeEndpoint = hybrid.resolveEndpoint(dualNode)
        assertEquals("http://192.168.1.50:1234/v1", homeEndpoint.baseUrl)
        assertEquals(ActiveRoute.DIRECT_WIFI, homeEndpoint.activeRoute)
        assertEquals(ActiveRoute.DIRECT_WIFI, hybrid.activeRouteByNodeId.value["desktop-5090"])

        // Leave the house -> auto-switches to Tailscale primary
        homeReachable = false
        val awayEndpoint = hybrid.resolveEndpoint(dualNode)
        assertEquals("http://127.0.0.1:52222/proxy/v1", awayEndpoint.baseUrl)
        assertEquals("http://100.64.1.20:1234", awayEndpoint.extraHeaders[TailscaleTsnetTransportClient.TARGET_ORIGIN_HEADER])
        assertEquals(ActiveRoute.TAILSCALE, awayEndpoint.activeRoute)
        assertEquals(ActiveRoute.TAILSCALE, hybrid.activeRouteByNodeId.value["desktop-5090"])

        // Forced Tailscale override even while home Wi-Fi is reachable
        homeReachable = true
        val forcedTs = hybrid.resolveEndpoint(dualNode.copy(routingMode = RoutingMode.TAILSCALE))
        assertEquals(ActiveRoute.TAILSCALE, forcedTs.activeRoute)
        assertEquals("http://127.0.0.1:52222/proxy/v1", forcedTs.baseUrl)

        // Forced Wi-Fi override even if reachability checker returns false
        homeReachable = false
        val forcedWifi = hybrid.resolveEndpoint(dualNode.copy(routingMode = RoutingMode.DIRECT_LAN))
        assertEquals(ActiveRoute.DIRECT_WIFI, forcedWifi.activeRoute)
        assertEquals("http://192.168.1.50:1234/v1", forcedWifi.baseUrl)
    }

    @Test
    fun `dual paired failover invalidates LAN cache and falls back to Tailscale`() = runTest {
        val fakeProvider = object : TailscaleProxyProvider {
            override suspend fun ensureConnected(timeoutMs: Long): Result<ProxyConnectionInfo> =
                Result.success(ProxyConnectionInfo(port = 53333, token = "failover-tok"))
        }
        var invalidatedUrl: String? = null
        val fakeChecker = object : LanReachabilityChecker {
            override suspend fun isLocalEndpointReachable(url: String): Boolean = true
            override fun invalidate(url: String?) {
                invalidatedUrl = url
            }
        }
        val hybrid = HybridTransportClient(
            directLanTransport = DirectLanTransportClient(),
            tailscaleTransport = TailscaleTsnetTransportClient(fakeProvider),
            lanReachabilityChecker = fakeChecker,
        )

        val dualNode = ServerNode(
            id = "hermes-mac",
            name = "Mac Mini Hermes",
            baseUrl = "http://100.64.1.60:8642/v1",
            localWifiUrl = "http://192.168.1.60:8642/v1",
            routingMode = RoutingMode.AUTO,
        )

        val wifiEndpoint = hybrid.resolveEndpoint(dualNode)
        assertEquals(ActiveRoute.DIRECT_WIFI, wifiEndpoint.activeRoute)

        val fallback = hybrid.resolveFallbackEndpoint(dualNode, wifiEndpoint)
        assertNotNull(fallback)
        assertEquals("http://192.168.1.60:8642/v1", invalidatedUrl)
        assertEquals(ActiveRoute.TAILSCALE, fallback!!.activeRoute)
        assertEquals("http://127.0.0.1:53333/proxy/v1", fallback.baseUrl)
        assertEquals(ActiveRoute.TAILSCALE, hybrid.activeRouteByNodeId.value["hermes-mac"])

        // No secondary fallback once already on Tailscale or when forced to DIRECT_LAN
        assertNull(hybrid.resolveFallbackEndpoint(dualNode, fallback))
        assertNull(hybrid.resolveFallbackEndpoint(dualNode.copy(routingMode = RoutingMode.DIRECT_LAN), wifiEndpoint))
    }

    @Test
    fun `LAN reachability checker skips probe on cellular and caches per Wi-Fi generation`() = runTest {
        var onWifi = false
        var generation = 1L
        var nowMs = 10_000L
        var probeResult = true
        var probeCount = 0

        val checker = CachingLanReachabilityChecker(
            isWifiActive = { onWifi },
            networkGeneration = { generation },
            tcpProbe = { _, _, _ ->
                probeCount++
                probeResult
            },
            clockMs = { nowMs },
            cacheTtlMs = 60_000L,
        )

        // Cellular -> skips TCP probe completely (0 ms)
        assertFalse(checker.isLocalEndpointReachable("http://192.168.1.50:1234/v1"))
        assertEquals(0, probeCount)

        // Join home Wi-Fi -> probes once and caches hit
        onWifi = true
        assertTrue(checker.isLocalEndpointReachable("http://192.168.1.50:1234/v1"))
        assertTrue(checker.isLocalEndpointReachable("http://192.168.1.50:1234/v1"))
        assertEquals(1, probeCount)

        // Switch to a different Wi-Fi network (coffee shop) -> generation bumps -> re-probes once & caches miss
        generation = 2L
        probeResult = false
        assertFalse(checker.isLocalEndpointReachable("http://192.168.1.50:1234/v1"))
        assertFalse(checker.isLocalEndpointReachable("http://192.168.1.50:1234/v1"))
        assertEquals(2, probeCount)

        // TTL expires -> re-probes
        nowMs += 65_000L
        probeResult = true
        assertTrue(checker.isLocalEndpointReachable("http://192.168.1.50:1234/v1"))
        assertEquals(3, probeCount)
    }

    @Test
    fun `resolveStoredUrls and ServerNode helpers preserve dual and single address modes`() {
        val (dualPrimary, dualWifi) = NodeRepository.resolveStoredUrls(
            rawTailscaleUrl = "100.64.1.20:1234",
            rawLocalWifiUrl = "192.168.1.50:1234",
        )
        assertEquals("http://100.64.1.20:1234/v1", dualPrimary)
        assertEquals("http://192.168.1.50:1234/v1", dualWifi)

        val dualNode = ServerNode(id = "d", name = "Dual", baseUrl = dualPrimary, localWifiUrl = dualWifi)
        assertTrue(dualNode.isDualPaired)
        assertEquals("http://100.64.1.20:1234/v1", dualNode.tailscaleAddress)
        assertEquals("http://192.168.1.50:1234/v1", dualNode.wifiAddress)

        val (wifiOnlyPrimary, wifiOnlySecondary) = NodeRepository.resolveStoredUrls(
            rawTailscaleUrl = "",
            rawLocalWifiUrl = "192.168.1.50:1234",
        )
        assertEquals("http://192.168.1.50:1234/v1", wifiOnlyPrimary)
        assertNull(wifiOnlySecondary)

        val wifiNode = ServerNode(id = "w", name = "WiFi", baseUrl = wifiOnlyPrimary)
        assertFalse(wifiNode.isDualPaired)
        assertNull(wifiNode.tailscaleAddress)
        assertEquals("http://192.168.1.50:1234/v1", wifiNode.wifiAddress)
    }

    @Test
    fun `health check endpoint invalidates stale LAN cache and avoids forcing Tailscale reconnect`() = runTest {
        var ensureConnectedCalled = false
        var healthProxyCalled = false
        val passiveProvider = object : TailscaleProxyProvider {
            override suspend fun ensureConnected(timeoutMs: Long): Result<ProxyConnectionInfo> {
                ensureConnectedCalled = true
                return Result.success(ProxyConnectionInfo(port = 55555, token = "forced"))
            }

            override suspend fun getProxyForHealthCheck(waitIfStartingMs: Long): Result<ProxyConnectionInfo> {
                healthProxyCalled = true
                return Result.failure(
                    OpenAiApiClient.ApiException(
                        message = "Tailscale is disconnected.",
                        isConnectivityError = true,
                        shortReason = "Tailscale off",
                    ),
                )
            }
        }

        var invalidatedUrl: String? = null
        val fakeChecker = object : LanReachabilityChecker {
            override suspend fun isLocalEndpointReachable(url: String): Boolean = false
            override fun invalidate(url: String?) {
                invalidatedUrl = url
            }
        }

        val hybrid = HybridTransportClient(
            directLanTransport = DirectLanTransportClient(),
            tailscaleTransport = TailscaleTsnetTransportClient(passiveProvider),
            lanReachabilityChecker = fakeChecker,
        )

        val dualNode = ServerNode(
            id = "dual-1",
            name = "5090 Desktop",
            baseUrl = "http://100.64.1.20:1234/v1",
            localWifiUrl = "http://192.168.1.50:1234/v1",
            routingMode = RoutingMode.AUTO,
        )

        var caught: OpenAiApiClient.ApiException? = null
        try {
            hybrid.resolveHealthCheckEndpoint(dualNode)
        } catch (ex: OpenAiApiClient.ApiException) {
            caught = ex
        }

        assertEquals("http://192.168.1.50:1234/v1", invalidatedUrl)
        assertTrue(healthProxyCalled)
        assertFalse(ensureConnectedCalled)
        assertEquals("Tailscale off", caught?.shortReason)
    }

    @Test
    fun `health check attaches fresh-connection header, uses route-specific clients, and supports bidirectional failover`() = runTest {
        val fakeProvider = object : TailscaleProxyProvider {
            override suspend fun ensureConnected(timeoutMs: Long): Result<ProxyConnectionInfo> =
                Result.success(ProxyConnectionInfo(port = 56666, token = "hc-tok"))
        }
        var wifiActive = true
        val fakeChecker = object : LanReachabilityChecker {
            override suspend fun isLocalEndpointReachable(url: String): Boolean = false
            override fun isWifiCurrentlyActive(): Boolean = wifiActive
            override fun invalidate(url: String?) = Unit
        }

        val directLan = DirectLanTransportClient()
        val tailscale = TailscaleTsnetTransportClient(fakeProvider)
        val hybrid = HybridTransportClient(
            directLanTransport = directLan,
            tailscaleTransport = tailscale,
            lanReachabilityChecker = fakeChecker,
        )

        val dualNode = ServerNode(
            id = "dual-hc",
            name = "Desktop Server",
            baseUrl = "http://100.64.1.20:1234/v1",
            localWifiUrl = "http://192.168.1.50:1234/v1",
            routingMode = RoutingMode.AUTO,
        )

        // Route-specific health-check clients are honored by HybridTransportClient
        assertEquals(directLan.healthCheckHttpClient(), hybrid.healthCheckHttpClient(ActiveRoute.DIRECT_WIFI))
        assertEquals(tailscale.healthCheckHttpClient(), hybrid.healthCheckHttpClient(ActiveRoute.TAILSCALE))
        assertTrue(
            hybrid.healthCheckHttpClient(ActiveRoute.TAILSCALE).callTimeoutMillis >= 10_000,
        )

        // Initial LAN probe missed -> resolves Tailscale with X-LANline-Health-Check: 1 header
        val tsEndpoint = hybrid.resolveHealthCheckEndpoint(dualNode)
        assertEquals(ActiveRoute.TAILSCALE, tsEndpoint.activeRoute)
        assertEquals("1", tsEndpoint.extraHeaders[TailscaleTsnetTransportClient.HEALTH_CHECK_HEADER])

        // If Tailscale fails while on Wi-Fi, bidirectional failover falls back to Home Wi-Fi
        val wifiFallback = hybrid.resolveHealthCheckFallbackEndpoint(dualNode, tsEndpoint)
        assertNotNull(wifiFallback)
        assertEquals(ActiveRoute.DIRECT_WIFI, wifiFallback!!.activeRoute)
        assertEquals("http://192.168.1.50:1234/v1", wifiFallback.baseUrl)

        // Away on cellular -> Tailscale failure does NOT attempt local Wi-Fi fallback
        wifiActive = false
        assertNull(hybrid.resolveHealthCheckFallbackEndpoint(dualNode, tsEndpoint))
    }

    @Test
    fun `network change deduplicator ignores identical RSSI-only snapshots and fires on real transitions`() {
        val dedup = NetworkChangeDeduplicator()
        val homeWifi = NetworkConnectivityFingerprint(
            networkHandle = 101L,
            hasWifi = true,
            hasEthernet = false,
            hasCellular = false,
            hasVpn = false,
            hasInternetCapability = true,
            interfaceName = "wlan0",
            addresses = listOf("192.168.1.42"),
        )
        val cellular = homeWifi.copy(
            networkHandle = 202L,
            hasWifi = false,
            hasCellular = true,
            interfaceName = "rmnet0",
            addresses = listOf("10.12.34.56"),
        )

        // First snapshot fires
        assertTrue(dedup.onSnapshot(homeWifi))
        // Repeated identical snapshots (e.g., Wi-Fi RSSI / bandwidth changes) are ignored
        assertFalse(dedup.onSnapshot(homeWifi.copy()))
        assertFalse(dedup.onSnapshot(homeWifi))

        // Switching to cellular fires
        assertTrue(dedup.onSnapshot(cellular))
        assertFalse(dedup.onSnapshot(cellular))

        // Losing network clears fingerprint so reconnecting to same Wi-Fi fires again
        dedup.onNetworkLost()
        assertTrue(dedup.onSnapshot(homeWifi))
    }

    @Test
    fun `safe auto mode prefers encrypted Tailscale when connected unless Direct Wi-Fi opt-in is enabled`() = runTest {
        val fakeProvider = object : TailscaleProxyProvider {
            override val isConnectedNow: Boolean = true
            override suspend fun ensureConnected(timeoutMs: Long): Result<ProxyConnectionInfo> =
                Result.success(ProxyConnectionInfo(port = 57777, token = "safe-tok"))
        }
        var probeCount = 0
        val cafeWifiChecker = object : LanReachabilityChecker {
            override suspend fun isLocalEndpointReachable(url: String): Boolean {
                probeCount++
                return true // Simulates another machine answering on hotel/café 192.168.1.50
            }

            override fun isWifiCurrentlyActive(): Boolean = true
            override fun invalidate(url: String?) = Unit
        }

        var tailscaleConnected = true
        var preferDirectWifi = false

        val hybrid = HybridTransportClient(
            directLanTransport = DirectLanTransportClient(),
            tailscaleTransport = TailscaleTsnetTransportClient(fakeProvider),
            lanReachabilityChecker = cafeWifiChecker,
            isTailscaleConnected = { tailscaleConnected },
            preferDirectWifiOverTailscale = { preferDirectWifi },
        )

        val dualNode = ServerNode(
            id = "safe-dual",
            name = "5090 Desktop",
            baseUrl = "http://100.64.1.20:1234/v1",
            localWifiUrl = "http://192.168.1.50:1234/v1",
            routingMode = RoutingMode.AUTO,
        )

        // Default Safe Auto: Tailscale connected -> routes via encrypted Tailscale without probing café Wi-Fi
        val endpoint = hybrid.resolveEndpoint(dualNode)
        assertEquals(ActiveRoute.TAILSCALE, endpoint.activeRoute)
        assertEquals(0, probeCount)

        // Also blocks unsafe fallback to unverified Wi-Fi during Tailscale health-check failure
        assertNull(hybrid.resolveHealthCheckFallbackEndpoint(dualNode, endpoint))

        // Opt-in Prefer Home Wi-Fi -> routes directly over Wi-Fi even while Tailscale is connected
        preferDirectWifi = true
        val optInWifi = hybrid.resolveEndpoint(dualNode)
        assertEquals(ActiveRoute.DIRECT_WIFI, optInWifi.activeRoute)
        assertEquals("http://192.168.1.50:1234/v1", optInWifi.baseUrl)
        assertTrue(probeCount > 0)

        // With opt-in OFF again, disconnecting Tailscale automatically falls back to Home Wi-Fi
        preferDirectWifi = false
        tailscaleConnected = false
        val tsOffWifi = hybrid.resolveEndpoint(dualNode)
        assertEquals(ActiveRoute.DIRECT_WIFI, tsOffWifi.activeRoute)
    }

    @Test
    fun `intentional Tailscale Disconnect blocks silent auto-reconnect until user taps Reconnect`() {
        val notSignedIn = TailscaleManager.resolveDisconnectedEnsureError(
            isDisconnected = true,
            isSignedIn = false,
            hasPersistedSession = false,
            isEnabled = false,
        )
        assertNotNull(notSignedIn)
        assertTrue(notSignedIn!!.message.contains("sign in", ignoreCase = true))

        val intentionallyDisconnected = TailscaleManager.resolveDisconnectedEnsureError(
            isDisconnected = true,
            isSignedIn = true,
            hasPersistedSession = true,
            isEnabled = false,
        )
        assertNotNull(intentionallyDisconnected)
        assertTrue(intentionallyDisconnected!!.message.contains("Reconnect Tailscale"))

        // If user left Tailscale enabled (e.g., recovering from transient error), auto-start is allowed.
        val enabledAndSignedIn = TailscaleManager.resolveDisconnectedEnsureError(
            isDisconnected = true,
            isSignedIn = true,
            hasPersistedSession = true,
            isEnabled = true,
        )
        assertNull(enabledAndSignedIn)
    }

    @Test
    fun `short MagicDNS or custom domain entered only in Tailscale box resolves to TAILSCALE mode`() {
        assertEquals(
            RoutingMode.TAILSCALE,
            NodeRepository.resolveEffectiveRoutingMode(
                rawTailscaleUrl = "desktop:1234",
                rawLocalWifiUrl = "",
                requestedMode = RoutingMode.AUTO,
            ),
        )
        assertEquals(
            RoutingMode.TAILSCALE,
            NodeRepository.resolveEffectiveRoutingMode(
                rawTailscaleUrl = "https://llm.myhome.example/v1",
                rawLocalWifiUrl = "",
                requestedMode = RoutingMode.AUTO,
            ),
        )
        // Standard Tailscale IPs and dual-paired servers stay AUTO
        assertEquals(
            RoutingMode.AUTO,
            NodeRepository.resolveEffectiveRoutingMode(
                rawTailscaleUrl = "100.64.1.20:1234",
                rawLocalWifiUrl = "",
                requestedMode = RoutingMode.AUTO,
            ),
        )
        assertEquals(
            RoutingMode.AUTO,
            NodeRepository.resolveEffectiveRoutingMode(
                rawTailscaleUrl = "desktop:1234",
                rawLocalWifiUrl = "192.168.1.50:1234",
                requestedMode = RoutingMode.AUTO,
            ),
        )
        // LAN-only server stays AUTO (Direct LAN), even if accidentally entered in the top box
        assertEquals(
            RoutingMode.AUTO,
            NodeRepository.resolveEffectiveRoutingMode(
                rawTailscaleUrl = "",
                rawLocalWifiUrl = "192.168.1.50:1234",
                requestedMode = RoutingMode.AUTO,
            ),
        )
        assertEquals(
            RoutingMode.AUTO,
            NodeRepository.resolveEffectiveRoutingMode(
                rawTailscaleUrl = "192.168.0.63:1234",
                rawLocalWifiUrl = "",
                requestedMode = RoutingMode.AUTO,
            ),
        )
        assertEquals(
            RoutingMode.AUTO,
            NodeRepository.resolveEffectiveRoutingMode(
                rawTailscaleUrl = "10.0.0.25:8080",
                rawLocalWifiUrl = "",
                requestedMode = RoutingMode.AUTO,
            ),
        )
    }
}
