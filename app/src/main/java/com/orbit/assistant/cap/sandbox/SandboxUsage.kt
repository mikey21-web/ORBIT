package com.orbit.assistant.cap.sandbox

import com.orbit.assistant.chat.ConversationSummary
import com.orbit.assistant.chat.Project
import java.nio.file.Files

/**
 * \u4e00\u4e2a\u5de5\u4f5c\u533a(\u5bf9\u8bdd\u6216\u9879\u76ee)\u5360\u4e86\u591a\u5c11:[dirName] \u662f\u5b83\u5728 `work/` \u4e0b\u7684\u76ee\u5f55\u540d;[conversationId]\u3001[projectId]\u3001[title]
 * \u6807\u8bc6\u5b83\u6240\u5c5e\u7684\u5bf9\u8bdd\u6216\u9879\u76ee(\u90fd\u5df2\u5220\u6389\u3001\u8ba4\u4e0d\u51fa\u6765\u65f6\u4e3a null);[busy] \u4e3a true \u65f6\u6709\u4efb\u52a1\u5728\u8dd1\u6216\u6392\u961f,\u4e0d\u80fd\u6e05\u3002
 */
data class WorkspaceUsage(
    val dirName: String,
    val conversationId: String?,
    val title: String?,
    val bytes: Long,
    val busy: Boolean,
    val projectId: String? = null,
)

/** \u6587\u4ef6\u4e0e\u8ba1\u7b97\u73af\u5883\u5360\u7684\u7a7a\u95f4:\u8fd0\u884c\u73af\u5883\u3001\u6280\u80fd\u3001\u5404\u5de5\u4f5c\u533a(\u5927\u7684\u5728\u524d)\u3002 */
data class SandboxUsage(val runtime: Long, val skills: Long, val workspaces: List<WorkspaceUsage>) {
    val workspacesTotal: Long get() = workspaces.sumOf { it.bytes }
    val total: Long get() = runtime + skills + workspacesTotal
}

/**
 * \u8bfb\u3001\u6e05\u5404\u5bf9\u8bdd/\u9879\u76ee\u7684\u5de5\u4f5c\u533a\u3002\u5927\u5c0f\u6309\u76ee\u5f55\u6811\u91cc\u7684\u666e\u901a\u6587\u4ef6\u7b97,\u4e0d\u8ddf\u8fdb\u94fe\u63a5(\u5de5\u4f5c\u533a\u91cc\u7684\u547d\u4ee4\u80fd\u5efa\u94fe\u63a5,\u6307\u5230\u54ea\u90fd\u4e0d\u7b97\u8fdb\u6765);
 * \u6e05\u7684\u65f6\u5019\u7ecf\u6587\u4ef6\u95f8\u95e8\u6309\u53e5\u67c4\u5220\u3001\u4e0d\u8ddf\u8fdb\u94fe\u63a5,\u62ff\u7740\u6811\u9501\u7684\u72ec\u5360\u8bb8\u53ef([SandboxDirs.exclusiveWrite])\u3001\u548c\u547d\u4ee4\u53ca\u5176\u4ed6\u5199\u5165\u4e92\u65a5;
 * \u6240\u5c5e\u5bf9\u8bdd\u6216\u9879\u76ee\u6709\u4efb\u52a1\u5728\u8dd1\u6216\u6392\u961f\u65f6\u4e0d\u6e05([active]),\u514d\u5f97\u5220\u6389\u4efb\u52a1\u6b63\u5728\u7528\u7684\u6587\u4ef6\u3002\u8fd0\u884c\u73af\u5883\u548c\u6280\u80fd\u968f App \u81ea\u5e26,\u4e0d\u5728\u8fd9\u91cc\u6e05\u3002
 */
