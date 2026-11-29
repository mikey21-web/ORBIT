package com.orbit.assistant.task

import android.widget.Toast
import com.orbit.assistant.OrbitApp
import com.orbit.assistant.R
import com.orbit.assistant.core.agent.FailKind
import com.orbit.assistant.core.agent.TaskState
import com.orbit.assistant.core.run.Channel
import com.orbit.assistant.core.run.ChannelPeer
import com.orbit.assistant.core.run.Delivery
import com.orbit.assistant.core.run.Outbox
import com.orbit.assistant.core.run.RunOrigin
import com.orbit.assistant.core.run.RunProvenance
import com.orbit.assistant.i18n.tr
import com.orbit.assistant.settings.OrbitPause
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch

// \u4efb\u52a1\u670d\u52a1:\u7528\u6237\u6682\u505c\u4e86 Orbit \u65f6\u6321\u4f4f\u65b0\u4efb\u52a1\u3001\u505c\u4e0b\u624b\u4e0a\u7684\u4efb\u52a1

/**
 * \u7528\u6237\u6682\u505c\u4e86 Orbit([OrbitPause]):\u4e0d\u5f00\u59cb\u4efb\u4f55\u65b0\u4efb\u52a1,\u4e5f\u4e0d\u4ece\u6392\u961f\u91cc\u53d6\u3002
 * \u5404\u5165\u53e3\u5728\u53d1\u8bf7\u6c42\u524d\u5df2\u7ecf\u67e5\u8fc7\u4e00\u6b21;\u8fd9\u91cc\u662f\u670d\u52a1\u95e8\u53e3\u7684\u7b2c\u4e8c\u9053,\u6321\u4f4f\u67e5\u8fc7\u4e4b\u540e\u3001\u5230\u670d\u52a1\u4e4b\u524d\u7528\u6237\u624d\u6682\u505c\u7684\u90a3\u4e9b\u3002
 */
internal fun TaskService.pausedBlocks(): Boolean = OrbitPause.get(this).paused()

/**
 * \u6682\u505c\u65f6\u88ab\u6321\u5728\u95e8\u53e3\u7684\u5f00\u59cb\u8bf7\u6c42:\u628a\u5b83\u7684\u6765\u6e90\u4e00\u4e00\u4e86\u7ed3,\u4e0d\u7559\u5230\u6062\u590d\u540e\u81ea\u52a8\u8dd1\u3002
 * \u5b9a\u65f6\u7684\u8fd9\u4e00\u6b21\u8bb0\u6210\u300c\u56e0\u6682\u505c\u8df3\u8fc7\u300d;\u7535\u8111\u4ea4\u6765\u7684\u62a5\u5931\u8d25;\u5de5\u4f5c\u6d41\u8fd9\u4e00\u6b65\u8bb0\u5931\u8d25(\u505c\u5728\u5f85\u786e\u8ba4,\u6062\u590d\u540e\u7531\u7528\u6237\u51b3\u5b9a);
 * \u6392\u961f\u9879\u4ece\u6301\u4e45\u961f\u5217\u91cc\u62ff\u6389;\u6e20\u9053\u6d88\u606f\u5148\u786e\u8ba4\u6536\u5230,\u518d\u5c3d\u529b\u56de\u4e00\u53e5\u300c\u5df2\u6682\u505c\u300d;\u754c\u9762\u4e0a\u53d1\u8d77\u7684\u63d0\u793a\u4e00\u58f0\u3002
 */
