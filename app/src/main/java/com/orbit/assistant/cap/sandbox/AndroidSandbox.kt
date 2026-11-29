package com.orbit.assistant.cap.sandbox

import android.content.Context
import android.net.ConnectivityManager
import android.util.Log
import com.orbit.assistant.chat.SharedFile
import com.orbit.assistant.core.cap.sandbox.CommandResult
import com.orbit.assistant.core.workspace.GatedFile
import com.orbit.assistant.core.workspace.WorkspaceFileGate
import com.orbit.assistant.core.workspace.SandboxError
import com.orbit.assistant.core.workspace.SandboxPaths
import com.orbit.assistant.settings.NetProxyStore
import com.orbit.assistant.core.cap.sandbox.SandboxPort
import com.orbit.assistant.core.cap.sandbox.SandboxProcess
import com.orbit.assistant.core.cap.sandbox.SandboxShell
import com.orbit.assistant.core.cap.sandbox.PhoneCommandHandler
import com.orbit.assistant.core.cap.sandbox.SandboxStatus
import com.orbit.assistant.core.learn.knowledge.ScriptEntry
import com.orbit.assistant.core.learn.knowledge.ScriptManifest
import com.orbit.assistant.core.cap.sandbox.ShareRules
import com.orbit.assistant.core.workspace.WorkspacePathCheck
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.Job
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.File
import java.io.IOException
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.attribute.BasicFileAttributes
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

private const val EXIT_TIMEOUT = 124
private const val EXIT_LAUNCHER_ERROR = 125
private const val EXIT_SIGKILL = 128 + 9
/** \u542f\u52a8\u5668\u81ea\u5df1\u6709\u65f6\u9650;Kotlin \u4fa7\u591a\u7b49\u8fd9\u4e48\u4e45\u4ecd\u6ca1\u7ed3\u675f\u5c31\u5f3a\u6740\u3002 */
private const val FALLBACK_GRACE_MS = 10_000L
private const val DESTROY_GRACE_MS = 3_000L
private const val READER_GRACE_MS = 2_000L
private const val TIMEOUT_SLACK_MS = 500L
private const val SIZE_CACHE_MS = 60_000L
internal val FALLBACK_DNS = listOf("1.1.1.1", "8.8.8.8")
private const val TAG = "AndroidSandbox"
internal const val SHARE_MAX_FILES = 20
internal const val SHARE_MAX_BYTES = 500L shl 20
/** \u6253\u5f00\u7528\u6237\u7ec8\u7aef\u524d\u8981\u6c42\u7684\u6700\u4f4e\u5269\u4f59\u7a7a\u95f4(\u548c run_command \u4e00\u81f4)\u3002 */
private const val MIN_FREE_BYTES = 500L shl 20

/**
 * \u4e00\u4e2a\u4efb\u52a1(\u4e00\u4e2a AndroidSandbox)\u7684\u5bfc\u51fa\u989d\u5ea6,share_file \u4e0e `orbit share` \u5171\u7528\u3002
 * \u590d\u5236\u524d\u6309\u6587\u4ef6\u5927\u5c0f\u9884\u7559,\u590d\u5236\u5b8c\u6309\u5b9e\u9645\u5b57\u8282\u7ed3\u7b97;\u5bfc\u51fa\u5931\u8d25\u4e0d\u5360\u989d\u5ea6\u3002
 */
internal class ShareQuota(private val maxFiles: Int = SHARE_MAX_FILES, private val maxBytes: Long = SHARE_MAX_BYTES) {
    private var files = 0
    private var bytes = 0L

    @Synchronized fun reserve(size: Long) {
        if (files + 1 > maxFiles || bytes + size > maxBytes) {
            throw SandboxError("share_limit", "One task can share at most $maxFiles files and ${maxBytes shr 20} MB in total.", recoverable = false)
        }
        files++
        bytes += size
    }

    @Synchronized fun settle(reserved: Long, actual: Long) { bytes += actual - reserved }

    @Synchronized fun release(reserved: Long) {
        files--
        bytes -= reserved
    }
}

/**
 * \u542f\u52a8\u6c99\u7bb1\u8fdb\u7a0b\u7684\u4e13\u7528\u7ebf\u7a0b,\u8fdb\u7a0b\u5b58\u6d3b\u671f\u95f4\u4e00\u76f4\u5728\u3002\u542f\u52a8\u5668\u8bbe\u4e86 PR_SET_PDEATHSIG,
 * \u5b83\u8ddf\u7684\u662f fork \u51fa\u5b83\u7684\u90a3\u4e2a\u7ebf\u7a0b:\u7ebf\u7a0b\u6c60\u56de\u6536\u7a7a\u95f2\u7ebf\u7a0b\u65f6,\u90a3\u6761\u7ebf\u7a0b\u8d77\u7684\u547d\u4ee4\u4f1a\u88ab\u5f53\u6210\u300cOrbit \u6b7b\u4e86\u300d\u800c\u6740\u6389\u3002
 * \u534f\u7a0b\u8c03\u5ea6\u5668\u628a start() \u7684\u5f02\u5e38\u4ea4\u56de\u8c03\u7528\u65b9,\u7ebf\u7a0b\u672c\u8eab\u4e0d\u4f1a\u56e0\u5f02\u5e38\u9000\u51fa\u3002
 */
private val launcherThread = Executors.newSingleThreadExecutor { r -> Thread(r, "orbit-sandbox-launcher").apply { isDaemon = true } }
    .asCoroutineDispatcher()

