package com.orbit.assistant.core.tool

import com.orbit.assistant.core.model.Part
import kotlinx.serialization.json.JsonObject
import com.orbit.assistant.core.assembly.toolDispatcher

/** \u6d4b\u8bd5\u91cc\u76f4\u63a5\u9a71\u52a8\u5206\u53d1\u5668(\u6d4b\u5de5\u5177\u672c\u8eab,\u4e0d\u6d4b\u6267\u884c\u987a\u5e8f);\u4ea7\u54c1\u4ee3\u7801\u53ea\u80fd\u7ecf\u6267\u884c\u5165\u53e3\u62ff\u5230\u51ed\u8bc1\u3002 */
internal suspend fun ToolDispatcher.execute(call: Part.ToolCall, step: Int? = null, sub: SubActions? = null): ToolExecution =
    execute(call, ActionPass(), step, sub)

/** \u6d4b\u8bd5\u91cc\u6309\u540d\u5b57\u95ee\u5de5\u5177\u7684\u58f0\u660e(\u4ea7\u54c1\u4ee3\u7801\u7ecf\u672c\u4efb\u52a1\u7684\u5206\u53d1\u5668\u95ee)\u3002 */
internal fun isWritingTool(name: String, @Suppress("UNUSED_PARAMETER") args: JsonObject): Boolean = toolDispatcher(FakeScreen()).writesScreen(name)

internal fun isSandboxTool(name: String): Boolean = toolDispatcher(FakeScreen()).index[name]?.capability == "sandbox"
