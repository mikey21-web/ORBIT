package com.orbit.assistant.settings

import com.orbit.assistant.core.cap.mcp.McpCopy
import com.orbit.assistant.core.cap.mcp.McpOAuthTokens
import com.orbit.assistant.core.cap.mcp.McpPreset
import com.orbit.assistant.core.cap.mcp.McpPresetField
import com.orbit.assistant.core.cap.mcp.McpStdioLauncher
import com.orbit.assistant.core.cap.mcp.McpStdioProcess
import com.orbit.assistant.core.run.ResourceScope
import com.orbit.assistant.core.workspace.SandboxTree
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.File
import java.io.PipedInputStream
import java.io.PipedOutputStream
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

class McpServerStoreTest {
    @get:Rule val tmp = TemporaryFolder()

    /** \u53ea\u53cd\u8f6c\u5b57\u8282;\u7528\u6765\u786e\u8ba4 secret \u6587\u4ef6\u4e0d\u662f\u660e\u6587\u3002 */
    private class ReverseCipher : KeyCipher {
        override fun encrypt(plain: ByteArray) = plain.reversedArray()
        override fun decrypt(data: ByteArray) = data.reversedArray()
    }

    private fun store() = McpServerStore(tmp.root, ReverseCipher(), OkHttpClient())

    @Test fun addsKeepsAndEncryptsToken() {
        val s = store()
        val added = s.add("Demo", "https://mcp.example.com/mcp", "secret-token").getOrThrow()
        assertEquals(listOf("Demo"), s.servers.value.map { it.name })
        assertEquals("secret-token", s.token(added.id))

        val secrets = File(tmp.root, "mcp-server-secrets.bin").readBytes()
        assertFalse(String(secrets, Charsets.UTF_8).contains("secret-token"))

        val reopened = store()
        assertEquals("Demo", reopened.servers.value.single().name)
        assertEquals("secret-token", reopened.token(added.id))
    }

    @Test fun enableUpdateAndRemove() {
        val s = store()
        val added = s.add("A", "https://a.example/mcp").getOrThrow()
        s.setEnabled(added.id, false)
        assertFalse(s.servers.value.single().enabled)
        s.update(s.servers.value.single().copy(name = "B")).getOrThrow()
        assertEquals("B", s.servers.value.single().name)
        s.setToken(added.id, "t")
        assertNotNull(s.token(added.id))
        s.remove(added.id)
        assertTrue(s.servers.value.isEmpty())
        assertEquals(null, s.token(added.id))
    }

    @Test fun rejectsUnsafeUrls() {
        val s = store()
        assertTrue(s.add("x", "http://example.com/mcp").isFailure)
        assertTrue(s.add("x", "http://localhost:1234/mcp").isFailure) // \u9700\u8981\u663e\u5f0f allowLocalHttp
        assertTrue(s.add("x", "https://user:pw@example.com/mcp").isFailure)
        assertTrue(s.add("x", "http://169.254.169.254/mcp").isFailure)
        assertTrue(s.add("x", "https://169.254.169.254/mcp").isFailure)
        assertTrue(s.add("x", "https://0.0.0.0/mcp").isFailure)
        assertTrue(s.add("x", "not a url").isFailure)
        assertNotNull(s.add("x", "https://example.com/mcp").getOrNull())
    }

    @Test fun localHttpIsAllowedOnlyWhenOptedIn() {
        val s = store()
        val added = s.add("local", "http://localhost:1/mcp").let { it.exceptionOrNull() }
        assertNotNull(added)
        val ok = s.add("local", "https://localhost/mcp").getOrThrow().let {
            s.update(it.copy(allowLocalHttp = true)).getOrThrow()
        }
        assertEquals(true, ok.allowLocalHttp)
        // \u6539\u6210 http \u7684\u672c\u5730\u5730\u5740\u540e\u53ef\u4ee5\u901a\u8fc7
        assertEquals(null, s.validate(ok.copy(url = "http://localhost:1/mcp")))
    }

