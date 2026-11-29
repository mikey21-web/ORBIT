package com.orbit.assistant.core.tool

import com.orbit.assistant.core.model.Part

fun interface SubActions {
    suspend fun run(call: Part.ToolCall): ToolExecution
}
