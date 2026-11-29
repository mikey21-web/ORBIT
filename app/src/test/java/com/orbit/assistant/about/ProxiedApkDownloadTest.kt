package com.orbit.assistant.about

import com.orbit.assistant.core.net.NetProxy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import okhttp3.Dns
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.io.File
import java.io.IOException
import java.nio.file.Files
import javax.net.SocketFactory

/** \u8bbe\u4e86\u7f51\u7edc\u4ee3\u7406\u65f6\u66f4\u65b0\u5305\u7531 Orbit \u81ea\u5df1\u7ecf\u4ee3\u7406\u4e0b:\u8bf7\u6c42\u786e\u5b9e\u53d1\u7ed9\u4ee3\u7406,\u4e0b\u5b8c\u6574\u624d\u7559\u4e0b\u6587\u4ef6,\u51fa\u9519\u4e0d\u7559\u534a\u622a\u3002 */
class ProxiedApkDownloadTest {
    private lateinit var proxy: MockWebServer
    private val dir: File = Files.createTempDirectory("apk").toFile()

    @Before fun setUp() { proxy = MockWebServer().also { it.start() } }
    @After fun tearDown() { proxy.shutdown() }

    private fun client() = NetProxy { "http://${proxy.hostName}:${proxy.port}" }.client()

    @Test fun downloadsThroughTheProxyWithProgress() = runTest {
        val body = ByteArray(200_000) { (it % 251).toByte() }
        proxy.enqueue(MockResponse().setBody(okio.Buffer().write(body)))
        val target = File(dir, "update.apk")
        val seen = mutableListOf<Pair<Long, Long>>()
        ProxiedApkDownload.fetch(client(), "http://releases.example.test/orbit.apk", target) { done, total -> seen += done to total }
        assertTrue(target.readBytes().contentEquals(body))
        assertEquals("GET http://releases.example.test/orbit.apk HTTP/1.1", proxy.takeRequest().requestLine)
        assertEquals(body.size.toLong() to body.size.toLong(), seen.last())
        assertFalse(File(dir, "update.apk.part").exists())
    }

    @Test fun failedDownloadLeavesNoFile() = runTest {
        proxy.enqueue(MockResponse().setResponseCode(404))
        val target = File(dir, "update.apk")
        try {
            ProxiedApkDownload.fetch(client(), "http://releases.example.test/orbit.apk", target) { _, _ -> }
            fail("expected an error")
        } catch (e: IOException) {
            assertFalse(target.exists())
            assertFalse(File(dir, "update.apk.part").exists())
        }
    }

    @Test fun wifiRoutesRedirectsByEachTargetHost() = runTest {
        val local = MockWebServer().also { it.start() }
        try {
            val http = ProxiedApkDownload.wifiBoundClient(client(), SocketFactory.getDefault(), Dns.SYSTEM)
            proxy.enqueue(MockResponse().setResponseCode(302).setHeader("Location", local.url("/local")))
            local.enqueue(MockResponse().setResponseCode(302).setHeader("Location", "http://remote.test/final"))
            proxy.enqueue(MockResponse().setBody("good"))
            val target = File(dir, "redirect.apk")
            ProxiedApkDownload.fetch(http, "http://remote.test/start", target) { _, _ -> }
            assertEquals("good", target.readText())
            assertEquals("GET http://remote.test/start HTTP/1.1", proxy.takeRequest().requestLine)
            assertEquals("/local", local.takeRequest().path)
            assertEquals("GET http://remote.test/final HTTP/1.1", proxy.takeRequest().requestLine)
        } finally {
            local.shutdown()
        }
    }

    @Test fun wifiSocksFailureFallsBackToLocalSource() = runTest {
        val local = MockWebServer().also { it.start() }
        try {
            val socks = NetProxy { "socks5://127.0.0.1:1080" }.client()
            val http = ProxiedApkDownload.wifiBoundClient(socks, SocketFactory.getDefault(), Dns.SYSTEM)
            local.enqueue(MockResponse().setBody("good"))
            val target = File(dir, "socks-fallback.apk")
            val download = ProxiedApkDownload(http, this)
            download.start(listOf("http://remote.test/apk", local.url("/apk").toString()), target)
            advanceUntilIdle()
            assertEquals(DownloadPhase.Ready, download.state(target).phase)
            assertEquals("good", target.readText())
            assertEquals("/apk", local.takeRequest().path)
        } finally {
            local.shutdown()
        }
    }

    @Test fun wifiRejectsSocksOnRedirect() = runTest {
        val local = MockWebServer().also { it.start() }
        try {
            val socks = NetProxy { "socks5://127.0.0.1:1080" }.client()
            val http = ProxiedApkDownload.wifiBoundClient(socks, SocketFactory.getDefault(), Dns.SYSTEM)
            local.enqueue(MockResponse().setResponseCode(302).setHeader("Location", "http://remote.test/apk"))
            val target = File(dir, "socks-redirect.apk")
            try {
                ProxiedApkDownload.fetch(http, local.url("/start").toString(), target) { _, _ -> }
                fail("expected SOCKS to be rejected")
            } catch (e: IllegalStateException) {
                assertTrue(e.message.orEmpty().contains("SOCKS"))
                assertFalse(target.exists())
            }
        } finally {
            local.shutdown()
        }
    }

    @Test fun stateFollowsTheFile() {
        val d = ProxiedApkDownload(client())
        val target = File(dir, "update.apk")
        assertEquals(DownloadPhase.Failed, d.state(target).phase)
        target.writeBytes(byteArrayOf(1, 2, 3))
        assertEquals(DownloadPhase.Ready, d.state(target).phase)
    }