internal fun TaskService.finishPausedStart(
    provenance: RunProvenance,
    triggerKey: String?,
    mcpExternalId: String?,
    workflowAttemptId: String?,
    channelPeer: ChannelPeer?,
    channelMessageId: String?,
    followUp: QueuedFollowUp?,
) {
    val app = application as OrbitApp
    triggerKey?.let { TriggerRuntime.skippedPaused(this, it) }
    mcpExternalId?.let {
        app.remoteTasks.ended(it, TaskState.Failed(com.orbit.assistant.core.run.PauseFlag.REMOTE_MESSAGE, FailKind.Environment), emptyList())
    }
    workflowAttemptId?.let(app::workflowPaused)
    followUp?.let { center.followUps.remove(it.id) }
    val peer = channelPeer ?: followUp?.channelPeer
    val messageId = channelMessageId ?: followUp?.channelMessageId
    if (peer != null && messageId != null) {
        val channel = runCatching { channelFor(peer) }.getOrNull()
        if (channel != null) scope.launch(start = CoroutineStart.UNDISPATCHED) {
            channel.acknowledge(messageId)
            replyPaused(outbox, channel, peer, messageId)
        }
    }
    if (provenance.origin == RunOrigin.Ui && followUp == null) {
        Toast.makeText(this, tr(R.string.pause_blocked_task), Toast.LENGTH_LONG).show()
    }
    // \u524d\u53f0\u542f\u52a8\u7684\u7ea6\u5b9a\u8981\u5151\u73b0;\u6ca1\u6709\u4efb\u52a1\u5728\u524d\u53f0\u65f6\u9a6c\u4e0a\u64a4\u4e0b,\u4e0d\u8ba9\u300c\u51c6\u5907\u4e2d\u300d\u901a\u77e5\u95ea\u4e00\u4e0b\u53c8\u6d88\u5931
    if (foreground != null || taskState._busy.value) keepForeground()
    else {
        startInForeground(null, preparingNotification())
        stopForeground(android.app.Service.STOP_FOREGROUND_REMOVE)
    }
}

/**
 * \u7528\u6237\u521a\u6682\u505c:\u505c\u4e0b\u6240\u6709\u5728\u8dd1\u548c\u6392\u7740\u7684\u4efb\u52a1,\u6301\u4e45\u6392\u961f\u91cc\u7684\u4e0b\u4e00\u4ef6\u4e5f\u4e00\u5e76\u62ff\u6389(\u4e0d\u7559\u6697\u961f\u5217,\u6062\u590d\u540e\u4e0d\u4f1a\u81ea\u5df1\u8dd1\u8d77\u6765)\u3002
 * \u6392\u7740\u7684\u76f4\u63a5\u8bb0\u4e3a\u5df2\u53d6\u6d88;\u5728\u8dd1\u7684\u8d70\u6b63\u5e38\u53d6\u6d88,\u6536\u5c3e\u65f6\u5404\u81ea\u4e86\u7ed3\u5b9a\u65f6\u3001\u7535\u8111\u3001\u5de5\u4f5c\u6d41\u548c\u6e20\u9053\u3002
 */
internal fun TaskService.stopForPause() {
    center.followUps.clear()
    for (run in center.runs()) {
        if (center.cancelIfQueued(run)) cancelQueued(run) else run.cancel()
    }
}

/**
 * \u6682\u505c\u671f\u95f4\u6e20\u9053\u6765\u7684\u65b0\u6d88\u606f(\u8c03\u7528\u65b9\u5df2\u786e\u8ba4\u6536\u5230):\u5c3d\u529b\u56de\u4e00\u53e5\u300cOrbit \u5df2\u6682\u505c,\u8fd9\u6761\u6ca1\u6709\u5f00\u59cb\u529e\u300d\u3002\u7ecf\u53ef\u9760\u9001\u8fbe\u8d26\u672c\u53d1,
 * \u540c\u4e00\u6761\u6d88\u606f\u53ea\u56de\u4e00\u6b21;\u53d1\u4e0d\u51fa\u53bb\u5c31\u7b97\u4e86,\u4e0d\u8ba9\u5b83\u6321\u4f4f\u786e\u8ba4\u3001\u4e5f\u4e0d\u8ba9\u6e20\u9053\u91cd\u4ea4\u3002
 */
internal suspend fun replyPaused(outbox: Outbox, channel: Channel, peer: ChannelPeer, messageId: String) {
    try {
        outbox.deliver(channel, peer, Delivery.Notice("paused:${peer.channelId}:$messageId", peer.threadId, tr(R.string.pause_channel_reply)))
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
    }
}