    @Test fun cgnatMeshHostCountsAsPrivateForHttp() {
        val s = store()
        fun config(url: String, allowLocalHttp: Boolean) =
            McpServerConfig(name = "m", url = url, allowLocalHttp = allowLocalHttp)
        // Tailscale \u7b49\u7ec4\u7f51\u5de5\u5177\u7528\u7684 100.64/10:\u52fe\u9009\u5141\u8bb8\u672c\u5730 http \u540e\u5e94\u89c6\u4e3a\u79c1\u6709\u5730\u5740\u653e\u884c
        assertEquals(null, s.validate(config("http://100.64.0.1:8080/mcp", allowLocalHttp = true)))
        assertEquals(null, s.validate(config("http://100.127.255.254/mcp", allowLocalHttp = true)))
        // \u6ca1\u52fe\u9009\u4ecd\u7136\u4e0d\u653e\u884c http(\u548c\u672c\u5730\u5730\u5740\u4e00\u81f4)
        assertNotNull(s.validate(config("http://100.64.0.1:8080/mcp", allowLocalHttp = false)))
        // \u516c\u7f51\u5730\u5740\u5373\u4f7f\u52fe\u9009\u4e5f\u4e0d\u653e\u884c
        assertNotNull(s.validate(config("http://8.8.8.8/mcp", allowLocalHttp = true)))
    }

    @Test fun connectionsConnectsEnabledServersAndReportsFailures() = runBlocking {
        val server = MockWebServer().also { it.start() }
        try {
            server.enqueue(MockResponse().setHeader("Content-Type", "application/json").setBody(
                """{"jsonrpc":"2.0","id":1,"result":{"protocolVersion":"2025-03-26","serverInfo":{"name":"demo"}}}"""
            ))
            server.enqueue(MockResponse().setResponseCode(202))
            server.enqueue(MockResponse().setHeader("Content-Type", "application/json").setBody(
                """{"jsonrpc":"2.0","id":2,"result":{"tools":[{"name":"search","description":"s","inputSchema":{"type":"object"}}]}}"""
            ))
            val s = McpServerStore(tmp.root, ReverseCipher(), OkHttpClient())
            val added = s.add("demo", "https://localhost/mcp").getOrThrow()
            val url = server.url("/mcp").newBuilder().host("127.0.0.1").build().toString()
            s.update(added.copy(url = url, allowLocalHttp = true)).getOrThrow()
            val connections = s.connections()
            assertEquals(0, connections.failures.size)
            assertEquals(1, connections.connections.size)
            assertEquals(listOf("search"), connections.connections.single().endpoint.tools().map { it.name })
            connections.close()
        } finally {
            server.shutdown()
        }
    }

    /** \u5047\u7684 stdio server:\u53ea\u56de\u7b54 initialize \u548c tools/list,\u7528\u6765\u9a8c\u8bc1 store \u7684\u542f\u52a8\u4e0e\u63a5\u5165\u3002 */
    private fun stdioLauncher(): McpStdioLauncher = McpStdioLauncher { _, _, _ ->
        val toServer = PipedOutputStream()
        val fromClient = PipedInputStream(toServer)
        val fromServer = PipedOutputStream()
        val toClient = PipedInputStream(fromServer)
        val json = Json { ignoreUnknownKeys = true }
        thread(isDaemon = true, name = "fake-store-stdio") {
            runCatching {
                val reader = fromClient.bufferedReader(Charsets.UTF_8)
                while (true) {
                    val line = reader.readLine() ?: break
                    val message = json.parseToJsonElement(line).jsonObject
                    val id = (message["id"] as? JsonPrimitive)?.contentOrNull ?: continue
                    val method = (message["method"] as? JsonPrimitive)?.contentOrNull ?: continue
                    val result = when (method) {
                        "initialize" -> buildJsonObject {
                            put("protocolVersion", "2025-03-26")
                            put("serverInfo", buildJsonObject { put("name", "local") })
                        }
                        "tools/list" -> buildJsonObject {
                            put("tools", JsonArray(listOf(buildJsonObject {
                                put("name", "search")
                                put("description", "Search")
                                put("inputSchema", buildJsonObject { put("type", "object") })
                            })))
                        }
                        else -> continue
                    }
                    val response = buildJsonObject {
                        put("jsonrpc", "2.0")
                        put("id", id.toLong())
                        put("result", result)
                    }
                    synchronized(fromServer) {
                        fromServer.write((response.toString() + "\n").toByteArray())
                        fromServer.flush()
                    }
                }
            }
        }
        object : McpStdioProcess {
            override val stdin = toServer
            override val stdout = toClient
            override val stderr = ByteArrayInputStream(ByteArray(0))
            override fun close() {
                runCatching { toServer.close() }
                runCatching { fromServer.close() }
                runCatching { fromClient.close() }
                runCatching { toClient.close() }
            }
        }
    }

