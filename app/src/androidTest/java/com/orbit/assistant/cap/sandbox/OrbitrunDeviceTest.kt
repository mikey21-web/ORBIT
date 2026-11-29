package com.orbit.assistant.cap.sandbox

import android.system.Os
import android.system.OsConstants
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Assume.assumeTrue
import org.junit.BeforeClass
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/**
 * \u542f\u52a8\u5668 orbitrun \u7684\u771f\u673a\u7528\u4f8b:\u9000\u51fa\u7801\u3001\u8d85\u65f6\u3001\u65ad\u7f51\u3001\u6e05\u573a(\u8131\u79bb\u7236\u8fdb\u7a0b\u7684\u540e\u4ee3\u3001Orbit \u88ab\u6740)\u3002
 * \u6839\u6587\u4ef6\u7cfb\u7edf\u4e0e SandboxSmokeTest \u5171\u7528\u3002
 */
@RunWith(AndroidJUnit4::class)
class OrbitrunDeviceTest {

    @Test
    fun exitCodePassesThrough() {
        val r = run(launcher("--timeout", "30") + proot("/bin/sh", "-c", "exit 7"))
        assertEquals(r.output, 7, r.exitCode)
    }

    @Test
    fun timeoutReturns124() {
        val r = run(launcher("--timeout", "2") + proot("/bin/sleep", "30"))
        assertEquals(r.output, 124, r.exitCode)
        assertTrue("took ${r.elapsedMs} ms", r.elapsedMs < 5_000)
    }

    @Test
    fun detachedChildrenAreKilled() {
        val marker = "1001"
        val script = "setsid sleep $marker & (sleep $marker &) ; sleep $marker"
        val r = run(launcher("--timeout", "2") + proot("/bin/sh", "-c", script))
        assertEquals(r.output, 124, r.exitCode)
        assertEquals("leftover sleep processes", emptyList<Int>(), awaitGone(marker, 1_000))
    }

    @Test
    fun parentDeathKillsWholeTree() {
        val marker = "1002"
        val inner = (launcher("--timeout", "600") + proot("/bin/sleep", marker)).joinToString(" ") { shQuote(it) }
        // \u300c\u5047\u7236\u8fdb\u7a0b\u300d:\u5148\u62a5\u81ea\u5df1\u7684 PID,\u518d\u5728\u540e\u53f0\u8d77\u542f\u52a8\u5668\u5e76\u7b49\u5b83
        val p = start(listOf("/system/bin/sh", "-c", "echo \$\$; $inner & wait"))
        try {
            val fakeParent = p.inputStream.bufferedReader().readLine().trim().toInt()
            val deadline = System.currentTimeMillis() + 15_000
            while (findProcesses(marker).isEmpty()) {
                if (System.currentTimeMillis() > deadline) fail("sandboxed sleep never started")
                Thread.sleep(100)
            }
            Os.kill(fakeParent, OsConstants.SIGKILL)
            assertEquals("leftover sleep processes", emptyList<Int>(), awaitGone(marker, 3_000))
        } finally {
            p.destroyForcibly()
        }
    }

    @Test
    fun kill9OrbitrunLeavesNoSleep() {
        val marker = "1003"
        val script = "setsid sleep $marker & sleep $marker"
        val p = start(launcher("--timeout", "600") + proot("/bin/sh", "-c", script))
        try {
            val deadline = System.currentTimeMillis() + 15_000
            while (findProcesses(marker).size < 2) {
                if (System.currentTimeMillis() > deadline) fail("sandboxed sleeps never started")
                Thread.sleep(100)
            }
            val launcherPid = File("/proc").listFiles().orEmpty().mapNotNull { it.name.toIntOrNull() }.single {
                val args = cmdline(it)
                args.firstOrNull()?.endsWith("liborbitrun.so") == true && script in args
            }
            // \u542f\u52a8\u5668\u6765\u4e0d\u53ca\u6e05\u573a:\u9760 PRoot \u7684 PDEATHSIG \u4e0e PTRACE_O_EXITKILL \u5e26\u8d70\u5168\u90e8\u6c99\u7bb1\u8fdb\u7a0b
            Os.kill(launcherPid, OsConstants.SIGKILL)
            assertEquals("leftover sleep processes", emptyList<Int>(), awaitGone(marker, 3_000))
        } finally {
            p.destroyForcibly()
        }
    }

