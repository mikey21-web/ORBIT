package com.orbit.assistant.core.device.adb

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.IOException
import java.io.OutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/**
 * \u8fdb\u7a0b\u5185\u7684\u5047 adbd:CNXN → STLS → TLS(\u8981\u6c42\u5ba2\u6237\u7aef\u8bc1\u4e66,\u53ea\u8ba4 [authorized] \u91cc\u7684\u516c\u94a5)→ CNXN,
 * \u7136\u540e\u63d0\u4f9b\u51e0\u4e2a exec \u670d\u52a1\u3002\u5355\u7ebf\u7a0b\u4e8b\u4ef6\u5faa\u73af,\u53d1\u51fa\u7684\u6bcf\u4e2a WRTE \u90fd\u7b49\u5ba2\u6237\u7aef OKAY \u518d\u53d1\u4e0b\u4e00\u4e2a\u3002
 */
class FakeAdbd(
    private val authorized: List<AdbIdentity>,
    private val mode: Mode = Mode.TLS,
    private val maxData: Int = 4096,
) : AutoCloseable {
    enum class Mode { TLS, PLAIN, LEGACY_AUTH }

    private val server = ServerSocket(0, 4, InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1)))
    val port: Int get() = server.localPort
    val received = CopyOnWriteArrayList<AdbMessage>()
    @Volatile var error: Throwable? = null
    @Volatile private var current: Socket? = null
    private val sessionsEnded = LinkedBlockingQueue<Unit>()
    private val tls = TestTls.tls(TestTls.device)

    private class Stream(val local: Int, val remote: Int, val service: String) {
        val pending = ArrayDeque<ByteArray>()
        var awaitingAck = false
        var closeWhenDrained = false
    }

    private val worker = thread(isDaemon = true, name = "fake-adbd") {
        try {
            while (!server.isClosed) {
                val s = server.accept()
                current = s
                try { serve(s) } catch (e: IOException) { /* \u5ba2\u6237\u7aef\u65ad\u5f00 */ } finally { s.close(); sessionsEnded.put(Unit) }
            }
        } catch (_: IOException) {
        } catch (t: Throwable) {
            error = t
        }
    }

    private fun readMsg(input: DataInputStream) = AdbMessage.read(input, 1 shl 20, verifyChecksum = true)?.also { received += it }

    private fun serve(plain: Socket) {
        var input = DataInputStream(plain.getInputStream())
        var out: OutputStream = plain.getOutputStream()
        val cnxn = readMsg(input) ?: return
        check(cnxn.command == AdbMessage.CNXN && cnxn.arg0 == AdbMessage.VERSION && cnxn.data.toString(Charsets.US_ASCII) == "host::\u0000")
        when (mode) {
            Mode.LEGACY_AUTH -> { out.write(AdbMessage(AdbMessage.AUTH, 1, 0, ByteArray(20)).encode()); out.flush(); input.read(); return }
            Mode.PLAIN -> Unit
            Mode.TLS -> {
                out.write(AdbMessage(AdbMessage.STLS, AdbMessage.STLS_VERSION, 0).encode()); out.flush()
                val stls = readMsg(input) ?: return
                check(stls.command == AdbMessage.STLS && stls.arg0 == AdbMessage.STLS_VERSION)
                val ssl = tls.wrap(plain, InetSocketAddress(plain.localAddress, port), client = false)
                val key = ssl.session.peerCertificates[0].publicKey.encoded
                if (authorized.none { it.publicKey.encoded.contentEquals(key) }) { ssl.close(); return }
                input = DataInputStream(ssl.inputStream)
                out = ssl.outputStream
            }
        }
        fun send(m: AdbMessage) { out.write(m.encode()); out.flush() }
        send(AdbMessage(AdbMessage.CNXN, AdbMessage.VERSION, maxData, "device::ro.product.name=fake;features=shell_v2\u0000".toByteArray()))

        val streams = HashMap<Int, Stream>()
        var nextId = 100
        fun pump(st: Stream) {
            if (st.awaitingAck) return
            val chunk = st.pending.removeFirstOrNull()
            if (chunk != null) {
                send(AdbMessage(AdbMessage.WRTE, st.local, st.remote, chunk)); st.awaitingAck = true
            } else if (st.closeWhenDrained) {
                send(AdbMessage(AdbMessage.CLSE, st.local, st.remote)); streams.remove(st.local)
            }
        }
        while (true) {
            val m = readMsg(input) ?: return
            check(m.data.size <= maxData) { "client ignored maxdata" }
            when (m.command) {
                AdbMessage.OPEN -> {
                    check(m.arg1 == 0)
                    val dest = m.data.toString(Charsets.UTF_8)
                    check(dest.endsWith("\u0000"))
                    val cmd = dest.removeSuffix("\u0000").removePrefix("exec:")
                    if (!dest.startsWith("exec:") || cmd !in setOf("cat", "big") && !cmd.startsWith("echo ")) {
                        send(AdbMessage(AdbMessage.CLSE, 0, m.arg0)); continue
                    }
                    val st = Stream(nextId++, m.arg0, cmd)
                    streams[st.local] = st
                    send(AdbMessage(AdbMessage.OKAY, st.local, st.remote))
                    when {
                        cmd.startsWith("echo ") -> { st.pending += (cmd.removePrefix("echo ") + "\n").toByteArray(); st.closeWhenDrained = true }
                        cmd == "big" -> { repeat(3) { i -> st.pending += ByteArray(maxData) { (i + 1).toByte() } }; st.closeWhenDrained = true }
                    }
                    pump(st)
                }
                AdbMessage.OKAY -> streams[m.arg1]?.let { it.awaitingAck = false; pump(it) }
                AdbMessage.WRTE -> streams[m.arg1]?.let { st ->
                    send(AdbMessage(AdbMessage.OKAY, st.local, st.remote))
                    if (st.service == "cat") { st.pending += m.data; pump(st) }
                }
                AdbMessage.CLSE -> streams.remove(m.arg1)?.let { send(AdbMessage(AdbMessage.CLSE, it.local, it.remote)) }
            }
        }
    }

    /** \u7b49\u8fd9\u4e2a\u5ba2\u6237\u7aef\u7684\u4f1a\u8bdd\u5728\u8bbe\u5907\u7aef\u5904\u7406\u5b8c;\u5ba2\u6237\u7aef\u65ad\u5f00\u540e\u518d\u770b [received] \u8981\u5148\u8c03\u7528,\u5426\u5219\u6700\u540e\u51e0\u6761\u6d88\u606f\u53ef\u80fd\u8fd8\u6ca1\u8bb0\u4e0b\u3002 */
    fun awaitSessionEnd() {
        check(sessionsEnded.poll(5, TimeUnit.SECONDS) != null) { "fake adbd session did not end" }
    }

    /** \u6a21\u62df\u8bbe\u5907\u90a3\u5934\u65ad\u5f00(\u5173\u6389\u65e0\u7ebf\u8c03\u8bd5\u3001adbd \u91cd\u542f)\u3002 */
    fun dropClients() {
        current?.close()
    }

    override fun close() {
        server.close()
        dropClients()
        worker.join(5000)
    }
}