    @Test fun stdioConnectionsGoThroughTheSandboxLauncher() = runBlocking {
        val s = McpServerStore(tmp.root, ReverseCipher(), OkHttpClient(), stdio = stdioLauncher())
        s.add(McpServerConfig(name = "local", url = "", transport = "stdio", command = "fake-server")).getOrThrow()
        val connections = s.connections(workspace = "ws")
        assertEquals(0, connections.failures.size)
        assertEquals(listOf("search"), connections.connections.single().endpoint.tools().map { it.name })
        connections.close()
    }

    /** \u4e0d\u56de\u8bdd\u7684 stdio server:\u63e1\u624b\u4e00\u76f4\u7b49\u4e0d\u5230\u56de\u7b54\u3002 */
    private fun silentProcess(): McpStdioProcess {
        val toServer = PipedOutputStream()
        val fromClient = PipedInputStream(toServer, 1 shl 16)
        val fromServer = PipedOutputStream()
        val toClient = PipedInputStream(fromServer)
        return object : McpStdioProcess {
            override val stdin = toServer
            override val stdout = toClient
            override val stderr = ByteArrayInputStream(ByteArray(0))
            override fun close() {
                runCatching { toServer.close() }
                runCatching { fromServer.close() }
                runCatching { fromClient.close() }
                runCatching { toClient.close() }
            }
        }
    }

    /** \u50cf\u6c99\u7bb1\u90a3\u6837:\u8fdb\u7a0b\u6d3b\u7740\u65f6\u62ff\u7740\u6811\u7684\u79df\u7ea6,\u5173\u6389\u65f6\u4ea4\u8fd8;\u88ab\u72ec\u5360\u7684\u6536\u56de\u65f6\u505c\u8fdb\u7a0b\u3001\u8bb0\u8fdb [revokes]\u3002\u547d\u4ee4\u662f silent \u7684\u4e0d\u56de\u8bdd\u3002 */
    private fun leasingLauncher(tree: SandboxTree, closes: AtomicInteger, revokes: AtomicInteger = AtomicInteger()): McpStdioLauncher {
        val inner = stdioLauncher()
        return McpStdioLauncher { ws, argv, _ ->
            val p = if (argv.first() == "silent") silentProcess() else inner.launch(ws, argv, emptyMap())
            val lease = tree.lease { revokes.incrementAndGet(); p.close() }
            object : McpStdioProcess by p {
                override fun close() {
                    closes.incrementAndGet()
                    p.close()
                    lease.close()
                }
            }
        }
    }

    /** \u4efb\u52a1\u6536\u5c3e\u5173\u5b83\u7684 ResourceScope(TaskRun \u7684 finally,\u542b\u53d6\u6d88\u3001\u5931\u8d25):\u8fde\u4e0a\u7684 server \u5173\u6389,\u6c99\u7bb1\u7684\u8bb8\u53ef\u653e\u6389,\u72ec\u5360\u7684\u4e0d\u518d\u88ab\u6321\u3002 */
    @Test fun taskScopeCloseClosesConnectionsAndFreesThePermit() = runBlocking {
        val tree = SandboxTree()
        val closes = AtomicInteger()
        val s = McpServerStore(tmp.root, ReverseCipher(), OkHttpClient(), stdio = leasingLauncher(tree, closes))
        s.add(McpServerConfig(name = "local", url = "", transport = "stdio", command = "fake-server")).getOrThrow()
        val resources = ResourceScope()
        val connections = s.connectionsFor(resources, workspace = "ws")
        assertEquals(1, connections.connections.size)
        // \u4efb\u52a1\u91cc\u8fd8\u5f00\u7740:\u666e\u901a\u7684\u72ec\u5360\u8981\u7528\u65f6\u6536\u56de\u79df\u7ea6(\u505c\u8fdb\u7a0b),\u4e0d\u4f1a\u7b49\u4e0a\u6574\u4e2a\u4efb\u52a1
        resources.close()
        assertEquals(1, closes.get())
        connections.close() // \u6536\u5c3e\u91cc\u518d\u5173\u4e00\u6b21\u4e0d\u91cd\u590d
        assertEquals(1, closes.get())
        withTimeout(5_000) { tree.exclusive { } }
        // \u4efb\u52a1\u65e9\u5c31\u7ed3\u675f:\u6ca1\u6709\u79df\u7ea6,\u72ec\u5360\u7684\u76f4\u63a5\u62ff\u5230,\u4e0d\u8c03\u6536\u56de
        assertEquals(1, closes.get())
    }