    @Test
    fun netOffBlocksTcp() {
        val r = run(launcher("--timeout", "20", "--net", "off") + proot("/bin/busybox", "nc", "-w", "2", "1.1.1.1", "80"))
        assertNotEquals(r.output, 0, r.exitCode)
        assertTrue(r.output, r.output.contains("Permission denied"))
    }

    @Test
    fun netOffAllowsUnixSocket() {
        // busybox \u7684 nc \u4e0d\u652f\u6301 AF_UNIX;\u6539\u7528 syslogd(\u5728 /dev/log \u4e0a bind)\u4e0e logger(connect)\u4e92\u901a\u3002
        // /dev/log \u7ed1\u5230\u7f13\u5b58\u76ee\u5f55\u91cc\u7684\u4e00\u4e2a\u6587\u4ef6,syslogd \u4f1a\u628a\u5b83\u6362\u6210\u5957\u63a5\u5b57\u3002
        val devLog = File(SandboxSmokeTest.prootTmp.parentFile, "orbitrun-test-devlog").apply { delete(); writeText("") }
        val script = "syslogd -n -O /tmp/orbitrun-unix.log & sleep 1; logger -t orbitprobe hello-unix; sleep 1; " +
            "kill \$!; cat /tmp/orbitrun-unix.log; rm -f /tmp/orbitrun-unix.log"
        val r = run(
            launcher("--timeout", "20", "--net", "off") +
                proot("/bin/sh", "-c", script, extraBinds = listOf("${devLog.absolutePath}:/dev/log")),
        )
        assertTrue(r.output, r.output.contains("hello-unix"))
    }

    @Test
    fun netOnAllowsTcp() {
        // \u6709\u7684\u7f51\u7edc\u8ba9 TCP \u8fde\u4e0a\u5374\u4e0d\u56de\u5e94\u7b54:\u5148\u5728\u6c99\u7bb1\u5916\u6311\u4e00\u4e2a\u771f\u80fd\u62ff\u5230 HTTP \u56de\u590d\u7684\u5730\u5740,\u518d\u8ba9\u6c99\u7bb1\u91cc\u8fde\u540c\u4e00\u4e2a
        val host = HTTP_PROBES.firstOrNull(::hostAnswersHttp)
        assumeTrue("no probe host answers HTTP on this network", host != null)
        // busybox nc \u8bfb\u5230\u6807\u51c6\u8f93\u5165\u7ed3\u675f\u5c31\u9000\u51fa,\u4e0d\u7b49\u56de\u5e94:\u53d1\u5b8c\u8bf7\u6c42\u540e\u8ba9\u8f93\u5165\u518d\u5f00 3 \u79d2,\u6162\u4e00\u70b9\u7684\u670d\u52a1\u5668\u4e5f\u6765\u5f97\u53ca\u56de
        val script = "(printf 'HEAD / HTTP/1.0\\r\\n\\r\\n'; sleep 3) | nc -w 3 $host 80"
        val r = run(launcher("--timeout", "20", "--net", "on") + proot("/bin/sh", "-c", script))
        assertTrue(r.output, r.output.contains("HTTP/"))
    }

    @Test
    fun oomScoreRaised() {
        val r = run(launcher("--timeout", "20") + proot("/bin/cat", "/proc/self/oom_score_adj"))
        assertEquals(r.output, 0, r.exitCode)
        assertEquals("1000", r.output.trim())
    }

    @Test
    fun selfTestReportsSeccomp() {
        val r = run(listOf(SandboxSmokeTest.lib("liborbitrun.so"), "--self-test"))
        assertEquals(r.output, 0, r.exitCode)
        assertEquals(listOf("orbitrun ok", "seccomp ok", "pty ok"), r.output.trim().lines())
    }

    @Test
    fun prootWithoutLoaderIsRefused() {
        val r = run(launcher("--timeout", "20") + proot("/bin/true"), withLoader = false)
        assertEquals(r.output, 125, r.exitCode)
        assertTrue(r.output, r.output.trim().lines().last().startsWith("orbitrun: PROOT_LOADER missing"))
    }

    private data class Result(val exitCode: Int, val output: String, val elapsedMs: Long)

    private fun launcher(vararg options: String): List<String> =
        listOf(SandboxSmokeTest.lib("liborbitrun.so")) + options + "--"

