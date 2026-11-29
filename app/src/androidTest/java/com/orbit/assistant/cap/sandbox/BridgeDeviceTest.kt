package com.orbit.assistant.cap.sandbox

import android.net.LocalSocket
import android.net.LocalSocketAddress
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.orbit.assistant.chat.SharedFile
import com.orbit.assistant.core.cap.sandbox.CommandResult
import com.orbit.assistant.core.cap.sandbox.SandboxStatus
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.util.Collections
import java.util.UUID

/**
 * \u6865\u7684\u771f\u673a\u7528\u4f8b:\u6c99\u7bb1\u91cc\u7684 `orbit` \u547d\u4ee4\u7ecf\u62bd\u8c61\u5957\u63a5\u5b57\u56de\u8c03 Orbit\u3002\u7528\u88c5\u597d\u7684\u6c99\u7bb1(python3 \u4e0e orbit \u5ba2\u6237\u7aef\u90fd\u662f\u5b89\u88c5\u65f6\u653e\u7684);
 * \u6ca1\u88c5\u597d\u5c31\u8df3\u8fc7\u3002
 */
@RunWith(AndroidJUnit4::class)
class BridgeDeviceTest {
    private val shared = Collections.synchronizedList(mutableListOf<SharedFile>())
    private val sb = AndroidSandbox(context, SandboxState.get(context)) { shared += it }
    private val progress = Collections.synchronizedList(mutableListOf<String>())

    private fun sh(command: String): CommandResult =
        runBlocking { sb.run("bridge-ws", listOf("/bin/sh", "-lc", command), null, 30_000) { progress += it } }

    // \u7528\u88c5\u597d\u7684\u6c99\u7bb1(\u88c5\u7684\u65f6\u5019\u88c5\u4e86 python3 \u548c orbit \u5ba2\u6237\u7aef);\u6ca1\u88c5\u597d\u5c31\u8df3\u8fc7,\u6d4b\u8bd5\u4e0d\u81ea\u5df1\u89e3\u6839\u6587\u4ef6\u7cfb\u7edf
    @Before fun needsInstalledSandbox() {
        assumeTrue("sandbox not installed", SandboxState.get(context).status.value is SandboxStatus.Ready)
        assumeTrue("python3 not installed in the rootfs",
            Files.exists(File(SandboxDirs(context).rootfs, "usr/bin/python3").toPath(), LinkOption.NOFOLLOW_LINKS))
    }

    // \u5bfc\u51fa\u5230\u300c\u4e0b\u8f7d/Orbit\u300d\u7684\u6d4b\u8bd5\u6587\u4ef6\u5220\u6389,\u4e0d\u7559\u5728\u7528\u6237\u7684\u4e0b\u8f7d\u76ee\u5f55\u91cc
    @After fun deleteExported() {
        for (f in shared) runCatching { context.contentResolver.delete(Uri.parse(f.uri), null, null) }
        SandboxDirs(context).workspace(WorkspaceKey.Conversation("bridge-ws")).deleteRecursively()
    }

    @Test fun progressReachesCallback() {
        val r = sh("orbit progress \u7b2c1\u6b65")
        assertEquals(r.output, 0, r.exitCode)
        assertEquals(listOf("\u7b2c1\u6b65"), progress.toList())
    }

    @Test fun shareCallsExporter() {
        // \u540d\u5b57\u5e26\u968f\u673a\u4e32,\u4e0b\u8f7d\u76ee\u5f55\u91cc\u4e0d\u4f1a\u649e\u540d;\u5de5\u4f5c\u533a\u5916\u7684\u6587\u4ef6\u5148\u88ab\u8def\u5f84\u89c4\u5219\u62d2\u6389
        val name = "orbit-bridge-test-${UUID.randomUUID().toString().take(8)}.txt"
        val r = sh("echo hi > $name; orbit share $name; echo rc=$?; orbit share /etc/passwd; echo rc=$?")
        assertTrue(r.output, r.output.contains("\"savedAs\":\"Download/Orbit/$name\""))
        assertTrue(r.output, r.output.contains("rc=0"))
        assertTrue(r.output, r.output.contains("path_outside_workspace"))
        assertEquals(r.output, 1, Regex("rc=1").findAll(r.output).count())
        assertEquals(listOf("Download/Orbit/$name"), shared.map { it.savedAs })
    }

    @Test fun bridgeWorksWithNetOff() {
        val r = sh("orbit info")
        assertEquals(r.output, 0, r.exitCode)
        assertTrue(r.output, r.output.contains("\"network\":false"))
        assertTrue(r.output, r.output.contains("\"workspace\":\"/workspace\""))
    }

    @Test fun sessionClosedAfterCommand() {
        val name = sh("echo \$ORBIT_BRIDGE").output.trim()
        assertTrue(name, name.startsWith("orbit-bridge-"))
        val refused = try {
            LocalSocket().use { it.connect(LocalSocketAddress(name)) }
            false
        } catch (e: IOException) {
            true
        }
        assertTrue("old bridge name still accepts connections", refused)
    }

    @Test fun wrongTokenIsRejected() {
        val r = sh("ORBIT_TOKEN=forged orbit info")
        assertEquals(r.output, 1, r.exitCode)
        assertTrue(r.output, r.output.contains("bad_token"))
    }

    companion object {
        private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    }
}
