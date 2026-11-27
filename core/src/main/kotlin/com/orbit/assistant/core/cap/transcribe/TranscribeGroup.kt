package com.orbit.assistant.core.cap.transcribe

import com.orbit.assistant.core.tool.AgentTool

internal object TranscribeGroup {
    val tools: List<AgentTool> = listOf(AudioTranscribe)
}
