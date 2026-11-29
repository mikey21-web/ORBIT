package com.orbit.assistant.core.testing

import com.orbit.assistant.core.assembly.knownTools
import com.orbit.assistant.core.assembly.recordedTools
import com.orbit.assistant.core.cap.sandbox.SANDBOX
import com.orbit.assistant.core.cap.web.WEB
import com.orbit.assistant.core.tool.ToolIndex
import com.orbit.assistant.core.tool.Verb

/** \u6d4b\u8bd5\u7528:Orbit \u5168\u90e8\u5de5\u5177\u7684\u58f0\u660e\u3002 */
internal val TOOLS: ToolIndex get() = knownTools()

/** \u6d4b\u8bd5\u7528:\u8bfb\u8fd0\u884c\u8bb0\u5f55\u7684\u5de5\u5177\u58f0\u660e(\u6539\u540d\u524d\u7684\u65e7\u540d\u4e5f\u8ba4\u5f97)\u3002 */
internal val RECORDED_TOOLS: ToolIndex get() = recordedTools()

/** \u6d4b\u8bd5\u7528:\u6309\u5de5\u5177\u540d\u67e5\u5b83\u505a\u7684\u52a8\u4f5c\u3002 */
internal fun verb(name: String): Verb? = TOOLS.verb(name)

/** \u6d4b\u8bd5\u7528:\u80fd\u653e\u8fdb do_steps \u7684\u5de5\u5177\u540d,\u6309\u5b9a\u4e49\u91cc\u7684\u987a\u5e8f\u3002 */
internal val BATCHABLE: List<String> get() = TOOLS.names.filter { TOOLS[it]!!.batchable }

/** \u6d4b\u8bd5\u7528:\u7f51\u9875\u3001\u6c99\u7bb1\u4e00\u7ec4\u7684\u5de5\u5177\u540d\u3002 */
internal val WEB_TOOLS: Set<String> get() = TOOLS.names.filter { TOOLS[it]!!.capability == WEB }.toSet()
internal val SANDBOX_TOOLS: Set<String> get() = TOOLS.names.filter { TOOLS[it]!!.capability == SANDBOX }.toSet()

internal const val WEB_SCRIPT_TOOL = "web_script"
internal const val INTERACT_TOOL = "web_interact"

/** \u6d4b\u8bd5\u7528:\u4e0d\u5e26\u8c03\u7528\u7684\u56de\u590d,\u5c31\u662f\u4ea4\u7ed9\u7528\u6237\u7684\u6700\u7ec8\u56de\u7b54\u3002 */
internal fun answerReply(text: String) =
    com.orbit.assistant.core.model.ModelReply(listOf(com.orbit.assistant.core.model.Part.Text(text)), com.orbit.assistant.core.model.StopReason.EndTurn, null)

/** \u6d4b\u8bd5\u7528:\u4efb\u52a1\u529e\u6210\u4e86,\u4ea4\u51fa\u7684\u56de\u7b54\u662f [answer],\u6ca1\u6709\u6838\u5bf9\u51fa\u95ee\u9898(\u6838\u5b9e\u8fc7,\u6216\u6ca1\u6709\u53ef\u6838\u5bf9\u7684;\u6765\u6e90\u53e6\u6d4b)\u3002 */
internal fun assertAnswered(answer: String, end: com.orbit.assistant.core.agent.TaskState) {
    val s = end as? com.orbit.assistant.core.agent.TaskState.Succeeded ?: throw AssertionError("not succeeded: $end")
    org.junit.Assert.assertEquals(answer, s.answer)
    org.junit.Assert.assertTrue("$end", !s.doubtful && s.unconfirmed.isEmpty())
}
