package com.orbit.assistant.cap.sandbox

import com.orbit.assistant.core.net.LocalHosts
import com.orbit.assistant.core.workspace.SandboxPaths
import java.io.File
import java.io.InputStream
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.Locale
import kotlin.math.abs

/** \u4e00\u6b21\u8fdb\u7a0b\u8fd0\u884c\u7684\u539f\u59cb\u7ed3\u679c;[timedOut] \u53ea\u8868\u793a Kotlin \u4fa7\u7684\u515c\u5e95\u65f6\u9650\u5230\u4e86\u3002 */
internal class ProcOutcome(val exitCode: Int, val output: ByteArray, val droppedBytes: Long, val timedOut: Boolean, val durationMs: Long)

/** \u62fc\u542f\u52a8\u5668 + PRoot \u7684\u547d\u4ee4\u884c\u4e0e\u73af\u5883\u53d8\u91cf\u3002 */
object ProcRunner {
    const val OUTPUT_LIMIT = 1 shl 20
    const val READ_CHUNK = 64 * 1024
    const val PATH = "/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin"
    /** \u8d70\u4ee3\u7406\u65f6\u672c\u673a\u3001\u5c40\u57df\u7f51\u5730\u5740\u7167\u65e7\u76f4\u8fde(\u548c Orbit \u81ea\u5df1\u7684\u8fde\u63a5\u540c\u4e00\u5957,\u89c1 [LocalHosts])\u3002 */
    const val NO_PROXY = LocalHosts.NO_PROXY
    /** \u663e\u5f0f\u8ffd\u52a0\u7684\u73af\u5883\u53d8\u91cf\u540d\u683c\u5f0f(\u548c preset \u7684 env \u76ee\u6807\u4e00\u81f4)\u3002 */
    private val ENV_NAME = Regex("[A-Za-z_][A-Za-z0-9_]*")
    /** \u57fa\u7840 allowlist \u91cc\u7531 Orbit \u81ea\u5df1\u586b\u7684\u952e,\u89e3\u6790\u51fa\u7684\u73af\u5883\u4e0d\u5f97\u8986\u76d6\u3002 */
    private val RESERVED_ENV = setOf(
        "PROOT_LOADER", "PROOT_TMP_DIR", "HOME", "PATH", "LANG", "TMPDIR", "TZ",
        "ORBIT_BRIDGE", "ORBIT_TOKEN", "ORBIT_CONVERSATION", "TERM", "HISTFILE",
        "http_proxy", "https_proxy", "all_proxy", "no_proxy",
        "HTTP_PROXY", "HTTPS_PROXY", "ALL_PROXY", "NO_PROXY",
    )

    /**
     * [cwd]:`/workspace` \u4e0b\u7684\u76f8\u5bf9\u8def\u5f84,\u7a7a\u4e32\u4e3a `/workspace`;[standIns]:`files/sandbox/proc/` \u91cc\u7684\u66ff\u8eab\u6587\u4ef6\u540d,
     * \u5404\u81ea\u7ed1\u5230 /proc/<\u540d\u5b57>\u3002/dev \u53ea\u7ed1 [ProotDevices] \u5217\u51fa\u7684\u8bbe\u5907(\u4e0d\u7ed1\u6574\u4e2a /dev,\u89c1\u90a3\u91cc\u7684\u8bf4\u660e)\u3002
     * [timeoutSec] \u4e3a 0 \u65f6\u4e0d\u9650\u65f6;[pty] \u4e3a true \u65f6\u7ed9\u547d\u4ee4\u4e00\u5757\u4f2a\u7ec8\u7aef(\u7528\u6237\u7ec8\u7aef\u7528);
     * [ptySizePath] \u662f\u8fd0\u884c\u4e2d\u53ef\u6539\u7a97\u53e3\u5927\u5c0f\u7684\u5c0f\u6587\u4ef6(\u5185\u5bb9“\u5217 \u884c”,orbitrun \u6bcf 200ms \u8bfb\u4e00\u6b21)\u3002
     */
    fun argv(
        dirs: SandboxDirs, workspace: File, cwd: String, timeoutSec: Int, network: Boolean, standIns: List<String>, command: List<String>,
        devices: List<String> = ProotDevices.bindArgs(),
        pty: Boolean = false, ptyCols: Int = 80, ptyRows: Int = 24, ptySizePath: File? = null,
    ): List<String> = buildList {
        add(dirs.lib("liborbitrun.so").path)
        if (timeoutSec > 0) addAll(listOf("--timeout", timeoutSec.toString()))
        addAll(listOf("--net", if (network) "on" else "off"))
        if (pty) addAll(listOf("--pty", "--pty-cols", ptyCols.toString(), "--pty-rows", ptyRows.toString()))
        if (pty && ptySizePath != null) addAll(listOf("--pty-size", ptySizePath.path))
        add("--")
        add(dirs.lib("libproot.so").path)
        addAll(listOf("--kill-on-exit", "--link2symlink", "-0", "-r", dirs.rootfs.path))
        addAll(devices)
        addAll(listOf("-b", "/proc", "-b", "/sys"))
        for (s in standIns) addAll(listOf("-b", "${File(dirs.procStandIns, s).path}:/proc/$s"))
        addAll(
            listOf(
                "-b", "${workspace.path}:${SandboxPaths.WORKSPACE}",
                "-b", "${dirs.skills.path}:${SandboxPaths.SKILLS}",
                "-b", "${dirs.mcpCache.path}:${SandboxPaths.MCP_CACHE}",
                "-w", if (cwd.isEmpty()) SandboxPaths.WORKSPACE else "${SandboxPaths.WORKSPACE}/$cwd",
            ),
        )
        addAll(command)
    }

