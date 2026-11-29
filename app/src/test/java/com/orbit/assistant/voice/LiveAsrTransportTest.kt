package com.orbit.assistant.voice

import com.orbit.assistant.core.model.ModelError
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.ByteString
import okio.ByteString.Companion.encodeUtf8
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/** WebSocket \u8fde\u63a5:\u8bf7\u6c42\u5934\u53ea\u5e26\u7ed9\u5b83\u7684\u90a3\u4e9b,\u6587\u5b57\u548c\u4e8c\u8fdb\u5236\u56de\u5e94\u90fd\u6309\u6587\u5b57\u8bfb,\u63e1\u624b\u88ab\u62d2\u4e0d\u5e26\u51fa\u670d\u52a1\u7aef\u539f\u8bdd\u3002\u53ea\u8fde\u672c\u673a\u7684 MockWebServer\u3002 */
class LiveAsrTransportTest {
    private fun withServer(block: suspend (MockWebServer, OkHttpClient) -> Unit) = runBlocking {
        val server = MockWebServer(); val client = OkHttpClient()
        try { block(server, client) } finally {
            client.dispatcher.executorService.shutdownNow(); client.connectionPool.evictAll(); server.shutdown()
        }
    }

    @Test fun sendsHeadersTextAndAudioAndReadsBothFrameKinds() = withServer { server, client ->
        val received = mutableListOf<String>()
        server.enqueue(MockResponse().withWebSocketUpgrade(object : WebSocketListener() {
            override fun onMessage(webSocket: WebSocket, text: String) {
                received += "text:$text"
                webSocket.send("""{"event": "started"}""")
            }
            override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                received += "audio:${bytes.size}"
                webSocket.send("""{"sentences": [], "partial": "\u597d", "is_final": false}""".encodeUtf8())
            }
        }))
        val socket = withTimeout(2_000) {
            LiveAsrTransport(client).connect(server.url("/asr").toString().replace("http", "ws"), mapOf("Authorization" to "Bearer test-only"))
        }
        assertEquals("Bearer test-only", server.takeRequest().getHeader("Authorization"))
        socket.sendText("START")
        assertEquals("""{"event": "started"}""", withTimeout(2_000) { socket.incoming.receive() })
        socket.sendAudio(ByteArray(3200))
        assertEquals("""{"sentences": [], "partial": "\u597d", "is_final": false}""", withTimeout(2_000) { socket.incoming.receive() })
        assertEquals(listOf("text:START", "audio:3200"), received)
        socket.close()
    }

    @Test fun noHeadersUnlessGiven() = withServer { server, client ->
        server.enqueue(MockResponse().withWebSocketUpgrade(object : WebSocketListener() {}))
        val socket = withTimeout(2_000) { LiveAsrTransport(client).connect(server.url("/").toString()) }
        assertNull(server.takeRequest().getHeader("Authorization"))
        socket.close()
    }

    @Test fun rejectedHandshakeIsSanitized() = withServer { server, client ->
        server.enqueue(MockResponse().setResponseCode(401).setBody("private upstream error must not be displayed"))
        val error = try {
            withTimeout(2_000) { LiveAsrTransport(client).connect(server.url("/").toString(), mapOf("Authorization" to "Bearer bad")) }
            null
        } catch (e: ModelError.Auth) { e }
        assertNotNull(error)
        assertFalse(error!!.message.orEmpty().contains("private upstream"))
    }
}
