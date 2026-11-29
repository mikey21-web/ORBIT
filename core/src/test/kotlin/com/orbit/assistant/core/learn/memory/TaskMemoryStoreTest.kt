package com.orbit.assistant.core.learn.memory

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TaskMemoryStoreTest {
    private class FakePersistence(var stored: List<TaskMemory> = emptyList()) : TaskMemoryPersistence {
        var saves = 0
        override fun load() = stored
        override fun save(items: List<TaskMemory>) { saves++; stored = items }
    }

    private var now = 1_000L
    private var seq = 0
    private fun store(p: FakePersistence = FakePersistence(), limit: Int = 200) =
        TaskMemoryStore(p, clock = { now }, ids = { "id${++seq}" }, limit = limit)

    private fun task(id: String, createdAt: Long = now, goal: String = "\u76ee\u6807") =
        TaskMemory(id, goal, "\u7ed3\u8bba", emptyList(), emptyList(), createdAt, emptyList())

    @Test fun addForgetClearAll() {
        val s = store()
        assertTrue(s.add(task("a")))
        assertTrue(s.add(task("b", goal = "\u53e6\u4e00\u4e2a")))
        assertEquals(listOf("a", "b"), s.items.value.map { it.id })
        assertTrue(s.forget("a"))
        assertEquals(listOf("b"), s.items.value.map { it.id })
        assertFalse(s.forget("nope"))
        s.clearAll()
        assertTrue(s.items.value.isEmpty())
    }

    @Test fun limitDropsOldest() {
        val s = store(limit = 2)
        assertTrue(s.add(task("1", createdAt = 1L)))
        assertTrue(s.add(task("2", createdAt = 2L)))
        assertTrue(s.add(task("3", createdAt = 3L)))
        assertEquals(listOf("2", "3"), s.items.value.map { it.id })
    }

    @Test fun duplicateIdRejected() {
        val s = store()
        assertTrue(s.add(task("a")))
        assertFalse(s.add(task("a", goal = "\u91cd\u590d")))
        assertEquals(1, s.items.value.size)
    }

    @Test fun unreadableFileNeverOverwrittenThenRetried() {
        var failures = 2
        val p = object : TaskMemoryPersistence {
            var stored = listOf(task("old"))
            var saves = 0
            override fun load(): List<TaskMemory> { if (failures-- > 0) throw java.security.KeyStoreException("busy"); return stored }
            override fun save(items: List<TaskMemory>) { saves++; stored = items }
        }
        val s = TaskMemoryStore(p, clock = { now }, ids = { "id${++seq}" })
        assertFalse(s.available)
        assertTrue(s.items.value.isEmpty())
        assertFalse(s.add(task("new"))) // \u524d\u4e24\u6b21\u8bfb\u90fd\u5931\u8d25,\u62d2\u7edd\u5199\u5165
        assertEquals(0, p.saves)
        // \u7b2c\u4e09\u6b21\u8bfb\u5230\u4e86:\u539f\u6709\u7684\u8fd8\u5728,\u65b0\u7684\u52a0\u5728\u540e\u9762
        assertTrue(s.add(task("new")))
        assertTrue(s.available)
        assertEquals(listOf("old", "new"), p.stored.map { it.id })
    }

    @Test fun clearAllWorksEvenWhenFileUnreadable() {
        val p = object : TaskMemoryPersistence {
            override fun load(): List<TaskMemory> = throw java.security.KeyStoreException("busy")
            override fun save(items: List<TaskMemory>) = Unit
        }
        val s = TaskMemoryStore(p, clock = { now }, ids = { "id${++seq}" })
        s.clearAll() // \u6e05\u9664\u4e0d\u4f9d\u8d56\u8bfb\u5230\u6587\u4ef6
        assertTrue(s.available)
        assertTrue(s.items.value.isEmpty())
    }
}