    /** \u4efb\u52a1\u5f00\u7740\u65f6\u6362\u8fd0\u884c\u73af\u5883:\u72ec\u5360\u7684\u6536\u56de\u79df\u7ea6,\u505c\u6389 server,\u4e0d\u7b49\u4efb\u52a1\u7ed3\u675f\u3002 */
    @Test fun exclusiveStopsALongLivedServerInsteadOfWaiting() = runBlocking {
        val tree = SandboxTree()
        val closes = AtomicInteger()
        val revokes = AtomicInteger()
        val s = McpServerStore(tmp.root, ReverseCipher(), OkHttpClient(), stdio = leasingLauncher(tree, closes, revokes))
        s.add(McpServerConfig(name = "local", url = "", transport = "stdio", command = "fake-server")).getOrThrow()
        val resources = ResourceScope()
        s.connectionsFor(resources, workspace = "ws")
        withTimeout(5_000) { tree.exclusive { } }
        assertEquals(1, revokes.get())
        resources.close()
    }

    /** \u4efb\u52a1\u88ab\u53d6\u6d88\u5728\u8fde\u63a5\u4e2d\u9014:\u5df2\u7ecf\u8fde\u4e0a\u7684\u4e5f\u5173\u6389\u3001\u8bb8\u53ef\u653e\u6389\u3002 */
    @Test fun cancelDuringConnectClosesWhatConnected() = runBlocking {
        val tree = SandboxTree()
        val closes = AtomicInteger()
        val s = McpServerStore(tmp.root, ReverseCipher(), OkHttpClient(), stdio = leasingLauncher(tree, closes))
        val ok = s.add(McpServerConfig(name = "local", url = "", transport = "stdio", command = "fake-server")).getOrThrow()
        s.add(McpServerConfig(name = "silent", url = "", transport = "stdio", command = "silent")).getOrThrow()
        val resources = ResourceScope()
        val job = launch(Dispatchers.IO) { s.connectionsFor(resources, workspace = "ws") }
        withTimeout(5_000) { while (s.health.value[ok.id] == null) delay(20) } // \u56de\u8bdd\u7684\u90a3\u4e2a\u5148\u8fde\u4e0a
        job.cancelAndJoin()
        resources.close()
        assertEquals(2, closes.get()) // \u8fde\u4e0a\u7684\u90a3\u4e2a\u5173\u6389,\u8fde\u5230\u4e00\u534a\u7684\u90a3\u4e2a\u4e5f\u5173\u6389
        withTimeout(5_000) { tree.exclusive { } }
    }

    /** \u4e00\u4e2a\u6162 server \u4e0d\u62d6\u4f4f\u4efb\u52a1\u5f00\u5934:\u5230\u603b\u65f6\u9650\u5c31\u8df3\u8fc7\u5b83(\u5173\u6389)\u3001\u8bb0\u6210\u5931\u8d25,\u8fde\u4e0a\u7684\u7167\u5e38\u7528\u3002 */
    @Test fun slowServerIsSkippedAfterTheBudget() = runBlocking {
        val fast = MockWebServer().also { it.start() }
        try {
            scriptTools(fast, "search")
            val tree = SandboxTree()
            val closes = AtomicInteger()
            val s = McpServerStore(tmp.root, ReverseCipher(), OkHttpClient(), stdio = leasingLauncher(tree, closes))
            val cf = s.add("fast", "https://localhost/a").getOrThrow()
            s.update(cf.copy(url = fast.url("/mcp").newBuilder().host("127.0.0.1").build().toString(), allowLocalHttp = true)).getOrThrow()
            val cs = s.add(McpServerConfig(name = "silent", url = "", transport = "stdio", command = "silent", timeoutSec = 600)).getOrThrow()
            val started = System.nanoTime()
            val connections = s.connections(budgetMs = 1_500)
            val tookMs = (System.nanoTime() - started) / 1_000_000
            assertTrue("took $tookMs ms", tookMs < 5_000)
            assertEquals(listOf(cf.id), connections.connections.map { it.endpoint.serverId })
            assertEquals(listOf(cs.id), connections.failures.map { it.first })
            assertFalse(s.health.value.getValue(cs.id).ok)
            assertTrue(s.health.value.getValue(cs.id).message.orEmpty().contains("skipped"))
            assertTrue(s.health.value.getValue(cf.id).ok)
            assertEquals(1, closes.get()) // \u8df3\u8fc7\u7684\u90a3\u4e2a\u8fdb\u7a0b\u5df2\u7ecf\u5173\u6389
            withTimeout(5_000) { tree.exclusive { } }
            connections.close()
        } finally {
            fast.shutdown()
        }
    }

