package com.orbit.assistant.task

import com.orbit.assistant.core.run.ChannelPeer
import com.orbit.assistant.core.run.MemoryRunStore
import com.orbit.assistant.core.run.RunId
import com.orbit.assistant.core.run.RunPhase
import com.orbit.assistant.core.run.RunStore
import com.orbit.assistant.core.run.StoredRun
import com.orbit.assistant.core.screen.uistate.AppWait

sealed interface StartResult<out R> {
    data class Started<R>(val run: R) : StartResult<R>
    /** \u8d85\u51fa\u5e76\u884c\u4e0a\u9650,\u6392\u5728\u961f\u91cc\u7b2c [position] \u4e2a\u3002 */
    data class Queued<R>(val run: R, val position: Int) : StartResult<R>
    /** \u5df2\u767b\u8bb0\u8fc7\u7684\u6e20\u9053\u6d88\u606f\u4e0d\u518d\u6b21\u6267\u884c\uff0c\u5305\u62ec\u8fdb\u7a0b\u91cd\u542f\u540e\u670d\u52a1\u7aef\u91cd\u6295\u7684\u6d88\u606f\u3002 */
    data object DuplicateChannelMessage : StartResult<Nothing>
    /** \u8fd9\u4e2a\u6392\u961f\u9879\u5df2\u7ecf\u767b\u8bb0\u8fc7\u8fd0\u884c\uff1b\u65e0\u8bba\u8fd0\u884c\u540e\u6765\u662f\u4e2d\u65ad\u3001\u53d6\u6d88\u8fd8\u662f\u7ed3\u675f\uff0c\u90fd\u4e0d\u80fd\u518d\u6b21\u6267\u884c\u3002 */
    data object DuplicateFollowUp : StartResult<Nothing>
    /** \u8fd9\u4e2a\u5bf9\u8bdd\u5df2\u7ecf\u6709\u4efb\u52a1(\u5728\u8dd1\u6216\u5728\u6392\u961f):\u7167 M1 \u89c4\u5219\u4e0d\u6536,\u7531\u5bf9\u8bdd\u81ea\u5df1\u6392\u961f\u3002 */
    data object AlreadyRunningInConversation : StartResult<Nothing>
}

/**
 * \u6309\u5bf9\u8bdd\u7d22\u5f15\u7684\u8fd0\u884c\u4e2d\u4efb\u52a1\u3001\u5e76\u884c\u4e0a\u9650\u4e0e\u8de8\u4efb\u52a1\u7684\u5168\u5c40\u9501\u3002\u4e0a\u9650\u4e3a 1 \u65f6(\u5f00\u5173\u5173\u7740)\u5c31\u662f M1 \u7684\u4e00\u6b21\u4e00\u4e2a\u3002
 * [create] \u5728\u767b\u8bb0\u65f6\u5efa\u4efb\u52a1\u5bf9\u8c61;R \u5728\u4ea7\u54c1\u91cc\u662f [TaskRun],\u6d4b\u8bd5\u91cc\u6362\u6210\u666e\u901a\u5bf9\u8c61\u3002
 */
