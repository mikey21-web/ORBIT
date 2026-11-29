package com.orbit.assistant.task

import com.orbit.assistant.R
import com.orbit.assistant.core.agent.TaskStage
import com.orbit.assistant.core.agent.TaskState
import com.orbit.assistant.core.assembly.knownTools
import com.orbit.assistant.core.run.RunOrigin
import com.orbit.assistant.i18n.tr
import com.orbit.assistant.ui.ToolLabels

private val tools by lazy { knownTools() }
private val labels by lazy { ToolLabels(tools) }

/** \u6536\u8d77\u65f6\u4f18\u5148\u663e\u793a\u9700\u8981\u7528\u6237\u5904\u7406\u7684\u4e8b\u9879\uff0c\u8fd0\u884c\u4e2d\u663e\u793a\u5f53\u524d\u5927\u9636\u6bb5\u3002 */
internal fun taskChip(origin: RunOrigin, state: TaskState, stage: TaskStage? = null): String? {
    if (origin != RunOrigin.Ui) return null
    val label = when (state) {
        is TaskState.WaitingConfirmation -> R.string.chat_wait_approval
        is TaskState.WaitingInput -> R.string.chat_wait_answer
        is TaskState.WaitingTakeover -> R.string.chip_take_over
        is TaskState.Held -> when {
            state.reason.queued -> return null
            state.reason == TaskGate.LOCKED -> R.string.task_wait_unlock
            state.reason.needsYou -> R.string.screens_needs_you
            else -> R.string.chat_paused
        }
        TaskState.Idle, is TaskState.Terminal -> return null
        is TaskState.Running -> return stage?.compact ?: tr(
            if (state.step <= 1) R.string.runtime_preparing else R.string.task_running)
    }
    return tr(label)
}

/** \u6ca1\u6709\u65c1\u767d\u65f6\u5c55\u5f00\u5361\u7247\u4e5f\u80fd\u770b\u61c2\u5f53\u524d\u52a8\u4f5c\uff1b\u7b49\u6a21\u578b\u65f6\u4e0d\u6cbf\u7528\u4e0a\u4e00\u6b65\u7684\u5de5\u5177\u540d\u3002 */
internal fun chipDetail(state: TaskState.Running, stage: TaskStage? = null): String {
    if (stage != null) return "${stage.ordinal} · ${stage.detail}"
    val tool = state.tool
    return when {
        state.progress != null || state.step == 0 -> TaskService.describe(state).second
        tool == null -> tr(R.string.chip_thinking)
        else -> tr(R.string.task_step_note, state.step, state.narration?.takeIf { it.isNotBlank() }
            ?: state.reason?.takeIf { it.isNotBlank() } ?: tools[tool]?.let { labels.label(tool) } ?: tr(R.string.task_running))
    }
}
