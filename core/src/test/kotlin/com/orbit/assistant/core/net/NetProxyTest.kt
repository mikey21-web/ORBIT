package com.orbit.assistant.core.net

import com.orbit.assistant.core.agent.RetryPolicy
import com.orbit.assistant.core.model.HttpSupport
import com.orbit.assistant.core.model.ListFailure
import com.orbit.assistant.core.model.ModelCatalog
import com.orbit.assistant.core.model.ModelError
import com.orbit.assistant.core.model.ModelListResult
import kotlinx.coroutines.test.runTest
import okhttp3.Credentials
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.io.IOException
import java.net.ConnectException
import java.net.Proxy
import java.net.ServerSocket
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.URI

/** Orbit \u81ea\u5df1\u8fde\u63a5\u7528\u7684\u7f51\u7edc\u4ee3\u7406:\u6309\u8bbe\u7f6e\u8d70\u4ee3\u7406\u3001\u672c\u673a\u548c\u5c40\u57df\u7f51\u76f4\u8fde\u3001HTTP \u4ee3\u7406\u7684\u8d26\u53f7\u5bc6\u7801\u3001\u51fa\u9519\u65f6\u8bf4\u6e05\u662f\u4ee3\u7406\u7684\u95ee\u9898\u3002 */
class NetProxyTest {
    private lateinit var server: MockWebServer

    @Before fun setUp() { server = MockWebServer().also { it.start() } }
    @After fun tearDown() { server.shutdown() }

    /** \u4e00\u4e2a\u80af\u5b9a\u8fde\u4e0d\u4e0a\u7684\u672c\u673a\u7aef\u53e3\u3002 */
    private fun closedPort(): Int = ServerSocket(0).use { it.localPort }

    @Test fun parsesAddressesAndNeverShowsCredentials() {
        val p = ProxyAddress.parse(" http://alice:s3cret@10.0.0.2:8080 ")!!
        assertEquals("http", p.scheme)
        assertEquals("10.0.0.2", p.host)
        assertEquals(8080, p.port)
        assertEquals("alice", p.user)
        assertEquals("s3cret", p.password)
        assertEquals("http://10.0.0.2:8080", p.display)
        assertFalse(p.toString().contains("s3cret"))
        assertEquals(Proxy.Type.HTTP, p.javaProxy().type())

        val v6 = ProxyAddress.parse("socks5h://u:p@[::1]:1080")!!
        assertEquals("::1", v6.host)
        assertEquals("socks5h://[::1]:1080", v6.display)
        assertEquals(Proxy.Type.SOCKS, v6.javaProxy().type())
        assertTrue(v6.forApp)

        assertFalse("https \u4ee3\u7406\u53ea\u6709\u5bb9\u5668\u7528\u5f97\u4e0a", ProxyAddress.parse("https://proxy.example.com:443")!!.forApp)
        for (bad in listOf("", "127.0.0.1:7890", "ftp://h:21", "http://host", "http://h:80/path", "http://h :80")) assertNull(bad, ProxyAddress.parse(bad))
    }

    @Test fun localAndLanHostsAreRecognized() {
        for (h in listOf("localhost", "LOCALHOST", "127.0.0.1", "10.1.2.3", "172.20.0.1", "192.168.1.5", "169.254.1.1", "100.100.1.1",
            "::1", "[::1]", "fe80::1", "fd12:3456::1", "nas", "printer.local", "box.lan", "router.home.arpa", "svc.internal")) {
            assertTrue(h, LocalHosts.bypassesProxy(h))
        }
        for (h in listOf("api.openai.com", "8.8.8.8", "172.32.0.1", "100.128.0.1", "192.169.0.1", "2001:db8::1", "generativelanguage.googleapis.com")) {
            assertFalse(h, LocalHosts.bypassesProxy(h))
        }
        // \u5224\u65ad\u660e\u6587 http \u5b89\u4e0d\u5b89\u5168\u7528\u7684\u90a3\u4e00\u5957\u4ecd\u7136\u4e25\u683c:\u673a\u5668\u540d\u3001.lan \u4e0d\u7b97\u672c\u673a
        assertFalse(LocalHosts.isLocal("nas"))
        assertFalse(LocalHosts.isLocal("box.lan"))
    }