class TaskCenter<R : Any>(
    private val limit: () -> ParallelLimit,
    private val conversationOf: (R) -> String,
    /** \u4efb\u52a1\u7684\u552f\u4e00\u7f16\u53f7(\u901a\u77e5\u6309\u94ae\u5e26\u7740\u5b83);\u540c\u4e00\u5bf9\u8bdd\u524d\u540e\u4e24\u4e2a\u4efb\u52a1\u7684\u7f16\u53f7\u4e0d\u540c\u3002 */
    private val keyOf: (R) -> String,
    val store: RunStore = MemoryRunStore(),
    val resources: ResourceScheduler = ResourceScheduler(),
    /** \u540c\u5bf9\u8bdd\u4e0b\u4e00\u4ef6\u4efb\u52a1\u7684\u6301\u4e45\u961f\u5217;\u6d4b\u8bd5\u91cc\u6362\u6210\u5185\u5b58\u5b9e\u73b0\u3002 */
    val followUps: FollowUpQueue = FollowUpQueue(),
    /** \u540c\u5de5\u4f5c\u533a\u4e32\u884c\u5316\u4f7f\u7528\u7684\u952e;\u9ed8\u8ba4\u6309\u5bf9\u8bdd\u5404\u81ea\u9694\u79bb,\u4f20\u5165\u5de5\u4f5c\u533a\u89e3\u6790\u5668\u540e\u540c\u9879\u76ee\u5bf9\u8bdd\u4f1a\u6392\u961f\u4e32\u884c\u3002 */
    private val workspaceOf: (R) -> String = conversationOf,
    private val resolveWorkspace: (String) -> String = { it },
    private val create: (conversationId: String, goal: String) -> R,
) {
    private val running = mutableListOf<R>()
    private val queued = mutableListOf<R>()
    /** \u8fc1\u79fb\u4e2d\u7684\u8c03\u7528\u65b9\u7ee7\u7eed\u4ece\u8fd9\u91cc\u62ff\u8d44\u6e90\uff0c\u5b9e\u9645\u6240\u6709\u6743\u5f52 [resources]\u3002 */
    val clipLock get() = resources.clipboard
    val takeoverQueue get() = resources.takeoverQueue

    @Synchronized
    fun tryStart(conversationId: String, goal: String, queueInConversation: Boolean = false,
        channelPeer: ChannelPeer? = null, channelMessageId: String? = null,
        followUp: QueuedFollowUp? = null): StartResult<R> {
        if (channelMessageId != null && store.all().any {
            it.channelMessageId == channelMessageId && it.channelPeer == channelPeer
        }) return StartResult.DuplicateChannelMessage
        if (followUp != null && store.all().any { it.followUpId == followUp.id }) {
            followUps.remove(followUp.id)
            return StartResult.DuplicateFollowUp
        }
        val workspace = resolveWorkspace(conversationId)
        val sameConversation = byConversation(conversationId) != null
        if (sameConversation && !queueInConversation) {
            // \u70b9\u53d1\u9001\u548c\u4efb\u52a1\u6536\u5c3e\u649e\u5728\u4e00\u8d77:\u5728\u540c\u4e00\u4e2a\u9501\u91cc\u653e\u56de\u961f\u5217,\u8c03\u7528\u65b9\u636e\u6b64\u77e5\u9053\u4e0b\u4e00\u4ef6\u8fd8\u6392\u7740
            followUp?.let { followUps.add(it) }
            return StartResult.AlreadyRunningInConversation
        }
        val sameWorkspaceActive = runs().any { workspaceOf(it) == workspace }
        val run = create(conversationId, goal)
        val record = StoredRun(RunId(keyOf(run)), conversationId, goal, RunPhase.Preparing,
            channelPeer = channelPeer, channelMessageId = channelMessageId, followUpId = followUp?.id)
        return if (!sameConversation && !sameWorkspaceActive && running.size < limit().max) {
            store.save(record)
            running += run
            StartResult.Started(run)
        } else {
            // \u5bb9\u91cf\u961f\u5217\u4e5f\u4fdd\u7559\u6301\u4e45\u6392\u961f\u9879\uff0c\u771f\u6b63 markRunning \u65f6\u624d\u79fb\u9664\uff1b\u8fdb\u7a0b\u6b7b\u4ea1\u4e0d\u4f1a\u7559\u4e0b\u65e0\u6cd5\u6062\u590d\u7684\u7a7a\u6863\u3002
            store.save(record.copy(phase = RunPhase.Queued))
            queued += run
            StartResult.Queued(run, queued.size)
        }
    }

    @Synchronized fun runs(): List<R> = running + queued
    @Synchronized fun running(): List<R> = running.toList()
    @Synchronized fun queued(): List<R> = queued.toList()
    @Synchronized fun isQueued(run: R): Boolean = queued.any { it === run }
    @Synchronized fun byConversation(id: String): R? = runs().firstOrNull { conversationOf(it) == id }
    @Synchronized fun byKey(key: String): R? = runs().firstOrNull { keyOf(it) == key }

    /**
     * \u4efb\u52a1 [owner] \u8981\u5728\u81ea\u5df1\u7684\u5c4f\u4e0a\u5f00 [pkg]:\u6ca1\u4eba\u5360\u3001\u81ea\u5df1\u5360\u7740\u3001\u6216\u5360\u7740\u7684\u4efb\u52a1\u5df2\u7ecf\u4e0d\u5728\u7528\u5b83([stillUsed] \u4e3a\u5047,
     * \u6bd4\u5982 App \u81ea\u5df1\u5173\u6389\u4e86)\u65f6\u5360\u4e0b\u5e76\u8fd4\u56de true;\u5426\u5219\u53e6\u4e00\u4e2a\u4efb\u52a1\u6b63\u5728\u7528,\u8fd4\u56de false\u3002\u67e5\u4e0e\u5360\u5728\u540c\u4e00\u628a\u9501\u91cc,\u4e24\u4e2a\u4efb\u52a1\u540c\u65f6\u5f00\u540c\u4e00\u4e2a App \u53ea\u6709\u4e00\u4e2a\u80fd\u6210\u3002
     */
    @Synchronized
    fun reserve(pkg: String, owner: String, stillUsed: () -> Boolean): Boolean {
        return resources.reserveApp(pkg, owner, { byKey(it) != null }, stillUsed)
    }

    /** \u4efb\u52a1 [owner] \u6b64\u523b\u80fd\u4e0d\u80fd\u5360 [pkg](\u53ea\u67e5\u4e0d\u5360,\u89c4\u5219\u540c [reserve])\u3002 */
    @Synchronized
    fun appFree(pkg: String, owner: String, stillUsed: () -> Boolean): Boolean =
        resources.appFree(pkg, owner, { byKey(it) != null }, stillUsed)

    /**
     * \u4efb\u52a1 [owner] \u7b49\u522b\u7684\u4efb\u52a1\u653e\u5f00 [pkg],\u6700\u591a [timeoutMs](\u89c1 [ResourceScheduler.awaitApp]:\u4e92\u76f8\u7b49\u7684\u4e0d\u7b49)\u3002
     * \u6302\u8d77\u7740\u7b49,\u4e0d\u62ff\u8fd9\u91cc\u7684\u9501;\u5728\u4e0d\u5728\u8dd1\u6309\u5f00\u59cb\u7b49\u90a3\u4e00\u523b\u7684\u4efb\u52a1\u540d\u5355\u8ba4\u3002
     */
    suspend fun awaitApp(pkg: String, owner: String, timeoutMs: Long, free: suspend () -> Boolean): AppWait {
        val active = synchronized(this) { runs().map(keyOf).toSet() }
        return resources.awaitApp(pkg, owner, timeoutMs, { it in active }, free)
    }

    /** \u8fd8\u5728\u6392\u961f\u5c31\u79fb\u51fa\u961f\u4f0d\u5e76\u8fd4\u56de true(\u8c03\u7528\u65b9\u8bb0\u4e3a\u5df2\u53d6\u6d88);\u5df2\u7ecf\u5f00\u8dd1\u8fd4\u56de false,\u7531\u4efb\u52a1\u81ea\u5df1\u53d6\u6d88\u3002 */
    @Synchronized
    fun cancelIfQueued(run: R): Boolean {
        if (queued.none { it === run }) return false
        val record = store.get(RunId(keyOf(run)))
        record?.let { store.save(it.copy(phase = RunPhase.Ended)) }
        record?.followUpId?.let(followUps::remove)
        return queued.removeAll { it === run }
    }

    /** \u4efb\u52a1\u7ed3\u675f(\u6216\u6392\u961f\u65f6\u88ab\u53d6\u6d88);\u8fd4\u56de\u56e0\u6b64\u4ece\u961f\u91cc\u653e\u51fa\u6765\u3001\u8be5\u5f00\u59cb\u8dd1\u7684\u4efb\u52a1\u3002 */
    @Synchronized
    fun onEnded(run: R): List<R> {
        if (queued.removeAll { it === run }) return emptyList()
        running.removeAll { it === run }
        resources.releaseOwner(keyOf(run))
        val started = mutableListOf<R>()
        while (queued.isNotEmpty() && running.size < limit().max) {
            val index = queued.indexOfFirst { candidate ->
                val conv = conversationOf(candidate)
                val ws = workspaceOf(candidate)
                running.none { conversationOf(it) == conv || workspaceOf(it) == ws } &&
                    queued.takeWhile { it !== candidate }.none {
                        conversationOf(it) == conv || workspaceOf(it) == ws
                    }
            }
            if (index < 0) break
            val next = queued.removeAt(index)
            running += next
            store.get(RunId(keyOf(next)))?.let { store.save(it.copy(phase = RunPhase.Preparing)) }
            started += next
        }
        return started
    }

    @Synchronized fun markRunning(run: R) {
        val record = store.get(RunId(keyOf(run)))
        record?.let { store.save(it.copy(phase = RunPhase.Running, roundInProgress = true)) }
        // \u5230\u8fd9\u4e00\u6b65\u624d\u7ed3\u675f\u6392\u961f\u9879\u7684\u6301\u4e45\u751f\u547d\u5468\u671f\uff1b\u6b64\u524d\u5d29\u6e83\u7531\u8fd0\u884c\u8d26\u672c\u53bb\u91cd\u5e76\u62a5\u544a\u4e2d\u65ad\u3002
        record?.followUpId?.let(followUps::remove)
    }

    /** \u8be6\u7ec6\u8bb0\u5f55\u5df2\u7ecf\u5f00\u51fa:\u8d26\u672c\u53ea\u5b58\u5b83\u7684\u7f16\u53f7,\u8fdb\u7a0b\u91cd\u542f\u540e\u53ef\u4ee5\u8bfb\u53d6\u4e8b\u4ef6\u751f\u6210\u4ea4\u4ee3\u3002 */
    @Synchronized fun markRecord(run: R, recordId: String) {
        store.get(RunId(keyOf(run)))?.let { store.save(it.copy(recordId = recordId)) }
    }

    @Synchronized fun markResult(run: R, reply: String?, deliveryId: String? = null, successful: Boolean? = null) {
        store.get(RunId(keyOf(run)))?.let { store.save(it.copy(phase = RunPhase.Aftercare, reply = reply,
            deliveryId = deliveryId, runSucceeded = successful)) }
    }

    @Synchronized fun markDelivered(run: R) {
        store.get(RunId(keyOf(run)))?.let { store.save(it.copy(phase = RunPhase.Ended, roundInProgress = false)) }
    }

    /**
     * \u6536\u5c3e\u8fb9\u754c\u6536\u5230\u3001\u5df2\u7ecf\u4e0d\u80fd\u6ce8\u5165\u539f Run \u7684\u7528\u6237\u539f\u8bdd:\u8fd9\u4e2a\u5bf9\u8bdd\u6b64\u523b\u6ca1\u6709\u4efb\u52a1\u5c31\u8fd4\u56de true(\u8c03\u7528\u65b9\u5c1d\u8bd5\u5f00\u59cb);
     * \u8fd8\u6709\u5c31\u5148\u5199\u6301\u4e45\u961f\u5217,\u5199\u6210\u529f\u8fd4\u56de false,\u5199\u5931\u8d25\u4e5f\u8fd4\u56de true \u8ba9\u8c03\u7528\u65b9\u8d70\u5e26\u5e76\u53d1\u4fdd\u62a4\u7684\u6301\u4e45\u5316\u91cd\u8bd5\u3002
     * \u67e5\u4e0e\u7559\u5728\u540c\u4e00\u628a\u9501\u91cc,\u548c [onEnded] \u4e0d\u4f1a\u9519\u5f00\u3002
     */
    @Synchronized fun deferOrStart(threadId: String, text: String, id: String, source: QueuedSource = QueuedSource.Fallback): Boolean {
        if (byConversation(threadId) == null) return true
        // \u5199\u5931\u8d25\u4e5f\u4ea4\u7ed9 startFollowUp \u518d\u8bd5\u4e00\u6b21;tryStart \u4f1a\u5728\u540c\u4e00\u628a\u9501\u91cc\u963b\u6b62\u5e76\u53d1,\u7edd\u4e0d\u628a\u672a\u843d\u76d8\u9879\u62a5\u544a\u6210\u5df2\u6392\u961f\u3002
        return !followUps.add(QueuedFollowUp(id, threadId, text, System.currentTimeMillis(), source))
    }

    /** \u5f00\u59cb\u4e4b\u524d\u5148\u786e\u8ba4\u6392\u961f\u9879\u5df2\u6301\u4e45\u5316\uff1b\u5df2\u7ecf\u5728\u8d26\u672c\u91cc\u7684 claimed \u9879\u4e0d\u9700\u8981\u91cd\u5199\u3002 */
    @Synchronized fun persistFollowUp(item: QueuedFollowUp): Boolean {
        if (store.all().any { it.followUpId == item.id }) {
            followUps.remove(item.id)
            return true
        }
        return followUps.containsId(item.id) || followUps.add(item)
    }

    /** \u8fd9\u4e2a\u5bf9\u8bdd\u7684\u4e0b\u4e00\u4ef6;\u53ea\u53d6\u4e00\u4ef6,\u6240\u5728\u5bf9\u8bdd\u6ca1\u6709\u4efb\u52a1\u65f6\u624d\u53d6\u3002 */
    @Synchronized fun takeReady(conversationId: String? = null): List<QueuedFollowUp> {
        val started = store.all().mapNotNull { it.followUpId }.toSet()
        started.forEach(followUps::remove)
        return followUps.claimNext({ byConversation(it) == null }, conversationId) { it.id in started }
    }

    @Synchronized fun cancelFollowUp(id: String): Boolean = followUps.cancel(id) != null

    @Synchronized fun dropFollowUps(conversationId: String) = followUps.dropConversation(conversationId)

    @Synchronized fun hasFollowUps(conversationId: String): Boolean = followUps.contains(conversationId)
}

/** \u8fc1\u79fb\u671f\u65e7\u540d\u79f0\uff0c\u73b0\u6709\u8c03\u7528\u65b9\u548c\u6d4b\u8bd5\u4ecd\u53ef\u9010\u6b65\u8f6c\u5230 TaskCenter\u3002 */
typealias TaskRegistry<R> = TaskCenter<R>