class AdbConnectionTest {
    private val tls = TestTls.tls(TestTls.client)

    @Test
    fun execReadsOutputUntilClose() {
        FakeAdbd(listOf(TestTls.client)).use { d ->
            AdbConnection.open("127.0.0.1", d.port, tls).use { c ->
                assertTrue(c.banner.startsWith("device::ro.product.name=fake"))
                assertEquals("hello world\n", c.exec("echo hello world").readText())
                // \u540c\u4e00\u8fde\u63a5\u4e0a\u53ef\u4ee5\u518d\u5f00\u6d41
                assertEquals("again\n", c.exec("echo again").readText())
            }
            d.awaitSessionEnd()
            assertNull(d.error)
            val opens = d.received.filter { it.command == AdbMessage.OPEN }
            assertEquals(listOf("exec:echo hello world\u0000", "exec:echo again\u0000"), opens.map { it.data.toString(Charsets.UTF_8) })
        }
    }

    @Test
    fun largeOutputIsAcknowledgedPerPacket() {
        FakeAdbd(listOf(TestTls.client)).use { d ->
            AdbConnection.open("127.0.0.1", d.port, tls).use { c ->
                val out = c.exec("big").readAll()
                assertEquals(3 * 4096, out.size)
                assertEquals(3.toByte(), out.last())
            }
            d.awaitSessionEnd()
            assertTrue(d.received.count { it.command == AdbMessage.OKAY } >= 3)
        }
    }

