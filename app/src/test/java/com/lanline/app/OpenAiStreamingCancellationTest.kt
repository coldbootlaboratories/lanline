package com.lanline.app

import com.lanline.app.data.local.UserPreferences
import com.lanline.app.data.network.ApiChatMessage
import com.lanline.app.data.network.DirectLanTransportClient
import com.lanline.app.data.network.OpenAiApiClient
import com.lanline.app.domain.model.ServerNode
import com.lanline.app.domain.model.StreamEvent
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.BufferedInputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.nio.charset.StandardCharsets
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

class OpenAiStreamingCancellationTest {

    @Test
    fun `cancelling a silent stream interrupts immediately without waiting for server`() = runBlocking {
        val releaseServer = CountDownLatch(1)
        val server = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))
        val serverThread = thread(isDaemon = true) {
            runCatching {
                server.accept().use { socket ->
                    drainHttpRequest(socket.getInputStream())
                    val out = socket.getOutputStream()
                    val head = "HTTP/1.1 200 OK\r\n" +
                        "Content-Type: text/event-stream\r\n" +
                        "Cache-Control: no-cache\r\n" +
                        "Connection: close\r\n\r\n"
                    val firstChunk = "data: {\"choices\":[{\"delta\":{\"content\":\"Hello\"}}]}\n\n"
                    out.write(head.toByteArray(StandardCharsets.UTF_8))
                    out.write(firstChunk.toByteArray(StandardCharsets.UTF_8))
                    out.flush()
                    // Simulate a frozen / thinking / tool-calling server that goes silent for 8 seconds.
                    releaseServer.await(8, TimeUnit.SECONDS)
                }
            }
        }

        try {
            val apiClient = OpenAiApiClient(DirectLanTransportClient())
            val node = ServerNode(
                id = "test-node",
                name = "Mock Server",
                baseUrl = "http://127.0.0.1:${server.localPort}/v1",
            )

            val firstTokenArrived = CompletableDeferred<String>()
            val collectorJob = launch(Dispatchers.Default) {
                apiClient.streamChatCompletion(
                    node = node,
                    apiKey = null,
                    model = "test-model",
                    messages = listOf(ApiChatMessage.text("user", "Hi")),
                    readTimeoutSeconds = 0,
                ).collect { event ->
                    if (event is StreamEvent.Token && !firstTokenArrived.isCompleted) {
                        firstTokenArrived.complete(event.text)
                    }
                }
            }

            val token = withTimeout(4_000L) { firstTokenArrived.await() }
            assertEquals("Hello", token)

            val cancelStartedAt = System.nanoTime()
            collectorJob.cancel()
            withTimeout(2_000L) { collectorJob.join() }
            val elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - cancelStartedAt)

            assertTrue(
                "Expected silent stream to cancel within 1500ms, but took ${elapsedMs}ms",
                elapsedMs < 1_500L,
            )
        } finally {
            releaseServer.countDown()
            runCatching { server.close() }
            serverThread.join(1_000L)
        }
    }

    @Test
    fun `silence timeout emits clear error when server stalls mid-stream`() = runBlocking {
        val releaseServer = CountDownLatch(1)
        val server = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))
        val serverThread = thread(isDaemon = true) {
            runCatching {
                server.accept().use { socket ->
                    drainHttpRequest(socket.getInputStream())
                    val out = socket.getOutputStream()
                    val head = "HTTP/1.1 200 OK\r\n" +
                        "Content-Type: text/event-stream\r\n" +
                        "Connection: close\r\n\r\n"
                    val firstChunk = "data: {\"choices\":[{\"delta\":{\"content\":\"Part 1\"}}]}\n\n"
                    out.write(head.toByteArray(StandardCharsets.UTF_8))
                    out.write(firstChunk.toByteArray(StandardCharsets.UTF_8))
                    out.flush()
                    releaseServer.await(8, TimeUnit.SECONDS)
                }
            }
        }

        try {
            val apiClient = OpenAiApiClient(DirectLanTransportClient())
            val node = ServerNode(
                id = "test-node",
                name = "Mock Server",
                baseUrl = "http://127.0.0.1:${server.localPort}/v1",
            )

            val events = mutableListOf<StreamEvent>()
            withTimeout(5_000L) {
                apiClient.streamChatCompletion(
                    node = node,
                    apiKey = null,
                    model = "test-model",
                    messages = listOf(ApiChatMessage.text("user", "Hi")),
                    readTimeoutSeconds = 1,
                ).collect { events += it }
            }

            assertEquals(2, events.size)
            assertEquals(StreamEvent.Token("Part 1"), events[0])
            val err = events[1] as StreamEvent.Error
            assertEquals("Timed out", err.shortReason)
            assertTrue(err.message.contains("1s"))
            assertTrue(err.message.contains("Reply Timeout"))
        } finally {
            releaseServer.countDown()
            runCatching { server.close() }
            serverThread.join(1_000L)
        }
    }

    @Test
    fun `silence timeout emits clear error when server sends no response headers`() = runBlocking {
        val releaseServer = CountDownLatch(1)
        val server = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))
        val serverThread = thread(isDaemon = true) {
            runCatching {
                server.accept().use { socket ->
                    drainHttpRequest(socket.getInputStream())
                    // Hold connection open without sending any response bytes.
                    releaseServer.await(8, TimeUnit.SECONDS)
                }
            }
        }

        try {
            val apiClient = OpenAiApiClient(DirectLanTransportClient())
            val node = ServerNode(
                id = "test-node",
                name = "Mock Server",
                baseUrl = "http://127.0.0.1:${server.localPort}/v1",
            )

            val events = mutableListOf<StreamEvent>()
            withTimeout(5_000L) {
                apiClient.streamChatCompletion(
                    node = node,
                    apiKey = null,
                    model = "test-model",
                    messages = listOf(ApiChatMessage.text("user", "Hi")),
                    readTimeoutSeconds = 1,
                ).collect { events += it }
            }

            assertEquals(1, events.size)
            val err = events[0] as StreamEvent.Error
            assertEquals("Timed out", err.shortReason)
            assertTrue(err.message.contains("Reply Timeout"))
        } finally {
            releaseServer.countDown()
            runCatching { server.close() }
            serverThread.join(1_000L)
        }
    }

    @Test
    fun `formatStreamTimeoutLabel formats presets cleanly`() {
        assertEquals("2 min", UserPreferences.formatStreamTimeoutLabel(120))
        assertEquals("5 min", UserPreferences.formatStreamTimeoutLabel(300))
        assertEquals("10 min", UserPreferences.formatStreamTimeoutLabel(600))
        assertEquals("No limit", UserPreferences.formatStreamTimeoutLabel(0))
        assertEquals("45s", UserPreferences.formatStreamTimeoutLabel(45))
    }

    private fun drainHttpRequest(rawInput: java.io.InputStream) {
        val input = BufferedInputStream(rawInput)
        val headerBuf = StringBuilder()
        var b: Int
        while (input.read().also { b = it } != -1) {
            headerBuf.append(b.toChar())
            if (headerBuf.endsWith("\r\n\r\n")) break
        }
        val contentLength = headerBuf.toString()
            .lineSequence()
            .firstOrNull { it.startsWith("Content-Length:", ignoreCase = true) }
            ?.substringAfter(':')
            ?.trim()
            ?.toIntOrNull()
            ?: 0
        var remaining = contentLength
        val scratch = ByteArray(1024)
        while (remaining > 0) {
            val read = input.read(scratch, 0, minOf(scratch.size, remaining))
            if (read <= 0) break
            remaining -= read
        }
    }
}