/** [SandboxPort] \u7684\u5b89\u5353\u5b9e\u73b0:\u542f\u52a8\u5668 + PRoot \u8dd1\u547d\u4ee4,\u6587\u4ef6\u7c7b\u64cd\u4f5c\u76f4\u63a5\u8bfb\u5199\u5bbf\u4e3b\u76ee\u5f55\u3002 */
class AndroidSandbox internal constructor(
    private val dirs: SandboxDirs,
    private val currentStatus: () -> SandboxStatus,
    private val dnsServers: () -> List<String>,
    /** \u6bcf\u6b21\u8fd0\u884c\u5f00\u4e00\u4e2a\u6865\u4f1a\u8bdd;JVM \u6d4b\u8bd5\u91cc\u6ca1\u6709\u5b89\u5353\u5957\u63a5\u5b57,\u4f20 false\u3002 */
    private val bridges: Boolean = false,
    private val version: String = "",
    /** \u5b58\u5230\u300c\u4e0b\u8f7d/Orbit\u300d:(\u5df2\u8fc7\u5173\u53e3\u6838\u5b9e\u7684\u6587\u4ef6, \u4fdd\u5b58\u540d) → \u5bfc\u51fa\u7684\u6587\u4ef6;\u4e3a\u7a7a\u65f6\u4e0d\u80fd\u5bfc\u51fa\u3002 */
    private val exporter: (suspend (GatedFile, String) -> SharedFile)? = null,
    /** \u5bfc\u51fa\u6210\u529f\u540e\u544a\u8bc9\u4efb\u52a1(\u6587\u4ef6\u5361\u7247)\u3002 */
    private val onShared: (SharedFile) -> Unit = {},
    /** \u6bcf\u6b21\u8fd0\u884c\u524d\u505a\u7684\u51c6\u5907(\u628a\u6280\u80fd\u76ee\u5f55\u6838\u5bf9\u6210\u6253\u5305\u7684\u90a3\u4efd)\u3002 */
    private val sync: suspend () -> Unit = {},
    /** \u968f App \u6253\u5305\u7684\u6280\u80fd\u811a\u672c(\u6280\u80fd\u76ee\u5f55\u4e0b\u7684\u76f8\u5bf9\u8def\u5f84 → \u5185\u5bb9);\u6e05\u5355\u548c\u811a\u672c\u90fd\u4ee5\u5b83\u4e3a\u51c6\u3002 */
    private val skillFiles: () -> Map<String, ByteArray> = { emptyMap() },
    /** \u5f00\u59cb(\u6216\u62ff\u5230\u6b63\u5728\u8fdb\u884c\u7684)\u8fd0\u884c\u73af\u5883\u51c6\u5907;\u4e0d\u9700\u8981\u51c6\u5907\u4e3a null\u3002 */
    private val startPreparing: () -> Job? = { null },
    /** \u7528\u6237\u7684\u8054\u7f51\u8bbe\u7f6e;\u4e0d\u7ed9\u65f6\u6309\u5c31\u7eea\u72b6\u6001\u91cc\u7684\u3002 */
    private val allowNetwork: (() -> Boolean)? = null,
    /** \u7f51\u7edc\u4ee3\u7406(\u8bbe\u7f6e › \u7f51\u7edc\u4ee3\u7406,\u89c1 [NetProxyStore]);\u7a7a\u4e32\u4e0d\u7528\u3002\u53ea\u5728\u5141\u8bb8\u8054\u7f51\u7684\u547d\u4ee4\u91cc\u7ed9\u3002 */
    private val proxy: () -> String = { "" },
    /** APK \u5185\u7684\u6865\u5ba2\u6237\u7aef\uff1b\u5df2\u6709\u8fd0\u884c\u73af\u5883\u4e5f\u8981\u968f APK \u66f4\u65b0\u3002 */
    private val clientScript: () -> ByteArray? = { null },
    override val folderFiles: com.orbit.assistant.core.cap.sandbox.FolderFiles? = null,
) : SandboxPort {
    override val tree get() = dirs.tree

    constructor(context: Context, state: SandboxState, onShared: (SharedFile) -> Unit = {}) : this(
        SandboxDirs(context), { state.status.value }, { dns(context) }, bridges = true, version = versionOf(context),
        exporter = ShareExporter(context)::export, onShared = onShared, sync = { SkillsSync.sync(SandboxDirs(context)) { state.status.value is SandboxStatus.Ready } },
        skillFiles = { SkillsSync.bundled },
        startPreparing = { RuntimePreparer.ensure(context, retryFailed = true) },
        allowNetwork = { state.networkAllowed },
        proxy = { NetProxyStore.get(context).get() },
        clientScript = { context.assets.open("sandbox/orbit").use { it.readBytes() } },
        folderFiles = GrantedFolderFiles(context.applicationContext),
    )

    private val quota = ShareQuota()

    private class SizeEntry(val bytes: Long, val at: Long)
    private val sizes = ConcurrentHashMap<String, SizeEntry>()

    private fun dir(workspace: String): File = dirs.workspace(WorkspaceKey.parse(workspace))

    override fun status(): SandboxStatus = currentStatus()

    override fun networkAllowed(): Boolean = allowNetwork?.invoke() ?: super.networkAllowed()

    override suspend fun awaitReady(timeoutMs: Long): SandboxStatus {
        val s = status()
        if (s is SandboxStatus.Ready || s is SandboxStatus.Unsupported) return s
        val job = startPreparing() ?: return status()
        withTimeoutOrNull(timeoutMs) { job.join() }
        return status()
    }

    override suspend fun run(workspace: String, argv: List<String>, cwd: String?, timeoutMs: Long,
        onProgress: (String) -> Unit): CommandResult = runWithPhone(workspace, argv, cwd, timeoutMs, onProgress, null)

    override suspend fun runWithPhone(workspace: String, argv: List<String>, cwd: String?, timeoutMs: Long, onProgress: (String) -> Unit,
        phone: PhoneCommandHandler?): CommandResult {
        val network = (status() as? SandboxStatus.Ready)?.network == true
        // \u8c03\u7528\u65b9\u7ed9\u7684 cwd \u518d\u6838\u4e00\u904d:\u5fc5\u987b\u89c4\u8303\u5316\u540e\u4ecd\u5728\u5de5\u4f5c\u533a\u91cc
        val rel = cwd?.takeIf { it.isNotEmpty() }?.let { c ->
            val n = SandboxPaths.normalize(c)?.takeIf(SandboxPaths::isWritable)
                ?: throw SandboxError("path_outside_workspace", "cwd must be a directory inside /workspace.", recoverable = true)
            n.removePrefix(SandboxPaths.WORKSPACE).trimStart('/')
        }.orEmpty()
        // \u6280\u80fd\u811a\u672c\u6ca1\u540c\u6b65\u4e0a\u4e0d\u6321\u547d\u4ee4:\u811a\u672c\u8dd1\u4e0d\u4e86\u65f6 run_bundled_script \u4f1a\u7167\u5b9e\u62a5
        prepare()
        val timeoutSec = ((timeoutMs + 999) / 1000).coerceIn(1, 3600).toInt()
        // \u5efa\u76ee\u5f55\u5230\u547d\u4ee4\u7ed3\u675f\u90fd\u5728\u8bb8\u53ef\u91cc:\u547d\u4ee4\u4e5f\u5f80\u5de5\u4f5c\u533a\u91cc\u5199,\u91cd\u7f6e\u8981\u7b49\u5b83\u8dd1\u5b8c\u518d\u5220
        val o = tree.shared {
            val ws = withContext(Dispatchers.IO) {
                dir(workspace).also {
                    dirs.ensureBindSources(it)
                    syncClientScript()
                    // cwd \u5728\u5de5\u4f5c\u533a\u91cc\u4e0d\u5b58\u5728\u5c31\u5efa\u4e0a(\u9010\u6bb5\u3001\u4e0d\u8ddf\u968f\u94fe\u63a5);\u5efa\u4e0d\u4e86\u7684\u4e0d\u5efa,\u8ba9 PRoot \u81ea\u5df1\u62a5\u9519
                    rel.takeIf { c -> c.isNotEmpty() }?.let { c -> runCatching { files.mkdirs(it, c) } }
                    if (network) writeResolvConf()
                }
            }
            val cmd = ProcRunner.argv(dirs, ws, rel, timeoutSec, network, standIns(), argv)
            // \u547d\u4ee4\u7ed3\u675f(\u542b\u8d85\u65f6\u3001\u88ab\u6740\u3001\u53d6\u6d88)\u5c31\u5173\u6389\u6865:\u65e7\u7684\u540d\u5b57\u548c\u4ee4\u724c\u4e0d\u518d\u80fd\u7528
            val session = if (bridges) bridgeFor(workspace, network, onProgress, phone).open() else null
            try {
                launch(cmd, ProcRunner.env(dirs, session?.name, session?.token, workspace, if (network) proxy() else ""), timeoutSec * 1000L + FALLBACK_GRACE_MS)
            } finally {
                session?.close()
            }
        }
        sizes.remove(dir(workspace).name)
        val text = String(o.output, Charsets.UTF_8)
        if (o.exitCode == EXIT_LAUNCHER_ERROR) {
            val reason = text.trimEnd().lineSequence().lastOrNull().orEmpty()
            if (reason.startsWith("orbitrun: network isolation unavailable")) {
                throw SandboxError("sandbox_network_isolation_unavailable",
                    "The sandbox cannot cut off the network on this device, so commands are refused while network access is off. ($reason)")
            }
        }
        val timedOut = o.timedOut || launcherTimedOut(o.exitCode, o.durationMs, timeoutSec)
        return CommandResult(
            exitCode = if (o.timedOut) EXIT_TIMEOUT else o.exitCode, timedOut = timedOut,
            killedBySystem = !timedOut && o.exitCode == EXIT_SIGKILL, durationMs = o.durationMs,
            output = text, droppedBytes = o.droppedBytes, network = network,
        )
    }

    /**
     * \u5728\u6c99\u7bb1\u91cc\u542f\u52a8\u957f\u9a7b stdio \u8fdb\u7a0b\u3002\u548c\u4e00\u6b21\u6027\u547d\u4ee4\u4e00\u6837\u5148\u51c6\u5907\u8fd0\u884c\u73af\u5883\u3001\u5efa\u5de5\u4f5c\u533a\u3001\u5199 resolv.conf;\u4e0d\u63d0\u4f9b\u624b\u673a\u5de5\u5177\u6865
     * (stdio server \u53ea\u62ff\u5b83\u81ea\u5df1\u7684 stdin/stdout)\u3002
     *
     * \u8fdb\u7a0b\u5b58\u6d3b\u671f\u95f4\u62ff\u7740\u6811\u7684\u79df\u7ea6([SandboxTree.lease]),\u4e0d\u662f\u666e\u901a\u7684 shared:\u8981\u72ec\u5360\u7684(\u6362\u6839\u6587\u4ef6\u7cfb\u7edf\u3001\u91cd\u7f6e\u3001\u6e05\u5de5\u4f5c\u533a)
     * \u4e00\u6765\u5c31\u5148\u505c\u6389\u8fdb\u7a0b\u3001\u6536\u56de\u8bb8\u53ef,\u4e0d\u4f1a\u88ab\u4e00\u4e2a\u4efb\u52a1\u91cc\u5f00\u7740\u7684 server \u6321\u4e0a\u4e00\u4e2a\u5c0f\u65f6;\u4e4b\u540e\u518d\u8c03\u8fd9\u4e2a\u8fdb\u7a0b\u5c31\u62a5\u8fde\u63a5\u5df2\u65ad\u3002
     * \u5efa\u76ee\u5f55\u5230\u542f\u52a8\u8fd9\u4e00\u6bb5\u53e6\u62ff\u4e00\u6b21\u77ed\u7684 shared,\u72ec\u5360\u7684\u8981\u7b49\u5b83\u505a\u5b8c\u624d\u5220,\u542f\u52a8\u5b8c\u518d\u6838\u4e00\u6b21\u6709\u6ca1\u6709\u88ab\u6536\u56de\u3002
     */
    override suspend fun openProcess(workspace: String, argv: List<String>, cwd: String?, environment: Map<String, String>): SandboxProcess {
        val network = (status() as? SandboxStatus.Ready)?.network == true
        val rel = cwd?.takeIf { it.isNotEmpty() }?.let { c ->
            val n = SandboxPaths.normalize(c)?.takeIf(SandboxPaths::isWritable)
                ?: throw SandboxError("path_outside_workspace", "cwd must be a directory inside /workspace.", recoverable = true)
            n.removePrefix(SandboxPaths.WORKSPACE).trimStart('/')
        }.orEmpty()
        prepare()
        val started = java.util.concurrent.atomic.AtomicReference<Process?>(null)
        val lease = tree.lease(onRevoke = { started.get()?.let(::stopNow) })
        try {
            val process = tree.shared {
                val ws = withContext(Dispatchers.IO) {
                    dir(workspace).also {
                        dirs.ensureBindSources(it)
                        syncClientScript()
                        rel.takeIf { c -> c.isNotEmpty() }?.let { c -> runCatching { files.mkdirs(it, c) } }
                        if (network) writeResolvConf()
                    }
                }
                val cmd = ProcRunner.argv(dirs, ws, rel, 3600, network, standIns(), argv)
                val env = ProcRunner.env(dirs, null, null, workspace, if (network) proxy() else "", extra = environment)
                val p = withContext(launcherThread + NonCancellable) {
                    ProcessBuilder(cmd).redirectErrorStream(false).apply {
                        environment().clear()
                        environment().putAll(env)
                    }.start()
                }
                started.set(p)
                // \u6536\u56de\u843d\u5728\u62ff\u5230\u79df\u7ea6\u548c\u767b\u8bb0\u8fdb\u7a0b\u4e4b\u95f4\u65f6 onRevoke \u6ca1\u770b\u89c1\u5b83:\u8fd9\u91cc\u8865\u505c
                if (lease.revoked) {
                    stopNow(p)
                    throw SandboxError("sandbox_busy", "The sandbox is being reset; try again later.", recoverable = true)
                }
                p
            }
            return SandboxProcessHandle(process, lease)
        } catch (e: Throwable) {
            started.get()?.let(::stopNow)
            lease.close()
            throw e
        }
    }

    suspend fun openShell(key: WorkspaceKey, cols: Int = 80, rows: Int = 24): SandboxShell = openShell(key.wire, cols, rows)

    /**
     * \u7528\u6237\u81ea\u5df1\u6253\u5f00\u7684\u7ec8\u7aef:\u5728 [workspace] \u91cc\u8d77\u4e00\u4e2a\u5e26\u4f2a\u7ec8\u7aef\u7684 `/bin/sh`\u3002\u548c\u4e00\u6b21\u6027\u547d\u4ee4\u540c\u4e00\u5957\u542f\u52a8\u5668\u3001
     * \u540c\u4e00\u4efd\u5de5\u4f5c\u533a\u3001\u540c\u4e00\u4e2a\u8054\u7f51\u72b6\u6001;\u4e0d\u63a5\u624b\u673a\u6865,\u4e0d\u8bbe\u65f6\u9650,\u7531\u7528\u6237\u5173\u6389\u6216\u6811\u9501\u6536\u56de\u7ed3\u675f\u3002
     */
    override suspend fun openShell(workspace: String, cols: Int, rows: Int): SandboxShell {
        val ready = status() as? SandboxStatus.Ready
            ?: throw SandboxError("sandbox_unavailable", "The Linux environment is not ready yet.", recoverable = true)
        if (freeBytes() < MIN_FREE_BYTES) {
            throw SandboxError("storage_low", "The phone has less than 500 MB free, so the terminal cannot open.", recoverable = false)
        }
        val network = ready.network
        val c = cols.coerceIn(1, 1000)
        val r = rows.coerceIn(1, 1000)
        prepare()
        val sizeFile = File(dirs.tmp, "pty-${java.util.UUID.randomUUID()}.size")
        val started = java.util.concurrent.atomic.AtomicReference<Process?>(null)
        val revoked = MutableStateFlow(false)
        val exited = CompletableDeferred<Int>()
        val lease = tree.lease(onRevoke = {
            revoked.value = true
            started.get()?.let(::stopNow)
        })
        try {
            val process = tree.shared {
                val ws = withContext(Dispatchers.IO) {
                    sizeFile.parentFile?.mkdirs()
                    sizeFile.writeText("$c $r")
                    dir(workspace).also {
                        dirs.ensureBindSources(it)
                        syncClientScript()
                        if (network) writeResolvConf()
                    }
                }
                val cmd = ProcRunner.argv(
                    dirs, ws, "", 0, network, standIns(), listOf("/bin/sh"),
                    pty = true, ptyCols = c, ptyRows = r, ptySizePath = sizeFile,
                )
                val env = ProcRunner.env(dirs, null, null, workspace, if (network) proxy() else "", pty = true)
                val p = withContext(launcherThread + NonCancellable) {
                    ProcessBuilder(cmd).redirectErrorStream(true).apply {
                        environment().clear()
                        environment().putAll(env)
                    }.start().also(started::set)
                }
                if (lease.revoked) {
                    stopNow(p)
                    throw SandboxError("sandbox_busy", "The sandbox is being reset; try again later.", recoverable = true)
                }
                p
            }
            thread(isDaemon = true, name = "orbit-terminal-wait") {
                val code = runCatching { process.waitFor() }.getOrDefault(-1)
                lease.close()
                synchronized(sizeFile) { runCatching { sizeFile.delete() } }
                exited.complete(code)
            }
            return SandboxShellHandle(process, exited, revoked.asStateFlow(), sizeFile)
        } catch (e: Throwable) {
            started.get()?.let(::stopNow)
            lease.close()
            runCatching { sizeFile.delete() }
            throw e
        }
    }

    override fun hostPath(workspace: String, sandboxPath: String, forWrite: Boolean): File? {
        val p = SandboxPaths.normalize(sandboxPath) ?: return null
        return when {
            SandboxPaths.isWritable(p) -> SandboxPaths.resolveHost(dir(workspace), p.removePrefix(SandboxPaths.WORKSPACE).trimStart('/'))
            forWrite -> null
            else -> SandboxPaths.resolveHost(dirs.skills, p.removePrefix(SandboxPaths.SKILLS).trimStart('/'))
        }
    }

    override val files: WorkspaceFileGate get() = dirs.gate

    // \u53ea\u6709\u5199(\u8c03\u7528\u65b9\u6301\u6709 SandboxTree \u7684\u8bb8\u53ef)\u624d\u5efa\u5de5\u4f5c\u533a\u76ee\u5f55:\u8bfb\u548c\u67e5\u8def\u5f84\u4e0d\u6301\u6709\u8bb8\u53ef,\u5efa\u4e86\u4f1a\u548c\u91cd\u7f6e\u7684\u5220\u9664\u649e\u4e0a
    override fun hostRoot(workspace: String, normalized: String, forWrite: Boolean): Pair<File, String>? = when {
        SandboxPaths.isWritable(normalized) -> dir(workspace).also { if (forWrite) it.mkdirs() } to normalized.removePrefix(SandboxPaths.WORKSPACE).trimStart('/')
        forWrite -> null
        else -> dirs.skills to normalized.removePrefix(SandboxPaths.SKILLS).trimStart('/')
    }

    fun uploadCheck(key: WorkspaceKey, sandboxPath: String): WorkspacePathCheck = uploadCheck(key.wire, sandboxPath)

    /** web_upload \u7684\u8def\u5f84\u68c0\u67e5:\u53ea\u8ba4\u8fd9\u4e2a\u5de5\u4f5c\u533a\u91cc\u8fc7\u5f97\u4e86\u5173\u53e3\u7684\u666e\u901a\u6587\u4ef6;\u6280\u80fd\u76ee\u5f55\u548c\u5de5\u4f5c\u533a\u5916\u90fd\u7b97\u8d8a\u754c\u3002 */
    fun uploadCheck(workspace: String, sandboxPath: String): WorkspacePathCheck {
        hostPath(workspace, sandboxPath, forWrite = true) ?: return WorkspacePathCheck.Outside
        val n = SandboxPaths.normalize(sandboxPath) ?: return WorkspacePathCheck.Outside
        val (root, rel) = hostRoot(workspace, n, forWrite = false) ?: return WorkspacePathCheck.Outside
        return try {
            files.openRead(root, rel).close()
            WorkspacePathCheck.Ok
        } catch (e: SandboxError) {
            if (e.code == WorkspaceFileGate.OUTSIDE) WorkspacePathCheck.Outside else WorkspacePathCheck.NotFound
        }
    }

    /**
     * [file] \u5df2\u7531 ShareRules \u6309\u5de5\u4f5c\u533a\u68c0\u67e5\u8fc7;\u5bfc\u51fa\u65f6\u7ecf\u5173\u53e3\u6253\u5f00\u4e00\u6b21(\u6839\u76ee\u5f55\u662f\u5b83\u6240\u5728\u7684\u90a3\u4e2a\u5de5\u4f5c\u533a),\u989d\u5ea6\u6309\u53e5\u67c4\u4e0a\u7684\u5927\u5c0f\u7b97,
     * \u590d\u5236\u4e5f\u4ece\u8fd9\u4e2a\u53e5\u67c4\u8bfb\u3002\u610f\u5916\u7684\u9519\u8bef\u53ea\u8bb0\u5728 Orbit \u8fd9\u8fb9,\u4ea4\u51fa\u53bb\u7684\u53ea\u6709\u9519\u8bef\u7801\u548c\u4e00\u53e5\u8bdd,\u4e0d\u5e26 Orbit \u7684\u79c1\u6709\u8def\u5f84\u3002
     */
    override suspend fun share(file: File, name: String): String {
        val export = exporter ?: throw SandboxError("share_unavailable", "Saving files to Downloads is not available in this version.")
        val (within, rel) = withContext(Dispatchers.IO) { workspaceOf(file) }
            ?: throw SandboxError("path_outside_workspace", "Only files inside /workspace can be shared.", recoverable = true)
        val opened = withContext(Dispatchers.IO) { files.openRead(within, rel) }
        return opened.use { g ->
            val reserved = g.size
            quota.reserve(reserved)
            val shared = try {
                export(g, name)
            } catch (e: Throwable) {
                quota.release(reserved)
                throw mapExportError(e)
            }
            quota.settle(reserved, shared.size)
            onShared(shared)
            shared.savedAs
        }
    }

    private fun mapExportError(e: Throwable): Throwable = when (e) {
        is CancellationException, is SandboxError -> e
        is FileTooLarge -> SandboxError("file_too_large", "At most ${ShareRules.MAX_BYTES shr 20} MB can be shared.", recoverable = true)
        is Exception -> {
            Log.w(TAG, "export to Downloads failed", e)
            SandboxError("share_failed", "Saving to Downloads failed.", recoverable = true)
        }
        else -> e
    }

    /** \u6587\u4ef6\u6240\u5728\u7684\u90a3\u4e2a\u5de5\u4f5c\u533a\u76ee\u5f55(work/ \u4e0b\u7684\u7b2c\u4e00\u5c42)\u4e0e\u5de5\u4f5c\u533a\u91cc\u7684\u76f8\u5bf9\u8def\u5f84;\u4e0d\u5728\u4efb\u4f55\u5de5\u4f5c\u533a\u91cc\u4e3a null\u3002 */
    private fun workspaceOf(file: File): Pair<File, String>? {
        val work = dirs.work.canonicalFile
        val rel = file.canonicalFile.toRelativeString(work).takeIf { !it.startsWith("..") && it.isNotEmpty() && !File(it).isAbsolute } ?: return null
        val first = rel.substringBefore(File.separatorChar)
        return if (first == rel) null else File(work, first) to rel.substringAfter(File.separatorChar).replace(File.separatorChar, '/')
    }

    override fun freeBytes(): Long = dirs.root.takeIf { it.exists() }?.usableSpace ?: dirs.root.parentFile?.usableSpace ?: 0L

    fun workspaceBytes(key: WorkspaceKey): Long = workspaceBytes(key.wire)

    /** \u4e0d\u8ddf\u968f\u94fe\u63a5\u5730\u7d2f\u52a0;\u7f13\u5b58\u4e00\u5206\u949f,\u672c\u5de5\u4f5c\u533a\u8dd1\u8fc7\u547d\u4ee4\u540e\u4f5c\u5e9f\u3002 */
    override fun workspaceBytes(workspace: String): Long {
        val ws = dir(workspace)
        val cacheKey = ws.name
        val now = System.currentTimeMillis()
        sizes[cacheKey]?.takeIf { now - it.at < SIZE_CACHE_MS }?.let { return it.bytes }
        val bytes = treeBytes(ws.toPath())
        sizes[cacheKey] = SizeEntry(bytes, now)
        return bytes
    }

    /** \u7ecf\u5173\u53e3\u5728 .orbit/ \u91cc\u65b0\u5efa(\u4e0d\u8986\u76d6\u5df2\u6709\u7684);.orbit \u88ab\u6362\u6210\u94fe\u63a5\u7b49\u65f6\u629b\u51fa,\u4e0d\u5199\u4efb\u4f55\u4e1c\u897f\u3002 */
    @Synchronized
    override fun saveOutput(workspace: String, text: String): String {
        val root = dir(workspace).apply { mkdirs() }
        var next = (files.list(root, ".orbit").mapNotNull { OUT_NAME.matchEntire(it)?.groupValues?.get(1)?.toIntOrNull() }.maxOrNull() ?: 0) + 1
        repeat(100) {
            val rel = ".orbit/out-$next.txt"
            try {
                files.createNew(root, rel, under = ".orbit").use { it.write(text.toByteArray(Charsets.UTF_8)) }
                return "${SandboxPaths.WORKSPACE}/$rel"
            } catch (e: SandboxError) {
                if (e.code != WorkspaceFileGate.FILE_EXISTS) throw IOException("cannot save output: ${e.code}")
                next++
            }
        }
        throw IOException("cannot save output: too many files")
    }

    /** \u8bfb\u968f App \u6253\u5305\u7684\u90a3\u4efd\u6e05\u5355:\u6c99\u7bb1\u91cc\u7684\u90a3\u4efd\u547d\u4ee4\u6539\u5f97\u52a8,\u4e0d\u80fd\u4fe1\u3002 */
    override fun scriptManifest(skillPath: String): List<ScriptEntry> {
        val bytes = skillFiles()["$skillPath/scripts/manifest.json"] ?: return emptyList()
        return ScriptManifest.parse(bytes.toString(Charsets.UTF_8))
    }

    override suspend fun prepare() {
        try { sync() } catch (e: CancellationException) { throw e } catch (e: Exception) { Log.w(TAG, "skill sync failed", e) }
    }

    private val bundledClient: ByteArray? by lazy(clientScript)

    /** \u5df2\u5b89\u88c5\u7684\u6839\u6587\u4ef6\u7cfb\u7edf\u7248\u672c\u53ef\u80fd\u6ca1\u53d8\uff0c\u4f46 APK \u4e2d\u7684\u6865\u5ba2\u6237\u7aef\u5df2\u7ecf\u66f4\u65b0\u3002 */
    private fun syncClientScript() {
        val expected = bundledClient ?: return
        val rel = "usr/local/bin/orbit"
        val matches = runCatching {
            dirs.gate.openRead(dirs.rootfs, rel).use { it.size == expected.size.toLong() && it.read(0, expected.size).contentEquals(expected) }
        }.getOrDefault(false)
        if (!matches || !File(dirs.rootfs, rel).canExecute()) dirs.gate.replace(dirs.rootfs, rel, expected, mode = 493 /* 0755 */)
    }

    override suspend fun verifyScript(skillPath: String, file: String): Boolean {
        val rel = "$skillPath/$file"
        val expected = skillFiles()[rel] ?: return false
        if (withContext(Dispatchers.IO) { SkillsSync.matches(dirs, rel, expected) }) return true
        prepare()
        return withContext(Dispatchers.IO) { SkillsSync.matches(dirs, rel, expected) }
    }

    /** `orbit share` \u4e0e share_file \u8d70\u540c\u4e00\u5957\u8def\u5f84\u89c4\u5219\u3002 */
    private fun bridgeFor(workspace: String, network: Boolean, onProgress: (String) -> Unit, phone: PhoneCommandHandler?): SandboxBridge {
        return SandboxBridge(
        onProgress = onProgress,
        onShare = { path, name ->
            val (f, n) = withContext(Dispatchers.IO) { ShareRules.check(this@AndroidSandbox, workspace, path, name) }
            share(f, n)
        },
        info = {
            buildJsonObject { put("version", version); put("network", network); put("workspace", SandboxPaths.WORKSPACE) }
        },
        onPhone = phone?.let { handler -> { tool, args -> handler.call(tool, args) } },
        )
    }

    /**
     * \u542f\u52a8\u5668\u8d85\u65f6\u9000\u51fa\u7801\u662f 124,\u4f46\u547d\u4ee4\u81ea\u5df1\u4e5f\u53ef\u80fd\u4ee5 124 \u9000\u51fa,\u542f\u52a8\u5668\u4e0d\u53e6\u4f5c\u6807\u8bb0\u3002
     * \u6240\u4ee5\u53ea\u6709\u8dd1\u6ee1\u4e86\u65f6\u9650(\u7559 [TIMEOUT_SLACK_MS] \u4f59\u91cf)\u7684 124 \u624d\u7b97\u8d85\u65f6;\u63d0\u524d\u4ee5 124 \u9000\u51fa\u7684\u7167\u5b9e\u7b97\u547d\u4ee4\u7684\u9000\u51fa\u7801\u3002
     */
    internal fun launcherTimedOut(exitCode: Int, durationMs: Long, timeoutSec: Int): Boolean =
        exitCode == EXIT_TIMEOUT && durationMs >= timeoutSec * 1000L - TIMEOUT_SLACK_MS

    private fun standIns(): List<String> = dirs.procStandIns.list()?.sorted().orEmpty()

    /** \u8054\u7f51\u65f6\u628a\u5f53\u524d\u7f51\u7edc\u7684 DNS \u5199\u8fdb\u6839\u6587\u4ef6\u7cfb\u7edf:\u7ecf\u5173\u53e3\u6574\u4efd\u6362\u4e0a(\u6839\u6587\u4ef6\u7cfb\u7edf\u91cc\u7684\u4e1c\u897f\u547d\u4ee4\u6539\u5f97\u4e86,\u539f\u6765\u662f\u94fe\u63a5\u4e5f\u53ea\u662f\u88ab\u6362\u6389)\u3002 */
    private fun writeResolvConf() {
        val servers = runCatching(dnsServers).getOrNull().orEmpty().ifEmpty { FALLBACK_DNS }
        files.replace(dirs.rootfs, "etc/resolv.conf", servers.joinToString("") { "nameserver $it\n" }.toByteArray())
    }

    internal companion object {
        private val OUT_NAME = Regex("^out-(\\d+)\\.txt$")

        private fun versionOf(context: Context): String =
            runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull().orEmpty()

        internal fun dns(context: Context): List<String> {
            val cm = context.getSystemService(ConnectivityManager::class.java) ?: return emptyList()
            val lp = cm.getLinkProperties(cm.activeNetwork ?: return emptyList()) ?: return emptyList()
            return lp.dnsServers.mapNotNull { it.hostAddress }
        }

        internal fun treeBytes(root: Path): Long {
            if (!Files.isDirectory(root, LinkOption.NOFOLLOW_LINKS)) return 0
            var total = 0L
            Files.walkFileTree(root, object : SimpleFileVisitor<Path>() {
                override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
                    if (attrs.isRegularFile) total += attrs.size()
                    return FileVisitResult.CONTINUE
                }
                override fun visitFileFailed(file: Path, exc: IOException) = FileVisitResult.CONTINUE
            })
            return total
        }

        /**
         * \u5728\u4e13\u7528\u7ebf\u7a0b\u4e0a start(),\u5176\u4f59\u5728 IO \u7ebf\u7a0b:\u8bfb\u8f93\u51fa(\u4e0a\u9650 1 MB)\u3001\u7b49\u7ed3\u675f\u3002\u5230 [limitMs] \u4ecd\u6ca1\u7ed3\u675f\u5c31\u5f3a\u6740\u3002
         * \u534f\u7a0b\u53d6\u6d88\u65f6\u5148 SIGTERM(\u542f\u52a8\u5668\u6536\u5230\u540e\u6e05\u6389\u6574\u4e2a\u8fdb\u7a0b\u6811),[DESTROY_GRACE_MS] \u540e\u8fd8\u5728\u5c31 SIGKILL\u3002
         */
        internal suspend fun launch(
            cmd: List<String>, env: Map<String, String>, limitMs: Long,
            start: (ProcessBuilder) -> Process = ProcessBuilder::start,
        ): ProcOutcome {
            val begin = System.nanoTime()
            // \u542f\u52a8\u672c\u8eab\u4e0d\u53ef\u53d6\u6d88\u3002withContext \u628a\u7ed3\u679c\u4ea4\u56de\u539f\u534f\u7a0b\u65f6\u82e5\u5df2\u53d6\u6d88\u4f1a\u4e22\u6389\u7ed3\u679c,
            // \u6240\u4ee5\u8fdb\u7a0b\u5728\u5757\u91cc\u5c31\u8bb0\u4e0b\u6765:\u4e22\u4e86\u7ed3\u679c\u4e5f\u77e5\u9053\u8981\u6740\u8c01
            var started: Process? = null
            try {
                withContext(launcherThread + NonCancellable) {
                    started = start(ProcessBuilder(cmd).redirectErrorStream(true).apply {
                        environment().clear()
                        environment().putAll(env)
                    })
                }
            } catch (e: CancellationException) {
                started?.let(::abandon)
                throw e
            }
            val p = started!!
            // \u8bfb\u8f93\u51fa\u7528\u666e\u901a\u7ebf\u7a0b:\u963b\u585e\u7684 read \u53d6\u6d88\u4e0d\u4e86,\u653e\u5728\u534f\u7a0b\u91cc\u4f1a\u8ba9\u53d6\u6d88\u4e00\u76f4\u7b49\u4e0b\u53bb
            val collector = OutputCollector()
            val reader = thread(isDaemon = true, name = "orbit-sandbox-output") { runCatching { p.inputStream.use(collector::drain) } }
            try {
                // \u542f\u52a8\u671f\u95f4\u5df2\u88ab\u53d6\u6d88:\u5728\u8fd9\u91cc\u629b\u51fa,\u7531\u4e0b\u9762\u7684 catch \u6740\u6389\u521a\u8d77\u7684\u8fdb\u7a0b
                currentCoroutineContext().ensureActive()
                p.outputStream.close()
                val finished = runInterruptible(Dispatchers.IO) { p.waitFor(limitMs, TimeUnit.MILLISECONDS) }
                if (!finished) p.destroyForcibly()
                val code = runInterruptible(Dispatchers.IO) { p.waitFor() }
                // \u6b63\u5e38\u65f6\u542f\u52a8\u5668\u9000\u51fa\u524d\u5df2\u6e05\u6389\u6574\u4e2a\u8fdb\u7a0b\u6811,\u7ba1\u9053\u968f\u4e4b\u5173\u95ed;\u4e07\u4e00\u8fd8\u6709\u540e\u4ee3\u5360\u7740\u7ba1\u9053,\u4e0d\u65e0\u9650\u7b49
                runInterruptible(Dispatchers.IO) { reader.join(READER_GRACE_MS) }
                // \u8fd8\u6709\u540e\u4ee3\u5360\u7740\u7ba1\u9053:\u5173\u6389\u6211\u4eec\u8fd9\u4e00\u7aef,\u8bfb\u7ebf\u7a0b\u968f\u4e4b\u7ed3\u675f
                if (reader.isAlive) runCatching { p.inputStream.close() }
                val (bytes, dropped) = collector.snapshot()
                return ProcOutcome(code, bytes, dropped, !finished, (System.nanoTime() - begin) / 1_000_000)
            } catch (e: CancellationException) {
                abandon(p)
                throw e
            }
        }

        /** \u5148 SIGTERM(\u542f\u52a8\u5668\u6536\u5230\u540e\u6e05\u6389\u6574\u4e2a\u8fdb\u7a0b\u6811),[DESTROY_GRACE_MS] \u540e\u8fd8\u5728\u5c31 SIGKILL\u3002 */
        private fun abandon(p: Process) {
            p.destroy()
            thread(isDaemon = true, name = "orbit-sandbox-reaper") { if (!p.waitFor(DESTROY_GRACE_MS, TimeUnit.MILLISECONDS)) p.destroyForcibly() }
        }
    }
}

