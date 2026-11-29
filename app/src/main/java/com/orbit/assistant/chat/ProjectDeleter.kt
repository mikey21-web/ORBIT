package com.orbit.assistant.chat

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.CoroutineContext

/** \u5220\u6389\u4e00\u4e2a\u9879\u76ee\u4f1a\u8fde\u5e26\u4ec0\u4e48:\u6709\u591a\u5c11\u6761\u5bf9\u8bdd\u3001\u591a\u5c11\u4e2a\u8fd0\u884c\u4e2d\u6216\u6392\u961f\u4e2d\u7684\u4efb\u52a1\u3001\u4ee5\u53ca\u7ed1\u5728\u8fd9\u4e9b\u5bf9\u8bdd\u4e0a\u7684\u5b9a\u65f6\u4efb\u52a1\u6570(\u5b9a\u65f6\u8ba1\u5212\u4fdd\u7559)\u3002 */
data class ProjectDeleteImpact(val conversations: Int, val runningTasks: Int, val schedules: Int)

/**
 * \u5220\u6389\u4e00\u4e2a\u9879\u76ee:\u505c\u6389\u9879\u76ee\u5185\u6240\u6709\u5bf9\u8bdd\u5728\u8dd1\u6216\u6392\u961f\u7684\u4efb\u52a1\u5e76\u7b49\u5b83\u4eec\u6536\u5c3e,\u5220\u9664\u9879\u76ee\u5185\u5bf9\u8bdd\u5386\u53f2\u548c\u9879\u76ee\u5b9a\u4e49,
 * \u7136\u540e\u5220\u9664\u9879\u76ee\u5171\u4eab\u5de5\u4f5c\u533a(`p-<projectId>`)\u5e76\u6e05\u7406\u5bf9\u5e94\u5bfc\u5165\u8bb0\u5f55\u3002\u5b9a\u65f6\u8ba1\u5212\u4fdd\u7559\u3002
 */
class ProjectDeleter(
    private val projects: ProjectStore,
    private val conversations: ConversationStore,
    private val active: StateFlow<List<String>>,
    private val cancelTasks: (conversationId: String) -> Unit,
    private val schedulesOf: (conversationId: String) -> List<String>,
    private val deleteProjectWorkspace: suspend (projectId: String) -> Unit,
    private val stopWaitMs: Long = 15_000,
    private val io: CoroutineContext = Dispatchers.IO,
    private val forgetRemoteTasks: (String) -> Unit = {},
    private val onDeleted: suspend (projectId: String, conversationIds: List<String>) -> Unit = { _, _ -> },
) {
    fun impact(projectId: String): ProjectDeleteImpact {
        val memberIds = memberConversationIds(projectId)
        val memberSet = memberIds.toSet()
        val runningCount = active.value.count { it in memberSet }
        val scheduleCount = memberIds.sumOf { id -> runCatching { schedulesOf(id).size }.getOrDefault(0) }
        return ProjectDeleteImpact(memberIds.size, runningCount, scheduleCount)
    }

    suspend fun delete(projectId: String) {
        val memberIds = withContext(io) { memberConversationIds(projectId) }
        val memberSet = memberIds.toSet()
        val activeMembers = active.value.filter { it in memberSet }
        if (activeMembers.isNotEmpty()) {
            activeMembers.forEach(cancelTasks)
            withTimeoutOrNull(stopWaitMs) { active.first { current -> current.none { it in memberSet } } }
        }
        val deletedIds = withContext(io) {
            // \u505c\u5b8c\u4efb\u52a1\u540e\u91cd\u65b0\u6536\u96c6\u4e00\u6b21\u6210\u5458(\u671f\u95f4\u53ef\u80fd\u6709\u65b0\u843d\u76d8\u7684\u65c1\u6587\u4ef6)\uff0c\u7136\u540e\u5220\u8bb0\u5f55\u4e0e\u9879\u76ee\u5b9a\u4e49
            val allMembers = (memberIds + memberConversationIds(projectId)).distinct()
            for (id in allMembers) {
                forgetRemoteTasks(id)
                conversations.delete(id)
            }
            projects.delete(projectId)
            allMembers
        }
        try { deleteProjectWorkspace(projectId) } catch (e: CancellationException) { throw e } catch (_: Exception) { }
        try { onDeleted(projectId, deletedIds) } catch (e: CancellationException) { throw e } catch (_: Exception) { }
    }

    /**
     * \u9879\u76ee\u91cc\u7684\u5bf9\u8bdd:\u5b58\u4e0b\u4e86\u9996\u8f6e\u3001\u65c1\u6587\u4ef6\u6307\u5411\u8fd9\u4e2a\u9879\u76ee\u7684,\u52a0\u4e0a\u4efb\u52a1\u5728\u8dd1\u6216\u6392\u961f\u3001\u9996\u8f6e\u8fd8\u6ca1\u5b58\u4e0b\u7684\u3002
     * \u65b0\u5bf9\u8bdd\u53d1\u51fa\u9996\u53e5\u65f6\u5148\u5199 `.project` \u65c1\u6587\u4ef6,\u9996\u8f6e\u7b49\u4efb\u52a1\u6536\u5c3e\u624d\u5199\u8fdb\u5bf9\u8bdd\u6587\u4ef6,[ConversationStore.list] \u91cc\u8fd8\u6ca1\u6709\u5b83;
     * \u6f0f\u6389\u5b83,\u5220\u9879\u76ee\u65f6\u5b83\u7684\u4efb\u52a1\u4e0d\u505c,\u6536\u5c3e\u65f6\u53c8\u628a\u5bf9\u8bdd\u5199\u56de\u6765\u3002
     */
    fun memberConversationIds(projectId: String): List<String> =
        (conversations.list(includeArchived = true).filter { it.projectId == projectId }.map { it.id } +
            active.value.filter { conversations.projectId(it) == projectId }).distinct()
}
