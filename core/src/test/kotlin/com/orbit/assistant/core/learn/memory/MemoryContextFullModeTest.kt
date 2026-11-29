package com.orbit.assistant.core.learn.memory

import com.orbit.assistant.core.agent.TokenEstimate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * \u8bb0\u5fc6\u5168\u91cf\u6ce8\u5165(\u4ea7\u54c1\u7684\u9ed8\u8ba4:\u88c5\u5f97\u4e0b\u5c31\u4e00\u6761\u4e0d\u843d,\u88c5\u4e0d\u4e0b\u624d\u9000\u56de\u68c0\u7d22)\u3002
 */
class MemoryContextFullModeTest {
    @Test fun fullGivesEveryActiveItem() {
        // \u4e0e goal \u8bcd\u9762\u5b8c\u5168\u65e0\u5173,\u4ee5\u524d\u4f1a\u88ab\u68c0\u7d22\u4e22\u6389
        val items = (1..12).map { mem("\u65e0\u5173\u4e8b\u5b9e\u7b2c${it}\u6761:\u7528\u6237\u5468\u672b\u53bb\u722c\u5c71") }
        val block = MemoryContext.build(items, goal = "\u5e2e\u6211\u70b9\u4e2a\u5916\u5356", lastUserTurn = null, mode = MemoryContext.Mode.Full)
        assertEquals(items.map { it.id }.toSet(), block.usedIds.toSet())
        assertEquals(12, block.usedIds.size)
    }

    @Test fun autoGivesEveryItemWhenItFits() {
        val items = (1..30).map { mem("\u4e8b\u5b9e\u7b2c${it}\u6761") }
        val block = MemoryContext.build(items, goal = "\u968f\u4fbf", lastUserTurn = null, mode = MemoryContext.Mode.Auto)
        assertEquals(30, block.usedIds.size)
    }

    @Test fun autoFallsBackToRelevantWhenTooBig() {
        val filler = "\u5f88".repeat(120)
        // \u53ea\u6709\u524d 8 \u6761\u8bb2\u5916\u5356:\u9000\u56de\u68c0\u7d22\u65f6\u5e94\u5f53\u6311\u51fa\u5b83\u4eec,\u800c\u4e0d\u662f\u56e0\u4e3a\u6bcf\u6761\u90fd\u5e26\u540c\u4e00\u4e2a\u8bcd\u5c31\u4e00\u6761\u4e5f\u4e0d\u7ed9
        val items = (1..120).map { mem("\u7b2c${it}\u6761$filler", keywords = if (it <= 8) listOf("\u5916\u5356") else emptyList()) }
        val block = MemoryContext.build(items, goal = "\u70b9\u5916\u5356", lastUserTurn = null, mode = MemoryContext.Mode.Auto)
        assertTrue(block.usedIds.size in 1..MemoryContext.MAX_RELEVANT)
        val message = block.message
        assertNotNull(message)
        assertTrue(TokenEstimate.of(message!!) <= MemoryContext.MAX_TOKENS)
    }

    @Test fun fullDropsOldestFactsBeforePinned() {
        val filler = "\u5f88".repeat(120)
        val pinned = mem("\u7f6e\u9876\u7684\u4f4f\u5740\u5728\u5f20\u6c5f$filler", pinned = true)
        val facts = (1..80).map { mem("\u7b2c${it}\u6761$filler") }
        val block = MemoryContext.build(facts + pinned, goal = "\u968f\u4fbf", lastUserTurn = null, mode = MemoryContext.Mode.Full)
        assertTrue(pinned.id in block.usedIds)
        assertTrue(TokenEstimate.of(block.message!!) <= MemoryContext.FULL_MAX_TOKENS)
        assertTrue(block.usedIds.size < facts.size)
    }

    @Test fun pendingNeverInjected() {
        val pending = mem("\u8fd8\u6ca1\u6279\u51c6\u7684\u505a\u6cd5", kind = MemoryKind.procedure, status = MemoryStatus.pending)
        assertNull(MemoryContext.build(listOf(pending), "\u968f\u4fbf", null, mode = MemoryContext.Mode.Full).message)
    }

    // \u81ea\u52a8\u6a21\u5f0f\u88c5\u5f97\u4e0b\u65f6\u505a\u6cd5\u4e5f\u5168\u7ed9:\u6309\u66f4\u65b0\u65f6\u95f4\u622a\u524d\u51e0\u6761\u53ef\u80fd\u6b63\u597d\u4e22\u6389\u8fd9\u6b21\u7528\u5f97\u4e0a\u7684\u90a3\u6761
    @Test fun autoGivesEveryProcedureWhenItFits() {
        val procs = (1..6).map { mem("\u505a\u6cd5$it", kind = MemoryKind.procedure) }
        val block = MemoryContext.build(procs, "\u968f\u4fbf", null, mode = MemoryContext.Mode.Auto)
        assertEquals(procs.map { it.id }.toSet(), block.usedIds.toSet())
    }

    @Test fun fullKeepsProceduresCapped() {
        val procs = (1..6).map { mem("\u505a\u6cd5$it", kind = MemoryKind.procedure) }
        val block = MemoryContext.build(procs, "\u968f\u4fbf", null, mode = MemoryContext.Mode.Full)
        assertEquals(MemoryContext.MAX_PROCEDURES, block.usedIds.size)
    }
}