    @Test fun selectorSendsRemoteHostsThroughTheProxyAndKeepsLanDirect() {
        var setting = "socks5://127.0.0.1:1080"
        val net = NetProxy { setting }
        val remote = net.selector.select(URI("https://api.example.com/v1"))
        assertEquals(Proxy.Type.SOCKS, remote.single().type())
        assertEquals(listOf(Proxy.NO_PROXY), net.selector.select(URI("http://192.168.1.20:11434/v1")))
        assertEquals(listOf(Proxy.NO_PROXY), net.selector.select(URI("http://localhost:1234/v1")))

        // \u6539\u4e86\u8bbe\u7f6e\u9a6c\u4e0a\u6309\u65b0\u7684\u8d70
        setting = "http://10.0.0.2:8080"
        assertEquals(Proxy.Type.HTTP, net.selector.select(URI("https://api.example.com/v1")).single().type())
        setting = ""
        assertEquals(listOf(Proxy.NO_PROXY), net.selector.select(URI("https://api.example.com/v1")))
        // https \u4ee3\u7406 Orbit \u81ea\u5df1\u7684\u8fde\u63a5\u7528\u4e0d\u4e0a:\u76f4\u8fde
        setting = "https://proxy.example.com:443"
        assertEquals(listOf(Proxy.NO_PROXY), net.selector.select(URI("https://api.example.com/v1")))
    }

    @Test fun requestsGoThroughHttpProxyWithCredentialsOnChallenge() = runTest {
        val net = NetProxy { "http://alice:s3cret@${server.hostName}:${server.port}" }
        server.enqueue(MockResponse().setResponseCode(407).setHeader("Proxy-Authenticate", "Basic realm=\"proxy\""))
        server.enqueue(MockResponse().setBody("""{"ok":true}"""))
        val http = net.client()
        val raw = HttpSupport.execute(http, Request.Builder().url("http://api.example.test/v1/models").build())
        assertEquals(200, raw.status)

        val first = server.takeRequest()
        assertEquals("GET http://api.example.test/v1/models HTTP/1.1", first.requestLine)
        assertNull(first.getHeader("Proxy-Authorization"))
        val second = server.takeRequest()
        assertEquals("GET http://api.example.test/v1/models HTTP/1.1", second.requestLine)
        assertEquals(Credentials.basic("alice", "s3cret"), second.getHeader("Proxy-Authorization"))
    }

    @Test fun streamingThroughTheProxyStillArrivesEventByEvent() = runTest {
        val net = NetProxy { "http://${server.hostName}:${server.port}" }
        server.enqueue(MockResponse().setHeader("Content-Type", "text/event-stream").setBody("data: a\n\ndata: b\n\n"))
        val events = mutableListOf<String>()
        HttpSupport.stream(net.client(), Request.Builder().url("http://api.example.test/v1/chat").build()) { event ->
            events += event
            false
        }
        assertEquals(listOf("a", "b"), events)
        assertEquals("GET http://api.example.test/v1/chat HTTP/1.1", server.takeRequest().requestLine)
    }

    @Test fun lanHostsBypassTheProxy() = runTest {
        // \u4ee3\u7406\u6307\u5411\u8fde\u4e0d\u4e0a\u7684\u7aef\u53e3;\u672c\u673a\u7684\u670d\u52a1\u7167\u6837\u8fde\u5f97\u4e0a
        val net = NetProxy { "http://alice:pw@127.0.0.1:${closedPort()}" }
        server.enqueue(MockResponse().setBody("ok"))
        val raw = HttpSupport.execute(net.client(), Request.Builder().url(server.url("/v1/models")).build())
        assertEquals("ok", raw.body)
        val recorded = server.takeRequest()
        assertEquals("GET /v1/models HTTP/1.1", recorded.requestLine)
        assertNull(recorded.getHeader("Proxy-Authorization"))
    }

    @Test fun rejectedCredentialsAreAProxyAuthFailure() = runTest {
        val net = NetProxy { "http://alice:wrong@${server.hostName}:${server.port}" }
        repeat(3) { server.enqueue(MockResponse().setResponseCode(407).setHeader("Proxy-Authenticate", "Basic realm=\"proxy\"")) }
        try {
            HttpSupport.execute(net.client(), Request.Builder().url("http://api.example.test/v1/models").build())
            fail("expected a proxy error")
        } catch (e: ModelError.Proxy) {
            assertEquals(ProxyFailure.AuthFailed, e.failure)
            assertFalse("\u8d26\u53f7\u5bc6\u7801\u4e0d\u5bf9\u4e0d\u91cd\u8bd5", RetryPolicy.transient(e))
            assertEquals("proxy_auth", RetryPolicy.label(e))
        }
        // \u5e26\u8fc7\u4e00\u6b21\u8d26\u53f7\u5bc6\u7801\u8fd8\u88ab\u62d2\u5c31\u4e0d\u518d\u8bd5
        assertEquals(2, server.requestCount)
    }

