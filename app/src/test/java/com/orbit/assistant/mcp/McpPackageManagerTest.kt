package com.orbit.assistant.mcp

import com.orbit.assistant.core.cap.mcp.McpCatalog
import com.orbit.assistant.core.cap.mcp.McpCopy
import com.orbit.assistant.core.cap.mcp.McpPackageSpec
import com.orbit.assistant.core.cap.mcp.McpPreset
import com.orbit.assistant.core.cap.mcp.McpStdioLauncher
import com.orbit.assistant.core.cap.mcp.McpStdioProcess
import com.orbit.assistant.core.cap.sandbox.CommandResult
import com.orbit.assistant.core.cap.sandbox.SandboxPort
import com.orbit.assistant.core.cap.sandbox.SandboxStatus
import com.orbit.assistant.core.learn.knowledge.ScriptEntry
import com.orbit.assistant.core.workspace.NioFdSys
import com.orbit.assistant.core.workspace.SandboxError
import com.orbit.assistant.core.workspace.SandboxTree
import com.orbit.assistant.core.workspace.WorkspaceFileGate
import com.orbit.assistant.settings.KeyCipher
import com.orbit.assistant.settings.McpServerStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.File
import java.io.PipedInputStream
import java.io.PipedOutputStream
import kotlin.concurrent.thread

class McpPackageManagerTest {
    @get:Rule val tmp = TemporaryFolder()

    private class ReverseCipher : KeyCipher {
        override fun encrypt(plain: ByteArray) = plain.reversedArray()
        override fun decrypt(data: ByteArray) = data.reversedArray()
    }

    private fun assertThrowsSuspend(type: Class<out Throwable>, block: suspend () -> Unit): SandboxError =
        assertThrows(type) { runBlocking { block() } } as SandboxError

    /** \u8bb0\u5f55 run \u7684\u547d\u4ee4\u3001\u6309\u547d\u4ee4\u7c7b\u578b\u56de\u7ed3\u679c;block \u975e\u7a7a\u65f6 run \u6302\u8d77(\u7528\u4e8e\u53d6\u6d88)\u3002 */
    private class FakePort : SandboxPort {
        override val tree = SandboxTree()
        val runs = mutableListOf<List<String>>()
        val markers = mutableSetOf<String>()
        var installExit = 0
        var installOutput = ""
        var block: CompletableDeferred<Unit>? = null
        var network = true

        override fun status() = SandboxStatus.Ready(network = network)
        override fun networkAllowed() = network

        override suspend fun run(workspace: String, argv: List<String>, cwd: String?, timeoutMs: Long, onProgress: (String) -> Unit): CommandResult {
            runs += argv
            block?.await()
            return when (argv.firstOrNull()) {
                "test" -> CommandResult(if (argv.last() in markers) 0 else 1, false, false, 1, "", 0, network)
                "touch" -> { markers += argv.last(); CommandResult(0, false, false, 1, "", 0, network) }
                "mkdir", "rm" -> CommandResult(0, false, false, 1, "", 0, network)
                else -> CommandResult(installExit, false, false, 10, installOutput, 0, network)
            }
        }

        override fun hostPath(workspace: String, sandboxPath: String, forWrite: Boolean): File? = null
        override val files = WorkspaceFileGate(NioFdSys)
        override fun hostRoot(workspace: String, normalized: String, forWrite: Boolean): Pair<File, String>? = null
        override suspend fun share(file: File, name: String): String = ""
        override fun freeBytes(): Long = 1L shl 30
        override fun workspaceBytes(workspace: String): Long = 0
        override fun saveOutput(workspace: String, text: String): String = ""
        override fun scriptManifest(skillPath: String): List<ScriptEntry> = emptyList()
    }

    private val npm = McpPackageSpec("npm", "@scope/server-filesystem", "1.2.3", "https://registry.npmjs.org/package/server-filesystem")
    private val pypi = McpPackageSpec("pypi", "mcp-server-fetch", "0.9.0", "https://pypi.org/project/mcp-server-fetch/")