    /** \u73af\u5883\u5148\u6e05\u7a7a,\u53ea\u7ed9\u8fd9\u4e9b;\u6865\u6ca1\u5f00\u65f6\u4e0d\u7ed9 ORBIT_BRIDGE / ORBIT_TOKEN\u3002[pty] \u65f6\u7ed9\u7ec8\u7aef\u7528\u7684 TERM \u548c\u7a7a\u5386\u53f2\u6587\u4ef6\u3002 */
    fun env(
        dirs: SandboxDirs, bridgeName: String?, token: String?, conversationId: String,
        /** \u5bb9\u5668\u7684\u7f51\u7edc\u4ee3\u7406;\u7a7a\u4e32\u8868\u793a\u4e0d\u7528(\u89c1 NetProxyStore)\u3002\u4e0d\u5141\u8bb8\u8054\u7f51\u65f6\u8c03\u7528\u65b9\u7ed9\u7a7a\u4e32\u3002 */
        proxy: String = "",
        pty: Boolean = false,
        /** \u89e3\u6790\u51fa\u7684\u663e\u5f0f\u73af\u5883(stdio \u79d8\u5bc6\u7ecf\u8fd9\u91cc\u8fdb\u8fdb\u7a0b);\u53ea\u8ffd\u52a0\u3001\u4e0d\u8986\u76d6\u57fa\u7840\u9879,\u952e/\u503c\u7ecf\u6821\u9a8c\u3002 */
        extra: Map<String, String> = emptyMap(),
    ): Map<String, String> = buildMap {
        put("PROOT_LOADER", dirs.lib("libproot_loader.so").path)
        put("PROOT_TMP_DIR", dirs.tmp.path)
        put("HOME", "/root")
        put("PATH", PATH)
        put("LANG", "C.UTF-8")
        put("TMPDIR", "/tmp")
        // \u6bcf\u6b21\u542f\u52a8\u90fd\u8bfb\u53d6\u624b\u673a\u5f53\u524d\u65f6\u533a;Alpine \u7684 libc \u4e0d\u4f1a\u8bfb\u53d6 Android \u7684\u7cfb\u7edf\u65f6\u533a\u3002
        put("TZ", timezone())
        bridgeName?.let { put("ORBIT_BRIDGE", it) }
        token?.let { put("ORBIT_TOKEN", it) }
        put("ORBIT_CONVERSATION", conversationId)
        if (pty) {
            put("TERM", "xterm-256color")
            // shell \u7684\u5386\u53f2\u7531 App \u5728\u5185\u5b58\u91cc\u7ba1;\u522b\u628a\u8f93\u5165\u8fc7\u7684\u547d\u4ee4(\u53ef\u80fd\u6709\u5bc6\u94a5)\u5199\u8fdb rootfs\u3002
            put("HISTFILE", "/dev/null")
        }
        // \u4ee3\u7406\u53ea\u7ed9\u5bb9\u5668\u91cc\u7684\u547d\u4ee4\u7528:\u5e38\u89c1\u5de5\u5177\u8ba4\u8fd9\u51e0\u4e2a\u53d8\u91cf(\u6709\u7684\u53ea\u8ba4\u5927\u5199);\u672c\u673a\u5730\u5740\u4e0d\u8d70\u4ee3\u7406
        if (proxy.isNotBlank()) {
            for (name in listOf("http_proxy", "https_proxy", "all_proxy")) {
                put(name, proxy)
                put(name.uppercase(), proxy)
            }
            put("no_proxy", NO_PROXY)
            put("NO_PROXY", NO_PROXY)
        }
        // \u89e3\u6790\u51fa\u7684\u663e\u5f0f\u73af\u5883\u53ea\u8ffd\u52a0\u5728 allowlist \u4e4b\u4e0a,\u4e0d\u8986\u76d6\u4efb\u4f55\u57fa\u7840\u9879;\u79d8\u5bc6\u503c\u4e0d\u8fdb argv,\u4e5f\u4e0d\u5199\u65e5\u5fd7\u3002
        extra.forEach { (name, value) ->
            require(ENV_NAME.matches(name) && name !in RESERVED_ENV) { "Invalid environment variable name" }
            require(!value.contains('\u0000')) { "Environment values cannot contain NUL" }
            put(name, value)
        }
    }