/** \u5148 SIGTERM \u542f\u52a8\u5668(\u5b83\u4f1a\u6e05\u6389\u6574\u68f5\u8fdb\u7a0b\u6811),[DESTROY_GRACE_MS] \u5185\u6ca1\u9000\u5c31 SIGKILL;\u963b\u585e\u7740\u7b49\u5230\u8fdb\u7a0b\u6ca1\u4e86\u3002 */
private fun stopNow(p: Process) {
    runCatching { p.outputStream.close() }
    p.destroy()
    if (!p.waitFor(DESTROY_GRACE_MS, TimeUnit.MILLISECONDS)) {
        p.destroyForcibly()
        p.waitFor(DESTROY_GRACE_MS, TimeUnit.MILLISECONDS)
    }
}

/** [AndroidSandbox.openProcess] \u7684\u957f\u9a7b\u8fdb\u7a0b:\u5173\u95ed\u65f6\u5148 SIGTERM \u542f\u52a8\u5668(\u5b83\u4f1a\u6e05\u6389\u6574\u68f5\u8fdb\u7a0b\u6811),\u518d\u515c\u5e95 SIGKILL,\u5e76\u4ea4\u8fd8\u79df\u7ea6\u3002 */
private class SandboxProcessHandle(
    private val process: Process,
    private val lease: com.orbit.assistant.core.workspace.SandboxTree.Lease,
) : SandboxProcess {
    override val stdin: java.io.OutputStream get() = process.outputStream
    override val stdout: java.io.InputStream get() = process.inputStream
    override val stderr: java.io.InputStream get() = process.errorStream

    override fun close() {
        runCatching { process.outputStream.close() }
        runCatching { process.destroy() }
        // \u8fdb\u7a0b\u6811\u9000\u5e72\u51c0\u4e86\u624d\u4ea4\u8fd8\u79df\u7ea6:\u8fd8\u5728\u5199\u5de5\u4f5c\u533a\u7684\u8fdb\u7a0b\u4e0d\u8be5\u548c\u91cd\u7f6e\u649e\u4e0a(\u91cd\u7f6e\u4f1a\u5148\u6536\u56de\u3001\u81ea\u5df1\u505c\u8fdb\u7a0b,\u4e0d\u7b49\u8fd9\u91cc)
        thread(isDaemon = true, name = "orbit-sandbox-stdio-reaper") {
            try {
                if (!process.waitFor(DESTROY_GRACE_MS, TimeUnit.MILLISECONDS)) process.destroyForcibly()
            } finally {
                lease.close()
            }
        }
        runCatching { process.inputStream.close() }
        runCatching { process.errorStream.close() }
    }
}

