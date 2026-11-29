package com.orbit.assistant.core.mcp

import com.orbit.assistant.core.device.DeviceAccess
import com.orbit.assistant.core.device.toJson
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** \u4e3b\u5c4f\u51c6\u5907\u662f\u72ec\u7acb\u7684\u786e\u5b9a\u6027\u6d41\u7a0b\u3002\u5de5\u5177\u4e0d\u63a5\u6536\u51ed\u636e,\u51ed\u636e\u53ea\u80fd\u5728\u624b\u673a\u8bbe\u7f6e\u3002\u6cbf\u7528 MCP \u7684\u8ba4\u8bc1\u95e8\u53e3\u3002 */
internal class McpDeviceTools(private val device: DeviceAccess) {
    private val schema = buildJsonObject {
        put("type", "object"); put("properties", JsonObject(emptyMap()))
        put("required", buildJsonArray {}); put("additionalProperties", false)
    }
    val tools = listOf(
        McpTaskTools.Tool(STATE, "Read phone screen/lock state and whether local remote-unlock permission is enabled. No credentials are returned.", schema, true),
        McpTaskTools.Tool(WAKE, "Wake the main phone screen. Requires the phone's remote wake/unlock setting. Does not unlock it.", schema, false),
        McpTaskTools.Tool(UNLOCK, "Wake and unlock the phone using only permission and credentials configured locally on the phone. " +
            "Call before orbit_run_task, or when a task is paused because the phone is locked. A failed credential attempt blocks further attempts until reconfigured on the phone. " +
            "Cannot approve payments or bypass authentication.", schema, false),
    )

    suspend fun call(name: String, args: JsonObject): JsonObject {
        if (args.isNotEmpty()) throw McpTaskTools.ToolError("Device tools accept no arguments; configure credentials on the phone.")
        val r = when (name) {
            STATE -> device.state()
            WAKE -> device.wake()
            UNLOCK -> device.unlock()
            else -> throw McpTaskTools.ToolError("Unknown tool: $name")
        }
        return r.toJson()
    }

    companion object {
        const val STATE = "orbit_device_state"
        const val WAKE = "orbit_wake_device"
        const val UNLOCK = "orbit_unlock_device"
    }
}