    @Test fun installRequiresMatchingConsentAndNeverRunsAfterCancellation() = runBlocking {
        val port = FakePort()
        val consent = McpPackageConsent()
        val manager = McpPackageManager(port)

        // \u672a\u786e\u8ba4\u4e14\u672a\u7f13\u5b58:\u8981\u6c42\u786e\u8ba4,\u4e0d\u6267\u884c\u4efb\u4f55\u5b89\u88c5\u3002
        val denied = assertThrowsSuspend(SandboxError::class.java) { manager.prepare("w", npm, confirmed = false) }
        assertEquals("mcp_package_consent", denied.code)
        assertTrue("no install must run before consent", port.runs.none { it.firstOrNull() == "npm" })

        // \u7248\u672c\u4e0d\u540c:\u540c\u4e00\u5305\u540d\u540c\u610f\u4e5f\u4e0d\u7b97\u3002
        consent.accept(npm.copy(version = "9.9.9"))
        assertThrowsSuspend(SandboxError::class.java) { manager.prepare("w", npm, confirmed = consent.accepted(npm)) }

        // \u6765\u6e90\u4e0d\u540c:\u4e0d\u7b97\u3002
        consent.clear()
        consent.accept(npm.copy(source = "https://elsewhere.example"))
        assertThrowsSuspend(SandboxError::class.java) { manager.prepare("w", npm, confirmed = consent.accepted(npm)) }

        // \u7cbe\u786e\u540c\u610f\u540e,\u5b89\u88c5\u8fdb\u884c;\u53d6\u6d88\u65f6\u4e0d\u5f97\u7559\u4e0b\u6210\u529f\u6807\u8bb0\u3001\u4e0d\u5f97\u6267\u884c\u670d\u52a1\u3002
        consent.clear()
        consent.accept(npm)
        port.block = CompletableDeferred()
        val job = launch { manager.prepare("w", npm, confirmed = true) }
        job.cancelAndJoin()
        assertTrue("cancelled install must leave no success marker", port.markers.isEmpty())
        assertTrue(port.runs.none { it.firstOrNull() == "touch" } || port.markers.isEmpty())
    }

    @Test fun installIsSharedCachedAndFailureIsRetryable() = runBlocking {
        val port = FakePort()
        val consent = McpPackageConsent()
        consent.accept(npm)
        val manager = McpPackageManager(port)

        // \u9996\u6b21\u5b89\u88c5:\u8dd1 npm install + touch \u6807\u8bb0,\u8fd4\u56de .bin \u76ee\u5f55\u524d\u7f00\u3002
        val prefix = manager.prepare("w1", npm, confirmed = true)
        assertEquals(listOf("/opt/orbit/mcp-cache/npm-_scope_server-filesystem-1.2.3/node_modules/.bin"), prefix)
        assertEquals(1, port.runs.count { it.firstOrNull() == "npm" })

        // \u5df2\u7f13\u5b58:\u4e0d\u518d\u5b89\u88c5(\u540c\u4e00\u5de5\u4f5c\u533a)\u3002
        manager.prepare("w1", npm, confirmed = false)
        assertEquals(1, port.runs.count { it.firstOrNull() == "npm" })

        // \u5171\u4eab\u7f13\u5b58:\u53e6\u4e00\u5de5\u4f5c\u533a\u590d\u7528\u540c\u4e00\u4efd,\u4e0d\u91cd\u88c5\u3002
        manager.prepare("w2", npm, confirmed = false)
        assertEquals(1, port.runs.count { it.firstOrNull() == "npm" })

        // \u5931\u8d25\u4e0d\u7559\u6807\u8bb0,\u53ef\u91cd\u8bd5\u3002
        val p2 = FakePort()
        p2.installExit = 1
        p2.installOutput = "EACCES"
        val m2 = McpPackageManager(p2)
        val c2 = McpPackageConsent().apply { accept(pypi) }
        val failed = assertThrowsSuspend(SandboxError::class.java) { m2.prepare("w", pypi, confirmed = true) }
        assertEquals("mcp_package_install_failed", failed.code)
        assertTrue(p2.markers.isEmpty())
        p2.installExit = 0
        m2.prepare("w", pypi, confirmed = true)
        assertEquals(2, p2.runs.count { it.firstOrNull() == "python3" })
    }

