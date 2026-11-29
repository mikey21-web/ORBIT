package com.orbit.assistant.export

import com.orbit.assistant.core.export.ToolStep
import com.orbit.assistant.core.run.record.RunEvent

/** \u628a\u8fd0\u884c\u4e8b\u4ef6\u91cc\u5b9e\u9645\u505a\u8fc7\u7684\u4e8b\u805a\u6210\u5bfc\u51fa\u7528\u7684\u5de5\u5177\u6b65\u9aa4;\u6700\u7ec8\u56de\u7b54(tool=null)\u4e0d\u7b97\u4e00\u6b65\u3002 */
object RunEventToolSteps {
    fun of(events: List<RunEvent>): List<ToolStep> {
        val replies = events.filterIsInstance<RunEvent.ModelReply>()
            .filter { it.acted && it.tool != null }
            .groupBy { it.step }
        val results = events.filterIsInstance<RunEvent.ToolResult>().groupBy { it.step }
        val activities = events.filterIsInstance<RunEvent.Activity>().groupBy { it.step }
        val steps = mutableListOf<ToolStep>()
        for (step in (replies.keys + results.keys).sorted()) {
            val stepReplies = replies[step].orEmpty()
            val stepResults = results[step].orEmpty().toMutableList()
            val stepActivities = activities[step].orEmpty()
            if (stepReplies.isEmpty()) {
                stepResults.forEach { r ->
                    val activity = stepActivities.firstOrNull { it.callId == r.callId } ?: stepActivities.firstOrNull()
                    steps += ToolStep(step, null, r.tool, null, r.resultJson, activity?.failed == true, r.durationMs, null)
                }
            } else {
                stepReplies.forEach { reply ->
                    val result = stepResults.firstOrNull { it.tool == reply.tool } ?: stepResults.removeFirstOrNull()
                    val activity = stepActivities.firstOrNull { it.callId == result?.callId } ?: stepActivities.firstOrNull()
                    steps += ToolStep(
                        step = step,
                        note = reply.text.takeIf { it.isNotBlank() },
                        tool = reply.tool,
                        argsJson = reply.argsJson,
                        result = result?.resultJson,
                        isError = activity?.failed == true,
                        durationMs = result?.durationMs ?: 0,
                        model = reply.model,
                    )
                }
            }
        }
        return steps
    }
}
