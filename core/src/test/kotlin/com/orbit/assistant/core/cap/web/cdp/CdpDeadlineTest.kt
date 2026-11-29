package com.orbit.assistant.core.cap.web.cdp

import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** \u963b\u585e\u8bfb\u5199\u90fd\u6709\u4e0a\u9650:\u5bf9\u7aef\u4e0d\u56de\u3001\u4e0d\u8bfb\u65f6\u5230\u70b9\u5173\u6d41,\u8c03\u7528\u65b9\u4e0d\u4f1a\u4e00\u76f4\u5361\u4f4f\u3002 */
class CdpDeadlineTest {
    /**
     * \u5bf9\u7aef:\u56de\u5b8c\u63e1\u624b(\u53ef\u9009)\u4e4b\u540e\u4ec0\u4e48\u90fd\u4e0d\u53d1;[blockWrites] \u65f6\u63e1\u624b\u4e4b\u540e\u7684\u5199\u4e00\u76f4\u5361\u4f4f\u3002\u8bfb\u5199\u90fd\u53ea\u5728 close \u4e4b\u540e\u624d\u8fd4\u56de(\u629b\u9519)\u3002
     */
    private class StalledPeer(private val answerHandshake: Boolean, private val blockWrites: Boolean = false) : CdpStream {
        val closed = CountDownLatch(1)
        private val request = ByteArrayOutputStream()
        @Volatile private var response: ByteArray? = null
        private var pos = 0

        override val input = object : InputStream() {
            override fun read(): Int {
                while (true) {
                    val r = response
                    if (r != null && pos < r.size) return r[pos++].toInt() and 0xff
                    if (closed.await(10, TimeUnit.MILLISECONDS)) throw IOException("closed")
                }
            }
        }

        override val output = object : OutputStream() {
            override fun write(b: Int) {
                if (response != null && blockWrites) {
                    closed.await()
                    throw IOException("closed")
                }
                request.write(b)
                val text = request.toString(Charsets.US_ASCII)
                if (answerHandshake && response == null && text.endsWith("\r\n\r\n")) {
                    val key = Regex("Sec-WebSocket-Key: (\\S+)").find(text)!!.groupValues[1]
                    response = ("HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\n" +
                        "Sec-WebSocket-Accept: ${WebSocketConnection.acceptFor(key)}\r\n\r\n").toByteArray(Charsets.US_ASCII)
                }
            }
        }

        override fun close() = closed.countDown()
    }

    private fun timed(block: () -> Unit): Long {
        val t = System.nanoTime()
        block()
        return (System.nanoTime() - t) / 1_000_000
    }

    @Test fun stalledHandshakeTimesOutAndClosesTheStream() = runBlocking {
        val peer = StalledPeer(answerHandshake = false)
        var error: Throwable? = null
        val ms = timed { runBlocking { error = runCatching { CdpSession.connect({ peer }, "x", "/devtools/page/A", handshakeTimeoutMs = 200) }.exceptionOrNull() } }
        assertTrue("$error", error is CdpTimeoutException)
        assertTrue("took $ms ms", ms < 2_000)
        assertTrue(peer.closed.count == 0L)
    }

    @Test fun stalledDiscoveryTimesOut() = runBlocking {
        val peer = StalledPeer(answerHandshake = false)
        val e = runCatching { CdpDiscovery.list({ peer }, "x", timeoutMs = 200) }.exceptionOrNull()
        assertTrue("$e", e is CdpTimeoutException)
        assertTrue(peer.closed.count == 0L)
    }

    @Test fun cancelledCallerClosesTheStalledStream() = runBlocking {
        val peer = StalledPeer(answerHandshake = false)
        val ms = timed { runBlocking { assertNull(withTimeoutOrNull(150) { CdpSession.connect({ peer }, "x", "/p", handshakeTimeoutMs = 60_000) }) } }
        assertTrue("took $ms ms", ms < 2_000)
        assertTrue(peer.closed.await(2, TimeUnit.SECONDS))
    }

    @Test fun writeThatNeverDrainsIsBounded() = runBlocking {
        val peer = StalledPeer(answerHandshake = true, blockWrites = true)
        val s = CdpSession.connect({ peer }, "x", "/devtools/page/A", handshakeTimeoutMs = 2_000)
        var error: Throwable? = null
        val ms = timed { runBlocking { error = runCatching { s.send("Runtime.evaluate", timeoutMs = 200) }.exceptionOrNull() } }
        assertTrue("$error", error is IOException)
        assertTrue("took $ms ms", ms < 2_000)
        assertTrue(s.closed.value)
    }
}