    @Test fun networkOffAndUnsupportedPackageFailWithGuidance() = runBlocking {
        val port = FakePort().apply { network = false }
        val consent = McpPackageConsent().apply { accept(npm) }
        val manager = McpPackageManager(port)
        val e = assertThrowsSuspend(SandboxError::class.java) { manager.prepare("w", npm, confirmed = true) }
        assertEquals("mcp_package_network", e.code)

        val ruby = McpPackageSpec("ruby", "some-gem", "1.0.0", "https://rubygems.org/gems/some-gem")
        val m2 = McpPackageManager(FakePort())
        val u = assertThrowsSuspend(SandboxError::class.java) { m2.prepare("w", ruby, confirmed = true) }
        assertEquals("mcp_package_unsupported", u.code)
    }

    @Test fun consentPersistsAcrossInstances() {
        val file = File(tmp.root, "consent.json")
        val a = McpPackageConsent(file)
        assertFalse(a.accepted(npm))
        a.accept(npm)
        // \u65b0\u5b9e\u4f8b\u4ece\u78c1\u76d8\u8bfb\u56de\u5df2\u786e\u8ba4\u9879;\u6362\u7248\u672c/\u6765\u6e90\u4e0d\u7b97\u540c\u4e00\u9879\u3002
        val b = McpPackageConsent(file)
        assertTrue(b.accepted(npm))
        assertFalse(b.accepted(npm.copy(version = "9.9.9")))
        b.accept(pypi)
        assertTrue(McpPackageConsent(file).accepted(pypi))
    }

    @Test fun nodeAndPythonPackagesResolvePinnedArgvWithoutSecrets() = runBlocking {
        val port = FakePort()
        val consent = McpPackageConsent().apply { accept(npm); accept(pypi) }
        val manager = McpPackageManager(port)

        val npmPrefix = manager.prepare("w", npm, confirmed = true)
        assertEquals(listOf("/opt/orbit/mcp-cache/npm-_scope_server-filesystem-1.2.3/node_modules/.bin"), npmPrefix)
        val npmInstall = port.runs.first { it.firstOrNull() == "npm" }
        assertEquals("npm", npmInstall[0])
        assertTrue("@scope/server-filesystem@1.2.3" in npmInstall)
        for (f in listOf("--ignore-scripts", "--no-audit", "--no-fund", "--no-save")) assertTrue(f, f in npmInstall)

        val pypiPrefix = manager.prepare("w", pypi, confirmed = true)
        assertEquals(listOf("/opt/orbit/mcp-cache/pypi-mcp-server-fetch-0.9.0/bin"), pypiPrefix)
        val pypiInstall = port.runs.first { it.firstOrNull() == "python3" }
        assertTrue("mcp-server-fetch==0.9.0" in pypiInstall)
        assertTrue("--only-binary=:all:" in pypiInstall)

        // \u79d8\u5bc6\u7edd\u4e0d\u51fa\u73b0\u5728 argv \u524d\u7f00\u6216\u5b89\u88c5\u547d\u4ee4\u91cc\u3002
        for (argv in port.runs) assertFalse("secret must not reach argv", argv.any { it.contains("SECRET") })
        assertFalse(npmPrefix.any { it.contains("SECRET") })
    }

