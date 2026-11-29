package com.orbit.assistant.core.remote

import com.orbit.assistant.core.agent.TaskState

/**
 * Web \u63a7\u5236\u53f0\u8981\u7528\u7684\u53ea\u8bfb\u5165\u53e3\u3002\u548c [RemoteTasks] \u5206\u5f00:\u4efb\u52a1\u5165\u53e3\u53ea\u8ba4\u7535\u8111\u4ea4\u6765\u7684\u4efb\u52a1,
 * \u8fd9\u91cc\u770b\u5230\u7684\u662f\u624b\u673a\u4e0a\u7684\u5bf9\u8bdd\u548c\u6b63\u5728\u8dd1\u7684\u4efb\u52a1,\u7531 App \u4e00\u4fa7\u4ece\u73b0\u6709\u7684\u5bf9\u8bdd\u5b58\u50a8\u4e0e\u4efb\u52a1\u4e2d\u5fc3\u8bfb\u53d6,\u4e0d\u53e6\u5b58\u4e00\u4efd\u3002
 */
interface RemoteCompanion {
    /** \u6700\u8fd1\u7684\u5bf9\u8bdd\u5728\u524d;\u6ca1\u6709\u5185\u5bb9\u7684\u5bf9\u8bdd\u4e0d\u5217\u3002 */
    fun conversations(limit: Int): List<RemoteConversation>

    /** \u4e00\u4e2a\u5bf9\u8bdd\u7684\u8f6e\u6b21;\u5bf9\u8bdd\u4e0d\u5b58\u5728\u8fd4\u56de null\u3002[from] \u5c0f\u4e8e 0 \u65f6\u53d6\u6700\u540e\u4e00\u6bb5\u3002 */
    fun conversation(id: String, from: Int, limit: Int): RemoteConversationPage?

    /** \u6b64\u523b\u5728\u8dd1\u3001\u6392\u961f\u6216\u7b49\u7528\u6237\u7684\u4efb\u52a1,\u5305\u542b\u624b\u673a\u4e0a\u53d1\u8d77\u7684\u3002 */
    fun running(): List<RemoteRunning>

    companion object {
        const val DEFAULT_LIST = 20
        const val MAX_LIST = 50
        const val DEFAULT_PAGE = 8
        const val MAX_PAGE = 10
        /** \u8f6e\u6b21\u5206\u9875\u7684 from \u7528\u5b83\u8868\u793a\u300c\u53d6\u6700\u540e\u4e00\u6bb5\u300d\u3002 */
        const val TAIL = -1
        // \u4e00\u9875\u6700\u591a 10 \u8f6e\u3001\u5355\u8f6e\u5404\u9879\u5408\u8ba1\u4e0a\u9650\u7ea6 35 KB(\u6309 3 \u5b57\u8282/UTF-16 \u5355\u5143\u7684 CJK \u4f30\u7b97),
        // \u6574\u9875\u7559\u5728 relay \u5355\u5e27 1 MiB \u4ee5\u5185;\u622a\u65ad\u8fc7\u7684\u5b57\u6bb5\u7531 truncated \u6807\u51fa\u3002
        const val MAX_USER_TEXT = 2_000
        const val MAX_OUTCOME = 4_000
        const val MAX_NOTE = 500
        const val MAX_STEER = 500
        const val MAX_STEERS = 10
        const val MAX_TITLE = 200
        const val MAX_GOAL = 1_000
        const val MAX_PROGRESS = 500
        const val MAX_RUNNING = 20
    }
}

data class RemoteConversation(
    val id: String,
    val title: String,
    val updatedAtMs: Long,
    val pinnedAtMs: Long? = null,
    val turnCount: Int = 0,
)

data class RemoteConversationPage(
    val id: String,
    val title: String,
    val total: Int,
    val from: Int,
    val turns: List<RemoteTurn>,
)

/** \u4e00\u8f6e\u5bf9\u8bdd;\u8d85\u957f\u7684\u5b57\u6bb5\u622a\u65ad\u5e76\u6807 [truncated]\u3002 */
data class RemoteTurn(
    val index: Int,
    val userText: String,
    val outcome: String,
    val status: String,
    val note: String? = null,
    val runId: String? = null,
    val steers: List<String> = emptyList(),
    val truncated: Boolean = false,
)

