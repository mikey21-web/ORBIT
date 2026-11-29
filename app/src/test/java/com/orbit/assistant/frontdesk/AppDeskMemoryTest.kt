package com.orbit.assistant.frontdesk

import com.orbit.assistant.core.learn.memory.MemoryItem
import com.orbit.assistant.core.learn.memory.MemoryKind
import com.orbit.assistant.core.learn.memory.MemorySource
import com.orbit.assistant.core.learn.memory.MemoryStatus
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch

class AppDeskMemoryTest {
    private fun item(id: String, content: String, keywords: List<String> = emptyList()) =
        MemoryItem(id, MemoryKind.preference, content, keywords, MemorySource("manual", atMs = 1), MemoryStatus.active, createdAt = 1, updatedAt = 1)

    @Test fun recallsMatchingItems() = runBlocking {
        val memory = AppDeskMemory({ true }, { listOf(item("a", "\u559c\u6b22\u9760\u7a97\u7684\u5ea7\u4f4d", listOf("\u5ea7\u4f4d")), item("b", "\u4f4f\u5728\u4e0a\u6d77")) })
        assertEquals("- \u559c\u6b22\u9760\u7a97\u7684\u5ea7\u4f4d", memory.recall("\u8ba2\u7968\u8981\u9760\u7a97\u5ea7\u4f4d"))
    }

    @Test fun switchedOffOrNothingFoundIsNull() = runBlocking {
        assertNull(AppDeskMemory({ false }, { listOf(item("a", "\u559c\u6b22\u9760\u7a97\u7684\u5ea7\u4f4d", listOf("\u5ea7\u4f4d"))) }).recall("\u5ea7\u4f4d"))
        assertNull(AppDeskMemory({ true }, { listOf(item("a", "\u4f4f\u5728\u4e0a\u6d77")) }).recall("\u5929\u6c14"))
    }

    @Test fun totalLengthIsCapped() = runBlocking {
        val items = (1..5).map { item("i$it", "\u5ea7\u4f4d\u504f\u597d\u7b2c${it}\u6761" + "\u5f88".repeat(600), listOf("\u5ea7\u4f4d")) }
        val text = AppDeskMemory({ true }, { items }).recall("\u5ea7\u4f4d")!!
        assertTrue(text.length <= DESK_MEMORY_MAX_CHARS)
        assertTrue(text.isNotEmpty())
    }

    // \u8bfb\u8bb0\u5fc6\u5361\u4f4f\u65f6\u53ea\u5c11\u8fd9\u4e00\u6bb5,\u4e0d\u80fd\u628a\u524d\u53f0\u62d6\u4f4f\u3002
    @Test fun hungLookupTimesOut() = runBlocking {
        val never = CountDownLatch(1)
        val memory = AppDeskMemory({ true }, { never.await(); emptyList() }, timeoutMs = 200)
        assertNull(memory.recall("\u5ea7\u4f4d"))
    }
}