    @Test fun stdioConfigNeedsOnlyACommand() {
        val s = store()
        assertTrue(s.add(McpServerConfig(name = "local", url = "", transport = "stdio", command = "python3 /root/server.py")).isSuccess)
        assertTrue(s.add(McpServerConfig(name = "bad", url = "", transport = "stdio", command = " ")).isFailure)
        assertTrue(s.add(McpServerConfig(name = "bad", url = "", transport = "stdio", command = "a\nb")).isFailure)
    }

    @Test fun oauthTokensAreEncryptedAndSurviveRestart() {
        val s = store()
        val added = s.add("oauth", "https://oauth.example/mcp").getOrThrow()
        val tokens = McpOAuthTokens(
            accessToken = "at-secret",
            refreshToken = "rt-secret",
            expiresAtMs = System.currentTimeMillis() + 3_600_000,
            clientId = "cid",
            tokenEndpoint = "https://oauth.example/token",
        )
        s.setOAuthTokens(added.id, tokens)
        assertEquals(tokens.accessToken, s.oauthTokens(added.id)?.accessToken)

        val secrets = File(tmp.root, "mcp-server-secrets.bin").readBytes()
        assertFalse(String(secrets, Charsets.UTF_8).contains("at-secret"))
        val reopened = store()
        assertEquals("at-secret", reopened.oauthTokens(added.id)?.accessToken)
        assertEquals("cid", reopened.oauthTokens(added.id)?.clientId)

        s.remove(added.id)
        assertEquals(null, s.oauthTokens(added.id))
    }

    @Test fun connectionsUseOAuthAccessToken() = runBlocking {
        val server = MockWebServer().also { it.start() }
        try {
            scriptTools(server, "search")
            val s = store()
            val added = s.add("oauth", "https://localhost/mcp").getOrThrow()
            val config = added.copy(
                url = server.url("/mcp").newBuilder().host("127.0.0.1").build().toString(),
                allowLocalHttp = true,
                auth = "oauth",
            )
            s.update(config).getOrThrow()
            s.setOAuthTokens(
                added.id,
                McpOAuthTokens("at", null, null, "cid", null,
                    server.url("/token").newBuilder().host("127.0.0.1").build().toString()),
            )
            val connections = s.connections()
            assertEquals(0, connections.failures.size)
            assertEquals(listOf("search"), connections.connections.single().endpoint.tools().map { it.name })
            assertEquals("Bearer at", server.takeRequest().getHeader("Authorization"))
            connections.close()
        } finally {
            server.shutdown()
        }
    }

    @Test fun expiredOAuthTokenIsRefreshedBeforeConnecting() = runBlocking {
        val server = MockWebServer().also { it.start() }
        try {
            val tokenUrl = server.url("/token").newBuilder().host("127.0.0.1").build().toString()
            server.enqueue(
                MockResponse().setHeader("Content-Type", "application/json")
                    .setBody("""{"access_token":"new-at","expires_in":3600}"""),
            )
            scriptTools(server, "search")
            val s = store()
            val added = s.add("oauth", "https://localhost/mcp").getOrThrow()
            s.update(
                added.copy(
                    url = server.url("/mcp").newBuilder().host("127.0.0.1").build().toString(),
                    allowLocalHttp = true,
                    auth = "oauth",
                ),
            ).getOrThrow()
            s.setOAuthTokens(
                added.id,
                McpOAuthTokens("old-at", "rt", 0L, "cid", null, tokenUrl),
            )

            val connections = s.connections()
            assertEquals(0, connections.failures.size)
            val refresh = server.takeRequest()
            assertEquals("/token", refresh.path)
            assertTrue(refresh.body.readUtf8().contains("grant_type=refresh_token"))
            val init = server.takeRequest()
            assertEquals("/mcp", init.path)
            assertEquals("Bearer new-at", init.getHeader("Authorization"))
            assertEquals("new-at", s.oauthTokens(added.id)?.accessToken)
            assertEquals("rt", s.oauthTokens(added.id)?.refreshToken)
            connections.close()
        } finally {
            server.shutdown()
        }
    }

