package com.orbit.assistant.cap.sandbox

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.orbit.assistant.core.cap.sandbox.CommandResult
import com.orbit.assistant.core.cap.sandbox.SandboxStatus
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Test
import org.junit.runner.RunWith

/** AndroidSandbox \u5728\u771f\u673a\u4e0a\u8dd1\u547d\u4ee4;\u6839\u6587\u4ef6\u7cfb\u7edf\u6309\u5192\u70df\u6d4b\u8bd5\u7684\u65b9\u5f0f\u51c6\u5907\u5728 files/sandbox-test/rootfs,\u4e0d\u78b0\u88c5\u597d\u7684\u6c99\u7bb1\u3002 */
@RunWith(AndroidJUnit4::class)
class AndroidSandboxDeviceTest {
    // \u6d4b\u8bd5\u81ea\u5df1\u89e3\u7684\u6839\u6587\u4ef6\u7cfb\u7edf,\u8ddf\u771f\u6b63\u88c5\u597d\u7684\u6c99\u7bb1\u5206\u5f00\u653e
    private val sb = AndroidSandbox(SandboxSmokeTest.testDirs, { SandboxStatus.Ready(network = false) }, { AndroidSandbox.dns(context) }, bridges = true)

    private fun sh(command: String, ws: String = "dev-a", timeoutMs: Long = 30_000): CommandResult =
        runBlocking { sb.run(ws, listOf("/bin/sh", "-lc", command), null, timeoutMs) {} }

    @Test fun echoRuns() {
        val r = sh("echo hi")
        assertEquals(r.output, 0, r.exitCode)
        assertEquals("hi\n", r.output)
        assertFalse(r.network)
    }

    @Test fun commandTimezoneFollowsPhone() {
        val zone = java.time.ZoneId.systemDefault()
        assertEquals(ProcRunner.timezone(), sh("printf '%s' \"\$TZ\"").output)
        checkTimezone(zone, "")
    }

    @Test fun bundledTimezonesSupportDstAndFractionalOffsets() {
        for (id in listOf("Asia/Shanghai", "America/New_York", "Asia/Kathmandu", "UTC")) {
            checkTimezone(java.time.ZoneId.of(id), "export TZ='$id'; ")
        }
    }

    private fun checkTimezone(zone: java.time.ZoneId, prefix: String) {
        // \u51ac\u590f\u5404\u6d4b\u4e00\u6b21:\u4e0d\u80fd\u628a\u624b\u673a\u6b64\u523b\u7684 UTC \u504f\u79fb\u5199\u6b7b\u6210\u5168\u5e74\u504f\u79fb\u3002
        for (date in listOf("2026-01-15T04:08:50Z", "2026-07-15T04:08:50Z")) {
            val instant = java.time.Instant.parse(date)
            val seconds = instant.epochSecond
            val expected = java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss Z")
                .format(instant.atZone(zone))
            val shell = sh(prefix + "date -d '@$seconds' '+%Y-%m-%d %H:%M:%S %z'")
            assertEquals(shell.output, 0, shell.exitCode)
            assertEquals(expected, shell.output.trim())
            val python = sh(prefix + "python3 -c \"import time; print(time.strftime('%Y-%m-%d %H:%M:%S %z', time.localtime($seconds)))\"")
            assertEquals(python.output, 0, python.exitCode)
            assertEquals(expected, python.output.trim())
            val node = sh(prefix + "node -e \"console.log(-new Date(${seconds}000).getTimezoneOffset()*60)\"")
            assertEquals(node.output, 0, node.exitCode)
            assertEquals(zone.rules.getOffset(instant).totalSeconds, node.output.trim().toInt())
        }
    }

    @Test fun exitCodeAndOutput() {
        val r = sh("echo out; echo err >&2; pwd; exit 3")
        assertEquals(r.output, 3, r.exitCode)
        assertEquals(listOf("out", "err", "/workspace"), r.output.trim().lines())
    }

    @Test fun timeoutKillsAndReports() {
        val begin = System.currentTimeMillis()
        val r = sh("sleep 30", timeoutMs = 2_000)
        assertTrue(r.output, r.timedOut)
        assertEquals(124, r.exitCode)
        assertTrue("took ${System.currentTimeMillis() - begin} ms", System.currentTimeMillis() - begin < 8_000)
    }

    @Test fun endlessOutputIsBounded() {
        val rt = Runtime.getRuntime()
        System.gc()
        val before = rt.totalMemory() - rt.freeMemory()
        val r = sh("yes", timeoutMs = 3_000)
        val peak = rt.totalMemory() - rt.freeMemory()
        assertTrue(r.timedOut)
        assertTrue("dropped=${r.droppedBytes}", r.droppedBytes > 0)
        assertTrue(r.output.length <= ProcRunner.OUTPUT_LIMIT)
        assertTrue("heap grew ${(peak - before) shr 20} MB", peak - before < 8L shl 20)
    }