class SandboxUsageReader(
    private val dirs: SandboxDirs,
    /** \u5b58\u7740\u7684\u5bf9\u8bdd(\u7f16\u53f7\u3001\u6807\u9898\u548c\u6240\u5c5e\u9879\u76ee)\u3002 */
    private val conversations: () -> List<ConversationSummary>,
    /** \u6709\u4efb\u52a1\u5728\u8dd1\u6216\u6392\u961f\u7684\u5bf9\u8bdd\u3002 */
    private val active: () -> Collection<String>,
    /** \u5b58\u7740\u7684\u9879\u76ee\u5217\u8868(\u7f16\u53f7\u548c\u540d\u5b57)\u3002 */
    private val projects: () -> List<Project> = { emptyList() },
    private val resolveWorkspace: ((String) -> WorkspaceKey)? = null,
) {
    /** \u8bfb\u4e00\u904d\u78c1\u76d8;\u5de5\u4f5c\u533a\u53ef\u80fd\u6709\u5f88\u591a\u6587\u4ef6,\u8981\u5728\u540e\u53f0\u7ebf\u7a0b\u8c03\u3002 */
    fun read(): SandboxUsage {
        val projList = projects()
        val projIds = projList.map { it.id }.toSet()
        val projByDir = projList.associateBy { dirs.workspace(WorkspaceKey.Project(it.id)).name }
        val convList = conversations()
        val convByDir = convList
            .filter { it.projectId == null || it.projectId !in projIds }
            .associateBy { dirs.workspace(WorkspaceKey.Conversation(it.id)).name }
        val busy = busyDirs(convList, projIds)
        val workspaces = dirs.work.listFiles().orEmpty().filter { !Files.isSymbolicLink(it.toPath()) && it.isDirectory }.map { dir ->
            val p = projByDir[dir.name]
            if (p != null) {
                WorkspaceUsage(dir.name, conversationId = null, p.name, AndroidSandbox.treeBytes(dir.toPath()), dir.name in busy, projectId = p.id)
            } else {
                val c = convByDir[dir.name]
                WorkspaceUsage(dir.name, c?.id, c?.title, AndroidSandbox.treeBytes(dir.toPath()), dir.name in busy)
            }
        }.sortedByDescending { it.bytes }
        return SandboxUsage(AndroidSandbox.treeBytes(dirs.rootfs.toPath()), AndroidSandbox.treeBytes(dirs.skills.toPath()), workspaces)
    }

    /** \u6e05\u6389 `work/` \u4e0b\u540d\u4e3a [dirName] \u7684\u5de5\u4f5c\u533a;\u6709\u4efb\u52a1\u5728\u8dd1\u65f6\u4e0d\u6e05,\u8fd4\u56de false\u3002 */
    suspend fun clear(dirName: String): Boolean = dirs.exclusiveWrite {
        // \u7b49\u6811\u8bb8\u53ef\u548c\u5207\u5230 IO \u90fd\u53ef\u80fd\u6302\u8d77:\u62ff\u5230\u4ee5\u540e\u518d\u67e5,\u4e0d\u4f7f\u7528\u7b49\u5f85\u524d\u7684\u5fd9\u788c\u5feb\u7167\u3002
        if (dirName in busyDirs()) return@exclusiveWrite false
        dirs.deleteWorkDir(dirName)
        true
    }

    /** \u6e05\u6389\u6240\u6709\u6ca1\u5728\u7528\u7684\u5de5\u4f5c\u533a;\u8fd4\u56de\u56e0\u4e3a\u6709\u4efb\u52a1\u5728\u8dd1\u800c\u7559\u4e0b\u7684\u4e2a\u6570\u3002 */
    suspend fun clearAll(): Int = dirs.exclusiveWrite {
        val names = dirs.work.listFiles().orEmpty().map { it.name }
        var busy = 0
        for (name in names) {
            // \u524d\u9762\u7684\u5de5\u4f5c\u533a\u53ef\u80fd\u5220\u5f88\u4e45:\u6bcf\u4e2a\u5de5\u4f5c\u533a\u5220\u9664\u524d\u90fd\u91cd\u65b0\u67e5\u3002
            if (name in busyDirs()) busy++
            else runCatching { dirs.deleteWorkDir(name) }
        }
        busy
    }

    private fun busyDirs(
        convList: List<ConversationSummary> = conversations(),
        projIds: Set<String> = projects().map { it.id }.toSet(),
    ): Set<String> {
        val resolver = resolveWorkspace
        if (resolver != null) {
            return active().map { dirs.workspace(resolver(it)).name }.toSet()
        }
        val projectOfConv = convList.associate { it.id to it.projectId }
        return active().map { convId ->
            val key = projectOfConv[convId]?.takeIf { it in projIds }?.let(WorkspaceKey::Project)
                ?: WorkspaceKey.Conversation(convId)
            dirs.workspace(key).name
        }.toSet()
    }
}
