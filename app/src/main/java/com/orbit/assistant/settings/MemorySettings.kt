package com.orbit.assistant.settings

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.File

/**
 * \u300c\u8bb0\u5fc6\u4e0e\u6280\u80fd\u300d\u7684\u5f00\u5173:[useMemory] \u603b\u5f00\u5173(\u5173 = \u4e0d\u68c0\u7d22\u3001\u4e0d\u6ce8\u5165\u3001\u4e0d\u63d0\u53d6\u3001\u4e0d\u63d0\u4f9b\u8bb0\u5fc6\u5de5\u5177);
 * [autoRemember]\u300c\u81ea\u52a8\u8bb0\u4f4f\u6211\u8bf4\u8fc7\u7684\u4e8b\u300d;[learnSkills]\u300c\u4ece\u529e\u6210\u7684\u4efb\u52a1\u91cc\u5b66\u6280\u80fd\u300d(\u9ed8\u8ba4\u5f00,\u5b66\u5230\u7684\u8981\u7528\u6237\u6536\u4e0b\u624d\u7528)\u3002
 */
data class MemorySwitches(
    val useMemory: Boolean = true,
    val autoRemember: Boolean = true,
    val learnSkills: Boolean = true,
    /** \u4efb\u52a1\u7ed3\u675f\u65f6\u81ea\u52a8\u8bb0\u4e00\u6761\u8de8\u4f1a\u8bdd\u6458\u8981,\u4f9b\u4e0b\u6b21\u540c\u7c7b\u4efb\u52a1\u68c0\u7d22;\u5173\u6389\u5c31\u65e2\u4e0d\u8bb0\u3001\u4e5f\u4e0d\u63d0\u4f9b\u68c0\u7d22\u5de5\u5177\u3002 */
    val rememberTasks: Boolean = true,
    /**
     * \u300c\u8ba9 Orbit \u81ea\u5df1\u5f52\u7eb3\u7740\u8bb0\u300d:\u7528\u6237\u8ba9\u5b83\u8bb0\u7684\u65f6\u5019,\u5185\u5bb9\u91cc\u6709\u7528\u6237\u6ca1\u4eb2\u53e3\u8bf4\u8fc7\u7684\u5177\u4f53\u503c(\u5b83\u81ea\u5df1\u603b\u7ed3\u3001\u63a8\u65ad\u51fa\u6765\u7684)\u4e5f\u5b58,
     * \u6765\u6e90\u53e6\u6807\u6210 Orbit \u5f52\u7eb3\u7684\u3002\u9ed8\u8ba4\u5173:\u53ea\u8bb0\u7528\u6237\u4eb2\u53e3\u8bf4\u7684,\u522b\u7684\u4e0d\u6536\u3002
     */
    val inferMemories: Boolean = false,
) {
    val taskMemoryEnabled: Boolean get() = useMemory && rememberTasks
}

/**
 * \u5f00\u5173\u5b58\u6210\u4e00\u4e2a\u5c0f JSON \u6587\u4ef6;\u8bfb\u4e0d\u61c2\u6309\u9ed8\u8ba4\u503c\u3002
 * \u65e7\u7248\u672c\u5b58\u4e0b\u7684\u6587\u4ef6\u6ca1\u6709 [LEARN_DEFAULT_APPLIED]:\u90a3\u65f6\u300c\u5b66\u6280\u80fd\u300d\u9ed8\u8ba4\u5173,\u8bfb\u7684\u65f6\u5019\u5347\u7ea7\u4e00\u6b21\u6253\u5f00;\u4e4b\u540e\u4e00\u5b58\u5c31\u5e26\u4e0a\u5b83,\u7528\u6237\u624b\u52a8\u5173\u6389\u5c31\u4fdd\u6301\u5173\u95ed\u3002
 */
class MemorySettings(private val file: File) {
    private val _switches = MutableStateFlow(read())
    val switches: StateFlow<MemorySwitches> = _switches.asStateFlow()

    @Synchronized fun update(transform: (MemorySwitches) -> MemorySwitches) {
        val next = transform(_switches.value)
        file.parentFile?.mkdirs()
        file.writeText(buildJsonObject {
            put("useMemory", next.useMemory); put("autoRemember", next.autoRemember); put("learnSkills", next.learnSkills)
            put("rememberTasks", next.rememberTasks); put("inferMemories", next.inferMemories)
            put(LEARN_DEFAULT_APPLIED, true)
        }.toString())
        _switches.value = next
    }

    private fun read(): MemorySwitches {
        val o = runCatching { Json.parseToJsonElement(file.readText()) as? JsonObject }.getOrNull() ?: return MemorySwitches()
        fun b(k: String, d: Boolean) = (o[k] as? JsonPrimitive)?.booleanOrNull ?: d
        val def = MemorySwitches()
        val upgraded = b(LEARN_DEFAULT_APPLIED, false)
        return MemorySwitches(b("useMemory", def.useMemory), b("autoRemember", def.autoRemember),
            if (upgraded) b("learnSkills", def.learnSkills) else def.learnSkills,
            b("rememberTasks", def.rememberTasks), b("inferMemories", def.inferMemories))
    }

    private companion object {
        const val LEARN_DEFAULT_APPLIED = "learnDefaultApplied"
    }
}