    private fun scriptTools(server: MockWebServer, vararg tools: String) {
        server.enqueue(MockResponse().setHeader("Content-Type", "application/json").setBody(
            """{"jsonrpc":"2.0","id":1,"result":{"protocolVersion":"2025-03-26","serverInfo":{"name":"demo"}}}"""
        ))
        server.enqueue(MockResponse().setResponseCode(202))
        server.enqueue(MockResponse().setHeader("Content-Type", "application/json").setBody(
            """{"jsonrpc":"2.0","id":2,"result":{"tools":[""" +
                tools.joinToString(",") { """{"name":"$it","description":"","inputSchema":{"type":"object"}}""" } + "]}}"
        ))
    }

    @Test fun connectionsConnectAllEnabledServersAndRecordHealth() = runBlocking {
        val a = MockWebServer().also { it.start() }
        val b = MockWebServer().also { it.start() }
        try {
            scriptTools(a, "search")
            scriptTools(b, "send")
            val s = store()
            val ca = s.add("a", "https://localhost/a").getOrThrow()
            val cb = s.add("b", "https://localhost/b").getOrThrow()
            s.update(ca.copy(url = a.url("/mcp").newBuilder().host("127.0.0.1").build().toString(), allowLocalHttp = true)).getOrThrow()
            s.update(cb.copy(url = b.url("/mcp").newBuilder().host("127.0.0.1").build().toString(), allowLocalHttp = true, allowedTools = listOf("send"))).getOrThrow()

            val connections = s.connections()
            assertEquals(0, connections.failures.size)
            assertEquals(2, connections.connections.size)
            assertEquals(null, connections.connections.single { it.endpoint.serverId == ca.id }.allowedTools)
            assertEquals(setOf("send"), connections.connections.single { it.endpoint.serverId == cb.id }.allowedTools)
            assertEquals(listOf("search"), s.health.value.getValue(ca.id).tools)
            assertTrue(s.health.value.getValue(cb.id).ok)
            connections.close()
        } finally {
            a.shutdown()
            b.shutdown()
        }
    }

    @Test fun failedConnectionIsReportedAndDoesNotThrow() = runBlocking {
        val server = MockWebServer().also { it.start() }
        try {
            server.enqueue(MockResponse().setResponseCode(500))
            val s = store()
            val added = s.add("dead", "https://localhost/mcp").getOrThrow()
            s.update(added.copy(url = server.url("/mcp").newBuilder().host("127.0.0.1").build().toString(), allowLocalHttp = true)).getOrThrow()
            val connections = s.connections()
            assertEquals(0, connections.connections.size)
            assertEquals(listOf(added.id), connections.failures.map { it.first })
            assertFalse(s.health.value.getValue(added.id).ok)
        } finally {
            server.shutdown()
        }
    }

    @Test fun testAllRefreshesHealthOfEnabledServers() = runBlocking {
        val server = MockWebServer().also { it.start() }
        try {
            scriptTools(server, "a")
            val s = store()
            val added = s.add("demo", "https://localhost/mcp").getOrThrow()
            s.update(added.copy(url = server.url("/mcp").newBuilder().host("127.0.0.1").build().toString(), allowLocalHttp = true)).getOrThrow()
            val results = s.testAll()
            assertEquals(1, results.size)
            assertTrue(results.single().isSuccess)
            assertTrue(s.health.value.getValue(added.id).ok)
            assertEquals(listOf("a"), s.health.value.getValue(added.id).tools)
        } finally {
            server.shutdown()
        }
    }

