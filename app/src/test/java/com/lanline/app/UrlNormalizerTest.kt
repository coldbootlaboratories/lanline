package com.lanline.app

import com.lanline.app.domain.util.UrlNormalizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class UrlNormalizerTest {

    @Test
    fun `prepends http and appends v1 when omitted`() {
        assertEquals(
            "http://192.168.1.50:1234/v1",
            UrlNormalizer.normalizeBaseUrl("192.168.1.50:1234"),
        )
    }

    @Test
    fun `trims whitespace and multiple trailing slashes`() {
        assertEquals(
            "http://192.168.1.60:8642/v1",
            UrlNormalizer.normalizeBaseUrl("  http://192.168.1.60:8642///  "),
        )
    }

    @Test
    fun `preserves existing v1 and https scheme`() {
        assertEquals(
            "https://my-node.example.com:8443/v1",
            UrlNormalizer.normalizeBaseUrl("https://my-node.example.com:8443/v1/"),
        )
    }

    @Test
    fun `preserves custom subpath already ending in v1`() {
        assertEquals(
            "https://gateway.local/hermes/v1",
            UrlNormalizer.normalizeBaseUrl("https://gateway.local/hermes/v1"),
        )
    }

    @Test
    fun `appends v1 to custom subpath without v1`() {
        assertEquals(
            "http://192.168.1.10:8080/llm/v1",
            UrlNormalizer.normalizeBaseUrl("http://192.168.1.10:8080/llm/"),
        )
    }

    @Test
    fun `normalizes uppercase scheme`() {
        assertEquals(
            "https://192.168.1.25:443/v1",
            UrlNormalizer.normalizeBaseUrl("HTTPS://192.168.1.25:443"),
        )
    }

    @Test
    fun `strips accidentally pasted chat completions or models suffix`() {
        assertEquals(
            "http://192.168.1.50:1234/v1",
            UrlNormalizer.normalizeBaseUrl("http://192.168.1.50:1234/v1/chat/completions"),
        )
        assertEquals(
            "http://192.168.1.60:8642/v1",
            UrlNormalizer.normalizeBaseUrl("http://192.168.1.60:8642/v1/models"),
        )
    }

    @Test
    fun `blank input normalizes to empty string`() {
        assertEquals("", UrlNormalizer.normalizeBaseUrl("   "))
    }

    @Test
    fun `validates valid LAN and HTTPS URLs`() {
        assertNull(UrlNormalizer.validateBaseUrl("192.168.1.50:1234"))
        assertNull(UrlNormalizer.validateBaseUrl("http://192.168.1.60:8642/v1"))
        assertNull(UrlNormalizer.validateBaseUrl("https://llm.home.lan/v1"))
    }

    @Test
    fun `rejects invalid URLs with plain-English errors`() {
        assertNotNull(UrlNormalizer.validateBaseUrl(""))
        assertNotNull(UrlNormalizer.validateBaseUrl("http://192.168.1.50 1234"))
        assertNotNull(UrlNormalizer.validateBaseUrl("ftp://192.168.1.50:1234"))
        assertNotNull(UrlNormalizer.validateBaseUrl("192.168.1.50:"))
        assertNotNull(UrlNormalizer.validateBaseUrl("http://192.168.1.50:99999"))
    }
}
