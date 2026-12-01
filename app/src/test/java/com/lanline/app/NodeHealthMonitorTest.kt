package com.lanline.app

import com.lanline.app.data.network.NetworkErrorMapper
import com.lanline.app.data.network.OpenAiApiClient
import com.lanline.app.data.repository.NodeHealthMonitor
import com.lanline.app.data.repository.NodePingOutcome
import com.lanline.app.domain.model.ActiveRoute
import com.lanline.app.domain.model.NodeHealth
import com.lanline.app.domain.model.NodeHealthReducer
import com.lanline.app.domain.model.NodeReachability
import com.lanline.app.domain.model.RoutingMode
import com.lanline.app.domain.model.ServerNode
import com.lanline.app.domain.model.TailscaleState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.EOFException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

@OptIn(ExperimentalCoroutinesApi::class)
class NodeHealthMonitorTest {

    private val sampleNode = ServerNode(
        id = "n1",
        name = "Desktop Server",
        baseUrl = "http://192.168.1.50:1234/v1",
    )

    private val tailscaleNode = ServerNode(
        id = "ts1",
        name = "Remote Desktop",
        baseUrl = "http://100.64.1.20:1234/v1",
        routingMode = RoutingMode.AUTO,
    )

    @Test
    fun `reducer avoids flickering known online or offline status and tracks consecutive failures`() {
        // Initial unknown state transitions to CHECKING
        val initial = NodeHealthReducer.onCheckStarted(previous = null)
        assertEquals(NodeReachability.CHECKING, initial.status)

        // Succeeds -> ONLINE with consecutiveFailures reset to 0
        val online = NodeHealthReducer.onCheckSucceeded(
            nowMs = 1_000L,
            latencyMs = 14L,
            activeRoute = ActiveRoute.DIRECT_WIFI,
        )
        assertEquals(NodeReachability.ONLINE, online.status)
        assertEquals(14L, online.latencyMs)
        assertEquals(0, online.consecutiveFailures)

        // Subsequent periodic check keeps ONLINE steady (no flicker)
        val rechecking = NodeHealthReducer.onCheckStarted(previous = online, forceCheckingState = false)
        assertEquals(NodeReachability.ONLINE, rechecking.status)

        // Forced check (e.g. URL edited) shows CHECKING again
        val forced = NodeHealthReducer.onCheckStarted(previous = online, forceCheckingState = true)
        assertEquals(NodeReachability.CHECKING, forced.status)

        // Consecutive failures increment cleanly and reset on recovery
        val offline1 = NodeHealthReducer.onCheckFailed(nowMs = 2_000L, detail = "Timed out", previous = online)
        assertEquals(NodeReachability.OFFLINE, offline1.status)
        assertEquals("Timed out", offline1.detail)
        assertEquals(1, offline1.consecutiveFailures)
        assertNull(offline1.latencyMs)

        val offline2 = NodeHealthReducer.onCheckFailed(nowMs = 3_000L, detail = "Timed out", previous = offline1)
        assertEquals(2, offline2.consecutiveFailures)

        val recovered = NodeHealthReducer.onCheckSucceeded(nowMs = 4_000L, latencyMs = 10L)
        assertEquals(0, recovered.consecutiveFailures)
    }

