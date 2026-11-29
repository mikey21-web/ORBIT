package com.orbit.assistant.core.frontdesk

import com.orbit.assistant.core.agent.TaskState

/** \u540e\u53f0\u4efb\u52a1\u4e00\u6b21\u503c\u5f97\u524d\u53f0\u77e5\u9053\u7684\u53d8\u5316;[taskId] \u662f\u8fd9\u4ef6\u4efb\u52a1\u7684\u7f16\u53f7\u3002 */
sealed interface DeskEvent {
    val taskId: String

    /** \u5f00\u59cb\u505a\u4e86(\u5305\u62ec\u6392\u961f\u8f6e\u5230)\u3002 */
    data class Started(override val taskId: String) : DeskEvent
    /** \u6392\u5728\u540e\u9762,[position] \u4ece 1 \u8d77,\u8868\u793a\u524d\u9762\u8fd8\u6709\u51e0\u4ef6\u3002 */
    data class Queued(override val taskId: String, val position: Int) : DeskEvent
    /** \u5728\u505a\u4ec0\u4e48\u7684\u4e00\u53e5\u8bdd,\u5df2\u5265\u6389\u7ec6\u8282\u5e76\u622a\u77ed\u3002 */
    data class Progress(override val taskId: String, val line: String) : DeskEvent
    /** \u4efb\u52a1\u5728\u95ee\u7528\u6237\u4e00\u4e2a\u95ee\u9898,[options] \u975e\u7a7a\u65f6\u662f\u53ef\u9009\u7684\u51e0\u9879\u3002 */
    data class NeedsAnswer(override val taskId: String, val prompt: String, val options: List<String>?) : DeskEvent
    /** \u8981\u7528\u6237\u5728\u624b\u673a\u4e0a\u52a8\u624b(\u786e\u8ba4\u3001\u63a5\u7ba1\u3001\u6ee1\u8db3\u524d\u7f6e\u6761\u4ef6)\u3002 */
    data class NeedsAction(override val taskId: String, val kind: ActionKind) : DeskEvent
    /** \u540e\u53f0\u5df2\u7ecf\u6536\u5c3e\u5e76\u7ed9\u51fa\u56de\u7b54,[answer] \u662f\u5b8c\u6574\u539f\u6587(\u4ea4\u7ed9\u6a21\u578b\u3001\u8bfb\u51fa\u6765\u65f6\u5404\u81ea\u518d\u622a\u5230 [DESK_RESULT_MAX_CHARS] \u5b57\u5185)\u3002 */
    data class Succeeded(override val taskId: String, val answer: String) : DeskEvent
    data class Failed(override val taskId: String, val reason: String) : DeskEvent
    data class Cancelled(override val taskId: String) : DeskEvent
}

/** \u8981\u7528\u6237\u52a8\u624b\u7684\u51e0\u7c7b:\u540c\u610f\u4e00\u6b21\u4e0d\u53ef\u9006\u64cd\u4f5c\u3001\u63a5\u7ba1\u624b\u673a\u3001\u8ba9\u524d\u7f6e\u6761\u4ef6\u6ee1\u8db3\u3002 */
enum class ActionKind { Confirm, Takeover, Prerequisite }

object DeskEvents {
    /**
     * \u628a\u4efb\u52a1\u72b6\u6001\u4ece [previous] \u53d8\u5230 [next] \u5f52\u6210\u4e00\u4e2a\u524d\u53f0\u4e8b\u4ef6;\u6ca1\u53d8\u3001\u6216\u8005\u8fd9\u6b21\u53d8\u5316\u4e0d\u7528\u524d\u53f0\u77e5\u9053\u65f6\u4e3a null\u3002
     * [previous] \u4e3a null \u8868\u793a\u7b2c\u4e00\u6b21\u770b\u5230\u8fd9\u4ef6\u4efb\u52a1\u3002\u6392\u961f\u4e0d\u4ece\u72b6\u6001\u91cc\u5224:\u6392\u7b2c\u51e0\u53ea\u6709\u53d1\u8d77\u65f6\u77e5\u9053,\u7531\u53d1\u8d77\u65b9\u7ed9\u51fa [DeskEvent.Queued]\u3002
     */
    fun classify(taskId: String, previous: TaskState?, next: TaskState): DeskEvent? {
        if (previous == next) return null
        return when (next) {
            TaskState.Idle -> null
            is TaskState.Running -> when {
                previous == null || previous == TaskState.Idle || (previous is TaskState.Held && previous.reason.queued) ->
                    DeskEvent.Started(taskId)
                previous is TaskState.Running -> progressLine(previous.narration, next.narration)?.let { DeskEvent.Progress(taskId, it) }
                else -> null
            }
            is TaskState.WaitingInput -> DeskEvent.NeedsAnswer(taskId, next.prompt, next.options)
            is TaskState.WaitingConfirmation -> DeskEvent.NeedsAction(taskId, ActionKind.Confirm)
            is TaskState.WaitingTakeover -> DeskEvent.NeedsAction(taskId, ActionKind.Takeover)
            is TaskState.Held -> if (next.reason.needsYou) DeskEvent.NeedsAction(taskId, ActionKind.Prerequisite) else null
            is TaskState.Succeeded -> DeskEvent.Succeeded(taskId, next.answer)
            is TaskState.Failed -> DeskEvent.Failed(taskId, next.reason)
            TaskState.Cancelled -> DeskEvent.Cancelled(taskId)
        }
    }

    /** \u8fdb\u5ea6\u8bf4\u660e\u6e05\u6d17\u540e\u6709\u5b57\u3001\u4e14\u548c\u4e0a\u4e00\u53e5\u6e05\u6d17\u540e\u4e0d\u540c\u65f6\u624d\u7b97\u65b0\u8fdb\u5ea6(\u53ea\u5dee\u5750\u6807\u3001\u5f15\u53f7\u91cc\u7684\u7ec6\u8282\u4e0d\u7b97\u53d8\u4e86)\u3002 */
    private fun progressLine(before: String?, after: String?): String? {
        val line = deskLine(after) ?: return null
        return line.takeIf { it != deskLine(before) }
    }
}