    /** \u53ea\u56de\u7b54 initialize \u548c tools/list \u7684 stdio server,\u4f9b store \u6d4b\u8bd5\u9a8c\u8bc1\u542f\u52a8\u4e0e argv \u7ec4\u5408\u3002 */
    private fun stdioProcess(): McpStdioProcess {
        val toServer = PipedOutputStream()
        val fromClient = PipedInputStream(toServer)
        val fromServer = PipedOutputStream()
        val toClient = PipedInputStream(fromServer)
        val json = Json { ignoreUnknownKeys = true }
        thread(isDaemon = true, name = "fake-pkg-stdio") {
            runCatching {
                val reader = fromClient.bufferedReader(Charsets.UTF_8)
                while (true) {
                    val line = reader.readLine() ?: break
                    val message = json.parseToJsonElement(line).let { it as? kotlinx.serialization.json.JsonObject } ?: continue
                    val id = (message["id"] as? JsonPrimitive)?.contentOrNull ?: continue
                    val method = (message["method"] as? JsonPrimitive)?.contentOrNull ?: continue
                    val result = when (method) {
                        "initialize" -> buildJsonObject { put("protocolVersion", "2025-03-26"); put("serverInfo", buildJsonObject { put("name", "fs") }) }
                        "tools/list" -> buildJsonObject { put("tools", JsonArray(emptyList())) }
                        else -> continue
                    }
                    val response = buildJsonObject { put("jsonrpc", "2.0"); put("id", id.toLong()); put("result", result) }
                    synchronized(fromServer) { fromServer.write((response.toString() + "\n").toByteArray()); fromServer.flush() }
                }
            }
        }
        return object : McpStdioProcess {
            override val stdin = toServer
            override val stdout = toClient
            override val stderr = ByteArrayInputStream(ByteArray(0))
            override fun close() {
                runCatching { toServer.close() }; runCatching { fromServer.close() }
                runCatching { fromClient.close() }; runCatching { toClient.close() }
            }
        }
    }

    /** \u9884\u8bbe\u542b\u5305\u7684 stdio \u670d\u52a1:\u672a\u786e\u8ba4\u4e0d\u5b89\u88c5\u4e0d\u542f\u52a8;\u786e\u8ba4\u540e\u5b89\u88c5\u5e76\u62fc\u6210 argv \u524d\u7f00/\u53ef\u6267\u884c\u540d\u3002 */
    @Test fun storeRequiresConsentAndComposesPackageArgv() = runBlocking {
        val preset = McpPreset(
            id = "fs", name = "Filesystem", summary = McpCopy(mapOf("en" to "Filesystem")),
            category = "dev", transport = "stdio", auth = "none",
            command = listOf("mcp-server-filesystem"),
            packageSpec = McpPackageSpec("npm", "server-filesystem", "1.0.0", "https://registry.npmjs.org/package/server-filesystem"),
            officialSource = "https://registry.npmjs.org/package/server-filesystem",
        )
        val catalog = McpCatalog(McpCatalog.CurrentFormatVersion, listOf(preset))
        val port = FakePort()
        var launchedArgv: List<String>? = null
        val launcher = McpStdioLauncher { _, argv, _ -> launchedArgv = argv; stdioProcess() }
        val s = McpServerStore(tmp.root, ReverseCipher(), OkHttpClient(), stdio = launcher, catalog = catalog, packageProvisioner = McpPackageManager(port))
        val config = s.presetConfig("fs", emptyMap()).getOrThrow()
        s.add(config).getOrThrow()

        // \u672a\u786e\u8ba4:\u8fde\u63a5\u5931\u8d25,\u4e0d\u5b89\u88c5\u3001\u4e0d\u542f\u52a8\u3002
        assertTrue(s.test(config).isFailure)
        assertNull(launchedArgv)
        assertTrue(port.runs.none { it.firstOrNull() == "npm" })

        // \u786e\u8ba4\u540e:\u5b89\u88c5\u5e76\u542f\u52a8,argv \u62fc\u6210\u300c\u7f13\u5b58 .bin \u76ee\u5f55 / \u53ef\u6267\u884c\u540d\u300d\u3002
        s.acceptPackage(preset.packageSpec!!)
        assertTrue(s.test(config).isSuccess)
        assertEquals(listOf("/opt/orbit/mcp-cache/npm-server-filesystem-1.0.0/node_modules/.bin/mcp-server-filesystem"), launchedArgv)
    }
}
