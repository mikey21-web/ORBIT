package com.orbit.assistant.core.learn.memory

import org.junit.Assert.assertEquals
import org.junit.Test

class TaskMemoryIndexTest {
    private fun task(
        id: String, goal: String = "\u76ee\u6807$id", conclusion: String = "\u7ed3\u8bba$id",
        apps: List<String> = emptyList(), sites: List<String> = emptyList(), createdAt: Long = 0L,
        labels: List<String> = emptyList(),
    ) = TaskMemory(id, goal, conclusion, apps, sites, createdAt, labels.map { TaskMemoryStep(0L, it, "\u539f\u6587$it") })

    @Test fun keywordMatchesGoalConclusionAndStepLabels() {
        val items = listOf(
            task("a", goal = "\u5e2e\u5988\u5988\u4e70\u836f"),
            task("b", conclusion = "\u5df2\u5e2e\u5988\u5988\u4e70\u597d\u836f"),
            task("c", labels = listOf("\u6253\u5f00\u4e70\u836f\u5e94\u7528")),
            task("d", goal = "\u8ba2\u9152\u5e97"),
        )
        val idx = TaskMemoryIndex(items)
        assertEquals(listOf("a", "b", "c"), idx.search("\u836f", null, null, 10).map { it.id })
        assertEquals(listOf("d"), idx.search("\u9152\u5e97", null, null, 10).map { it.id })
    }

    @Test fun appFilterMatchesPackage() {
        val items = listOf(task("a", apps = listOf("com.taobao")), task("b", apps = listOf("com.wechat")))
        assertEquals(listOf("a"), TaskMemoryIndex(items).search("", "com.taobao", null, 10).map { it.id })
        assertEquals(emptyList<String>(), TaskMemoryIndex(items).search("", "com.none", null, 10).map { it.id })
    }

    @Test fun sinceKeepsOnlyNewerAndSortedNewestFirst() {
        val items = listOf(
            task("old", createdAt = 1_000L),
            task("mid", createdAt = 2_000L),
            task("new", createdAt = 3_000L),
        )
        val idx = TaskMemoryIndex(items)
        assertEquals(listOf("new", "mid"), idx.search("", null, 2_000L, 10).map { it.id })
        assertEquals(listOf("new", "mid", "old"), idx.search("", null, null, 10).map { it.id })
        assertEquals(listOf("new"), idx.search("", null, null, 1).map { it.id })
    }

    @Test fun hitKeepsCompactFields() {
        val m = task("a", goal = "\u76ee\u6807", apps = listOf("com.x"), createdAt = 9L, labels = listOf("\u4e00", "\u4e8c"))
        val h = TaskMemoryIndex.hit(m)
        assertEquals("a", h.id)
        assertEquals(listOf("com.x"), h.apps)
        assertEquals(2, h.steps)
        assertEquals(9L, h.createdAt)
    }
}