    @Test
    fun `monitor pings immediately on foreground, uses stepped recovery, and pauses in background`() = runTest {
        val nodesFlow = MutableStateFlow(listOf(sampleNode))
        val isInForeground = MutableStateFlow(false)
        val isStreamRunning = MutableStateFlow(false)
        val tailscaleState = MutableStateFlow<TailscaleState>(TailscaleState.Disconnected)
        val networkChangeCount = MutableStateFlow(1L)

        var nowMs = 10_000L
        var pingCount = 0
        var shouldSucceed = false

        val monitor = NodeHealthMonitor(
            nodesFlow = nodesFlow,
            isInForeground = isInForeground,
            isStreamRunning = isStreamRunning,
            tailscaleState = tailscaleState,
            networkChangeCount = networkChangeCount,
            pingNode = {
                pingCount++
                if (shouldSucceed) {
                    Result.success(NodePingOutcome(ActiveRoute.DIRECT_WIFI, latencyMs = 12L))
                } else {
                    Result.failure(
                        OpenAiApiClient.ApiException(
                            message = "Connection refused",
                            isConnectivityError = true,
                            shortReason = "App not running",
                            isTransient = false,
                        ),
                    )
                }
            },
            scope = backgroundScope,
            clockMs = { nowMs },
            pollIntervalMs = 60_000L,
            offlineInitialRetryMs = 15_000L,
            offlineSecondRetryMs = 30_000L,
            foregroundResumeSettleDelayMs = 350L,
            foregroundResumeDebounceMs = 8_000L,
            networkSettleDelayMs = 1_000L,
        )

        monitor.start()
        runCurrent()

        // While app is not in foreground yet -> 0 pings
        assertEquals(0, pingCount)

        // First foreground launch -> immediate definitive failure -> OFFLINE (consecutiveFailures = 1)
        isInForeground.value = true
        runCurrent()
        assertEquals(1, pingCount)
        assertEquals(NodeReachability.OFFLINE, monitor.healthByNodeId.value["n1"]?.status)
        assertEquals("App not running", monitor.healthByNodeId.value["n1"]?.detail)
        assertEquals(1, monitor.healthByNodeId.value["n1"]?.consecutiveFailures)

        // Stepped recovery #1: after 15s -> still offline -> consecutiveFailures becomes 2
        nowMs += 15_000L
        advanceTimeBy(15_000L)
        runCurrent()
        assertEquals(2, pingCount)
        assertEquals(2, monitor.healthByNodeId.value["n1"]?.consecutiveFailures)

        // After 15s more -> NOT due yet (2nd step waits 30s)
        nowMs += 15_000L
        advanceTimeBy(15_000L)
        runCurrent()
        assertEquals(2, pingCount)

        // After another 15s (30s total) -> PC came back online -> flips to ONLINE
        shouldSucceed = true
        nowMs += 15_000L
        advanceTimeBy(15_000L)
        runCurrent()
        assertEquals(3, pingCount)
        assertEquals(NodeReachability.ONLINE, monitor.healthByNodeId.value["n1"]?.status)
        assertEquals(0, monitor.healthByNodeId.value["n1"]?.consecutiveFailures)

        // App goes to background -> zero pings even after 3 minutes
        isInForeground.value = false
        runCurrent()
        nowMs += 180_000L
        advanceTimeBy(180_000L)
        runCurrent()
        assertEquals(3, pingCount)

        // App returns to foreground after >8s -> waits 350ms settle delay, then pings fresh
        isInForeground.value = true
        runCurrent()
        assertEquals(3, pingCount)
        nowMs += 350L
        advanceTimeBy(350L)
        runCurrent()
        assertEquals(4, pingCount)
    }

