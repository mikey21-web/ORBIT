package com.orbit.assistant

import com.orbit.assistant.core.action.ActionExecutor
import com.orbit.assistant.core.action.ActionRecorder
import com.orbit.assistant.core.action.Origin
import com.orbit.assistant.core.action.execution
import com.orbit.assistant.core.safety.guard.OperationGuards
import com.orbit.assistant.core.model.Part
import com.orbit.assistant.core.run.record.RunSink
import com.orbit.assistant.core.tool.ToolDispatcher
import com.orbit.assistant.core.tool.ToolExecution

/** \u8bbe\u5907\u6d4b\u8bd5\u91cc\u76f4\u63a5\u505a\u4e00\u4e2a\u5de5\u5177\u8c03\u7528:\u548c\u4ea7\u54c1\u4e00\u6837\u7ecf\u6267\u884c\u5165\u53e3(\u4e0d\u914d\u786e\u8ba4\u5173\u5361,\u4e0d\u7b49\u9501\u5c4f)\u3002 */
suspend fun ToolDispatcher.runAction(call: Part.ToolCall): ToolExecution =
    ActionExecutor(this, OperationGuards(), null, gate = {}, recorder = ActionRecorder(RunSink.NONE)).run(call, Origin.Model(0)).execution()