    @Test
    fun writeIsChunkedByDeviceMaxDataAndEchoed() {
        FakeAdbd(listOf(TestTls.client), maxData = 1000).use { d ->
            AdbConnection.open("127.0.0.1", d.port, tls).use { c ->
                val s = c.exec("cat")
                val data = ByteArray(2500) { it.toByte() }
                s.write(data)
                val got = ByteArrayOutputStream()
                while (got.size() < data.size) got.write(s.read()!!)
                assertArrayEquals(data, got.toByteArray())
                s.close()
                assertNull(s.read())
            }
            d.awaitSessionEnd()
            assertNull(d.error)
            val wrtes = d.received.filter { it.command == AdbMessage.WRTE }.map { it.data.size }
            assertEquals(listOf(1000, 1000, 500), wrtes)
            assertTrue(d.received.any { it.command == AdbMessage.CLSE })
        }
    }

    @Test
    fun inputStreamView() {
        FakeAdbd(listOf(TestTls.client)).use { d ->
            AdbConnection.open("127.0.0.1", d.port, tls).use { c ->
                assertEquals("abc\n", c.exec("echo abc").inputStream.bufferedReader().readText())
            }
        }
    }

    @Test
    fun refusedServiceThrows() {
        FakeAdbd(listOf(TestTls.client)).use { d ->
            AdbConnection.open("127.0.0.1", d.port, tls).use { c ->
                assertThrows(IOException::class.java) { c.open("shell:nope") }
                assertEquals("ok\n", c.exec("echo ok").readText())
            }
        }
    }

    @Test
    fun unpairedKeyIsUnauthorized() {
        FakeAdbd(emptyList()).use { d ->
            val e = assertThrows(AdbConnectionException::class.java) { AdbConnection.open("127.0.0.1", d.port, tls) }
            assertEquals(AdbConnectionException.Reason.UNAUTHORIZED, e.reason)
        }
    }

    @Test
    fun legacyAuthPortIsUnauthorized() {
        FakeAdbd(listOf(TestTls.client), FakeAdbd.Mode.LEGACY_AUTH).use { d ->
            val e = assertThrows(AdbConnectionException::class.java) { AdbConnection.open("127.0.0.1", d.port, tls) }
            assertEquals(AdbConnectionException.Reason.UNAUTHORIZED, e.reason)
        }
    }

    @Test
    fun deviceWithoutAuthSkipsTls() {
        FakeAdbd(emptyList(), FakeAdbd.Mode.PLAIN).use { d ->
            AdbConnection.open("127.0.0.1", d.port, tls).use { c -> assertEquals("p\n", c.exec("echo p").readText()) }
        }
    }

    @Test
    fun localhostAndMappedLoopbackConnectThroughTheVerifiedAddress() {
        // \u539f\u5b57\u7b26\u4e32\u5e26\u7a7a\u767d\u3001\u65b9\u62ec\u53f7\u6216 IPv4-mapped \u5f62\u5f0f;\u53ea\u6709\u76f4\u63a5\u4f7f\u7528\u6838\u5bf9\u8fc7\u7684 InetAddress \u624d\u80fd\u8fde\u4e0a\u3002
        for (host in listOf(" localhost. ", " [::ffff:127.0.0.1] ")) {
            FakeAdbd(listOf(TestTls.client)).use { d ->
                AdbConnection.open(host, d.port, tls).use { c ->
                    assertEquals(host, "ok\n", c.exec("echo ok").readText())
                }
                d.awaitSessionEnd()
                assertNull(host, d.error)
            }
        }
    }