    @Test
    fun `single transient timeout confirms once, nudges Tailscale, and keeps healthy node ONLINE`() = runTest {
        val nodesFlow = MutableStateFlow(listOf(tailscaleNode))
        val isInForeground = MutableStateFlow(true)
        val isStreamRunning = MutableStateFlow(false)
        val tailscaleState = MutableStateFlow<TailscaleState>(
            TailscaleState.Connected("lanline-android", "100.64.0.2"),
        )
        val networkChangeCount = MutableStateFlow(1L)

        var nowMs = 1_000L
        var pingCount = 0
        var nudgeCount = 0
        val outcomes = ArrayDeque(
            listOf(
                // Initial launch succeeds
                Result.success(NodePingOutcome(ActiveRoute.TAILSCALE, latencyMs = 35L)),
                // 60s heartbeat hits a transient timeout glitch
                Result.failure(
                    OpenAiApiClient.ApiException(
                        message = "Timed out",
                        isConnectivityError = true,
                        shortReason = "Timed out",
                        isTransient = true,
                    ),
                ),
                // Confirmation retry 1.5s later succeeds cleanly
                Result.success(NodePingOutcome(ActiveRoute.TAILSCALE, latencyMs = 42L)),
            ),
        )

        val monitor = NodeHealthMonitor(
            nodesFlow = nodesFlow,
            isInForeground = isInForeground,
            isStreamRunning = isStreamRunning,
            tailscaleState = tailscaleState,
            networkChangeCount = networkChangeCount,
            pingNode = {
                pingCount++
                outcomes.removeFirst()
            },
            onTransientTailscaleTimeout = { nudgeCount++ },
            scope = backgroundScope,
            clockMs = { nowMs },
            pollIntervalMs = 60_000L,
            transientConfirmDelayMs = 1_500L,
        )

        monitor.start()
        runCurrent()
        assertEquals(1, pingCount)
        assertEquals(NodeReachability.ONLINE, monitor.healthByNodeId.value["ts1"]?.status)

        // Advance 60s -> first attempt times out -> status MUST stay ONLINE (no red flash!) & nudge fires
        nowMs += 60_000L
        advanceTimeBy(60_000L)
        runCurrent()
        assertEquals(2, pingCount)
        assertEquals(1, nudgeCount)
        assertEquals(NodeReachability.ONLINE, monitor.healthByNodeId.value["ts1"]?.status)

        // Advance 1.5s -> confirmation retry runs and succeeds -> stayed ONLINE the entire time
        nowMs += 1_500L
        advanceTimeBy(1_500L)
        runCurrent()
        assertEquals(3, pingCount)
        assertEquals(NodeReachability.ONLINE, monitor.healthByNodeId.value["ts1"]?.status)
    }

    @Test
    fun `two consecutive transient timeouts flip ONLINE node to OFFLINE`() = runTest {
        val nodesFlow = MutableStateFlow(listOf(sampleNode))
        val isInForeground = MutableStateFlow(true)
        val isStreamRunning = MutableStateFlow(false)
        val tailscaleState = MutableStateFlow<TailscaleState>(TailscaleState.Disconnected)
        val networkChangeCount = MutableStateFlow(1L)

        var nowMs = 1_000L
        var pingCount = 0
        var shouldFail = false

        val monitor = NodeHealthMonitor(
            nodesFlow = nodesFlow,
            isInForeground = isInForeground,
            isStreamRunning = isStreamRunning,
            tailscaleState = tailscaleState,
            networkChangeCount = networkChangeCount,
            pingNode = {
                pingCount++
                if (!shouldFail) {
                    Result.success(NodePingOutcome(ActiveRoute.DIRECT_WIFI, latencyMs = 8L))
                } else {
                    Result.failure(
                        OpenAiApiClient.ApiException(
                            message = "Timed out",
                            isConnectivityError = true,
                            shortReason = "Timed out",
                            isTransient = true,
                        ),
                    )
                }
            },
            scope = backgroundScope,
            clockMs = { nowMs },
            pollIntervalMs = 60_000L,
            transientConfirmDelayMs = 1_500L,
        )

        monitor.start()
        runCurrent()
        assertEquals(NodeReachability.ONLINE, monitor.healthByNodeId.value["n1"]?.status)

        // Desktop goes to sleep -> 60s ping fails once, stays ONLINE during 1.5s confirm window
        shouldFail = true
        nowMs += 60_000L
        advanceTimeBy(60_000L)
        runCurrent()
        assertEquals(2, pingCount)
        assertEquals(NodeReachability.ONLINE, monitor.healthByNodeId.value["n1"]?.status)

        // Confirmation retry also times out -> flips cleanly to OFFLINE ("Timed out")
        nowMs += 1_500L
        advanceTimeBy(1_500L)
        runCurrent()
        assertEquals(3, pingCount)
        assertEquals(NodeReachability.OFFLINE, monitor.healthByNodeId.value["n1"]?.status)
        assertEquals("Timed out", monitor.healthByNodeId.value["n1"]?.detail)
    }

