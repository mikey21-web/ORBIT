package com.orbit.assistant.cap.sandbox

import com.orbit.assistant.R
import com.orbit.assistant.i18n.tr
import android.content.Context
import android.os.Build
import com.orbit.assistant.core.cap.sandbox.RootfsExtractor
import com.orbit.assistant.core.cap.sandbox.SandboxStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.tukaani.xz.XZInputStream
import java.io.BufferedInputStream
import java.io.File
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption
import java.nio.file.attribute.PosixFilePermissions
import java.security.DigestInputStream
import java.security.MessageDigest

/** \u968f\u5b89\u88c5\u5305\u81ea\u5e26\u7684\u8fd0\u884c\u73af\u5883:assets \u91cc\u7684 tar.xz,\u7248\u672c\u4e0e SHA-256 \u7531 tools/sandbox/build-runtime.py \u751f\u6210\u3002 */
class RuntimeBundle(
    val version: String,
    val sha256: String,
    /** \u89e3\u51fa\u7684\u666e\u901a\u6587\u4ef6\u603b\u5b57\u8282\u6570\u4e0e\u6761\u76ee\u6570\u4e0a\u9650(\u9632\u6b62\u574f\u5305\u628a\u7a7a\u95f4\u704c\u6ee1)\u3002 */
    val maxBytes: Long,
    val maxEntries: Int,
    val open: () -> InputStream,
) {
    companion object {
        fun bundled(context: Context): RuntimeBundle = RuntimeBundle(
            BundledRuntime.VERSION, BundledRuntime.SHA256,
            BundledRuntime.FILE_BYTES + BundledRuntime.FILE_BYTES / 4 + (64L shl 20), BundledRuntime.ENTRIES + 1000,
        ) { context.assets.open(BundledRuntime.ASSET) }
    }
}

/** \u901a\u77e5\u4e0e\u8bbe\u7f6e\u9875\u4e0a\u663e\u793a\u7684\u6b65\u9aa4\u540d\u3002 */
internal val InstallStep.label: String get() = when (this) {
    InstallStep.Check -> tr(R.string.install_check)
    InstallStep.Extract -> tr(R.string.install_extract)
    InstallStep.Configure -> tr(R.string.install_configure)
    InstallStep.Skills -> tr(R.string.install_skills)
    InstallStep.Done -> tr(R.string.result_completed)
}

/**
 * \u51c6\u5907\u8fd0\u884c\u73af\u5883:\u68c0\u67e5 → \u89e3\u51fa\u81ea\u5e26\u7684\u6839\u6587\u4ef6\u7cfb\u7edf → \u914d\u7f6e → \u540c\u6b65\u6280\u80fd → \u5b8c\u6210\u3002\u4e0d\u8054\u7f51\u3002
 * \u6bcf\u6b65\u5b8c\u6210\u8bb0\u8fdb [SandboxState],\u4e0b\u6b21\u4ece\u8bb0\u5f55\u90a3\u4e00\u6b65\u7684\u4e0b\u4e00\u6b65\u5f00\u59cb;\u5931\u8d25\u65f6\u72b6\u6001\u4e3a Broken(\u539f\u56e0)\u5e76\u629b\u51fa\u3002
 * \u81ea\u5e26\u7684\u7248\u672c\u53d8\u4e86(Orbit \u5347\u7ea7)\u5c31\u91cd\u65b0\u89e3\u5305:\u89e3\u5230\u65b0\u76ee\u5f55,\u6821\u9a8c\u901a\u8fc7\u540e\u6362\u4e0a,\u5de5\u4f5c\u533a\u4e0d\u52a8\u3002
 *
 * \u53c2\u6570\u9664 [dirs]\u3001[state]\u3001[bundle] \u5916\u662f\u6d4b\u8bd5\u7528\u7684\u63a5\u7f1d,\u9ed8\u8ba4\u503c\u5373\u771f\u673a\u884c\u4e3a\u3002
 */
