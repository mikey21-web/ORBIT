package com.orbit.assistant.core.testing

import com.orbit.assistant.core.run.record.RunEvent
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * \u6d4b\u8bd5\u7528:\u65e7\u8fd0\u884c\u8bb0\u5f55\u91cc\u7684\u4e00\u6761 screen_text(\u8bfb\u5c4f\u4ea4\u7ed9\u6a21\u578b\u7684\u5143\u7d20\u6587\u5b57),\u6309\u8bfb\u65e7\u8bb0\u5f55\u7684\u540c\u4e00\u6761\u8def\u8bfb\u8fdb\u6765(\u8bfb\u51fa\u6765\u662f\u7f16\u53f7\u4e3a 0 \u7684 observed)\u3002
 */
fun legacyScreenText(
    atMs: Long, step: Int, app: String?, names: List<String>, site: String? = null, inputs: List<String>? = null, focused: String? = null,
): RunEvent.Observed = RunEvent.decode(buildJsonObject {
    put("type", "screen_text"); put("atMs", atMs); put("step", step)
    app?.let { put("app", it) }
    put("names", JsonArray(names.map(::JsonPrimitive)))
    site?.let { put("site", it) }
    inputs?.let { put("inputs", JsonArray(it.map(::JsonPrimitive))) }
    focused?.let { put("focused", it) }
}.toString()) as RunEvent.Observed