    /** \u955c\u50cf\u5931\u8d25\u5c31\u6362\u4e0b\u4e00\u4e2a\u6765\u6e90;\u5931\u8d25\u7684\u90a3\u4e2a\u4e0d\u7559\u534a\u622a\u6587\u4ef6\u3002 */
    @Test fun startFallsBackToTheNextSource() = runTest {
        proxy.enqueue(MockResponse().setResponseCode(404))
        proxy.enqueue(MockResponse().setBody("good"))
        val target = File(dir, "fallback.apk")
        val d = ProxiedApkDownload(client(), this)
        d.start(listOf("http://mirror.test/orbit.apk", "http://releases.example.test/orbit.apk"), target)
        advanceUntilIdle()
        assertEquals(DownloadPhase.Ready, d.state(target).phase)
        assertEquals("good", target.readText())
        assertEquals(2, proxy.requestCount)
    }

    /** \u4e0b\u5b8c\u4e86\u4f46\u6821\u9a8c(\u5927\u5c0f/\u6458\u8981)\u4e0d\u8fc7,\u4e5f\u7b97\u8fd9\u4e2a\u6765\u6e90\u5931\u8d25,\u7ee7\u7eed\u8bd5\u4e0b\u4e00\u4e2a\u3002 */
    @Test fun verificationFailureMovesOnToTheNextSource() = runTest {
        proxy.enqueue(MockResponse().setBody("corrupt"))
        proxy.enqueue(MockResponse().setBody("good"))
        val target = File(dir, "verified.apk")
        val d = ProxiedApkDownload(client(), this)
        d.start(listOf("http://mirror.test/orbit.apk", "http://releases.example.test/orbit.apk"), target) { file ->
            if (file.readText() != "good") throw IOException("digest mismatch")
        }
        advanceUntilIdle()
        assertEquals("good", target.readText())
        assertEquals(2, proxy.requestCount)
    }

    @Test fun missingMetadataStillFallsBackOnApkIdentityFailures() = runTest {
        for ((reason, size) in ApkRejected.Reason.entries.flatMap { reason -> listOf(reason to null, reason to 4L) }) {
            proxy.enqueue(MockResponse().setBody("bad!"))
            proxy.enqueue(MockResponse().setBody("good"))
            val target = File(dir, "identity-$reason.apk")
            val d = ProxiedApkDownload(client(), this)
            d.start(listOf("http://mirror.test/orbit.apk", "http://releases.example.test/orbit.apk"), target) { file ->
                // \u4e24\u4e2a\u6587\u4ef6\u5927\u5c0f\u76f8\u540c,\u7f3a\u5c11\u6458\u8981\u65f6\u5927\u5c0f\u6821\u9a8c\u65e0\u6cd5\u8bc6\u522b\u9519\u8bef\u5305\u3002
                ApkIntegrity.verify(file, size, null)
                if (file.readText() == "bad!") throw ApkRejected(reason)
            }
            advanceUntilIdle()
            assertEquals(DownloadPhase.Ready, d.state(target).phase)
            assertEquals("good", target.readText())
        }
        assertEquals(4 * ApkRejected.Reason.entries.size, proxy.requestCount)
    }

    @Test fun cancellationDuringVerificationDoesNotTryAnotherSource() = runTest {
        proxy.enqueue(MockResponse().setBody("bad"))
        proxy.enqueue(MockResponse().setBody("good"))
        val target = File(dir, "cancelled.apk")
        val d = ProxiedApkDownload(client(), this)
        d.start(listOf("http://mirror.test/orbit.apk", "http://releases.example.test/orbit.apk"), target) {
            d.cancel()
            throw IOException("cancelled while verifying")
        }
        advanceUntilIdle()
        assertEquals(1, proxy.requestCount)
        assertEquals(DownloadPhase.Failed, d.state(target).phase)
        assertFalse(target.exists())
    }

    @Test fun cancellationBeforeExecuteSendsNoRequest() = runTest {
        val target = File(dir, "before-execute.apk")
        var cancelled = false
        val task = launch {
            val context = currentCoroutineContext()
            try {
                ProxiedApkDownload.fetch(client(), "http://mirror.test/orbit.apk", target, onCall = {
                    context.cancel()
                }) { _, _ -> }
            } catch (_: CancellationException) {
                cancelled = true
            }
        }
        task.join()
        assertTrue(cancelled)
        assertEquals(0, proxy.requestCount)
        assertFalse(target.exists())
    }

    /** \u6240\u6709\u6765\u6e90\u90fd\u5931\u8d25:\u72b6\u6001\u662f Failed,\u76ee\u6807\u6587\u4ef6\u548c .part \u90fd\u4e0d\u7559\u4e0b\u3002 */
    @Test fun allSourcesFailingLeavesNoFile() = runTest {
        proxy.enqueue(MockResponse().setResponseCode(404))
        proxy.enqueue(MockResponse().setResponseCode(404))
        val target = File(dir, "failed.apk")
        val d = ProxiedApkDownload(client(), this)
        d.start(listOf("http://mirror.test/orbit.apk", "http://releases.example.test/orbit.apk"), target)
        advanceUntilIdle()
        assertEquals(DownloadPhase.Failed, d.state(target).phase)
        assertFalse(target.exists())
        assertFalse(File(dir, "failed.apk.part").exists())
    }
}
