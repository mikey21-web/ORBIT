package com.orbit.assistant.frontdesk

import com.orbit.assistant.core.learn.memory.MemoryIndex
import com.orbit.assistant.core.learn.memory.MemoryItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withTimeoutOrNull

/** \u653e\u8fdb\u524d\u53f0\u4e0a\u4e0b\u6587\u7684\u76f8\u5173\u8bb0\u5fc6\u603b\u5171\u6700\u591a\u8fd9\u4e48\u591a\u5b57\u3002 */
const val DESK_MEMORY_MAX_CHARS = 1_500

/** \u6bcf\u53e5\u8bdd\u6700\u591a\u53d6\u8fd9\u4e48\u591a\u6761\u76f8\u5173\u8bb0\u5fc6\u3002 */
private const val DESK_MEMORY_ITEMS = 5

/** \u67e5\u4e00\u6b21\u8bb0\u5fc6\u6700\u591a\u7b49\u8fd9\u4e48\u4e45;\u8bfb\u8bb0\u5fc6\u6587\u4ef6\u5361\u4f4f\u65f6\u53ea\u5c11\u8fd9\u4e00\u6bb5,\u524d\u53f0\u7167\u5e38\u8bf4\u8bdd\u3002 */
const val DESK_MEMORY_TIMEOUT_MS = 3_000L

/**
 * \u524d\u53f0\u6bcf\u53e5\u7528\u6237\u539f\u8bdd\u7684\u76f8\u5173\u8bb0\u5fc6:\u8bb0\u5fc6\u603b\u5f00\u5173([enabled])\u5f00\u7740\u65f6\u6309\u8fd9\u53e5\u8bdd\u68c0\u7d22,\u4e00\u6761\u4e00\u884c,\u603b\u957f\u4e0d\u8d85\u8fc7 [DESK_MEMORY_MAX_CHARS];
 * \u5f00\u5173\u5173\u7740\u3001\u6ca1\u68c0\u7d22\u5230\u3001\u6216\u8d85\u8fc7 [timeoutMs] \u8fd8\u6ca1\u8bfb\u51fa\u6765\u65f6\u4e3a null\u3002\u53ea\u8bfb\u672c\u673a\u8bb0\u5fc6,\u4e0d\u8054\u7f51\u3002
 */
class AppDeskMemory(
    private val enabled: () -> Boolean,
    private val items: () -> List<MemoryItem>,
    private val timeoutMs: Long = DESK_MEMORY_TIMEOUT_MS,
) {
    suspend fun recall(text: String): String? {
        if (!enabled()) return null
        return withTimeoutOrNull(timeoutMs) {
            runInterruptible(Dispatchers.IO) { render(MemoryIndex(items()).search(text, DESK_MEMORY_ITEMS).map { it.first }) }
        }
    }

    private fun render(found: List<MemoryItem>): String? {
        val out = StringBuilder()
        for (item in found) {
            val line = "- " + item.content
            val next = if (out.isEmpty()) line else "\n$line"
            if (out.length + next.length > DESK_MEMORY_MAX_CHARS) {
                // \u7b2c\u4e00\u6761\u5c31\u8d85\u957f\u65f6\u622a\u77ed\u653e\u8fdb\u53bb,\u522b\u7684\u653e\u4e0d\u4e0b\u5c31\u4e0d\u653e\u4e86\u3002
                if (out.isEmpty()) out.append(line.takeWhole(DESK_MEMORY_MAX_CHARS))
                break
            }
            out.append(next)
        }
        return out.toString().ifBlank { null }
    }
}