class RootfsInstaller(
    private val dirs: SandboxDirs,
    private val state: SandboxState,
    private val bundle: RuntimeBundle,
    private val abis: () -> List<String> = { Build.SUPPORTED_ABIS.toList() },
    private val freeBytes: () -> Long = { dirs.root.parentFile?.usableSpace ?: 0L },
    /** \u8dd1 `liborbitrun.so --self-test`,\u8fd4\u56de(\u9000\u51fa\u7801, \u8f93\u51fa)\u3002 */
    private val selfTest: suspend () -> Pair<Int, String> = { runSelfTest(dirs) },
    /** \u5bbf\u4e3b\u4e0a\u8fd9\u4e2a /proc \u6587\u4ef6\u80fd\u4e0d\u80fd\u8bfb;\u8bfb\u4e0d\u5230\u7684\u751f\u6210\u66ff\u8eab\u3002 */
    private val procReadable: (String) -> Boolean = ::hostCanRead,
    private val prepareDev: (File) -> Unit = { ProotDevices.prepareRootfsDev(it, dirs.gate) },
    /** \u6865\u5ba2\u6237\u7aef\u811a\u672c(\u88c5\u5230 /usr/local/bin/orbit);null = \u5b89\u88c5\u5305\u91cc\u6ca1\u6709,\u5b89\u88c5\u5931\u8d25\u3002 */
    private val clientScript: () -> ByteArray? = { null },
    private val dnsServers: () -> List<String> = { emptyList() },
    private val syncSkills: suspend () -> Unit = {},
) {
    private val fresh get() = File(dirs.root, "rootfs.new")
    private val old get() = File(dirs.root, "rootfs.old")

    /** \u548c\u91cd\u7f6e\u3001\u6280\u80fd\u540c\u6b65\u3001\u8dd1\u547d\u4ee4\u7b49\u4e00\u5207\u5199 `files/sandbox/` \u7684\u64cd\u4f5c\u7ecf [SandboxTree] \u4e92\u65a5\u3002 */
    suspend fun install(onProgress: (InstallStep, Int) -> Unit) = dirs.tree.exclusive {
        withContext(Dispatchers.IO) {
            val upToDate = state.installedVersion == bundle.version
            if (state.completedStep() == InstallStep.Done && state.status.value is SandboxStatus.Ready && upToDate) {
                onProgress(InstallStep.Done, 100)
                return@withContext
            }
            var step = state.completedStep()?.let { done -> STEPS.getOrNull(STEPS.indexOf(done) + 1) } ?: InstallStep.Check
            // \u88c5\u597d\u7684\u662f\u65e7\u7248\u672c(Orbit \u5347\u7ea7\u4e86):\u4ece\u89e3\u5305\u91cd\u6765,\u65e7\u7684\u5728\u65b0\u7684\u89e3\u597d\u4e4b\u524d\u7167\u5e38\u7559\u7740
            if (state.completedStep() == InstallStep.Done && !upToDate) step = InstallStep.Check
            try {
                for (s in STEPS.drop(STEPS.indexOf(step))) {
                    onProgress(s, PERCENT.getValue(s))
                    state.installing(s.label, PERCENT.getValue(s))
                    run(s)
                    state.markStep(s, bundle.version)
                }
            } catch (e: CancellationException) {
                state.markBroken(tr(R.string.install_interrupted))
                throw e
            } catch (e: Exception) {
                state.markBroken(e.message ?: e.javaClass.simpleName)
                throw e
            } finally {
                state.cleared()
            }
        }
    }

    /** \u5220\u9664\u6574\u4e2a `files/sandbox/`(\u53ea\u8bfb\u76ee\u5f55\u5148\u6539\u6210\u53ef\u5199,\u4e0d\u8ddf\u968f\u7b26\u53f7\u94fe\u63a5),\u56de\u5230\u672a\u5b89\u88c5\u3002 */
    suspend fun reset() = dirs.exclusiveWrite {
        state.resetting()
        try {
            // \u8fd9\u4e9b\u76ee\u5f55\u6c99\u7bb1\u91cc\u7684\u547d\u4ee4\u78b0\u5f97\u5230:\u6309\u53e5\u67c4\u5220,\u4e0d\u8ddf\u8fdb\u4e2d\u9014\u6362\u6210\u7684\u94fe\u63a5
            deleteReachable(dirs.root)
            deleteReachable(dirs.tmp)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // \u5220\u4e0d\u6389\u4e5f\u628a\u72b6\u6001\u6807\u6210\u300c\u635f\u574f\u300d\u5e76\u62a5\u51fa\u539f\u56e0,\u800c\u4e0d\u662f\u8ba9 App \u5d29\u6389(#629)
            state.markBroken(tr(R.string.sandbox_reset_failed, e.message ?: e.javaClass.simpleName))
        } finally {
            state.cleared()
        }
    }

    /** \u5220\u9664\u6240\u6709\u5bf9\u8bdd\u7684\u5de5\u4f5c\u533a\u3002 */
    suspend fun clearWorkspaces() = dirs.exclusiveWrite { deleteReachable(dirs.work) }

    private suspend fun run(s: InstallStep) {
        when (s) {
            InstallStep.Check -> check()
            InstallStep.Extract -> extractAndSwap()
            InstallStep.Configure -> configure()
            InstallStep.Skills -> syncSkills()
            InstallStep.Done -> deleteReachable(old)
        }
    }

    /**
     * \u89e3\u5230 `rootfs.new`,\u8fb9\u89e3\u8fb9\u7b97\u6574\u4e2a\u6587\u4ef6\u7684 SHA-256;\u5bf9\u5f97\u4e0a\u624d\u6362\u4e0a(\u65e7\u7684\u5148\u6539\u540d\u518d\u5220),\u5bf9\u4e0d\u4e0a\u5168\u5220\u3002
     * \u4e2d\u9014\u88ab\u6740:\u4e0b\u6b21\u4ece\u89e3\u5305\u91cd\u6765,\u6b8b\u7559\u7684 `rootfs.new` \u5148\u5220\u6389\u3002
     */
    private fun extractAndSwap() {
        RootfsExtractor.deleteTree(fresh)
        deleteReachable(old)
        val digest = MessageDigest.getInstance("SHA-256")
        try {
            DigestInputStream(BufferedInputStream(bundle.open(), 1 shl 16), digest).use { raw ->
                // \u89e3\u5305\u5668\u8bfb\u5b8c\u4f1a\u5173\u6d41;\u8fd9\u91cc\u8fd8\u8981\u628a\u5269\u4e0b\u7684\u8bfb\u5b8c\u7b97\u6821\u9a8c,\u6240\u4ee5\u4e0d\u8ba9\u5b83\u5173\u5230 raw
                val keepOpen = object : FilterInputStream(raw) { override fun close() = Unit }
                RootfsExtractor.extractTar(XZInputStream(keepOpen), fresh, maxBytes = bundle.maxBytes, maxEntries = bundle.maxEntries)
                val buf = ByteArray(1 shl 16)
                while (raw.read(buf) >= 0) Unit // xz \u5c3e\u90e8\u6ca1\u8bfb\u5230\u7684\u5b57\u8282\u4e5f\u8981\u7b97\u8fdb\u6821\u9a8c
            }
            val actual = digest.digest().joinToString("") { "%02x".format(it) }
            if (actual != bundle.sha256) throw IOException(tr(R.string.install_checksum))
        } catch (e: Exception) {
            RootfsExtractor.deleteTree(fresh)
            throw IOException(tr(R.string.install_unpack_failed, e.message), e)
        }
        if (Files.exists(dirs.rootfs.toPath(), LinkOption.NOFOLLOW_LINKS)) {
            Files.move(dirs.rootfs.toPath(), old.toPath(), StandardCopyOption.ATOMIC_MOVE)
        }
        Files.move(fresh.toPath(), dirs.rootfs.toPath(), StandardCopyOption.ATOMIC_MOVE)
        deleteReachable(old)
    }

    private suspend fun check() {
        if ("arm64-v8a" !in abis()) throw IOException(tr(R.string.install_unsupported))
        val free = freeBytes()
        // \u5347\u7ea7\u65f6\u65b0\u65e7\u4e24\u4efd\u540c\u65f6\u5728\u76d8\u4e0a
        val need = 2 * bundle.maxBytes
        if (free < need) throw IOException(tr(R.string.install_no_space, need shr 20, free / (1 shl 20)))
        val (code, out) = selfTest()
        val lines = out.lines().map { it.trim() }
        if (code != 0 || lines.firstOrNull() != "orbitrun ok") {
            throw IOException(tr(R.string.install_cannot_start, lines.lastOrNull { it.isNotEmpty() } ?: tr(R.string.install_exit_code, code)))
        }
        // \u65ad\u7f51\u8fc7\u6ee4\u5668\u4e0d\u53ef\u7528\u4e0d\u6321\u5b89\u88c5:\u8054\u7f51\u5173\u7740\u65f6\u547d\u4ee4\u4f1a\u88ab\u62d2\u7edd,\u8fd9\u91cc\u53ea\u8bb0\u4e0b\u539f\u56e0\u7ed9\u8bbe\u7f6e\u9875
        state.recordIsolation(lines.firstOrNull { it.startsWith("seccomp unavailable") }?.removePrefix("seccomp unavailable:")?.trim())
    }

    private fun configure() {
        writeInRootfs("etc/hosts", "127.0.0.1 localhost\n::1 localhost\n")
        writeInRootfs("etc/resolv.conf", dnsServers().ifEmpty { FALLBACK_DNS }.joinToString("") { "nameserver $it\n" })
        val client = clientScript() ?: throw IOException(tr(R.string.install_no_client))
        writeInRootfs("usr/local/bin/orbit", client, executable = true)
        prepareDev(dirs.rootfs)
        writeProcStandIns()
    }

    /** \u6839\u6587\u4ef6\u7cfb\u7edf\u91cc\u7684\u6587\u4ef6:\u7ecf\u5173\u53e3\u5728\u540c\u4e00\u76ee\u5f55\u5199\u597d\u65b0\u7684\u518d\u6574\u4efd\u6362\u4e0a;\u539f\u6765\u90a3\u4e00\u9879\u662f\u94fe\u63a5(\u54ea\u6015\u60ac\u7a7a)\u3001\u786c\u94fe\u63a5\u90fd\u53ea\u662f\u88ab\u6362\u6389\u3002 */
    private fun writeInRootfs(rel: String, text: String) = writeInRootfs(rel, text.toByteArray(), executable = false)

    private fun writeInRootfs(rel: String, bytes: ByteArray, executable: Boolean) {
        try {
            dirs.gate.replace(dirs.rootfs, rel, bytes, mode = if (executable) 493 /* 0755 */ else 420 /* 0644 */)
        } catch (e: com.orbit.assistant.core.workspace.SandboxError) {
            throw IOException("$rel cannot be written in the rootfs (${e.code})")
        }
    }

    /** \u5220\u6389 [dir] \u6574\u68f5\u6811(\u5b83\u7684\u4e0a\u4e00\u5c42\u662f Orbit \u81ea\u5df1\u7684\u76ee\u5f55);\u7ecf\u5173\u53e3\u6309\u53e5\u67c4\u9010\u5c42\u8d70\u3002 */
    private fun deleteReachable(dir: File) {
        val parent = dir.parentFile ?: return
        dirs.gate.deleteTree(parent, dir.name)
    }

    /** \u5b89\u5353\u4e0d\u8ba9\u666e\u901a App \u8bfb\u7684 /proc \u6587\u4ef6,\u751f\u6210\u683c\u5f0f\u6b63\u786e\u7684\u9759\u6001\u66ff\u8eab,\u8fd0\u884c\u65f6\u7ed1\u8fc7\u53bb\u3002 */
    private fun writeProcStandIns() {
        RootfsExtractor.deleteTree(dirs.procStandIns)
        dirs.procStandIns.mkdirs()
        for ((name, content) in procStandInContents()) {
            if (!procReadable("/proc/$name")) File(dirs.procStandIns, name).writeText(content)
        }
    }

    companion object {
        private val STEPS = InstallStep.entries.toList()
        private val PERCENT = mapOf(
            InstallStep.Check to 0, InstallStep.Extract to 5, InstallStep.Configure to 90, InstallStep.Skills to 95, InstallStep.Done to 100,
        )

        /** \u771f\u673a\u7528\u7684\u5b89\u88c5\u5668:\u81ea\u5e26\u7684\u8fd0\u884c\u73af\u5883\u3001assets \u91cc\u7684\u6865\u5ba2\u6237\u7aef\u3001\u5f53\u524d\u7f51\u7edc\u7684 DNS\u3002 */
        fun create(context: Context): RootfsInstaller {
            val app = context.applicationContext
            val dirs = SandboxDirs(app)
            return RootfsInstaller(
                dirs, SandboxState.get(app), RuntimeBundle.bundled(app),
                clientScript = { runCatching { app.assets.open("sandbox/orbit").use { it.readBytes() } }.getOrNull() },
                dnsServers = { AndroidSandbox.dns(app) },
                syncSkills = { SkillsSync.sync(dirs) },
            )
        }

        private fun hostCanRead(path: String): Boolean = runCatching { File(path).inputStream().use { it.read() }; true }.getOrDefault(false)

        private suspend fun runSelfTest(dirs: SandboxDirs): Pair<Int, String> {
            val o = AndroidSandbox.launch(listOf(dirs.lib("liborbitrun.so").path, "--self-test"), emptyMap(), 15_000)
            return o.exitCode to String(o.output, Charsets.UTF_8)
        }

        private fun procStandInContents(): Map<String, String> {
            val cpus = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
            val bootSec = System.currentTimeMillis() / 1000
            return linkedMapOf(
                "stat" to buildString {
                    append("cpu  0 0 0 0 0 0 0 0 0 0\n")
                    for (i in 0 until cpus) append("cpu$i 0 0 0 0 0 0 0 0 0 0\n")
                    append("intr 0\nctxt 0\nbtime $bootSec\nprocesses 1\nprocs_running 1\nprocs_blocked 0\nsoftirq 0 0 0 0 0 0 0 0 0 0 0\n")
                },
                "loadavg" to "0.00 0.00 0.00 1/1 1\n",
                "uptime" to "1.00 1.00\n",
                "version" to "Linux version ${System.getProperty("os.version") ?: "0"} (orbit@sandbox) #1 SMP PREEMPT\n",
                "vmstat" to "nr_free_pages 0\nnr_inactive_anon 0\nnr_active_anon 0\nnr_inactive_file 0\nnr_active_file 0\npgpgin 0\npgpgout 0\npswpin 0\npswpout 0\n",
            )
        }
    }
}
