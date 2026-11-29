package com.orbit.assistant.core.model

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.EOFException
import java.io.InputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** \u539f\u59cb TCP \u670d\u52a1\u53d1\u5b8c SSE \u540e\u6545\u610f\u4e0d\u5173\u8fde\u63a5:\u534f\u8bae\u7ec8\u6001\u5fc5\u987b\u8ba9\u5ba2\u6237\u7aef\u7acb\u5373\u6536\u5c3e,\u975e\u7ec8\u6001\u548c\u622a\u65ad\u7684\u8bed\u4e49\u4e0d\u53d8\u3002 */
class HttpSupportStreamTerminalTest {
    private val servers = mutableListOf<HeldSseServer>()
    private val caps = Capabilities(toolCalls = true, vision = false, contextTokens = 32_000, reasoning = false)
    private val user = listOf(Message(Role.User, listOf(Part.Text("hi")), Author.User))

    @After fun tearDown() { servers.forEach(Closeable::close) }

    private fun server(vararg events: String): HeldSseServer =
        HeldSseServer(events.toList()).also(servers::add)

    private fun http() = OkHttpClient.Builder().readTimeout(30, TimeUnit.SECONDS).build()

    private suspend fun complete(model: StreamingChatModel, server: HeldSseServer, onText: (String) -> Unit = {}): ModelReply {
        val reply = withTimeout(3_000) { model.completeStreaming("s", user, emptyList(), onText) }
        server.awaitClientClosed()
        return reply
    }

    @Test fun openAiDoneFinishesWithoutEofAndKeepsWholeEvent() = runBlocking {
        val server = server(
            "{\"choices\":[{\"delta\":\n{\"content\":\"\u5b8c\u6574\"}}]}",
            """{"choices":[{"delta":{},"finish_reason":"stop"}],"usage":{"prompt_tokens":9,"completion_tokens":2}}""",
            "[DONE]",
        )
        val model = OpenAiCompatModel("${server.baseUrl}/v1", "k", "m", caps, http())
        val updates = Collections.synchronizedList(mutableListOf<String>())
        val reply = complete(model, server, updates::add)
        assertEquals(listOf("\u5b8c\u6574"), updates)
        assertEquals(listOf(Part.Text("\u5b8c\u6574")), reply.parts)
        assertEquals(StopReason.EndTurn, reply.stopReason)
        assertEquals(Usage(9, 2), reply.usage)
    }

    @Test fun anthropicMessageStopFinishesWithoutEof() = runBlocking {
        val server = server(
            """{"type":"message_start","message":{"usage":{"input_tokens":10,"output_tokens":0}}}""",
            """{"type":"content_block_start","index":0,"content_block":{"type":"text","text":""}}""",
            """{"type":"content_block_delta","index":0,"delta":{"type":"text_delta","text":"\u5b8c\u6574"}}""",
            """{"type":"message_delta","delta":{"stop_reason":"end_turn"},"usage":{"output_tokens":3}}""",
            """{"type":"message_stop"}""",
        )
        val model = AnthropicModel(server.baseUrl, "k", "m", caps, http())
        val reply = complete(model, server)
        assertEquals(listOf(Part.Text("\u5b8c\u6574")), reply.parts)
        assertEquals(StopReason.EndTurn, reply.stopReason)
        assertEquals(Usage(10, 3), reply.usage)
    }

    @Test fun responsesCompletedFinishesWithoutEof() = runBlocking {
        val server = server(
            """{"type":"response.output_text.delta","delta":"\u5b8c\u6574"}""",
            """{"type":"response.completed","response":{"status":"completed","usage":{"input_tokens":12,"output_tokens":4,"input_tokens_details":{"cached_tokens":8}}}}""",
        )
        val model = ResponsesModel(server.baseUrl, BearerToken.fixed("k"), "m", caps, http())
        val reply = complete(model, server)
        assertEquals(listOf(Part.Text("\u5b8c\u6574")), reply.parts)
        assertEquals(StopReason.EndTurn, reply.stopReason)
        assertEquals(Usage(12, 4, 8), reply.usage)
    }

    @Test fun geminiReadsTrailingUsageBeforeFinishingWithoutEof() = runBlocking {
        val server = server(
            """{"candidates":[{"content":{"parts":[{"text":"\u4f60"}]}}],"usageMetadata":{"promptTokenCount":11,"candidatesTokenCount":1}}""",
            """{"candidates":[{"content":{"parts":[{"text":"\u597d"}]},"finishReason":"STOP"}]}""",
            """{"usageMetadata":{"promptTokenCount":11,"candidatesTokenCount":4}}""",
        )
        val model = GeminiModel(server.baseUrl, "k", "m", caps, http())
        val updates = Collections.synchronizedList(mutableListOf<String>())
        val reply = complete(model, server, updates::add)
        assertEquals(listOf("\u4f60", "\u4f60\u597d"), updates)
        assertEquals(listOf(Part.Text("\u4f60\u597d")), reply.parts)
        assertEquals(StopReason.EndTurn, reply.stopReason)
        assertEquals(Usage(11, 4), reply.usage)
    }

