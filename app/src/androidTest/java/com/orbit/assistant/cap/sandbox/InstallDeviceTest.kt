package com.orbit.assistant.cap.sandbox

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.orbit.assistant.core.cap.sandbox.CommandResult
import com.orbit.assistant.core.cap.sandbox.SANDBOX_PACKAGES
import com.orbit.assistant.core.cap.sandbox.SandboxStatus
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Test
import org.junit.runner.RunWith

/** \u771f\u5b89\u88c5(\u89e3\u81ea\u5e26\u7684\u8fd0\u884c\u73af\u5883,\u4e0d\u8054\u7f51);\u88c5\u597d\u540e\u5728\u6c99\u7bb1\u91cc\u8dd1 Python\u3001Node \u4e0e `orbit`\u3002 */
@RunWith(AndroidJUnit4::class)
class InstallDeviceTest {
    private val sb = AndroidSandbox(context, SandboxState.get(context))

    private fun sh(command: String): CommandResult =
        runBlocking { sb.run("install-test", listOf("/bin/sh", "-lc", command), null, 60_000) {} }

    @Test
    fun fullInstallThenPythonAndNode() {
        assertEquals(SandboxStatus.Ready(network = false), SandboxState.get(context).status.value)
        sh("python3 -c 'print(1+1)'").let { assertEquals(it.output, 0, it.exitCode); assertEquals("2", it.output.trim()) }
        sh("node -e 'console.log(2+2)'").let { assertEquals(it.output, 0, it.exitCode); assertEquals("4", it.output.trim()) }
        sh("orbit info").let { r ->
            assertEquals(r.output, 0, r.exitCode)
            Json.parseToJsonElement(r.output.trim()).jsonObject // \u662f JSON \u5bf9\u8c61
        }
    }

    /** \u88c5\u7684\u662f\u81ea\u5e26\u7684 Alpine;\u5305\u90fd\u5728 apk \u7684\u6570\u636e\u5e93\u91cc,\u6570\u636e\u5e93\u4e0e\u6587\u4ef6\u4e00\u81f4(apk-tools 3 \u5728 PRoot \u4e0b\u5199\u4e0d\u8fdb\u6570\u636e\u5e93,\u6240\u4ee5\u7528 3.22 \u7684 apk-tools 2)\u3002 */
    @Test
    fun pinnedReleaseAndPackagesRecorded() {
        sh("cat /etc/alpine-release").let { assertEquals(it.output, BundledRuntime.VERSION.substringBefore('-'), it.output.trim()) }
        sh("apk --version").let { assertEquals(it.output, 0, it.exitCode); assertTrue(it.output, it.output.startsWith("apk-tools 2.")) }
        sh("apk info -e ${SANDBOX_PACKAGES.joinToString(" ")} 2>/dev/null").let { r ->
            assertEquals(r.output, 0, r.exitCode)
            assertEquals(r.output, SANDBOX_PACKAGES.toSet(), r.output.lines().filter(String::isNotBlank).toSet())
        }
        // \u8054\u7f51\u5173\u7740\u65f6 apk \u4f1a\u5728\u6807\u51c6\u9519\u8bef\u62b1\u6028\u8bfb\u4e0d\u5230\u8f6f\u4ef6\u6e90\u7f13\u5b58,\u53ea\u770b\u6807\u51c6\u8f93\u51fa
        // \u89e3\u5305\u5668\u4e0d\u5e26\u6269\u5c55\u5c5e\u6027(\u8bbe\u8ba1\u5982\u6b64),\u6240\u4ee5\u53ea\u5dee\u6269\u5c55\u5c5e\u6027\u7684\u6761\u76ee(\u4ee3\u7801 x)\u4e0d\u7b97;\u5185\u5bb9\u3001\u6743\u9650\u3001\u5c5e\u4e3b\u6709\u5dee\u4ecd\u7136\u7b97
        sh("apk audit --system 2>/dev/null").let { r ->
            assertEquals(r.output, 0, r.exitCode)
            val drift = r.output.lines().map(String::trim).filter { it.isNotEmpty() && !it.startsWith("x ") }
            assertEquals(r.output, emptyList<String>(), drift)
        }
    }

    @Test
    fun networkOffAfterInstall() {
        val r = sh("python3 -c 'import socket; socket.create_connection((\"1.1.1.1\", 443), timeout=5)'")
        assertNotEquals(r.output, 0, r.exitCode)
        assertTrue(r.output, r.output.contains("PermissionError") || r.output.contains("Permission denied"))
        assertEquals(false, r.network)
    }

    companion object {
        private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

        @BeforeClass
        @JvmStatic
        fun install() {
            val state = SandboxState.get(context)
            state.networkAllowed = false
            val installer = RootfsInstaller.create(context)
            runBlocking {
                installer.reset()
                installer.install { _, _ -> }
            }
            assertEquals(InstallStep.Done, state.completedStep())
        }
    }
}