    @Test fun testConnectionReturnsServerInfo() = runBlocking {
        val server = MockWebServer().also { it.start() }
        try {
            server.enqueue(MockResponse().setHeader("Content-Type", "application/json").setBody(
                """{"jsonrpc":"2.0","id":1,"result":{"protocolVersion":"2025-03-26","serverInfo":{"name":"demo"},"instructions":"hi"}}"""
            ))
            server.enqueue(MockResponse().setResponseCode(202))
            server.enqueue(MockResponse().setHeader("Content-Type", "application/json").setBody(
                """{"jsonrpc":"2.0","id":2,"result":{"tools":[{"name":"a","description":"","inputSchema":{"type":"object"}}]}}"""
            ))
            val s = McpServerStore(tmp.root, ReverseCipher(), OkHttpClient())
            val added = s.add("demo", "https://localhost/mcp").getOrThrow()
            val config = added.copy(url = server.url("/mcp").newBuilder().host("127.0.0.1").build().toString(), allowLocalHttp = true)
            s.update(config).getOrThrow()
            val result = s.test(config).getOrThrow()
            assertEquals("demo", result.serverName)
            assertEquals("hi", result.instructions)
            assertEquals(listOf("a"), result.tools)
        } finally {
            server.shutdown()
        }
    }

    @Test fun fieldSecretsRoundTripMigrateBackupAndDelete() {
        val s = store()
        val a = s.add("A", "https://a.example/mcp").getOrThrow()
        val b = s.add("B", "https://b.example/mcp").getOrThrow()
        s.setToken(a.id, "legacy-bearer")
        s.setOAuthTokens(a.id, McpOAuthTokens(accessToken = "legacy-oauth", clientId = "client", tokenEndpoint = "https://oauth.example/token"))
        s.setSecret(a.id, "apiKey", "a-secret-one")
        s.setSecret(a.id, "signingKey", "a-secret-two")
        s.setSecret(b.id, "apiKey", "b-secret-one")

        assertEquals(mapOf("apiKey" to "a-secret-one", "signingKey" to "a-secret-two"), s.secrets(a.id))
        assertEquals("a-secret-one", s.secret(a.id, "apiKey"))
        assertEquals("b-secret-one", s.secret(b.id, "apiKey"))
        assertFalse(String(File(tmp.root, "mcp-server-secrets.bin").readBytes(), Charsets.UTF_8).contains("a-secret-one"))

        val reopened = store()
        assertEquals("a-secret-two", reopened.secret(a.id, "signingKey"))
        assertEquals("legacy-bearer", reopened.token(a.id))
        assertEquals("legacy-oauth", reopened.oauthTokens(a.id)?.accessToken)
        reopened.setSecret(a.id, "apiKey", null)
        assertEquals(null, reopened.secret(a.id, "apiKey"))
        assertEquals("a-secret-two", reopened.secret(a.id, "signingKey"))

        reopened.remove(a.id)
        assertTrue(reopened.secrets(a.id).isEmpty())
        assertEquals(null, reopened.token(a.id))
        assertEquals(null, reopened.oauthTokens(a.id))
        assertEquals("b-secret-one", reopened.secret(b.id, "apiKey"))
    }

    @Test fun legacyCustomConfigLoadsWithoutPresetFields() {
        val id = "legacy-custom"
        File(tmp.root, "mcp-servers.json").writeText("""[{"id":"$id","name":"Legacy","url":"https://legacy.example/mcp","enabled":true,"transport":"http-sse","auth":"oauth","allowedTools":["search"],"headers":{"X-Tenant":"demo"}}]""")
        val oauthJson = """{"accessToken":"old-at","refreshToken":"old-rt","clientId":"old-client","tokenEndpoint":"https://legacy.example/token"}"""
        val secrets = buildJsonObject {
            put(id, "old-token")
            put("oauth:$id", oauthJson)
        }.toString()
        File(tmp.root, "mcp-server-secrets.bin").writeBytes(ReverseCipher().encrypt(secrets.toByteArray()))

        val s = store()
        val config = s.servers.value.single()
        assertEquals("http-sse", config.transport)
        assertEquals("oauth", config.auth)
        assertEquals(listOf("search"), config.allowedTools)
        assertEquals("demo", config.headers["X-Tenant"])
        assertEquals(null, config.presetId)
        assertEquals(null, config.presetSnapshot)
        assertTrue(config.fieldValues.isEmpty())
        assertEquals("old-token", s.token(id))
        assertEquals("old-at", s.oauthTokens(id)?.accessToken)
    }

