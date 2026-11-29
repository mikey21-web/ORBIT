package com.orbit.assistant.voicecall

import com.orbit.assistant.core.agent.Turn as ChatTurn
import com.orbit.assistant.core.frontdesk.DeskTaskPhase

/** \u70b9\u901a\u8bdd\u9875\u7684\u4efb\u52a1\u5361\u65f6\u6253\u5f00\u54ea\u4e00\u6b21\u8fd0\u884c\u7684\u300c\u8fd0\u884c\u8fc7\u7a0b\u300d;\u7ed9\u4e0d\u51fa\u5c31\u9000\u56de\u6253\u5f00\u90a3\u4ef6\u4efb\u52a1\u7684\u4f1a\u8bdd\u3002 */
object VoiceCallTaskLink {
    /**
     * [liveRun] \u662f\u8fd9\u4ef6\u4efb\u52a1\u6b64\u523b\u5728\u8dd1\u7684\u90a3\u6b21\u8fd0\u884c,[savedTurns] \u662f\u5b83\u7684\u4f1a\u8bdd\u91cc\u5b58\u4e0b\u7684\u8f6e\u6b21\u3002
     * \u6392\u961f\u4e2d\u7684\u8fd8\u6ca1\u5f00\u8dd1,\u4f1a\u8bdd\u91cc\u5b58\u7684\u662f\u4e0a\u4e00\u6b21\u7684\u8fd0\u884c,\u4e0d\u62ff\u6765\u5192\u5145;\u5728\u529e\u7684\u53ea\u8ba4\u5728\u8dd1\u7684\u90a3\u6b21;
     * \u6536\u5c3e\u4e86\u7684\u8ba4\u5728\u8dd1\u7684\u90a3\u6b21(\u521a\u7ed3\u675f\u8fd8\u6ca1\u64a4\u4e0b),\u5426\u5219\u662f\u4f1a\u8bdd\u91cc\u6700\u8fd1\u4e00\u6b21\u8bb0\u4e0b\u7684\u8fd0\u884c\u3002
     */
    fun runFor(phase: DeskTaskPhase, liveRun: String?, savedTurns: () -> List<ChatTurn>): String? = when (phase) {
        DeskTaskPhase.Queued -> null
        DeskTaskPhase.Running, DeskTaskPhase.NeedsYou -> liveRun
        DeskTaskPhase.Done, DeskTaskPhase.Failed, DeskTaskPhase.Cancelled ->
            liveRun ?: savedTurns().lastOrNull { it.runId != null }?.runId
    }
}
