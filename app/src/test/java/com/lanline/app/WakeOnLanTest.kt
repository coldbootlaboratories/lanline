package com.lanline.app

import com.lanline.app.data.network.DirectLanTransportClient
import com.lanline.app.data.network.HybridTransportClient
import com.lanline.app.data.network.LanReachabilityChecker
import com.lanline.app.data.network.NodeWakeManager
import com.lanline.app.data.network.ProxyConnectionInfo
import com.lanline.app.data.network.TailscaleProxyProvider
import com.lanline.app.data.network.TailscaleTsnetTransportClient
import com.lanline.app.data.network.WakeStrategy
import com.lanline.app.domain.model.ActiveRoute
import com.lanline.app.domain.util.WakeOnLanPacket
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WakeOnLanTest {

    @Test
    fun `normalizes and validates MAC addresses across separators`() {
        assertEquals("AA:BB:CC:DD:EE:FF", WakeOnLanPacket.normalizeMacAddress("aa:bb:cc:dd:ee:ff"))
        assertEquals("AA:BB:CC:DD:EE:FF", WakeOnLanPacket.normalizeMacAddress("aa-bb-cc-dd-ee-ff"))
        assertEquals("AA:BB:CC:DD:EE:FF", WakeOnLanPacket.normalizeMacAddress("aabb.ccdd.eeff"))
        assertEquals("01:23:45:67:89:AB", WakeOnLanPacket.normalizeMacAddress("0123456789ab"))

        assertNull(WakeOnLanPacket.validateMacAddress(""))
        assertNull(WakeOnLanPacket.validateMacAddress("AA:BB:CC:DD:EE:FF"))
        assertNotNull(WakeOnLanPacket.validateMacAddress("AA:BB:CC:DD:EE"))
        assertNotNull(WakeOnLanPacket.validateMacAddress("GG:BB:CC:DD:EE:FF"))
    }

    @Test
    fun `builds exact 102-byte IEEE Wake-on-LAN magic packet`() {
        val packet = WakeOnLanPacket.buildMagicPacket("12-34-56-78-9A-BC")
        assertEquals(102, packet.size)

        // First 6 bytes must be 0xFF.
        for (i in 0 until 6) {
            assertEquals(0xFF.toByte(), packet[i])
        }

        // Next 16 repetitions must match the 6 MAC bytes.
        val expectedMac = byteArrayOf(0x12, 0x34, 0x56, 0x78, 0x9A.toByte(), 0xBC.toByte())
        for (rep in 0 until 16) {
            val base = 6 + rep * 6
            for (b in 0 until 6) {
                assertEquals(expectedMac[b], packet[base + b])
            }
        }
    }

    @Test
    fun `validates and normalizes webhook URLs without appending v1`() {
        assertEquals("http://pi.ts.net:9000/wake", WakeOnLanPacket.normalizeWebhookUrl("pi.ts.net:9000/wake"))
        assertEquals(
            "https://home.ts.net:8123/api/webhook/wake_5090?secret=1",
            WakeOnLanPacket.normalizeWebhookUrl("https://home.ts.net:8123/api/webhook/wake_5090?secret=1"),
        )
        assertNull(WakeOnLanPacket.validateWebhookUrl(""))
        assertNull(WakeOnLanPacket.validateWebhookUrl("http://100.64.1.10:9000/wake"))
        assertNotNull(WakeOnLanPacket.validateWebhookUrl("ftp://192.168.1.5/wake"))
        assertNotNull(WakeOnLanPacket.validateWebhookUrl("http://bad host/wake"))
    }

    @Test
    fun `chooses local WoL on Home Wi-Fi and webhook away from home`() {
        assertEquals(
            WakeStrategy.LOCAL_WOL,
            NodeWakeManager.chooseWakeStrategy(hasMac = true, hasWebhook = true, isWifiActive = true),
        )
        assertEquals(
            WakeStrategy.WEBHOOK,
            NodeWakeManager.chooseWakeStrategy(hasMac = true, hasWebhook = true, isWifiActive = false),
        )
        assertEquals(
            WakeStrategy.NEEDS_WIFI_OR_WEBHOOK,
            NodeWakeManager.chooseWakeStrategy(hasMac = true, hasWebhook = false, isWifiActive = false),
        )
        assertEquals(
            WakeStrategy.NOT_CONFIGURED,
            NodeWakeManager.chooseWakeStrategy(hasMac = false, hasWebhook = false, isWifiActive = true),
        )
    }

    @Test
    fun `resolveRawHttpUrl routes Tailscale webhooks through tsnet proxy without appending v1`() = runBlocking {
        val fakeProxy = object : TailscaleProxyProvider {
            override suspend fun ensureConnected(timeoutMs: Long) =
                Result.success(ProxyConnectionInfo(port = 45678, token = "tok-abc"))

            override suspend fun getProxyForHealthCheck(waitIfStartingMs: Long) =
                Result.success(ProxyConnectionInfo(port = 45678, token = "tok-abc"))
        }
        val hybrid = HybridTransportClient(
            directLanTransport = DirectLanTransportClient(),
            tailscaleTransport = TailscaleTsnetTransportClient(proxyProvider = fakeProxy),
            lanReachabilityChecker = object : LanReachabilityChecker {
                override suspend fun isLocalEndpointReachable(url: String) = false
                override fun isWifiCurrentlyActive() = false
                override fun invalidate(url: String?) = Unit
            },
            isTailscaleConnected = { true },
        )

        val tsEndpoint = hybrid.resolveRawHttpUrl("http://100.64.1.10:8123/api/webhook/wake_pc?source=lanline")
        assertEquals(ActiveRoute.TAILSCALE, tsEndpoint.activeRoute)
        assertEquals(
            "http://127.0.0.1:45678/proxy/api/webhook/wake_pc?source=lanline",
            tsEndpoint.baseUrl,
        )
        assertEquals("http://100.64.1.10:8123", tsEndpoint.extraHeaders[TailscaleTsnetTransportClient.TARGET_ORIGIN_HEADER])
        assertEquals("tok-abc", tsEndpoint.extraHeaders[TailscaleTsnetTransportClient.PROXY_TOKEN_HEADER])
        assertTrue(!tsEndpoint.baseUrl.contains("/v1"))

        val lanEndpoint = hybrid.resolveRawHttpUrl("http://192.168.1.5:9000/wake")
        assertEquals(ActiveRoute.DIRECT_WIFI, lanEndpoint.activeRoute)
        assertEquals("http://192.168.1.5:9000/wake", lanEndpoint.baseUrl)
    }
}
