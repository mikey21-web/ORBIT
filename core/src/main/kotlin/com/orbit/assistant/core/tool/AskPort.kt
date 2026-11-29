package com.orbit.assistant.core.tool

internal interface AskPort {
    suspend fun awaitAnswer(prompt: String, options: List<String>?): String?
}
