package com.orbit.assistant.chat

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.CoroutineContext

/** \u5220\u6389\u4e00\u4e2a\u5bf9\u8bdd\u4f1a\u8fde\u5e26\u4ec0\u4e48:\u6709\u6ca1\u6709\u5728\u8dd1\u6216\u6392\u961f\u7684\u4efb\u52a1(\u4f1a\u88ab\u505c\u6389),\u7ed1\u5728\u5b83\u4e0a\u9762\u7684\u5b9a\u65f6\u4efb\u52a1\u6709\u51e0\u6761(\u4f1a\u4fdd\u7559)\u3002 */
data class DeleteImpact(val runningTask: Boolean, val schedules: Int)

/** \u4e00\u6b21\u6279\u91cf\u5220\u9664\u7684\u8fdb\u5ea6:\u4e00\u5171 [total] \u6761,\u5df2\u7ecf\u5904\u7406 [done] \u6761,\u5176\u4e2d [failed] \u6761\u6ca1\u5220\u6210\u3002 */
data class DeleteBatch(val total: Int, val done: Int, val failed: Int) {
    /** \u5168\u90e8\u5904\u7406\u5b8c\u4e86(\u4e0d\u8bba\u6210\u6ca1\u6210)\u3002 */
    val finished: Boolean get() = done >= total
}

/**
 * \u5220\u6389\u4e00\u4e2a\u5bf9\u8bdd:\u505c\u6389\u5b83\u5728\u8dd1\u3001\u6392\u961f\u7684\u4efb\u52a1\u5e76\u7b49\u5b83\u6536\u5c3e(\u6536\u5c3e\u65f6\u5b58\u8fdb\u7684\u90a3\u4e00\u8f6e\u4e5f\u5728\u5220\u7684\u8303\u56f4\u91cc),
 * \u7136\u540e\u5220\u5bf9\u8bdd\u8bb0\u5f55\uff0c\u518d\u6e05\u7406\u5b83\u7684\u5de5\u4f5c\u533a(\u9644\u4ef6\u3001\u7528\u6237\u53d1\u6765\u7684\u5c4f\u5e55\u3001\u4efb\u52a1\u5199\u7684\u6587\u4ef6)\u3002
 * \u5b9a\u65f6\u4efb\u52a1\u6709\u81ea\u5df1\u7684\u7ba1\u7406\u9875,\u4e0d\u968f\u5386\u53f2\u5bf9\u8bdd\u5220\u9664;\u4e0b\u6b21\u89e6\u53d1\u4f1a\u5728\u539f\u5bf9\u8bdd\u7f16\u53f7\u4e0b\u91cd\u65b0\u7559\u4e0b\u7ed3\u679c\u3002
 * \u8fd0\u884c\u8bb0\u5f55(\u8fd0\u884c\u7edf\u8ba1\u7528)\u662f\u5168\u5c40\u7684,\u4e0d\u5220\u3002
 */
class ConversationDeleter(
    private val store: ConversationStore,
    /** \u6709\u4efb\u52a1\u5728\u8dd1\u6216\u6392\u961f\u7684\u5bf9\u8bdd\u3002 */
    private val active: StateFlow<List<String>>,
    /** \u505c\u6389\u8fd9\u4e2a\u5bf9\u8bdd\u6240\u6709\u5728\u8dd1\u3001\u6392\u961f\u7684\u4efb\u52a1\u3002 */
    private val cancelTasks: (conversationId: String) -> Unit,
    /** \u7ed1\u5728\u8fd9\u4e2a\u5bf9\u8bdd\u4e0a\u7684\u5b9a\u65f6\u4efb\u52a1\u7684\u7f16\u53f7;\u53ea\u7528\u4e8e\u5220\u9664\u524d\u63d0\u793a,\u8ba1\u5212\u672c\u8eab\u4fdd\u7559\u3002 */
    private val schedulesOf: (conversationId: String) -> List<String>,
    /** \u5220\u6389\u8fd9\u4e2a\u5bf9\u8bdd\u7684\u5de5\u4f5c\u533a\u3002 */
    private val deleteWorkspace: suspend (conversationId: String) -> Unit,
    /** \u505c\u4efb\u52a1\u540e\u6700\u591a\u7b49\u5b83\u6536\u5c3e\u8fd9\u4e48\u4e45;\u8fc7\u4e86\u7167\u5220\u3002 */
    private val stopWaitMs: Long = 15_000,
    /** \u8bfb\u5199\u5b9a\u65f6\u4efb\u52a1\u548c\u5bf9\u8bdd\u8bb0\u5f55\u5728\u54ea\u513f\u505a\u3002 */
    private val io: CoroutineContext = Dispatchers.IO,
    private val forgetRemoteTasks: (String) -> Unit = {},
    private val isSharedWorkspace: (String) -> Boolean = { store.projectId(it) != null },
    private val onDeleted: suspend (String) -> Unit = {},
) {
    fun impact(conversationId: String): DeleteImpact =
        DeleteImpact(conversationId in active.value, runCatching { schedulesOf(conversationId).size }.getOrDefault(0))

    suspend fun delete(conversationId: String) {
        if (conversationId in active.value) {
            cancelTasks(conversationId)
            withTimeoutOrNull(stopWaitMs) { active.first { conversationId !in it } }
        }
        val sharedWorkspace = withContext(io) {
            val shared = isSharedWorkspace(conversationId)
            forgetRemoteTasks(conversationId)
            store.delete(conversationId)
            shared
        }
        // Only clean up standalone attachments after history is removed; shared project workspaces stay intact.
        if (!sharedWorkspace) {
            try { deleteWorkspace(conversationId) } catch (e: CancellationException) { throw e } catch (e: Exception) { }
        }
        try { onDeleted(conversationId) } catch (e: CancellationException) { throw e } catch (e: Exception) { }
    }
}