/** \u4e00\u4e2a\u6b63\u5728\u8dd1\u7684\u4efb\u52a1,\u72b6\u6001\u6cbf\u7528 [RemoteStatus] \u7684\u8bf4\u6cd5\u3002 */
data class RemoteRunning(
    val conversationId: String,
    val goal: String,
    val status: String,
    val runId: String? = null,
    val step: Int? = null,
    val progress: String? = null,
    val question: String? = null,
    val options: List<String> = emptyList(),
    val needsYou: Boolean = false,
    val truncated: Boolean = false,
)

/** \u622a\u65ad\u6587\u672c\u65f6\u5b88\u4f4f\u4ee3\u7406\u5bf9(emoji \u4e0d\u4f1a\u88ab\u622a\u6210\u534a\u4e2a),\u622a\u4e86\u5c31\u5728\u672b\u5c3e\u52a0\u7701\u7565\u53f7\u3002 */
object RemoteText {
    data class Clipped(val text: String, val truncated: Boolean)

    fun clip(text: String, max: Int): Clipped {
        if (text.length <= max) return Clipped(text, false)
        var end = max.coerceAtLeast(0)
        if (end > 0 && Character.isHighSurrogate(text[end - 1])) end -= 1
        return Clipped(text.substring(0, end) + "…", true)
    }
}

/**
 * \u628a\u624b\u673a\u4e0a\u7684\u4efb\u52a1\u72b6\u6001\u7ffb\u6210\u63a7\u5236\u53f0\u7684\u8bf4\u6cd5\u3002\u7eaf\u51fd\u6570,\u653e\u5728 core:App \u53ea\u63d0\u4f9b\u5bf9\u8bdd\u7f16\u53f7\u3001\u76ee\u6807\u548c\u5f53\u524d\u72b6\u6001,
 * \u72b6\u6001\u600e\u4e48\u8bfb\u3001\u622a\u65ad\u591a\u5c11\u90fd\u53ea\u6709\u8fd9\u4e00\u5904,Web \u7aef\u548c\u4ee5\u540e\u522b\u7684\u5ba2\u6237\u7aef\u4e0d\u4f1a\u5404\u8bf4\u5404\u7684\u3002
 */
object RemoteRunningView {
    fun of(conversationId: String, goal: String, state: TaskState, runId: String? = null): RemoteRunning {
        val status = RemoteStatus.of(state)
        var step: Int? = null
        var progress: String? = null
        var question: String? = null
        var options: List<String> = emptyList()
        var needsYou = false
        when (state) {
            is TaskState.Running -> {
                step = state.step
                progress = state.narration ?: state.reason ?: state.note
            }
            is TaskState.Held -> {
                progress = state.reason.why.ifBlank { state.reason.code }
                needsYou = state.reason.needsYou
            }
            is TaskState.WaitingInput -> {
                question = state.prompt
                options = state.options.orEmpty()
                needsYou = true
            }
            is TaskState.WaitingConfirmation -> {
                progress = state.request.app
                needsYou = true
            }
            is TaskState.WaitingTakeover -> {
                progress = state.message.ifBlank { state.reason }
                needsYou = true
            }
            TaskState.Idle -> Unit
            is TaskState.Terminal -> Unit
        }
        val shownGoal = RemoteText.clip(goal, RemoteCompanion.MAX_GOAL)
        val shownProgress = progress?.let { RemoteText.clip(it, RemoteCompanion.MAX_PROGRESS) }
        val shownQuestion = question?.let { RemoteText.clip(it, RemoteCompanion.MAX_PROGRESS) }
        return RemoteRunning(
            conversationId = conversationId,
            goal = shownGoal.text,
            status = status,
            runId = runId,
            step = step,
            progress = shownProgress?.text,
            question = shownQuestion?.text,
            options = options.take(RemoteCompanion.MAX_STEERS),
            needsYou = needsYou,
            truncated = shownGoal.truncated || shownProgress?.truncated == true || shownQuestion?.truncated == true,
        )
    }
}
