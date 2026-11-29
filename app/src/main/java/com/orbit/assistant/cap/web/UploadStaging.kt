package com.orbit.assistant.cap.web

import com.orbit.assistant.core.workspace.SandboxError
import com.orbit.assistant.core.workspace.SandboxPaths
import com.orbit.assistant.core.workspace.WorkspaceFileGate
import java.io.File
import java.util.UUID

/**
 * \u7f51\u9875\u4e0a\u4f20\u7684\u4e2d\u8f6c\u533a:\u5de5\u4f5c\u533a\u91cc\u7684\u6587\u4ef6\u7ecf [gate] \u6253\u5f00\u4e00\u6b21\u3001\u5728\u53e5\u67c4\u4e0a\u6838\u5b9e,\u4ece\u8fd9\u4e2a\u53e5\u67c4\u590d\u5236\u5230 [root]/<\u968f\u673a>/ \u4e0b\u3002
 * [root] \u5728 App \u79c1\u6709\u7684\u7f13\u5b58\u76ee\u5f55\u91cc,\u6c99\u7bb1\u78b0\u4e0d\u5230;\u4ea4\u7ed9\u9875\u9762\u7684\u53ea\u6709\u8fd9\u4efd\u526f\u672c,\u68c0\u67e5\u4e4b\u540e\u5de5\u4f5c\u533a\u91cc\u518d\u600e\u4e48\u6362\u6587\u4ef6\u4e5f\u5f71\u54cd\u4e0d\u5230\u3002
 */
class UploadStaging(
    private val root: File,
    private val gate: WorkspaceFileGate,
    private val maxFileBytes: Long = 100L shl 20,
    private val maxTotalBytes: Long = 200L shl 20,
) {
    /** \u4e00\u6b21\u4e0a\u4f20\u7684\u526f\u672c:[dir] \u6574\u4e2a\u76ee\u5f55\u7528\u5b8c\u5373\u5220\u3002 */
    class Staged(val dir: File, val files: List<File>)

    sealed interface Result {
        class Ok(val staged: Staged) : Result
        /** [error]:path_outside_workspace\u3001file_not_found\u3001linked_file\u3001file_too_large\u3002 */
        class Refused(val error: String, val path: String) : Result
    }

    fun stage(workspaceDir: File, paths: List<String>): Result {
        val dir = File(root, UUID.randomUUID().toString())
        val out = mutableListOf<File>()
        var total = 0L
        try {
            for ((i, p) in paths.withIndex()) {
                val rel = SandboxPaths.normalize(p)?.takeIf(SandboxPaths::isWritable)?.removePrefix(SandboxPaths.WORKSPACE)?.trimStart('/')
                    ?.takeIf { it.isNotEmpty() } ?: return refuse(dir, "path_outside_workspace", p)
                val g = try { gate.openRead(workspaceDir, rel) } catch (e: SandboxError) { return refuse(dir, codeOf(e), p) }
                g.use {
                    if (g.size > maxFileBytes || total + g.size > maxTotalBytes) return refuse(dir, FILE_TOO_LARGE, p)
                    // \u6bcf\u4e2a\u6587\u4ef6\u4e00\u5c42\u76ee\u5f55:\u4e0d\u540c\u76ee\u5f55\u91cc\u7684\u540c\u540d\u6587\u4ef6\u5404\u81ea\u4fdd\u7559\u539f\u540d
                    val target = File(File(dir, i.toString()).apply { mkdirs() }, g.name)
                    var copied = 0L
                    target.outputStream().use { o ->
                        val input = g.input()
                        val buf = ByteArray(64 * 1024)
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            copied += n
                            // \u6838\u5b9e\u4e4b\u540e\u6587\u4ef6\u53c8\u53d8\u5927\u4e86:\u7167\u6837\u6309\u4e0a\u9650\u7b97
                            if (copied > maxFileBytes || total + copied > maxTotalBytes) return refuse(dir, FILE_TOO_LARGE, p)
                            o.write(buf, 0, n)
                        }
                    }
                    total += copied
                    out += target
                }
            }
        } catch (e: Exception) {
            dir.deleteRecursively()
            throw e
        }
        return Result.Ok(Staged(dir, out))
    }

    fun delete(staged: Staged) {
        staged.dir.deleteRecursively()
    }

    /** \u5220\u6389\u5168\u90e8\u526f\u672c(\u542f\u52a8\u65f6\u6e05\u4e0a\u6b21\u8fdb\u7a0b\u7559\u4e0b\u7684)\u3002 */
    fun clear() {
        root.deleteRecursively()
    }

    private fun refuse(dir: File, error: String, path: String): Result {
        dir.deleteRecursively()
        return Result.Refused(error, path)
    }

    private fun codeOf(e: SandboxError) = when (e.code) {
        WorkspaceFileGate.OUTSIDE -> "path_outside_workspace"
        WorkspaceFileGate.LINKED_FILE -> WorkspaceFileGate.LINKED_FILE
        else -> "file_not_found"
    }

    companion object {
        const val FILE_TOO_LARGE = "file_too_large"
        /** \u7f13\u5b58\u76ee\u5f55\u4e0b\u7684\u4e2d\u8f6c\u533a;FileProvider \u53ea\u5f00\u653e\u8fd9\u4e00\u4e2a\u76ee\u5f55(res/xml/web_files.xml)\u3002 */
        const val DIR = "webupload"
    }
}