    @Test
    fun `airplane mode or no active network flips ONLINE node offline immediately with zero retries`() = runTest {
        val nodesFlow = MutableStateFlow(listOf(sampleNode))
        val isInForeground = MutableStateFlow(true)
        val isStreamRunning = MutableStateFlow(false)
        val tailscaleState = MutableStateFlow<TailscaleState>(TailscaleState.Disconnected)
        val networkChangeCount = MutableStateFlow(1L)

        var nowMs = 1_000L
        var networkOnline = true
        var pingCount = 0

        val monitor = NodeHealthMonitor(
            nodesFlow = nodesFlow,
            isInForeground = isInForeground,
            isStreamRunning = isStreamRunning,
            tailscaleState = tailscaleState,
            networkChangeCount = networkChangeCount,
            pingNode = {
                pingCount++
                Result.success(NodePingOutcome(ActiveRoute.DIRECT_WIFI, latencyMs = 10L))
            },
            hasActiveNetwork = { networkOnline },
            scope = backgroundScope,
            clockMs = { nowMs },
            pollIntervalMs = 60_000L,
            networkSettleDelayMs = 1_500L,
        )

        monitor.start()
        runCurrent()
        assertEquals(1, pingCount)
        assertEquals(NodeReachability.ONLINE, monitor.healthByNodeId.value["n1"]?.status)

        // Phone turns off Wi-Fi + cellular -> networkChangeCount bumps with hasActiveNetwork() == false
        networkOnline = false
        nowMs += 500L
        networkChangeCount.value = 2L
        runCurrent()

        // Immediately flipped to OFFLINE ("No network") without even waiting for networkSettleDelayMs
        assertEquals(1, pingCount)
        assertEquals(NodeReachability.OFFLINE, monitor.healthByNodeId.value["n1"]?.status)
        assertEquals("No network", monitor.healthByNodeId.value["n1"]?.detail)
    }

    @Test
    fun `pingAllIfStale re-probes offline nodes after short 2s cooldown while sparing fresh online nodes`() = runTest {
        val onlineNode = sampleNode
        val offlineNode = ServerNode(id = "n2", name = "Hermes", baseUrl = "http://192.168.1.60:8642/v1")
        val nodesFlow = MutableStateFlow(listOf(onlineNode, offlineNode))
        val isInForeground = MutableStateFlow(true)
        val isStreamRunning = MutableStateFlow(false)
        val tailscaleState = MutableStateFlow<TailscaleState>(TailscaleState.Disconnected)
        val networkChangeCount = MutableStateFlow(1L)

        var nowMs = 10_000L
        var n1Pings = 0
        var n2Pings = 0
        var n2Online = false

        val monitor = NodeHealthMonitor(
            nodesFlow = nodesFlow,
            isInForeground = isInForeground,
            isStreamRunning = isStreamRunning,
            tailscaleState = tailscaleState,
            networkChangeCount = networkChangeCount,
            pingNode = { node ->
                if (node.id == "n1") {
                    n1Pings++
                    Result.success(NodePingOutcome(ActiveRoute.DIRECT_WIFI, latencyMs = 7L))
                } else {
                    n2Pings++
                    if (n2Online) {
                        Result.success(NodePingOutcome(ActiveRoute.DIRECT_WIFI, latencyMs = 11L))
                    } else {
                        Result.failure(
                            OpenAiApiClient.ApiException(
                                message = "Refused",
                                shortReason = "App not running",
                                isTransient = false,
                            ),
                        )
                    }
                }
            },
            scope = backgroundScope,
            clockMs = { nowMs },
            pollIntervalMs = 60_000L,
        )

        monitor.start()
        runCurrent()
        assertEquals(1, n1Pings)
        assertEquals(1, n2Pings)
        assertEquals(NodeReachability.ONLINE, monitor.healthByNodeId.value["n1"]?.status)
        assertEquals(NodeReachability.OFFLINE, monitor.healthByNodeId.value["n2"]?.status)

        // 3 seconds later user opens Server Picker -> offline node n2 re-probes immediately, online n1 skipped
        n2Online = true
        nowMs += 3_000L
        monitor.pingAllIfStale()
        runCurrent()
        assertEquals(1, n1Pings)
        assertEquals(2, n2Pings)
        assertEquals(NodeReachability.ONLINE, monitor.healthByNodeId.value["n2"]?.status)
    }

