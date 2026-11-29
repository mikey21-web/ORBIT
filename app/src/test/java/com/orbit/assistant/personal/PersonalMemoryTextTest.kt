package com.orbit.assistant.personal

import com.orbit.assistant.core.learn.memory.MemoryContext
import com.orbit.assistant.core.learn.memory.MemoryItem
import com.orbit.assistant.core.learn.memory.MemoryKind
import com.orbit.assistant.core.learn.memory.MemorySource
import com.orbit.assistant.core.learn.memory.MemoryStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PersonalMemoryTextTest {
    private fun item(i: Int, content: String, type: String = "user_said", status: MemoryStatus = MemoryStatus.active, pinned: Boolean = false) = MemoryItem(
        id = "m$i", kind = MemoryKind.fact, content = content, keywords = emptyList(),
        source = MemorySource(type, atMs = 0L), status = status, pinned = pinned, createdAt = 0L, updatedAt = i.toLong(),
    )

    // \u7f6e\u9876\u5728\u524d\u3001\u65b0\u7684\u5728\u524d;\u6ca1\u6279\u51c6\u7684\u4e0d\u5e26;Orbit \u81ea\u5df1\u5f52\u7eb3\u7684\u90a3\u6761,\u6807\u8bb0\u5728\u6700\u524d\u9762
    @Test fun ordersItemsAndMarksInferredOnesUpFront() {
        val text = personalMemoryText(listOf(
            item(1, "\u7528\u6237\u559c\u6b22\u559d\u8336"),
            item(2, "\u7528\u6237\u5e38\u5728\u5f20\u6c5f\u4e00\u5e26\u6d3b\u52a8", type = MemoryContext.INFERRED),
            item(3, "\u7f6e\u9876\u7684\u4e8b", pinned = true),
            item(4, "\u8fd8\u6ca1\u6279\u51c6\u7684\u505a\u6cd5", status = MemoryStatus.pending),
        ))
        assertEquals(listOf("\u7f6e\u9876\u7684\u4e8b", PERSONAL_INFERRED_MARK + "\u7528\u6237\u5e38\u5728\u5f20\u6c5f\u4e00\u5e26\u6d3b\u52a8", "\u7528\u6237\u559c\u6b22\u559d\u8336"), text.lines())
    }

    // \u88c5\u5230\u4e0a\u9650\u4e3a\u6b62\u6309\u6574\u6761\u7b97:\u6bcf\u4e00\u6761\u8981\u4e48\u5b8c\u6574\u5e26\u7740(\u5f52\u7eb3\u7684\u8fde\u540c\u6807\u8bb0),\u8981\u4e48\u4e0d\u5e26,\u4e0d\u4f1a\u53ea\u5269\u534a\u6761\u3001\u4e22\u4e86\u300c\u4e0d\u662f\u7528\u6237\u8bf4\u7684\u300d
    @Test fun neverCutsAnItemOrItsMarkAtTheLimit() {
        val body = "\u5b57".repeat(200)
        // 32 \u6761\u5404 200 \u5b57\u4e4b\u540e,\u6b63\u597d\u8f6e\u5230\u4e00\u6761\u5f52\u7eb3\u7684:\u65e7\u5199\u6cd5\u6574\u6bb5\u622a\u5230 6500 \u5b57,\u8fd9\u4e00\u6761\u53ea\u5269\u524d 68 \u4e2a\u5b57\u3001\u6807\u8bb0\u5728\u540e\u9762\u88ab\u622a\u6389
        val items = (1..32).map { item(100 - it, body) } + item(1, "\u5f52".repeat(200), type = MemoryContext.INFERRED) + (1..7).map { item(-it, body) }
        val text = personalMemoryText(items)
        assertTrue(text.length <= 6500)
        val lines = text.lines()
        assertTrue(lines.all { it == body || it == PERSONAL_INFERRED_MARK + "\u5f52".repeat(200) })
        assertFalse("\u5f52\u7eb3\u7684\u90a3\u6761\u88c5\u4e0d\u4e0b\u5c31\u6574\u6761\u4e0d\u5e26", lines.any { it.startsWith("\u5f52") })
        // \u4e0a\u9650\u653e\u5bbd\u4e00\u70b9\u5c31\u6574\u6761\u5e26\u4e0a,\u6807\u8bb0\u5728\u524d
        assertTrue(personalMemoryText(items, max = 7000).lines().any { it == PERSONAL_INFERRED_MARK + "\u5f52".repeat(200) })
    }
}