/** \u5173\u95ed\u65f6\u5148 SIGTERM \u542f\u52a8\u5668\uff0c\u518d\u515c\u5e95 SIGKILL\u3002\u7b49\u5f85\u7ebf\u7a0b\u5728\u8fdb\u7a0b\u9000\u51fa\u540e\u4ea4\u8fd8\u79df\u7ea6\u3002 */
private class SandboxShellHandle(
    private val process: Process,
    override val exited: Deferred<Int>,
    override val revoked: StateFlow<Boolean>,
    private val sizeFile: File,
) : SandboxShell {
    override val input: java.io.OutputStream get() = process.outputStream
    override val output: java.io.InputStream get() = process.inputStream

    override fun resize(cols: Int, rows: Int) {
        if (cols !in 1..1000 || rows !in 1..1000) return
        synchronized(sizeFile) {
            if (process.isAlive) runCatching { sizeFile.writeText("$cols $rows") }
        }
    }

    override fun close() {
        // Android's destroy() signals the process before closing its pipes, but it can
        // still wait on a writer during stream cleanup. Arm the watchdog before calling it.
        thread(isDaemon = true, name = "orbit-terminal-reaper") {
            if (!process.waitFor(DESTROY_GRACE_MS, TimeUnit.MILLISECONDS)) process.destroyForcibly()
        }
        runCatching { process.destroy() }
        runCatching { process.outputStream.close() }
        runCatching { process.inputStream.close() }
    }
}