    private fun proot(vararg command: String, extraBinds: List<String> = emptyList()): List<String> =
        listOf(
            SandboxSmokeTest.lib("libproot.so"), "--kill-on-exit", "--link2symlink", "-0",
            "-r", SandboxSmokeTest.rootfs.absolutePath,
        ) + ProotDevices.bindArgs() + listOf("-b", "/proc", "-b", "/sys") + extraBinds.flatMap { listOf("-b", it) } + listOf("-w", "/") + command

    private fun start(cmd: List<String>, withLoader: Boolean = true): Process {
        val pb = ProcessBuilder(cmd).redirectErrorStream(true)
        pb.environment().apply {
            clear()
            if (withLoader) put("PROOT_LOADER", SandboxSmokeTest.lib("libproot_loader.so"))
            put("PROOT_TMP_DIR", SandboxSmokeTest.prootTmp.absolutePath)
            put("HOME", "/root")
            put("PATH", "/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin")
            put("LANG", "C.UTF-8")
            put("TMPDIR", "/tmp")
        }
        return pb.start()
    }

    private fun run(cmd: List<String>, withLoader: Boolean = true): Result {
        val begin = System.nanoTime()
        val p = start(cmd, withLoader)
        var out = ""
        val reader = thread { out = p.inputStream.bufferedReader().readText() }
        if (!p.waitFor(60, TimeUnit.SECONDS)) {
            p.destroyForcibly()
            fail("command timed out: $cmd")
        }
        val elapsedMs = (System.nanoTime() - begin) / 1_000_000
        reader.join()
        Log.i(TAG, "exit=${p.exitValue()} ${elapsedMs}ms cmd=$cmd output=$out")
        return Result(p.exitValue(), out, elapsedMs)
    }

    /** \u672c App \u8eab\u4efd\u80fd\u770b\u5230\u7684\u3001\u547d\u4ee4\u884c\u53c2\u6570\u91cc\u6709\u4e00\u9879\u6070\u597d\u7b49\u4e8e marker \u7684\u8fdb\u7a0b\u3002 */
    private fun findProcesses(marker: String): List<Int> =
        File("/proc").listFiles().orEmpty().mapNotNull { dir ->
            dir.name.toIntOrNull()?.takeIf { cmdline(it).contains(marker) }
        }

    private fun cmdline(pid: Int): List<String> =
        runCatching { String(File("/proc/$pid/cmdline").readBytes(), Charsets.UTF_8).split('\u0000') }
            .getOrDefault(emptyList())

    private fun awaitGone(marker: String, withinMs: Long): List<Int> {
        val deadline = System.currentTimeMillis() + withinMs
        while (true) {
            val left = findProcesses(marker)
            if (left.isEmpty() || System.currentTimeMillis() > deadline) return left
            Thread.sleep(100)
        }
    }

    /** \u6c99\u7bb1\u5916\u76f4\u63a5\u53d1\u4e00\u4e2a HEAD,\u62ff\u5230\u300cHTTP/\u300d\u5f00\u5934\u7684\u56de\u590d\u624d\u7b97\u8fd9\u4e2a\u5730\u5740\u53ef\u7528\u3002 */
    private fun hostAnswersHttp(host: String): Boolean = runCatching {
        Socket().use { socket ->
            socket.connect(InetSocketAddress(host, 80), 3_000)
            socket.soTimeout = 3_000
            socket.getOutputStream().write("HEAD / HTTP/1.0\r\n\r\n".toByteArray())
            socket.getInputStream().bufferedReader().readLine()?.startsWith("HTTP/") == true
        }
    }.getOrDefault(false)

    private fun shQuote(s: String) = "'" + s.replace("'", "'\\''") + "'"

    companion object {
        private const val TAG = "OrbitrunDeviceTest"
        /** \u6309 IP \u76f4\u8fde(\u6c99\u7bb1\u91cc\u4e0d\u4f9d\u8d56 DNS)\u7684\u516c\u5171 HTTP \u7aef\u70b9,\u5404\u5730\u7f51\u7edc\u901a\u7684\u4e0d\u4e00\u6837,\u6311\u7b2c\u4e00\u4e2a\u7b54\u5f97\u4e0a\u7684\u3002 */
        private val HTTP_PROBES = listOf("1.1.1.1", "223.5.5.5", "1.0.0.1")

        @BeforeClass
        @JvmStatic
        fun prepare() = SandboxSmokeTest.prepareRootfs()
    }
}