    @Test
    fun `monitor skips periodic pings while chat stream is actively running`() = runTest {
        val nodesFlow = MutableStateFlow(listOf(sampleNode))
        val isInForeground = MutableStateFlow(true)
        val isStreamRunning = MutableStateFlow(false)
        val tailscaleState = MutableStateFlow<TailscaleState>(TailscaleState.Disconnected)
        val networkChangeCount = MutableStateFlow(1L)

        var nowMs = 1_000L
        var pingCount = 0

        val monitor = NodeHealthMonitor(
            nodesFlow = nodesFlow,
            isInForeground = isInForeground,
            isStreamRunning = isStreamRunning,
            tailscaleState = tailscaleState,
            networkChangeCount = networkChangeCount,
            pingNode = {
                pingCount++
                Result.success(NodePingOutcome(ActiveRoute.DIRECT_WIFI, latencyMs = 8L))
            },
            scope = backgroundScope,
            clockMs = { nowMs },
            pollIntervalMs = 60_000L,
        )

        monitor.start()
        runCurrent()
        assertEquals(1, pingCount)

        // Stream starts -> periodic heartbeat at 60s should NOT disturb server
        isStreamRunning.value = true
        nowMs += 60_000L
        advanceTimeBy(60_000L)
        runCurrent()
        assertEquals(1, pingCount)

        // Stream finishes -> next loop tick sees node is due and resumes polling
        isStreamRunning.value = false
        nowMs += 15_000L
        advanceTimeBy(15_000L)
        runCurrent()
        assertEquals(2, pingCount)
    }

    @Test
    fun `in-flight stale failure never overwrites a newer live online observation`() = runTest {
        val nodesFlow = MutableStateFlow(listOf(sampleNode))
        val isInForeground = MutableStateFlow(true)
        val isStreamRunning = MutableStateFlow(false)
        val tailscaleState = MutableStateFlow<TailscaleState>(TailscaleState.Disconnected)
        val networkChangeCount = MutableStateFlow(1L)

        var nowMs = 1_000L

        val monitor = NodeHealthMonitor(
            nodesFlow = nodesFlow,
            isInForeground = isInForeground,
            isStreamRunning = isStreamRunning,
            tailscaleState = tailscaleState,
            networkChangeCount = networkChangeCount,
            pingNode = {
                delay(2_000L)
                Result.failure(
                    OpenAiApiClient.ApiException(
                        message = "Timed out",
                        shortReason = "Timed out",
                        isTransient = true,
                    ),
                )
            },
            scope = backgroundScope,
            clockMs = { nowMs },
            pollIntervalMs = 60_000L,
        )

        monitor.start()
        runCurrent()
        assertEquals(NodeReachability.CHECKING, monitor.healthByNodeId.value["n1"]?.status)

        // While initial ping is still hanging, a real reply succeeds at t=1_500ms
        nowMs = 1_500L
        monitor.recordOnline("n1", activeRoute = ActiveRoute.DIRECT_WIFI, latencyMs = 9L)
        assertEquals(NodeReachability.ONLINE, monitor.healthByNodeId.value["n1"]?.status)

        // Older ping finishes failing at t=3_000ms -> must NOT clobber newer ONLINE state
        nowMs = 3_000L
        advanceTimeBy(2_100L)
        runCurrent()
        assertEquals(NodeReachability.ONLINE, monitor.healthByNodeId.value["n1"]?.status)
    }

    @Test
    fun `monitor reacts when Tailscale connects and cleans up deleted nodes`() = runTest {
        val nodesFlow = MutableStateFlow(listOf(sampleNode))
        val isInForeground = MutableStateFlow(true)
        val isStreamRunning = MutableStateFlow(false)
        val tailscaleState = MutableStateFlow<TailscaleState>(TailscaleState.Starting("lanline-android"))
        val networkChangeCount = MutableStateFlow(1L)

        var nowMs = 1_000L
        var pingCount = 0

        val monitor = NodeHealthMonitor(
            nodesFlow = nodesFlow,
            isInForeground = isInForeground,
            isStreamRunning = isStreamRunning,
            tailscaleState = tailscaleState,
            networkChangeCount = networkChangeCount,
            pingNode = {
                pingCount++
                Result.success(NodePingOutcome(ActiveRoute.TAILSCALE, latencyMs = 42L))
            },
            scope = backgroundScope,
            clockMs = { nowMs },
            pollIntervalMs = 60_000L,
        )

        monitor.start()
        runCurrent()
        assertEquals(1, pingCount)

        // Tailscale finishes connecting -> immediately re-pings
        nowMs += 2_000L
        tailscaleState.value = TailscaleState.Connected("lanline-android", "100.64.0.2")
        runCurrent()
        assertEquals(2, pingCount)

        // Deleting node removes stale health entry
        nodesFlow.value = emptyList()
        runCurrent()
        assertFalse("n1" in monitor.healthByNodeId.value)
    }