    @Test fun presetConfigRejectsSecretInPlainFieldValues() {
        val snapshot = McpPreset(
            id = "demo", name = "Demo", summary = McpCopy(mapOf("en" to "Demo")),
            category = "data", transport = "streamable-http", auth = "fields",
            endpoint = "https://demo.example/mcp",
            fields = listOf(
                McpPresetField("apiKey", McpCopy(mapOf("en" to "API key")), secret = true, required = true, target = "bearer"),
                McpPresetField("region", McpCopy(mapOf("en" to "Region")), secret = false, required = true, target = "header", name = "X-Region"),
            ),
            officialSource = "https://demo.example/docs",
        )
        val s = store()
        val invalid = McpServerConfig(
            name = "Demo", url = snapshot.endpoint, presetId = snapshot.id, presetSnapshot = snapshot,
            fieldValues = mapOf("apiKey" to "must-not-be-plain"),
        )
        assertTrue(s.add(invalid).isFailure)
        assertFalse(File(tmp.root, "mcp-servers.json").let { it.isFile && it.readText().contains("must-not-be-plain") })

        val valid = s.add(invalid.copy(fieldValues = mapOf("region" to "cn"))).getOrThrow()
        s.setSecret(valid.id, "apiKey", "encrypted-only")
        val plain = File(tmp.root, "mcp-servers.json").readText()
        assertFalse(plain.contains("encrypted-only"))
        val reopened = store()
        assertEquals("cn", reopened.servers.value.single().fieldValues["region"])
        assertEquals("encrypted-only", reopened.secret(valid.id, "apiKey"))
    }

    /** \u76ee\u5f55\u91cc\u540c\u4e00\u9884\u8bbe\u6362\u4e86\u5f62\u6001(\u672c\u5730\u5305 → \u5b98\u65b9\u8fdc\u7a0b OAuth):\u91cd\u8fde\u65f6\u65e7\u5f62\u6001\u7559\u4e0b\u7684\u79d8\u5bc6\u4e0d\u80fd\u8ba9\u65b0\u914d\u7f6e\u6c38\u4e45\u300c\u672a\u77e5\u5b57\u6bb5\u300d\u3002 */
    @Test fun replacingPresetWithNewShapeDropsSecretsTheNewShapeDoesNotUse() {
        val label = McpCopy(mapOf("en" to "Token"))
        val local = McpPreset(
            id = "docs", name = "Docs", summary = McpCopy(mapOf("en" to "Docs")), category = "docs",
            transport = "stdio", auth = "fields", command = listOf("docs-mcp"),
            fields = listOf(McpPresetField("token", label, secret = true, required = true, target = "env", name = "DOCS_TOKEN")),
            officialSource = "https://docs.example/mcp",
        )
        val remote = local.copy(transport = "streamable-http", auth = "oauth", command = emptyList(), endpoint = "https://mcp.docs.example/mcp", fields = emptyList())
        val s = store()
        val old = s.savePreset(McpServerConfig(name = "Docs", url = "", command = "docs-mcp", transport = "stdio", auth = "fields", presetId = "docs", presetSnapshot = local)).getOrThrow()
        s.setSecret(old.id, "token", "old-local-token")
        s.setOAuthTokens(old.id, McpOAuthTokens(accessToken = "stale", clientId = "c", tokenEndpoint = "https://oauth.example/token"))

        // \u540c\u4e00\u5f62\u6001\u91cd\u8bd5:\u79d8\u5bc6\u548c\u6388\u6743\u90fd\u4fdd\u7559
        s.savePreset(s.servers.value.single()).getOrThrow()
        assertEquals("old-local-token", s.secret(old.id, "token"))
        assertEquals("stale", s.oauthTokens(old.id)?.accessToken)

        // \u6362\u6210\u8fdc\u7a0b OAuth:\u6cbf\u7528\u540c\u4e00 id,\u4f46\u65e7\u5b57\u6bb5\u79d8\u5bc6\u548c\u53d1\u7ed9\u65e7\u76ee\u6807\u7684\u4ee4\u724c\u90fd\u6e05\u6389
        val replaced = s.savePreset(McpServerConfig(name = "Docs", url = remote.endpoint, transport = "streamable-http", auth = "oauth", presetId = "docs", presetSnapshot = remote)).getOrThrow()
        assertEquals(old.id, replaced.id)
        assertTrue(s.secrets(old.id).isEmpty())
        assertEquals(null, s.oauthTokens(old.id))
        assertEquals(1, s.servers.value.size)
    }
}
