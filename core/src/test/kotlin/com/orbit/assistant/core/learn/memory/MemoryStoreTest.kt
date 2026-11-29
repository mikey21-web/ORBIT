package com.orbit.assistant.core.learn.memory

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MemoryStoreTest {
    private class FakePersistence(var stored: List<MemoryItem> = emptyList()) : MemoryPersistence {
        var saves = 0
        var failNext = false
        override fun load() = stored
        override fun save(items: List<MemoryItem>) {
            if (failNext) { failNext = false; throw java.io.IOException("disk full") }
            saves++; stored = items
        }
    }

    private var now = 1_000L
    private var seq = 0
    private fun store(p: FakePersistence = FakePersistence(), limit: Int = 500) =
        MemoryStore(p, clock = { now }, ids = { "id${++seq}" }, limit = limit)

    private val said = MemorySource(type = "user_said", quote = "\u5916\u5356\u4e0d\u8981\u9999\u83dc", conversationId = "c1", atMs = 1L)

    private fun rejectCode(r: Result<*>) = (r.exceptionOrNull() as MemoryRejected).code

    @Test fun procedureStartsPendingOthersActive() {
        val s = store()
        assertEquals(MemoryStatus.active, s.add(MemoryKind.fact, "\u7528\u6237\u7684\u5988\u5988\u5907\u6ce8\u4e3a\u8001\u5988", listOf("\u5988\u5988"), said).getOrThrow().item.status)
        assertEquals(MemoryStatus.active, s.add(MemoryKind.preference, "\u5916\u5356\u4e0d\u8981\u9999\u83dc", listOf("\u5916\u5356"), said).getOrThrow().item.status)
        assertEquals(MemoryStatus.pending, s.add(MemoryKind.procedure, "\u70b9\u5916\u5356\u5148\u6bd4\u4ef7", listOf("\u5916\u5356"), said).getOrThrow().item.status)
    }

    @Test fun limitEnforced() {
        val s = store(limit = 2)
        s.add(MemoryKind.fact, "\u4e00", emptyList(), said).getOrThrow()
        s.add(MemoryKind.procedure, "\u4e8c", emptyList(), said).getOrThrow() // pending \u4e5f\u7b97
        assertEquals("memory_full", rejectCode(s.add(MemoryKind.fact, "\u4e09", emptyList(), said)))
        assertEquals(2, s.items.value.size)
    }

    @Test fun contentLengthEnforced() {
        val s = store()
        assertEquals("too_long", rejectCode(s.add(MemoryKind.fact, "   ", emptyList(), said)))
        assertEquals("too_long", rejectCode(s.add(MemoryKind.fact, "\u5b57".repeat(201), emptyList(), said)))
        assertTrue(s.add(MemoryKind.fact, "\u5b57".repeat(200), emptyList(), said).isSuccess)
        val id = s.items.value.single().id
        assertEquals("too_long", rejectCode(s.update(id, "\u5b57".repeat(201), null, null)))
    }

    @Test fun sensitiveRejected() {
        val s = store()
        assertEquals("sensitive", rejectCode(s.add(MemoryKind.fact, "\u652f\u4ed8\u5bc6\u7801\u662f123456", emptyList(), said)))
        assertEquals("sensitive", rejectCode(s.add(MemoryKind.fact, "\u7528\u6237\u559c\u6b22\u6e05\u6de1", listOf("\u9a8c\u8bc1\u7801 8842"), said)))
        assertTrue(s.items.value.isEmpty())
    }

    @Test fun updateKeepsBeforeAndUndoRestores() {
        val s = store()
        val added = s.add(MemoryKind.preference, "\u5916\u5356\u4e0d\u8981\u9999\u83dc", listOf("\u5916\u5356"), said).getOrThrow()
        now = 2_000L
        val upd = s.update(added.item.id, "\u5916\u5356\u4e0d\u8981\u9999\u83dc\u548c\u8471", null, null).getOrThrow()
        assertEquals(added.item, upd.before)
        assertEquals("\u5916\u5356\u4e0d\u8981\u9999\u83dc\u548c\u8471", upd.item.content)
        assertEquals("\u5916\u5356\u4e0d\u8981\u9999\u83dc", upd.item.replaces)
        assertEquals(listOf("\u5916\u5356"), upd.item.keywords)
        assertEquals(2_000L, upd.item.updatedAt)
        assertTrue(s.undo(upd.undoToken))
        assertEquals(listOf(added.item), s.items.value)
        assertFalse(s.undo(upd.undoToken)) // \u4ee4\u724c\u7528\u8fc7\u5373\u5931\u6548
        assertEquals("not_found", rejectCode(s.update("nope", "x", null, null)))
    }

    @Test fun forgetThenUndoRestores() {
        val s = store()
        val added = s.add(MemoryKind.fact, "\u7528\u6237\u4f4f\u5728\u6d66\u4e1c", emptyList(), said).getOrThrow()
        val f = s.forget(added.item.id).getOrThrow()
        assertEquals(added.item, f.before)
        assertTrue(s.items.value.isEmpty())
        assertTrue(s.undo(f.undoToken))
        assertEquals(listOf(added.item), s.items.value)
        assertEquals("not_found", rejectCode(s.forget("nope")))
    }

    @Test fun addThenUndoRemoves() {
        val s = store()
        val added = s.add(MemoryKind.fact, "\u7528\u6237\u4f4f\u5728\u6d66\u4e1c", emptyList(), said).getOrThrow()
        assertTrue(s.undo(added.undoToken))
        assertTrue(s.items.value.isEmpty())
        assertFalse(s.undo("unknown"))
    }

    @Test fun undoTokensKeepOnlyLatest50() {
        val s = store()
        val tokens = (1..51).map { s.add(MemoryKind.fact, "\u4e8b\u5b9e$it", emptyList(), said).getOrThrow().undoToken }
        assertFalse(s.undo(tokens.first()))
        assertTrue(s.undo(tokens.last()))
    }

    @Test fun approveMakesActive() {
        val s = store()
        val p = s.add(MemoryKind.procedure, "\u70b9\u5916\u5356\u5148\u6bd4\u4ef7", emptyList(), said).getOrThrow()
        assertTrue(s.approve(p.item.id))
        assertEquals(MemoryStatus.active, s.items.value.single().status)
        assertFalse(s.approve(p.item.id)) // \u5df2\u751f\u6548
        assertFalse(s.approve("nope"))
        s.setPinned(p.item.id, true)
        assertTrue(s.items.value.single().pinned)
    }

    @Test fun markUsedCountsAndTimestamps() {
        val s = store()
        val a = s.add(MemoryKind.fact, "\u7532", emptyList(), said).getOrThrow().item
        val b = s.add(MemoryKind.fact, "\u4e59", emptyList(), said).getOrThrow().item
        now = 5_000L
        s.markUsed(listOf(a.id))
        s.markUsed(listOf(a.id))
        val byId = s.items.value.associateBy { it.id }
        assertEquals(2, byId.getValue(a.id).useCount)
        assertEquals(5_000L, byId.getValue(a.id).lastUsedAt)
        assertEquals(0, byId.getValue(b.id).useCount)
        assertNull(byId.getValue(b.id).lastUsedAt)
    }

    @Test fun everyChangePersists() {
        val p = FakePersistence()
        val s = store(p)
        val a = s.add(MemoryKind.procedure, "\u505a\u6cd5", emptyList(), said).getOrThrow()
        assertEquals(1, p.saves)
        s.update(a.item.id, "\u65b0\u505a\u6cd5", listOf("k"), null).getOrThrow(); assertEquals(2, p.saves)
        s.approve(a.item.id); assertEquals(3, p.saves)
        s.setPinned(a.item.id, true); assertEquals(4, p.saves)
        s.markUsed(listOf(a.item.id)); assertEquals(5, p.saves)
        val f = s.forget(a.item.id).getOrThrow(); assertEquals(6, p.saves)
        s.undo(f.undoToken); assertEquals(7, p.saves)
        s.clearAll(); assertEquals(8, p.saves)
        assertEquals(s.items.value, p.stored)
        // \u88ab\u62d2\u7684\u5199\u5165\u4e0d\u843d\u76d8
        s.add(MemoryKind.fact, "", emptyList(), said)
        assertEquals(8, p.saves)
        // \u91cd\u5f00\u65f6\u4ece\u843d\u76d8\u5185\u5bb9\u8bfb\u56de
        val p2 = FakePersistence()
        val s1 = store(p2)
        s1.add(MemoryKind.fact, "\u7532", emptyList(), said)
        assertEquals(p2.stored, store(p2).items.value)
    }

    @Test fun clearAllEmpties() {
        val s = store()
        val a = s.add(MemoryKind.fact, "\u7532", emptyList(), said).getOrThrow()
        s.clearAll()
        assertTrue(s.items.value.isEmpty())
        assertFalse(s.undo(a.undoToken)) // \u6e05\u9664\u540e\u4e0d\u80fd\u64a4\u9500\u56de\u6765
    }

    @Test fun updatedProcedureNeedsApprovalAgain() {
        val s = store()
        val p = s.add(MemoryKind.procedure, "\u70b9\u5916\u5356\u5148\u6bd4\u4ef7", emptyList(), said).getOrThrow()
        s.approve(p.item.id)
        assertEquals(MemoryStatus.pending, s.update(p.item.id, "\u70b9\u5916\u5356\u5148\u6bd4\u4e09\u5bb6", null, said).getOrThrow().item.status)
        s.approve(p.item.id)
        val manual = MemorySource(type = "manual", atMs = 3L)
        assertEquals(MemoryStatus.active, s.update(p.item.id, "\u70b9\u5916\u5356\u5148\u6bd4\u4e24\u5bb6", null, manual).getOrThrow().item.status)
        assertEquals(MemoryStatus.active, s.update(p.item.id, "\u70b9\u5916\u5356\u5148\u6bd4\u56db\u5bb6", null, null).getOrThrow().item.status)
    }

    @Test fun updateUndoRefusedAfterLaterChange() {
        val s = store()
        val a = s.add(MemoryKind.fact, "\u7532", emptyList(), said).getOrThrow()
        val first = s.update(a.item.id, "\u4e59", null, null).getOrThrow()
        val second = s.update(a.item.id, "\u4e19", null, null).getOrThrow()
        assertFalse(s.undo(first.undoToken)) // \u4e4b\u540e\u53c8\u6539\u8fc7,\u4e0d\u80fd\u628a\u300c\u4e19\u300d\u62b9\u6389
        assertEquals("\u4e19", s.items.value.single().content)
        assertTrue(s.undo(second.undoToken))
        assertEquals("\u4e59", s.items.value.single().content)
        val third = s.update(a.item.id, "\u4e01", null, null).getOrThrow()
        s.forget(a.item.id).getOrThrow()
        assertFalse(s.undo(third.undoToken)) // \u5df2\u5fd8\u6389\u7684\u4e0d\u4f1a\u88ab\u66f4\u65b0\u64a4\u9500\u6084\u6084\u590d\u6d3b
        assertTrue(s.items.value.isEmpty())
    }

    @Test fun updateUndoKeepsUsageAndPin() {
        val s = store()
        val a = s.add(MemoryKind.fact, "\u7532", emptyList(), said).getOrThrow()
        val upd = s.update(a.item.id, "\u4e59", null, null).getOrThrow()
        now = 9_000L
        s.markUsed(listOf(a.item.id))
        s.setPinned(a.item.id, true)
        assertTrue(s.undo(upd.undoToken)) // \u7528\u8fc7\u3001\u7f6e\u9876\u4e0d\u7b97\u53c8\u88ab\u6539\u8fc7
        val cur = s.items.value.single()
        assertEquals("\u7532", cur.content)
        assertEquals(1, cur.useCount)
        assertEquals(9_000L, cur.lastUsedAt)
        assertTrue(cur.pinned)
    }

    @Test fun unreadableFileNeverOverwrittenAndRetried() {
        var failures = 2
        val p = object : MemoryPersistence {
            var stored = listOf(MemoryItem("old", MemoryKind.fact, "\u539f\u6709\u7684\u8bb0\u5fc6", emptyList(), said, MemoryStatus.active, createdAt = 0, updatedAt = 0))
            var saves = 0
            override fun load(): List<MemoryItem> { if (failures-- > 0) throw java.security.KeyStoreException("busy"); return stored }
            override fun save(items: List<MemoryItem>) { saves++; stored = items }
        }
        val s = MemoryStore(p, clock = { now }, ids = { "id${++seq}" })
        assertFalse(s.available)
        assertTrue(s.items.value.isEmpty())
        assertEquals("unavailable", rejectCode(s.add(MemoryKind.fact, "\u65b0\u7684", emptyList(), said))) // \u7b2c\u4e8c\u6b21\u8bfb\u4e5f\u5931\u8d25
        assertEquals(0, p.saves)
        s.markUsed(listOf("old"))
        assertEquals(0, p.saves)
        // \u7b2c\u4e09\u6b21\u8bfb\u5230\u4e86:\u539f\u6709\u7684\u8fd8\u5728,\u65b0\u7684\u52a0\u5728\u540e\u9762
        assertTrue(s.add(MemoryKind.fact, "\u65b0\u7684", emptyList(), said).isSuccess)
        assertTrue(s.available)
        assertEquals(listOf("\u539f\u6709\u7684\u8bb0\u5fc6", "\u65b0\u7684"), p.stored.map { it.content })
    }

    @Test fun contentWhitespaceCollapsed() {
        val s = store()
        val a = s.add(MemoryKind.fact, "  \u7528\u6237\u4f4f\u5728\n\u6d66\u4e1c   \u5f20\u6c5f ", listOf(" \u4f4f \u5740 "), said).getOrThrow()
        assertEquals("\u7528\u6237\u4f4f\u5728 \u6d66\u4e1c \u5f20\u6c5f", a.item.content)
        assertEquals(listOf("\u4f4f \u5740"), a.item.keywords)
        assertEquals("\u7528\u6237\u4f4f\u5728 \u5f20\u6c5f", s.update(a.item.id, "\u7528\u6237\u4f4f\u5728\t\t\u5f20\u6c5f", null, null).getOrThrow().item.content)
    }

    @Test fun replacesNotSetWhenContentUnchanged() {
        val s = store()
        val a = s.add(MemoryKind.fact, "\u7528\u6237\u4f4f\u5728\u6d66\u4e1c", emptyList(), said).getOrThrow()
        assertNull(s.update(a.item.id, "\u7528\u6237\u4f4f\u5728\u6d66\u4e1c", listOf("\u4f4f\u5740"), null).getOrThrow().item.replaces)
        val moved = s.update(a.item.id, "\u7528\u6237\u4f4f\u5728\u5f20\u6c5f", null, null).getOrThrow().item
        assertEquals("\u7528\u6237\u4f4f\u5728\u6d66\u4e1c", moved.replaces)
        assertEquals("\u7528\u6237\u4f4f\u5728\u6d66\u4e1c", s.update(a.item.id, "\u7528\u6237\u4f4f\u5728\u5f20\u6c5f", listOf("\u5bb6"), null).getOrThrow().item.replaces)
    }

    @Test fun undoTokenKeptWhenPersistFails() {
        val p = FakePersistence()
        val s = store(p)
        val a = s.add(MemoryKind.fact, "\u7532", emptyList(), said).getOrThrow()
        p.failNext = true
        assertTrue(runCatching { s.undo(a.undoToken) }.isFailure)
        assertEquals(1, s.items.value.size)
        assertTrue(s.undo(a.undoToken))
        assertTrue(s.items.value.isEmpty())
    }

    @Test fun duplicateIdsNeverAddUpdateOrDelete() {
        val first = MemoryItem("same", MemoryKind.fact, "\u7532", emptyList(), said, MemoryStatus.active, createdAt = 0, updatedAt = 0)
        val second = first.copy(content = "\u4e59")
        val p = FakePersistence(listOf(first, second))
        val s = MemoryStore(p, clock = { now }, ids = { "same" })
        assertEquals("duplicate_id", rejectCode(s.add(MemoryKind.fact, "\u4e19", emptyList(), said)))
        assertEquals("duplicate_id", rejectCode(s.update("same", "\u6539\u8fc7\u7684", null, said)))
        assertEquals("duplicate_id", rejectCode(s.forget("same")))
        assertEquals(listOf("\u7532", "\u4e59"), s.items.value.map { it.content })
        assertEquals(0, p.saves)
    }
}