    /**
     * \u624b\u673a\u65f6\u533a\u5199\u6210\u6c99\u7bb1\u91cc\u7684 TZ\u3002\u5730\u533a\u540d(\u5982 Asia/Shanghai)\u539f\u6837\u7ed9\u51fa,\u7531\u8fd0\u884c\u73af\u5883\u81ea\u5e26\u7684 tzdata \u89e3\u6790,\u4fdd\u7559\u5386\u53f2\u504f\u79fb\u4e0e\u590f\u4ee4\u65f6;
     * \u56fa\u5b9a\u504f\u79fb(GMT+08:00 \u4e4b\u7c7b)\u4e0d\u80fd\u539f\u6837\u7ed9:POSIX \u7684 TZ \u91cc\u7b26\u53f7\u4e0e\u5b83\u76f8\u53cd\u3002\u6574\u70b9\u7684\u6362\u6210 Etc/GMT-8 \u8fd9\u7c7b tzdata \u540d\u79f0,
     * \u5176\u4f59\u5199\u6210 POSIX \u5f62\u5f0f `<+0545>-05:45`;\u8bfb\u4e0d\u5230\u65f6\u533a\u65f6\u7528 UTC\u3002
     */
    internal fun timezone(zone: () -> ZoneId = ZoneId::systemDefault): String {
        val z = runCatching(zone).getOrNull() ?: return "UTC"
        val fixed = z as? ZoneOffset ?: z.id.takeIf { it.startsWith("GMT") || it.startsWith("UT") }?.let { z.normalized() as? ZoneOffset }
        val s = fixed?.totalSeconds ?: return z.id
        if (s == 0) return "UTC"
        if (s % 3600 == 0 && s / 3600 in -12..14) return "Etc/GMT" + (if (s > 0) "-" else "+") + abs(s / 3600)
        val a = abs(s)
        val hm = String.format(Locale.ROOT, "%02d%02d", a / 3600, a / 60 % 60)
        val posix = String.format(Locale.ROOT, "%02d:%02d", a / 3600, a / 60 % 60) +
            (if (a % 60 != 0) String.format(Locale.ROOT, ":%02d", a % 60) else "")
        return if (s > 0) "<+$hm>-$posix" else "<-$hm>$posix"
    }

    /** \u8bfb\u5230\u6d41\u7ed3\u675f,\u7ed3\u679c\u89c1 [OutputCollector]\u3002 */
    internal fun collect(input: InputStream, limit: Int = OUTPUT_LIMIT): Pair<ByteArray, Long> =
        OutputCollector(limit).apply { drain(input) }.snapshot()
}

/** \u8bfb\u5230\u6d41\u7ed3\u675f;\u6700\u591a\u7559 [limit] \u5b57\u8282,\u591a\u7684\u8bfb\u6389\u4e22\u5f03\u5e76\u8ba1\u6570(\u4e0d\u8bfb\u5b8c\u547d\u4ee4\u4f1a\u5361\u5728\u5199\u8f93\u51fa\u4e0a)\u3002\u8bfb\u7684\u9014\u4e2d\u4e5f\u80fd\u53d6\u5feb\u7167\u3002 */
internal class OutputCollector(private val limit: Int = ProcRunner.OUTPUT_LIMIT) {
    private val kept = java.io.ByteArrayOutputStream(minOf(limit, ProcRunner.READ_CHUNK))
    private var dropped = 0L

    fun drain(input: InputStream) {
        val buf = ByteArray(ProcRunner.READ_CHUNK)
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            synchronized(this) {
                val room = limit - kept.size()
                if (room > 0) kept.write(buf, 0, minOf(n, room))
                if (n > room) dropped += n - maxOf(room, 0)
            }
        }
    }

    @Synchronized fun snapshot(): Pair<ByteArray, Long> = kept.toByteArray() to dropped
}
