package com.orbit.assistant.task

import com.orbit.assistant.OrbitApp
import com.orbit.assistant.i18n.tr
import android.app.ActivityManager
import android.os.Build
import com.orbit.assistant.R
import com.orbit.assistant.chat.ConversationStore
import com.orbit.assistant.core.agent.Conversation
import com.orbit.assistant.core.agent.TaskState
import com.orbit.assistant.core.run.ChannelPeer
import com.orbit.assistant.core.run.Channel
import com.orbit.assistant.core.run.Delivery
import com.orbit.assistant.core.run.SendOutcome
import com.orbit.assistant.settings.FeatureFlags
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import com.orbit.assistant.task.TaskService.Companion.nextResultId
import com.orbit.assistant.task.TaskService.Companion.notifyDelivery
import com.orbit.assistant.task.TaskService.Companion.ID_RESULT
import com.orbit.assistant.task.TaskService.Companion.start

// \u4efb\u52a1\u670d\u52a1:\u5e76\u53d1\u540d\u989d\u3001\u8ffd\u95ee\u6392\u961f\u4e0e\u6e20\u9053\u56de\u6267
internal fun TaskService.localDeliveryChannel(scheduled: Boolean) = LocalChannel { _, delivery ->
    if (delivery is Delivery.Ask) {
        center.byConversation(delivery.threadId)?.let(::refreshNotifications)
        SendOutcome.Delivered
    } else {
        val run = center.byConversation(delivery.threadId)
        val resultId = if (delivery is Delivery.Result && run?.parallel == false) ID_RESULT else nextResultId()
        val own = delivery !is Delivery.Result ||
            ownResultNotice(delivery, run?.key, run?.state?.value ?: TaskState.Idle, (application as OrbitApp).deskReportsEnding)
        notifyDelivery(this, delivery, resultId, scheduled, ownResult = own)
    }
}

/**
 * \u4efb\u52a1\u529e\u5b8c\u65f6\u81ea\u5df1\u53d1\u4e0d\u53d1\u300c\u4efb\u52a1\u5b8c\u6210\u300d\u901a\u77e5:\u8fd0\u884c [runKey] \u4ee5 [end] \u6536\u5c3e\u3001\u6709\u524d\u53f0\u6b64\u523b\u6b63\u8ddf\u7740\u5b83\u5e76\u4f1a\u628a\u8fd9\u4e2a\u7ed3\u5c40\u8bf4\u51fa\u6765
 * ([deskReportsEnding])\u65f6\u4e0d\u53d1,\u524d\u53f0\u90a3\u4e00\u6761\u5c31\u662f\u552f\u4e00\u7684\u58f0\u97f3;\u8fdb\u7a0b\u6ca1\u4e86\u4ee5\u540e\u8865\u9001\u7684([Delivery.Result.restored])\u3001
 * \u627e\u4e0d\u5230\u662f\u54ea\u6b21\u8fd0\u884c\u7684,\u548c\u5176\u4f59\u60c5\u51b5\u4e00\u6837\u7167\u65e7\u81ea\u5df1\u53d1\u3002
 */
internal fun ownResultNotice(
    delivery: Delivery.Result,
    runKey: String?,
    end: TaskState,
    deskReportsEnding: (runKey: String, end: TaskState) -> Boolean,
): Boolean = delivery.restored || runKey == null || !deskReportsEnding(runKey, end)

internal fun TaskService.limit(): ParallelLimit {
    if (!parallel) return ParallelLimit(1, null)
    val lowRam = getSystemService(ActivityManager::class.java).isLowRamDevice
    return ParallelCapability.detect(Build.VERSION.SDK_INT, lowRam, FeatureFlags.get(this).parallelMax(), taskState.secondDisplayFailed)
        .also { taskState._parallelLimit.value = it }
}