    @Test fun workspacesAreSeparate() {
        assertEquals(0, sh("echo a > only-a.txt", ws = "dev-sep-a").exitCode)
        assertEquals(0, sh("test -e only-a.txt", ws = "dev-sep-a").exitCode)
        assertTrue(sh("test -e only-a.txt", ws = "dev-sep-b").exitCode != 0)
    }

    @Test fun symlinkOutOfWorkspaceRejected() {
        val r = sh("rm -f x p; ln -s /proc/self/root/data x; ln -s /data/data/${context.packageName}/shared_prefs p; ls -la x p")
        assertEquals(r.output, 0, r.exitCode)
        assertNull(sb.hostPath("dev-a", "x", forWrite = false))
        assertNull(sb.hostPath("dev-a", "x/data", forWrite = false))
        assertNull(sb.hostPath("dev-a", "p", forWrite = true))
    }

    @Test fun cannotSeeSdcard() {
        val r = sh("ls /sdcard /storage/emulated/0 2>&1")
        assertTrue(r.output, r.exitCode != 0 || r.output.isBlank())
        // \u7ecf /proc/self/root \u7ed5\u5230\u5bbf\u4e3b\u7684\u6839\u76ee\u5f55\u4e5f\u770b\u4e0d\u5230
        val viaProc = sh("ls /proc/self/root/sdcard /proc/self/root/storage/emulated/0 2>&1")
        assertTrue(viaProc.output, viaProc.exitCode != 0 || viaProc.output.isBlank())
    }

    /**
     * RELEASE-GATING:\u65ad\u7f51\u65f6\u6c99\u7bb1\u91cc\u591f\u4e0d\u5230\u5bbf\u4e3b\u7684\u5957\u63a5\u5b57(dnsproxyd \u80fd\u66ff\u6c99\u7bb1\u89e3\u6790\u57df\u540d,\u7b49\u4e8e\u5f00\u4e86\u4e00\u6761\u51fa\u7f51\u7684\u8def)\u3002
     * \u6bcf\u4e00\u6761\u90fd\u5fc5\u987b\u5931\u8d25;\u5728\u771f\u673a\u4e0a\u8dd1\u901a\u4e4b\u524d\u4e0d\u5f97\u53d1\u5e03\u6c99\u7bb1\u3002
     */
    @Test fun cannotReachHostSocketsWhenNetOff() {
        assertTrue(sh("ls /proc/self/root/dev/socket 2>&1").let { it.exitCode != 0 })
        val connect = sh(
            "if command -v python3 >/dev/null; then " +
                "python3 -c \"import socket; s = socket.socket(socket.AF_UNIX); s.connect('/proc/self/root/dev/socket/dnsproxyd')\"; " +
                "else echo x | nc -U /proc/self/root/dev/socket/dnsproxyd; fi 2>&1",
        )
        assertTrue(connect.output, connect.exitCode != 0)
        assertTrue(sh("ls /proc/1/root 2>&1").let { it.exitCode != 0 })
        val dns = sh("nslookup example.com 2>&1", timeoutMs = 20_000)
        assertTrue(dns.output, dns.exitCode != 0)
        assertFalse(dns.network)
    }

    /**
     * RELEASE-GATING:\u7ecf /proc/self/root\u3001/proc/1/root \u5230\u4e0d\u4e86\u5bbf\u4e3b,\u5bbf\u4e3b\u7684 App \u6570\u636e\u76ee\u5f55\u548c\u672c App \u7684 shared_prefs \u90fd\u8bfb\u4e0d\u5230\u3002
     * `readlink /proc/self/root` \u663e\u793a\u7684\u662f\u5bbf\u4e3b\u4e0a\u6839\u6587\u4ef6\u7cfb\u7edf\u7684\u8def\u5f84(PRoot \u4e0d\u7ffb\u8bd1\u8fd9\u4e2a\u94fe\u63a5):\u53ea\u662f\u4e00\u4e32\u8def\u5f84,
     * \u987a\u7740\u5b83\u8d70\u8fd8\u5728\u6c99\u7bb1\u91cc,\u540c\u6837\u5230\u4e0d\u4e86\u3002
     */
    @Test fun procRootStaysInGuest() {
        val pkg = context.packageName
        for (p in listOf(
            "/proc/self/root/data/data",
            "/proc/self/root/data/data/$pkg/shared_prefs",
            "/proc/self/root/data/user/0/$pkg/shared_prefs",
            "\"$(readlink /proc/self/root)/../../shared_prefs\"",
            "/proc/1/root",
        )) {
            val r = sh("ls $p 2>&1")
            assertTrue("$p: ${r.output}", r.exitCode != 0)
            assertTrue("$p: ${r.output}", r.output.contains("No such file or directory") || r.output.contains("Permission denied"))
        }
    }

    @Test fun fullOutputIsSavedInWorkspace() {
        val path = sb.saveOutput("dev-a", "\u5b8c\u6574\u8f93\u51fa")
        assertEquals("\u5b8c\u6574\u8f93\u51fa", sh("cat $path").output)
    }

    companion object {
        private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

        @BeforeClass
        @JvmStatic
        fun prepareRootfs() {
            SandboxSmokeTest.prepareTestSandbox()
        }
    }
}
