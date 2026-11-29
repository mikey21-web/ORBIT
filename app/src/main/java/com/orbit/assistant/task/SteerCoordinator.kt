package com.orbit.assistant.task

import com.orbit.assistant.core.agent.AgentLoop
import com.orbit.assistant.core.agent.TaskState
import com.orbit.assistant.core.run.record.RunEvent
import com.orbit.assistant.core.run.InputReceipt
import com.orbit.assistant.core.run.RunInbox
import java.util.UUID

/**
 * \u4e00\u4e2a\u4efb\u52a1\u8fdb\u884c\u4e2d\u63d2\u7684\u8bdd\u7684\u6536\u53d1\u3001\u53bb\u5411\u4e0e\u64a4\u56de\u3002\u539f TaskRun \u91cc\u7684\u63d2\u8bdd\u903b\u8f91\u6574\u4f53\u642c\u5230\u8fd9\u91cc\u3002
 * \u9700\u8981\u8bfb\u7684 TaskRun \u77ac\u65f6\u5b57\u6bb5([loop]/[stopPressed]/[mcpExternalId])\u7ecf lambda \u6ce8\u5165,\u8bfb\u5f53\u524d\u503c\u3002
 */
internal class SteerCoordinator(
    private val service: TaskService,
    private val conversationId: String,
    private val state: TaskRunState,
    private val inbox: RunInbox,
    private val loop: () -> AgentLoop?,
    private val stopPressed: () -> Boolean,
    private val mcpExternalId: () -> String?,
) {
    /** \u63d2\u8bdd\u64a4\u6389\u7684\u90a3\u6bb5\u56de\u590d,\u7b49\u8fd9\u4e00\u6279\u63d2\u8bdd\u91cc\u7b2c\u4e00\u53e5\u4ea4\u7ed9\u6a21\u578b\u65f6\u6302\u5230\u5b83\u4e0a\u9762\u3002 */
    private val steerJoin = SteerJoin()

    /**
     * \u540c\u4e00\u5bf9\u8bdd\u5728\u4efb\u52a1\u8fdb\u884c\u4e2d\u7684\u65b0\u539f\u8bdd\uff0c\u4ea4\u7ed9\u4e0b\u4e00\u6b21\u6a21\u578b\u6b65\uff1b\u51c6\u5907\u9636\u6bb5\u4e5f\u4f1a\u5148\u6392\u5728 Inbox\u3002
     * [messageId] \u662f\u754c\u9762\u7ed9\u8fd9\u53e5\u8bdd\u7684\u7f16\u53f7,\u754c\u9762\u636e\u6b64\u6807\u51fa\u5b83\u7684\u53bb\u5411(\u89c1 [SteerNote])\u3002
     */
    fun steer(text: String, messageId: String = UUID.randomUUID().toString()) {
        synchronized(service.taskState.shownLock) {
            state._steers.value = state._steers.value + SteerNote(messageId, text, SteerState.Pending)
            // \u6536\u4ef6\u7bb1\u6536\u4e0b\u4e86\u5c31\u9a6c\u4e0a\u544a\u8bc9\u7528\u6237:\u6a21\u578b\u6b64\u523b\u7684\u8bf7\u6c42\u5df2\u64a4\u6389,\u4e0b\u4e00\u6b65\u5c31\u5e26\u7740\u8fd9\u53e5\u8bdd\u60f3(\u4ea4\u7ed9\u6a21\u578b\u65f6\u518d\u6539\u6210\u5df2\u52a0\u5165)
            if (inbox.steer(messageId, text) == InputReceipt.Accepted) markSteers(setOf(messageId), SteerState.Received, from = SteerState.Pending)
            else {
                if (stopPressed()) markSteers(setOf(messageId), SteerState.Cancelled)
                else {
                    markSteers(setOf(messageId), SteerState.Next)
                    service.deferMessage(conversationId, text, messageId)
                }
            }
        }
    }

    /** \u8fdc\u7a0b\u8ffd\u52a0\u53ea\u5f52\u5f53\u524d\u4efb\u52a1;\u4e0e\u72b6\u6001\u53d1\u5e03\u4e92\u65a5,\u6536\u4ef6\u7bb1\u518d\u539f\u5b50\u6838\u5bf9\u662f\u5426\u5df2\u7ecf\u7ed3\u675f/\u53d6\u6d88\u3002 */
    fun steerRemote(text: String): String? = synchronized(state.publishLock) delivery@{
        if (state.ended || stopPressed() || mcpExternalId() == null || state._state.value !is TaskState.Running) return@delivery null
        if (loop()?.state?.value?.let { it !is TaskState.Running } == true) return@delivery null
        val id = UUID.randomUUID().toString()
        synchronized(service.taskState.shownLock) {
            // \u5148\u8bb0\u6d88\u606f,\u518d\u5524\u9192\u6a21\u578b;\u6d88\u8d39\u4e8b\u4ef6\u53ef\u80fd\u7d27\u8ddf\u7740\u53d1\u751f,\u4e0d\u80fd\u628a Joined \u6539\u56de Received\u3002
            state._steers.value = state._steers.value + SteerNote(id, text, SteerState.Received, remote = true)
            if (inbox.steerCurrent(id, text) != InputReceipt.Accepted) {
                state._steers.value = state._steers.value.filterNot { it.id == id }
                return@delivery null
            }
            id
        }
    }

    /** \u64a4\u56de\u624b\u673a\u4e0a\u63d2\u7684\u3001\u6a21\u578b\u8fd8\u6ca1\u53d6\u8d70\u7684\u90a3\u53e5;\u5df2\u53d6\u8d70\u3001\u5df2\u6536\u5c3e\u6216\u662f\u7535\u8111\u8ffd\u52a0\u7684(\u6536\u4ef6\u7bb1\u62d2\u7edd)\u8fd4\u56de false,\u53bb\u5411\u4e0d\u53d8\u3002 */
    fun withdrawSteer(messageId: String): Boolean = synchronized(service.taskState.shownLock) {
        if (!inbox.withdrawSteer(messageId)) return@synchronized false
        markSteers(setOf(messageId), SteerState.Withdrawn)
        true
    }

    /** \u624b\u673a\u63d2\u8bdd\u53ef\u8f6c\u4e0b\u4e00\u4efb\u52a1;\u8fdc\u7a0b\u63d2\u8bdd\u53ea\u80fd\u7528\u4e8e\u5f53\u524d\u4efb\u52a1,\u672a\u6d88\u8d39\u7684\u4e00\u5f8b\u4f5c\u5e9f,\u4e0d\u6539\u53d8\u6765\u6e90\u548c\u6743\u9650\u3002 */
    fun handoffUnconsumed(cancelled: Boolean = stopPressed()) {
        val left = inbox.handoffUnconsumed()
        val (discard, next) = left.partition { cancelled || it.currentTaskOnly }
        markSteers(discard.map { it.messageId }.toSet(), SteerState.Cancelled)
        markSteers(next.map { it.messageId }.toSet(), SteerState.Next)
        next.forEach { service.deferMessage(conversationId, it.text, it.messageId) }
    }

    fun joinedSteers(): List<String> = joined().map { it.text }

    /** \u548c [joinedSteers] \u4e00\u4e00\u5bf9\u5e94:\u6bcf\u53e5\u63d2\u8bdd\u6253\u65ad\u7684\u90a3\u6bb5\u56de\u590d,\u6ca1\u6253\u65ad\u7684\u662f\u7a7a\u4e32\u3002 */
    fun joinedInterrupted(): List<String> = joined().map { it.interrupted.orEmpty() }

    /** \u548c [joinedSteers] \u4e00\u4e00\u5bf9\u5e94:\u6bcf\u53e5\u63d2\u8bdd\u4ea4\u7ed9\u6a21\u578b\u4e4b\u524d\u5df2\u7ecf\u8bf4\u5b8c\u7684\u90a3\u6bb5\u56de\u590d,\u6ca1\u6709\u7684\u662f\u7a7a\u4e32\u3002 */
    fun joinedFinished(): List<String> = joined().map { it.finished.orEmpty() }

    private fun joined() = state._steers.value.filter { it.state == SteerState.Joined }

    private fun joinSteer(id: String) {
        synchronized(service.taskState.shownLock) { state._steers.value = steerJoin.joined(state._steers.value, id) }
    }

    /** \u628a [ids] \u8fd9\u51e0\u53e5\u6539\u6210 [to];\u7ed9\u4e86 [from] \u65f6\u53ea\u6539\u8fd8\u5728\u90a3\u4e2a\u72b6\u6001\u7684(\u6536\u4e0b\u548c\u4ea4\u7ed9\u6a21\u578b\u53ef\u80fd\u5148\u540e\u98a0\u5012,\u4e0d\u5f80\u56de\u6539)\u3002 */
    private fun markSteers(ids: Set<String>, to: SteerState, from: SteerState? = null) {
        if (ids.isEmpty()) return
        synchronized(service.taskState.shownLock) {
            state._steers.value = state._steers.value.map { if (it.id in ids && (from == null || it.state == from)) it.copy(state = to) else it }
        }
    }

    // \u4f9b TaskRun \u7684 liveEvents \u59d4\u6258(\u63d2\u8bdd\u76f8\u5173\u4e8b\u4ef6)
    fun onInterrupted(detail: String) { steerJoin.interrupted(detail) }
    fun onFinished(detail: String) { steerJoin.finished(detail) }
    fun onSteerReceived(detail: String) { joinSteer(detail) }
}