    @Test fun unreachableProxyIsSaidSoAndDirectFailuresStayNetworkErrors() = runTest {
        val port = closedPort()
        val net = NetProxy { "http://127.0.0.1:$port" }
        try {
            HttpSupport.execute(net.client(), Request.Builder().url("https://api.example.test/v1/models").build())
            fail("expected a proxy error")
        } catch (e: ModelError.Proxy) {
            assertEquals(ProxyFailure.Unreachable, e.failure)
            assertTrue(RetryPolicy.transient(e))
        }
        // \u6ca1\u8d70\u4ee3\u7406\u7684\u8fde\u63a5\u5931\u8d25\u7167\u65e7\u662f\u7f51\u7edc\u9519\u8bef
        try {
            HttpSupport.execute(OkHttpClient(), Request.Builder().url("http://127.0.0.1:$port/v1").build())
            fail("expected a network error")
        } catch (e: ModelError) {
            assertTrue(e is ModelError.Network)
        }
    }

    @Test fun modelListSaysWhenTheProxyIsTheProblem() = runTest {
        val net = NetProxy { "http://127.0.0.1:${closedPort()}" }
        val r = ModelCatalog(net.client()).openAiCompat("https://api.example.test/v1", "k", emptyMap())
        assertEquals(ListFailure.ProxyUnreachable, (r as ModelListResult.Failed).reason)
        assertEquals(ListFailure.ProxyAuth, ListFailure.of(ModelError.Proxy(ProxyFailure.AuthFailed)))
        assertEquals(ListFailure.Network, ListFailure.of(ModelError.Network()))
    }

    @Test fun failuresAreClassified() {
        assertEquals(ProxyFailure.AuthFailed, NetProxy.classify(IOException("Failed to authenticate with proxy")))
        assertEquals(ProxyFailure.AuthFailed, NetProxy.classify(SocketException("SOCKS : authentication failed")))
        assertEquals(ProxyFailure.Unreachable, NetProxy.classify(IOException("Unexpected response code for CONNECT: 403")))
        assertEquals(ProxyFailure.Unreachable, NetProxy.classify(SocketException("Malformed reply from SOCKS server")))
        assertEquals(ProxyFailure.Unreachable, NetProxy.classify(ConnectException("Failed to connect to /127.0.0.1:7890")))
        assertEquals(ProxyFailure.Unreachable, NetProxy.classify(SocketTimeoutException("connect timed out")))
        assertNull("\u8bfb\u56de\u590d\u65f6\u8d85\u65f6\u4e0d\u662f\u4ee3\u7406\u7684\u95ee\u9898", NetProxy.classify(SocketTimeoutException("timeout")))
        assertNull(NetProxy.classify(IOException("unexpected end of stream")))
    }

    @Test fun socksCredentialsOnlyForTheConfiguredProxy() {
        var setting = "socks5://bob:pw@10.0.0.9:1080"
        val net = NetProxy { setting }
        val pa = net.socksCredentials("SOCKS5", "10.0.0.9", 1080)!!
        assertEquals("bob", pa.userName)
        assertEquals("pw", String(pa.password))
        assertNull("\u522b\u7684\u4e3b\u673a\u4e0d\u7b54", net.socksCredentials("SOCKS5", "10.0.0.8", 1080))
        assertNull("\u522b\u7684\u7aef\u53e3\u4e0d\u7b54", net.socksCredentials("SOCKS5", "10.0.0.9", 1081))
        assertNull("\u4e0d\u662f SOCKS \u7684\u8be2\u95ee\u4e0d\u7b54", net.socksCredentials("http", "10.0.0.9", 1080))
        setting = "http://bob:pw@10.0.0.9:1080"
        assertNull("HTTP \u4ee3\u7406\u4e0d\u7ecf\u8fd9\u91cc\u7ed9", net.socksCredentials("SOCKS5", "10.0.0.9", 1080))
    }

    @Test fun onlyClientsBuiltHereAreConsideredProxied() {
        val net = NetProxy { "http://10.0.0.2:8080" }
        assertTrue(NetProxy.of(net.client()) === net)
        assertNull(NetProxy.of(OkHttpClient()))
    }
}
