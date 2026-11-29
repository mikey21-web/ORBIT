package com.orbit.assistant.cap.sandbox

import android.content.Context
import com.orbit.assistant.core.workspace.WorkspaceFileGate
import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption
import java.security.MessageDigest
import com.orbit.assistant.core.workspace.SandboxTree
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * \u6c99\u7bb1\u5728\u5bbf\u4e3b\u4e0a\u7684\u76ee\u5f55:`files/sandbox/` \u4e0b\u7684\u6839\u6587\u4ef6\u7cfb\u7edf\u3001\u5de5\u4f5c\u533a\u3001\u6280\u80fd\u3001/proc \u66ff\u8eab;PRoot \u7684\u4e34\u65f6\u76ee\u5f55\u5728\u7f13\u5b58\u91cc;
 * \u53ef\u6267\u884c\u6587\u4ef6\u53ea\u5728 [nativeDir](\u5b89\u5353 10 \u8d77\u6570\u636e\u76ee\u5f55\u91cc\u7684\u6587\u4ef6\u4e0d\u80fd execve)\u3002
 */
class SandboxDirs internal constructor(
    val root: File, val tmp: File, val nativeDir: File,
    /** \u5bbf\u4e3b\u4fa7\u8bfb\u5199\u8fd9\u4e9b\u76ee\u5f55(\u6c99\u7bb1\u78b0\u5f97\u5230)\u90fd\u8fc7\u5b83;\u624b\u673a\u4e0a\u662f [AndroidFdSys.gate],JVM \u6d4b\u8bd5\u4f20\u6309\u8def\u5f84\u7684\u90a3\u4efd\u3002 */
    val gate: WorkspaceFileGate,
    /** \u5f80\u8fd9\u68f5\u6811\u91cc\u5199\u90fd\u5148\u62ff\u5b83\u7684\u8bb8\u53ef;\u624b\u673a\u4e0a\u662f\u8fdb\u7a0b\u91cc\u90a3\u4e00\u4efd([SandboxOwner]),\u6d4b\u8bd5\u81ea\u5df1\u7ed9\u4e00\u4efd\u3002\u4e0d\u8bbe\u9ed8\u8ba4:\u79c1\u6709\u7684\u4e00\u4efd\u9501\u4e0d\u4f4f\u522b\u4eba\u3002 */
    val tree: SandboxTree,
) {
    constructor(context: Context) : this(
        File(context.filesDir, "sandbox"), File(context.cacheDir, "proot-tmp"), File(context.applicationInfo.nativeLibraryDir),
        AndroidFdSys.gate, SandboxOwner.of(context).sandboxTree,
    )

    val rootfs: File get() = File(root, "rootfs")
    val work: File get() = File(root, "work")
    val skills: File get() = File(root, "skills")
    val procStandIns: File get() = File(root, "proc")
    /** \u5404\u5de5\u4f5c\u533a\u5171\u4eab\u3001\u6c99\u7bb1\u53ef\u5199\u7684 MCP \u5305\u7f13\u5b58(\u88c5\u597d\u7684 npm/pypi \u5305,\u975e\u7528\u6237\u6570\u636e)\u3002 */
    val mcpCache: File get() = File(root, "mcp-cache")

    /** \u4e00\u4e2a\u5de5\u4f5c\u533a\u5bf9\u5e94\u4e00\u4e2a\u76ee\u5f55:\u9879\u76ee\u4e3a `p-<ID>`,\u5bf9\u8bdd\u4e3a `c-<ID>` \u6216 `h-<\u54c8\u5e0c>`(\u4e0e `p-` \u6c38\u4e0d\u649e\u540d)\u3002 */
    fun workspace(key: WorkspaceKey): File = File(work, dirName(key))

    fun lib(name: String): File = File(nativeDir, name)

    /**
     * \u5220\u3001\u6362\u6c99\u7bb1\u91cc\u7684\u547d\u4ee4\u5199\u5f97\u5230\u7684\u6574\u68f5\u76ee\u5f55(\u5de5\u4f5c\u533a\u3001\u8fd0\u884c\u73af\u5883)\u90fd\u7ecf\u8fd9\u91cc:\u62ff\u7740 [tree] \u7684\u72ec\u5360\u8bb8\u53ef\u5728 IO \u7ebf\u7a0b\u91cc\u505a,
     * \u7b49\u5728\u8dd1\u7684\u547d\u4ee4\u548c\u522b\u7684\u5199\u5165\u90fd\u7ed3\u675f\u624d\u5f00\u59cb,\u505a\u5b8c\u4e4b\u524d\u65b0\u7684\u547d\u4ee4\u3001\u5bfc\u5165\u4e5f\u7b49\u7740,\u514d\u5f97\u4e00\u8fb9\u5220\u4e00\u8fb9\u6709\u4eba\u5f80\u91cc\u5199\u3002
     * \u4ee3\u4ef7:\u5220\u4e00\u4e2a\u5927\u76ee\u5f55\u8981\u591a\u4e45,\u6240\u6709\u5bf9\u8bdd\u7684\u6c99\u7bb1\u547d\u4ee4\u5c31\u8981\u7b49\u591a\u4e45\u3002\u7b49\u8bb8\u53ef\u65f6\u60c5\u51b5\u53ef\u80fd\u53d8\u4e86(\u6bd4\u5982\u5bf9\u8bdd\u53c8\u6709\u4e86\u4efb\u52a1),
     * \u8981\u770b\u7684\u6761\u4ef6\u5728 [block] \u91cc\u62ff\u5230\u8bb8\u53ef\u540e\u518d\u67e5\u3002
     */
    suspend fun <T> exclusiveWrite(block: suspend () -> T): T = tree.exclusive { withContext(Dispatchers.IO) { block() } }

    /** \u5220\u6389 [key] \u5bf9\u5e94\u7684\u6574\u4e2a\u5de5\u4f5c\u533a(\u6309\u53e5\u67c4\u5220\u3001\u4e0d\u8ddf\u8fdb\u94fe\u63a5,\u89c1 [exclusiveWrite])\u3002 */
    suspend fun deleteWorkspace(key: WorkspaceKey) = deleteWorkDir(workspace(key).name)

    /**
     * \u5220\u6389 `work/` \u4e0b\u540d\u4e3a [dirName] \u7684\u5de5\u4f5c\u533a\u3002\u672c\u6765\u5c31\u6ca1\u6709(\u6ca1\u5f80\u91cc\u5199\u8fc7\u4e1c\u897f)\u65f6\u76f4\u63a5\u8fd4\u56de,\u4e0d\u62ff\u72ec\u5360\u8bb8\u53ef:
     * \u62ff\u72ec\u5360\u8bb8\u53ef\u8981\u6536\u56de\u6240\u6709\u79df\u7ea6([SandboxTree.lease]),\u522b\u7684\u5bf9\u8bdd\u5f00\u7740\u7684\u7ec8\u7aef\u3001\u5728\u8dd1\u7684 stdio MCP server \u90fd\u4f1a\u88ab\u505c\u6389,\u800c\u8fd9\u91cc\u4ec0\u4e48\u4e5f\u4e0d\u7528\u5220\u3002
     * \u8fd9\u4e00\u67e5\u5728\u8bb8\u53ef\u4e4b\u5916:\u5df2\u7ecf\u62ff\u5230\u5171\u4eab\u8bb8\u53ef\u3001\u8fd8\u6ca1\u5efa\u51fa\u76ee\u5f55\u7684\u5199\u5165(\u547d\u4ee4\u3001\u5bfc\u5165\u9644\u4ef6\u3001\u5b58\u5c4f\u5e55)\u4e0d\u518d\u7b49\u5b83\u505a\u5b8c,
     * \u5b83\u5efa\u51fa\u7684\u5de5\u4f5c\u533a\u4f1a\u7559\u4e0b\u6765,\u5728\u8bbe\u7f6e\u7684\u300c\u5df2\u7528\u7a7a\u95f4\u300d\u91cc\u5217\u6210\u300c\u5df2\u5220\u9664\u7684\u5bf9\u8bdd\u300d,\u53ef\u4ee5\u6e05\u6389\u3002
     */
    suspend fun deleteWorkDir(dirName: String) {
        if (withContext(Dispatchers.IO) { !Files.exists(File(work, dirName).toPath(), LinkOption.NOFOLLOW_LINKS) }) return
        exclusiveWrite { gate.deleteTree(work, dirName) }
    }

    /**
     * \u7ed1\u5b9a\u524d\u628a\u8981\u7ed1\u7684\u76ee\u5f55\u90fd\u5efa\u597d:\u6e90\u76ee\u5f55\u4e0d\u5b58\u5728\u65f6 PRoot \u4f1a\u5f80\u6807\u51c6\u9519\u8bef\u5199\u4e00\u53e5\u8b66\u544a,
     * \u800c\u6807\u51c6\u9519\u8bef\u5e76\u8fdb\u4e86\u547d\u4ee4\u8f93\u51fa,\u6a21\u578b\u4f1a\u770b\u5230\u3002\u6280\u80fd\u76ee\u5f55\u8fd8\u6ca1\u540c\u6b65\u65f6\u5c31\u662f\u7a7a\u76ee\u5f55\u3002
     */
    fun ensureBindSources(workspace: File) {
        for (d in listOf(workspace, skills, tmp, mcpCache)) d.mkdirs()
    }

    private fun dirName(key: WorkspaceKey): String = when (key) {
        is WorkspaceKey.Project -> "p-${key.id}"
        is WorkspaceKey.Conversation -> conversationDirName(key.id)
    }

    private fun conversationDirName(id: String): String =
        if (SAFE_ID.matches(id)) "c-$id"
        else "h-" + MessageDigest.getInstance("SHA-256").digest(id.toByteArray()).joinToString("") { "%02x".format(it) }.take(32)

    private companion object {
        val SAFE_ID = Regex("^[A-Za-z0-9_-]{1,100}$")
    }
}
