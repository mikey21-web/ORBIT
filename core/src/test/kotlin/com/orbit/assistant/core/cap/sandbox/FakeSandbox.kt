package com.orbit.assistant.core.cap.sandbox

import java.io.File
import java.nio.file.Files
import com.orbit.assistant.core.workspace.NioFdSys
import com.orbit.assistant.core.workspace.SandboxPaths
import com.orbit.assistant.core.learn.knowledge.ScriptEntry
import com.orbit.assistant.core.workspace.WorkspaceFileGate
import com.orbit.assistant.core.workspace.SandboxTree

/** \u5bbf\u4e3b\u76ee\u5f55\u653e\u5728\u4e34\u65f6\u76ee\u5f55\u91cc\u7684\u6c99\u7bb1;\u547d\u4ee4\u4e0d\u771f\u8dd1,\u6309 [next] \u56de\u7ed3\u679c\u5e76\u8bb0\u4e0b\u6536\u5230\u7684\u53c2\u6570\u3002 */
class FakeSandbox(var status: SandboxStatus = SandboxStatus.Ready(network = false)) : SandboxPort {
    class Run(val workspace: String, val argv: List<String>, val cwd: String?, val timeoutMs: Long)

    override val tree = SandboxTree()
    val root: File = Files.createTempDirectory("fake-sandbox").toFile()
    val skillsDir = File(root, "skills").apply { mkdirs() }
    val runs = mutableListOf<Run>()
    var phoneHandler: PhoneCommandHandler? = null
    val shared = mutableListOf<Pair<File, String>>()
    var next: (Run) -> CommandResult = { CommandResult(0, false, false, 10, "", 0, false) }
    var free: Long = 10L shl 30
    var used: Long = 0
    val manifests = mutableMapOf<String, List<ScriptEntry>>()
    private var outputs = 0

    fun workspaceDir(ws: String) = File(root, "work/$ws").apply { mkdirs() }

    override fun status() = status

    /** awaitReady \u4e4b\u540e\u7684\u72b6\u6001(\u6a21\u62df\u540e\u53f0\u51c6\u5907\u597d\u4e86\u6216\u5931\u8d25\u4e86);null = \u4e0d\u53d8\u3002 */
    var afterWait: SandboxStatus? = null
    var waits = 0

    override suspend fun awaitReady(timeoutMs: Long): SandboxStatus {
        waits++
        afterWait?.let { status = it }
        return status
    }

    override suspend fun run(workspace: String, argv: List<String>, cwd: String?, timeoutMs: Long, onProgress: (String) -> Unit): CommandResult {
        val r = Run(workspace, argv, cwd, timeoutMs)
        runs += r
        return next(r)
    }

    override suspend fun runWithPhone(workspace: String, argv: List<String>, cwd: String?, timeoutMs: Long,
        onProgress: (String) -> Unit, phone: PhoneCommandHandler?): CommandResult {
        phoneHandler = phone
        return run(workspace, argv, cwd, timeoutMs, onProgress)
    }

    override fun hostPath(workspace: String, sandboxPath: String, forWrite: Boolean): File? {
        val p = SandboxPaths.normalize(sandboxPath) ?: return null
        return when {
            SandboxPaths.isWritable(p) -> SandboxPaths.resolveHost(workspaceDir(workspace), p.removePrefix(SandboxPaths.WORKSPACE).trimStart('/'))
            forWrite -> null
            else -> SandboxPaths.resolveHost(skillsDir, p.removePrefix(SandboxPaths.SKILLS).trimStart('/'))
        }
    }

    override val files = WorkspaceFileGate(NioFdSys)

    override fun hostRoot(workspace: String, normalized: String, forWrite: Boolean): Pair<File, String>? = when {
        SandboxPaths.isWritable(normalized) -> workspaceDir(workspace) to normalized.removePrefix(SandboxPaths.WORKSPACE).trimStart('/')
        forWrite -> null
        else -> skillsDir to normalized.removePrefix(SandboxPaths.SKILLS).trimStart('/')
    }

    override suspend fun share(file: File, name: String): String { shared += file to name; return "Download/Orbit/$name" }
    override fun freeBytes() = free
    override fun workspaceBytes(workspace: String) = used

    override fun saveOutput(workspace: String, text: String): String {
        val rel = ".orbit/out-${++outputs}.txt"
        val f = SandboxPaths.resolveHost(workspaceDir(workspace), rel) ?: throw java.io.IOException("$rel escapes the workspace")
        f.parentFile.mkdirs()
        f.writeText(text)
        return "${SandboxPaths.WORKSPACE}/.orbit/out-$outputs.txt"
    }

    override fun scriptManifest(skillPath: String): List<ScriptEntry> = manifests[skillPath].orEmpty()

    var prepares = 0
    /** \u4e0e\u6253\u5305\u7684\u90a3\u4efd\u4e0d\u4e00\u81f4(\u4e14\u6062\u590d\u4e0d\u4e86)\u7684\u811a\u672c:"<\u6280\u80fd>/<\u6587\u4ef6>"\u3002 */
    val tampered = mutableSetOf<String>()
    override suspend fun prepare() { prepares++ }
    override suspend fun verifyScript(skillPath: String, file: String) = "$skillPath/$file" !in tampered
}