/** \u767b\u8bb0\u5904\u91cc\u6ca1\u4eba\u7528\u7684\u6700\u5c0f\u69fd\u4f4d;\u53ea\u5728\u767b\u8bb0\u5904\u7684\u9501\u5185\u8c03\u7528\u3002 */
internal fun TaskService.freeSlot(): Int {
    val used = center.runs().map { it.slot }.toSet()
    return generateSequence(0) { it + 1 }.first { it !in used }
}

/** \u8fd9\u4e2a\u5bf9\u8bdd\u7a7a\u7740\u5c31\u5f53\u573a\u5f00\u59cb;\u8fd8\u6709\u4efb\u52a1\u5c31\u7559\u5728\u6301\u4e45\u961f\u5217\u91cc,\u5b83\u6536\u5c3e\u65f6([onRunEnded])\u4ea4\u51fa\u6765\u3002\u67e5\u4e0e\u7559\u5728\u540c\u4e00\u628a\u9501\u91cc\u3002 */
internal fun TaskService.deferMessage(threadId: String, text: String, messageId: String) {
    // \u6682\u505c\u65f6\u4e0d\u7559\u7ed9\u4e0b\u4e00\u4ef6:\u6062\u590d\u540e\u4e0d\u80fd\u81ea\u5df1\u8dd1\u8d77\u6765
    if (pausedBlocks()) return
    val item = QueuedFollowUp(messageId, threadId, text, System.currentTimeMillis(), QueuedSource.Fallback)
    if (center.deferOrStart(threadId, text, messageId, QueuedSource.Fallback)) startFollowUp(item)
    else keepForeground()
}

/** \u7528\u6237\u660e\u786e\u9009\u4e86\u300c\u6392\u961f\u300d:\u8fd9\u4e2a\u5bf9\u8bdd\u8fd8\u6709\u4efb\u52a1\u5c31\u5199\u8fdb\u6301\u4e45\u961f\u5217;\u521a\u597d\u7a7a\u4e86\u5c31\u5f53\u573a\u5f00\u59cb\u3002 */
internal fun TaskService.queueFollowUp(threadId: String, text: String, messageId: String, source: QueuedSource) {
    // \u6682\u505c\u65f6\u4e0d\u5165\u961f:\u5165\u4e86\u961f,\u6062\u590d\u540e\u5c31\u4f1a\u81ea\u5df1\u8dd1\u8d77\u6765\u3002\u8c03\u7528\u65b9\u5199\u8fdb\u53bb\u7684\u90a3\u4e00\u9879\u4e5f\u62ff\u6389
    if (pausedBlocks()) {
        center.followUps.remove(messageId)
        finishPausedStart(com.orbit.assistant.core.run.RunProvenance(), null, null, null, null, null, followUp = null)
        return
    }
    val item = QueuedFollowUp(messageId, threadId, text, System.currentTimeMillis(), source)
    if (center.deferOrStart(threadId, text, messageId, source)) {
        // \u8fd9\u4e2a\u5bf9\u8bdd\u521a\u7a7a:\u4e0d\u5148\u5165\u961f,\u76f4\u63a5\u8d70 startNew;\u82e5\u8fd9\u4e2d\u95f4\u53c8\u6765\u4e86\u4efb\u52a1,tryStart \u4f1a\u628a\u5b83\u539f\u5b50\u653e\u56de\u961f\u5217
        startFollowUp(item)
    } else {
        keepForeground()
    }
}

/** \u53d6\u8fd9\u4e2a\u5bf9\u8bdd\u7684\u4e0b\u4e00\u4ef6;\u53ea\u53d6\u4e00\u4ef6,\u7531 startNew \u767b\u8bb0\u6216\u653e\u56de\u3002 */
internal fun TaskService.drainReady(conversationId: String?) {
    if (pausedBlocks() || teachingBlocks()) return
    center.takeReady(conversationId).forEach(::startFollowUp)
}