    @Test
    fun hostileLookalikeHostsAreRejectedBeforeConnecting() {
        for (host in listOf("127.evil.com", "127.0.0.1.example.com", "evil.localhost", "::ffff:192.0.2.1")) {
            val e = assertThrows(host, AdbConnectionException::class.java) {
                AdbConnection.open(host, 5555, tls, timeoutMs = 50)
            }
            assertEquals(host, AdbConnectionException.Reason.NOT_LOCAL, e.reason)
        }
    }

    @Test
    fun connectFailure() {
        val port = ServerSocket(0).use { it.localPort }
        val e = assertThrows(AdbConnectionException::class.java) { AdbConnection.open("127.0.0.1", port, tls, 2000) }
        assertEquals(AdbConnectionException.Reason.CONNECT_FAILED, e.reason)
    }

    @Test
    fun connectionLossEndsStreams() {
        FakeAdbd(listOf(TestTls.client)).use { d ->
            val c = AdbConnection.open("127.0.0.1", d.port, tls)
            val s = c.exec("cat")
            d.dropClients()
            assertNull(s.read())
            assertThrows(IOException::class.java) { s.write(byteArrayOf(1)) }
            assertThrows(IOException::class.java) { c.exec("echo x") }
            assertTrue(c.isClosed)
        }
    }
}

class AdbMessageTest {
    @Test
    fun encodesHeaderLittleEndianWithChecksumAndMagic() {
        val m = AdbMessage(AdbMessage.OPEN, 1, 0, "exec:id\u0000".toByteArray())
        val b = m.encode()
        assertEquals(24 + 8, b.size)
        assertArrayEquals("OPEN".toByteArray(), b.copyOf(4))
        assertArrayEquals(byteArrayOf(1, 0, 0, 0), b.copyOfRange(4, 8))
        assertArrayEquals(byteArrayOf(8, 0, 0, 0), b.copyOfRange(12, 16))
        val sum = "exec:id".sumOf { it.code }
        assertEquals(sum, (b[16].toInt() and 0xff) or ((b[17].toInt() and 0xff) shl 8))
        assertArrayEquals(byteArrayOf(0xb0.toByte(), 0xaf.toByte(), 0xba.toByte(), 0xb1.toByte()), b.copyOfRange(20, 24))
        val back = AdbMessage.read(DataInputStream(b.inputStream()), verifyChecksum = true)!!
        assertEquals(AdbMessage.OPEN, back.command)
        assertArrayEquals(m.data, back.data)
        assertEquals("OPEN", AdbMessage.name(AdbMessage.OPEN))
        assertEquals("STLS", AdbMessage.name(AdbMessage.STLS))
        assertEquals("CNXN", AdbMessage.name(AdbMessage.CNXN))
    }

    @Test
    fun rejectsCorruptPackets() {
        val b = AdbMessage(AdbMessage.WRTE, 1, 2, byteArrayOf(1, 2, 3)).encode()
        val badMagic = b.copyOf().also { it[20] = 0 }
        assertThrows(IOException::class.java) { AdbMessage.read(DataInputStream(badMagic.inputStream())) }
        val badSum = b.copyOf().also { it[24] = 9 }
        assertThrows(IOException::class.java) { AdbMessage.read(DataInputStream(badSum.inputStream()), verifyChecksum = true) }
        AdbMessage.read(DataInputStream(badSum.inputStream()), verifyChecksum = false)!!
        val tooBig = AdbMessage(AdbMessage.WRTE, 1, 2, ByteArray(10)).encode()
        assertThrows(IOException::class.java) { AdbMessage.read(DataInputStream(tooBig.inputStream()), maxData = 5) }
        assertNull(AdbMessage.read(DataInputStream(ByteArray(0).inputStream())))
    }
}