    @Test fun nonTerminalEventDoesNotFinishAndEofIsStillTruncated() = runBlocking {
        supervisorScope {
            val server = server("""{"choices":[{"delta":{"content":"\u534a\u53e5"}}]}""")
            val model = OpenAiCompatModel("${server.baseUrl}/v1", "k", "m", caps, http())
            val textSeen = CountDownLatch(1)
            val pending = async(start = CoroutineStart.UNDISPATCHED) { model.completeStreaming("s", user, emptyList()) { textSeen.countDown() } }
            server.awaitRequest()
            assertTrue("\u975e\u7ec8\u6001\u4e8b\u4ef6\u6ca1\u6709\u4ea4\u4ed8", textSeen.await(3, TimeUnit.SECONDS))
            assertTrue("\u975e\u7ec8\u6001\u4e8b\u4ef6\u4e0d\u80fd\u8ba9\u6302\u4f4f\u7684\u8fde\u63a5\u63d0\u524d\u5b8c\u6210", pending.isActive)
            server.endResponse()
            try {
                withTimeout(3_000) { pending.await() }
                fail("\u6ca1\u6709\u7ec8\u6001\u7684 EOF \u5e94\u62a5\u622a\u65ad")
            } catch (_: ModelError.StreamCut) {
                // \u539f\u6709\u622a\u65ad\u8bed\u4e49\u4e0d\u53d8
            }
        }
    }

    /** \u4e00\u6b21\u8bf7\u6c42\u4e00\u4e2a\u8fde\u63a5;\u54cd\u5e94\u4e0d\u53d1\u9001 EOF,\u800c\u662f\u7b49\u670d\u52a1\u7aef\u8bfb\u5230\u5ba2\u6237\u7aef\u5173\u95ed\u8fde\u63a5\u3002 */
    private class HeldSseServer(private val events: List<String>) : Closeable {
        private val listener = ServerSocket(0, 1, InetAddress.getLoopbackAddress())
        private val executor = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "held-sse-server").apply { isDaemon = true }
        }
        private val requestRead = CountDownLatch(1)
        @Volatile private var peer: Socket? = null
        private val task = executor.submit { serve() }

        val baseUrl = "http://${listener.inetAddress.hostAddress}:${listener.localPort}"

        fun awaitRequest() {
            assertTrue("\u5ba2\u6237\u7aef\u6ca1\u6709\u53d1\u6765\u8bf7\u6c42", requestRead.await(3, TimeUnit.SECONDS))
        }

        fun awaitClientClosed() {
            try {
                task.get(3, TimeUnit.SECONDS)
            } catch (e: Exception) {
                throw AssertionError("\u5ba2\u6237\u7aef\u6ca1\u6709\u5728\u534f\u8bae\u7ec8\u6001\u540e\u53ca\u65f6\u5173\u95ed\u8fde\u63a5", e)
            }
        }

        /** \u53ea\u5173\u95ed\u54cd\u5e94\u65b9\u5411,\u7ed9\u5ba2\u6237\u7aef\u4e00\u4e2a\u771f\u5b9e EOF;\u7528\u4e8e\u622a\u65ad\u8def\u5f84\u3002 */
        fun endResponse() { peer?.shutdownOutput() }

        override fun close() {
            listener.close()
            peer?.close()
            executor.shutdownNow()
        }

        private fun serve() {
            try {
                listener.accept().use { socket ->
                    peer = socket
                    socket.soTimeout = 10_000
                    val input = socket.getInputStream()
                    readRequest(input)
                    requestRead.countDown()
                    val response = buildString {
                        append("HTTP/1.1 200 OK\r\nContent-Type: text/event-stream\r\nConnection: keep-alive\r\n\r\n")
                        events.forEach { event ->
                            event.split('\n').forEach { line -> append("data: ").append(line).append('\n') }
                            append('\n')
                        }
                    }
                    socket.getOutputStream().write(response.toByteArray(Charsets.UTF_8))
                    socket.getOutputStream().flush()
                    while (input.read() != -1) {
                        // \u4fdd\u6301\u8fde\u63a5,\u76f4\u5230\u5ba2\u6237\u7aef\u6309\u534f\u8bae\u7ec8\u6001\u4e3b\u52a8\u5173\u95ed
                    }
                }
            } finally {
                requestRead.countDown()
            }
        }

        private fun readRequest(input: InputStream) {
            check(readLine(input).startsWith("POST "))
            var contentLength = 0
            while (true) {
                val line = readLine(input)
                if (line.isEmpty()) break
                val header = line.split(':', limit = 2)
                if (header.size == 2 && header[0].equals("Content-Length", ignoreCase = true)) {
                    contentLength = header[1].trim().toInt()
                }
            }
            repeat(contentLength) { check(input.read() != -1) }
        }

        private fun readLine(input: InputStream): String {
            val bytes = ByteArrayOutputStream()
            while (true) {
                val next = input.read()
                if (next == -1) throw EOFException("\u8bf7\u6c42\u5934\u4e0d\u5b8c\u6574")
                if (next == '\n'.code) return String(bytes.toByteArray(), Charsets.ISO_8859_1).removeSuffix("\r")
                bytes.write(next)
            }
        }
    }
}