/** \u8d77\u52a8\u4e00\u4ef6\u6392\u961f\u9879;\u5148\u786e\u8ba4\u5df2\u7ecf\u5199\u76d8,\u8d77\u4e0d\u6765\u5c31\u653e\u56de\u961f\u5217,\u522b\u505c\u5728 claim \u72b6\u6001\u3002 */
internal fun TaskService.startFollowUp(item: QueuedFollowUp) {
    if (!center.persistFollowUp(item)) return
    runCatching {
        startNew(item.text, item.conversationId, provenance = item.provenance, followUp = item,
            channelPeer = item.channelPeer, channelMessageId = item.channelMessageId)
    }.onFailure { center.followUps.add(item) }
}

internal fun TaskService.channelFor(peer: ChannelPeer, scheduled: Boolean = false): Channel = when (peer.channelId) {
    LocalChannel.ID -> if (scheduled) scheduledLocalChannel else localChannel
    else -> checkNotNull((application as com.orbit.assistant.OrbitApp).wechat.channelFor(peer.channelId)) {
        "unknown channel ${peer.channelId}"
    }
}

internal fun TaskService.acknowledgeChannel(peer: ChannelPeer?, messageId: String?) {
    if (peer != null && messageId != null) channelFor(peer).acknowledge(messageId)
}

/**
 * \u6bcf\u4e2a\u65b0\u767b\u8bb0\u7684\u4efb\u52a1\u53ea\u786e\u8ba4\u4e00\u6b21\uff0c\u4e0d\u8f6c\u53d1\u8fd0\u884c\u9636\u6bb5\u3002\u7acb\u5373\u8fdb\u5165\u53ef\u9760\u9001\u8fbe\u8d26\u672c\u5e76\u5360\u4f4f\u53d1\u9001\u987a\u5e8f\uff0c
 * \u7f51\u7edc\u53d1\u9001\u5728\u540e\u53f0\u8fdb\u884c\uff1b\u91cd\u590d\u6d88\u606f\u4e0d\u4f1a\u5efa\u4efb\u52a1\uff0c\u56e0\u6b64\u4e5f\u4e0d\u4f1a\u518d\u786e\u8ba4\u3002
 */
internal fun TaskService.acceptChannel(run: TaskRun) {
    val peer = run.channelPeer ?: return
    scope.launch(start = CoroutineStart.UNDISPATCHED) {
        outbox.deliver(channelFor(peer), peer,
            Delivery.Notice("accepted:${run.key}", peer.threadId, tr(R.string.channel_task_accepted)))
    }
}

/** \u6392\u961f\u4e2d\u7684\u4efb\u52a1\u88ab\u53d6\u6d88(\u5df2\u79fb\u51fa\u961f\u4f0d):\u6ca1\u5f00\u8dd1,\u76f4\u63a5\u8bb0\u4e3a\u5df2\u53d6\u6d88;\u6392\u5728\u5b83\u540e\u9762\u7684\u4e0b\u4e00\u4ef6\u63a5\u7740\u53d6\u3002 */
internal fun TaskService.cancelQueued(run: TaskRun) {
    run.handoffUnconsumed(cancelled = true)
    run.mcpExternalId?.let { (application as com.orbit.assistant.OrbitApp).remoteTasks.ended(it, TaskState.Cancelled, run.steers.value, run.runId.value, run.sharedFiles.value) }
    run.workflowAttemptId?.let { attempt ->
        (application as com.orbit.assistant.OrbitApp).workflowInterrupted(attempt)
    }
    run.triggerWindowKey?.let { key ->
        TriggerRuntime.actionFailed(this, key, Conversation.CANCELLED_OUTCOME)
    }
    run.end(TaskState.Cancelled)
    recordTurn(ConversationStore.shared(this), run, TaskState.Cancelled, null, audios = run.audios.value, videos = run.videos.value)
    run.mcpExternalId = null
    publishRuns()
    center.queued().forEachIndexed { i, q -> q.queue(i + 1) }
    drainReady(run.conversationId)
}
