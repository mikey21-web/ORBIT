package com.orbit.assistant.core.safety.gate

import com.orbit.assistant.core.safety.gate.GateTarget
import com.orbit.assistant.core.screen.uistate.ScreenSnapshot
import com.orbit.assistant.core.tool.FakeScreen
import kotlinx.serialization.json.JsonObject
import com.orbit.assistant.core.assembly.toolDispatcher

/** \u6d4b\u8bd5\u91cc\u6309\u5de5\u5177\u540d\u5224:\u76ee\u6807\u53d6\u5de5\u5177\u58f0\u660e\u7684\u90a3\u4e2a(\u548c\u6267\u884c\u5165\u53e3\u4f20\u7ed9\u5224\u5b9a\u7684\u4e00\u6837)\u3002 */
private val declarations by lazy { toolDispatcher(FakeScreen()) }

internal fun gateTargetOf(tool: String): GateTarget? = declarations.gateTarget(tool)

internal fun IrreversibleDetector.needsCheck(tool: String, args: JsonObject) = needsCheck(gateTargetOf(tool), args)

internal fun IrreversibleDetector.classify(tool: String, args: JsonObject, snapshot: ScreenSnapshot?, fresh: ScreenSnapshot? = null) =
    classify(gateTargetOf(tool), args, snapshot, fresh)

internal fun IrreversibleDetector.unresolved(tool: String, args: JsonObject, snapshot: ScreenSnapshot?, fresh: ScreenSnapshot? = null) =
    unresolved(gateTargetOf(tool), args, snapshot, fresh)
