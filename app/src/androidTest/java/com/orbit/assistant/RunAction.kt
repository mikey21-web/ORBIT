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

/** 设备测试里直接做一个工具调用:和产品一样经执行入口(不配确认关卡,不等锁屏)。 */
suspend fun ToolDispatcher.runAction(call: Part.ToolCall): ToolExecution =
    ActionExecutor(this, OperationGuards(), null, gate = {}, recorder = ActionRecorder(RunSink.NONE)).run(call, Origin.Model(0)).execution()