    @Test
    fun `network error mapper formats Tailscale 502-504 and distinguishes transient vs definitive failures`() {
        val timeoutMsg = NetworkErrorMapper.fromHttpStatus(
            504,
            """{"error":{"message":"Tailscale tunnel timed out reaching 100.64.1.20:1234."}}""",
        )
        assertTrue(timeoutMsg.contains("Tailscale", ignoreCase = true))
        assertTrue(timeoutMsg.contains("awake", ignoreCase = true))
        assertTrue(NetworkErrorMapper.isConnectivityHttpStatus(504))
        assertTrue(NetworkErrorMapper.isTransientHttpStatus(504, """{"error":{"message":"Tailscale tunnel timed out"}}"""))
        assertEquals("Timed out", NetworkErrorMapper.shortReasonForHttpStatus(504, """{"error":{"message":"Tailscale tunnel timed out"}}"""))

        val refusedMsg = NetworkErrorMapper.fromHttpStatus(
            502,
            """{"error":{"message":"Tailscale tunnel could not reach 100.64.1.20:1234: dial tcp: connection refused"}}""",
        )
        assertTrue(refusedMsg.contains("Connection refused", ignoreCase = true))
        assertTrue(NetworkErrorMapper.isConnectivityHttpStatus(502))
        assertFalse(NetworkErrorMapper.isTransientHttpStatus(502, """{"error":{"message":"connection refused"}}"""))
        assertEquals("App not running", NetworkErrorMapper.shortReasonForHttpStatus(502, """{"error":{"message":"connection refused"}}"""))

        // 400/401/404 are NOT transient
        assertFalse(NetworkErrorMapper.isConnectivityHttpStatus(400))
        assertFalse(NetworkErrorMapper.isTransientHttpStatus(401, null))
        assertFalse(NetworkErrorMapper.isTransientHttpStatus(404, null))
        assertEquals("Check API key", NetworkErrorMapper.shortReasonForHttpStatus(401, null))

        // Throwable classification
        assertTrue(NetworkErrorMapper.isTransientThrowable(SocketTimeoutException("timeout")))
        assertTrue(NetworkErrorMapper.isTransientThrowable(EOFException("unexpected end of stream")))
        assertTrue(NetworkErrorMapper.isTransientThrowable(SocketException("Connection reset")))
        assertFalse(NetworkErrorMapper.isTransientThrowable(ConnectException("Connection refused")))
        assertFalse(NetworkErrorMapper.isTransientThrowable(UnknownHostException("no dns")))
        assertFalse(NetworkErrorMapper.isTransientThrowable(NoRouteToHostException("no route")))
        assertFalse(NetworkErrorMapper.isTransientThrowable(SocketException("Network is unreachable")))
        assertEquals("No network", NetworkErrorMapper.shortReasonForThrowable(SocketException("Network is unreachable")))
    }

    @Test
    fun `NodeHealth staleness helper behaves accurately`() {
        val unknown = NodeHealth()
        assertTrue(unknown.isStale(nowMs = 5_000L, maxAgeMs = 10_000L))

        val fresh = NodeHealth(status = NodeReachability.ONLINE, checkedAtMs = 4_000L)
        assertFalse(fresh.isStale(nowMs = 10_000L, maxAgeMs = 10_000L))
        assertTrue(fresh.isStale(nowMs = 14_000L, maxAgeMs = 10_000L))
    }
}
