package com.orbit.assistant.core.learn.memory

import com.orbit.assistant.core.agent.TokenEstimate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MemoryContextTest {
    private fun numberedLines(message: String) = message.lines().filter { Regex("^\\d+\\. ").containsMatchIn(it) }

    @Test fun pinnedAlwaysIncluded() {
        val pinned = (1..6).map { mem("\u7f6e\u9876\u7684\u4e8b$it", pinned = true) }
        val block = MemoryContext.build(distractors(10) + pinned, goal = "\u67e5\u660e\u5929\u7684\u5929\u6c14", lastUserTurn = null)
        assertEquals(MemoryContext.MAX_PINNED, block.usedIds.size)
        assertTrue(block.usedIds.all { id -> pinned.any { it.id == id } })
    }

    // \u4ea4\u7ed9\u4efb\u52a1\u7684\u90a3\u6bb5\u6807\u9898\u8bf4\u7684\u662f\u300c\u7528\u6237\u544a\u8bc9\u4f60\u7684\u300d:Orbit \u81ea\u5df1\u5f52\u7eb3\u51fa\u6765\u7684\u90a3\u51e0\u6761\u9010\u6761\u6807\u660e\u4e0d\u662f\u7528\u6237\u8bf4\u7684
    @Test fun inferredMemoriesAreMarkedAsNotTheUsersWords() {
        val said = mem("\u7528\u6237\u70b9\u5916\u5356\u4e0d\u8981\u9999\u83dc")
        val own = mem("\u7528\u6237\u5e38\u5728\u5f20\u6c5f\u8def\u4e00\u5e26\u6d3b\u52a8").let { it.copy(source = it.source.copy(type = MemoryContext.INFERRED)) }
        val lines = numberedLines(MemoryContext.build(listOf(said, own), goal = "\u70b9\u4e2a\u5916\u5356", lastUserTurn = null, mode = MemoryContext.Mode.Full).message!!)
        assertTrue(lines.single { "\u5f20\u6c5f\u8def" in it }.endsWith("the user did not say this)"))
        assertTrue(lines.single { "\u9999\u83dc" in it }.endsWith("\u7528\u6237\u70b9\u5916\u5356\u4e0d\u8981\u9999\u83dc"))
    }

    @Test fun pinnedPendingNotIncluded() {
        val p = mem("\u7f6e\u9876\u4f46\u672a\u6279\u51c6\u7684\u505a\u6cd5", kind = MemoryKind.procedure, status = MemoryStatus.pending, pinned = true)
        assertNull(MemoryContext.build(listOf(p), goal = "\u968f\u4fbf", lastUserTurn = null).message)
    }

    @Test fun relevantCappedAt8() {
        val relevant = (1..12).map { mem("\u5916\u5356\u4e60\u60ef\u7b2c${it}\u6761", keywords = listOf("\u5916\u5356")) }
        val block = MemoryContext.build(distractors(30) + relevant, goal = "\u70b9\u4e2a\u5916\u5356", lastUserTurn = null)
        assertEquals(MemoryContext.MAX_RELEVANT, block.usedIds.size)
        assertTrue(block.usedIds.all { id -> relevant.any { it.id == id } })
    }

    @Test fun proceduresOnlyApprovedAndCappedAt3() {
        val approved = (1..5).map { mem("\u70b9\u5916\u5356\u65f6\u5148\u6bd4\u8f83\u7b2c${it}\u5bb6", kind = MemoryKind.procedure) }
        val pending = mem("\u70b9\u5916\u5356\u65f6\u5148\u9886\u5238", kind = MemoryKind.procedure, status = MemoryStatus.pending)
        val fact = mem("\u5916\u5356\u9001\u5230\u516c\u53f8\u524d\u53f0", keywords = listOf("\u5916\u5356"))
        val block = MemoryContext.build(distractors(20) + approved + pending + fact, goal = "\u70b9\u5916\u5356", lastUserTurn = null)
        val msg = block.message!!
        assertFalse(msg.contains("\u5148\u9886\u5238"))
        assertEquals(MemoryContext.MAX_PROCEDURES, block.usedIds.count { id -> approved.any { it.id == id } })
        assertTrue(fact.id in block.usedIds)
        val procSection = msg.substringAfter("Ways of doing things the user approved (when they conflict with what the user says now, follow what they say now):")
        assertEquals(3, numberedLines(procSection).size)
        assertTrue(numberedLines(procSection).all { it.contains("\u5148\u6bd4\u8f83") })
        assertFalse(msg.substringBefore("Ways of doing things the user approved").contains("\u5148\u6bd4\u8f83"))
    }

    @Test fun pinnedProceduresCountTowardCap() {
        val pinnedProcs = (1..2).map { mem("\u7f6e\u9876\u505a\u6cd5$it", kind = MemoryKind.procedure, pinned = true) }
        val approved = (1..3).map { mem("\u70b9\u5916\u5356\u65f6\u5148\u6bd4\u8f83\u7b2c${it}\u5bb6", kind = MemoryKind.procedure) }
        val block = MemoryContext.build(distractors(20) + pinnedProcs + approved, goal = "\u70b9\u5916\u5356", lastUserTurn = null)
        assertTrue(pinnedProcs.all { it.id in block.usedIds })
        assertEquals(1, block.usedIds.count { id -> approved.any { it.id == id } })
    }

    @Test fun budgetRespected() {
        val filler = "\u5f88".repeat(180)
        val relevant = (1..8).map { mem("\u5916\u5356$it$filler", keywords = listOf("\u5916\u5356")) }
        val pinned = (1..4).map { mem("\u7f6e\u9876$it$filler", pinned = true) }
        val block = MemoryContext.build(distractors(20) + relevant + pinned, goal = "\u70b9\u5916\u5356", lastUserTurn = null)
        val msg = block.message!!
        assertTrue(TokenEstimate.of(msg) <= MemoryContext.MAX_TOKENS)
        // \u7f6e\u9876\u7684\u6700\u540e\u53bb:\u56db\u6761\u7f6e\u9876\u90fd\u5728,\u76f8\u5173\u7684\u53ea\u5269\u88c5\u5f97\u4e0b\u7684
        assertTrue(pinned.all { it.id in block.usedIds })
        assertTrue(block.usedIds.size in 5..6)
    }

    @Test fun budgetDropsLowestScoreFirst() {
        val filler = "\u5f88".repeat(185)
        val strong = (1..3).map { mem("\u5916\u5356\u4e0d\u8981\u9999\u83dc$it$filler") }
        val weak = (1..5).map { mem("\u5916\u5356$it$filler", keywords = listOf("\u5916\u5356")) }
        val block = MemoryContext.build(distractors(20) + weak + strong, goal = "\u5916\u5356\u4e0d\u8981\u9999\u83dc", lastUserTurn = null)
        assertTrue(TokenEstimate.of(block.message!!) <= MemoryContext.MAX_TOKENS)
        assertTrue(strong.all { it.id in block.usedIds })
        assertTrue(block.usedIds.size < 8)
    }

    @Test fun singleMemoryOneSharedTermUsed() {
        val only = mem("\u7528\u6237\u5468\u672b\u559c\u6b22\u559d\u5496\u5561", keywords = listOf("\u5496\u5561"))
        assertEquals(listOf(only.id), MemoryContext.build(listOf(only), goal = "\u4e70\u676f\u5496\u5561", lastUserTurn = null).usedIds)
    }

    @Test fun belowMinScoreDropped() {
        // \u6bcf\u6761\u90fd\u5e26\u540c\u4e00\u4e2a\u68c0\u7d22\u8bcd:\u7b97\u76f8\u5173,\u4f46\u8fd9\u4e2a\u8bcd\u6beb\u65e0\u533a\u5206\u5ea6,\u5206\u6570\u4f4e\u4e8e\u9608\u503c
        val same = (1..60).map { mem("\u5916\u5356\u7b2c${it}\u5355", keywords = listOf("\u5916\u5356")) }
        assertTrue(MemoryIndex(same).search("\u5916\u5356", 1).single().second < MemoryContext.MIN_SCORE)
        val block = MemoryContext.build(same, goal = "\u5916\u5356", lastUserTurn = null)
        assertNull(block.message)
        assertTrue(block.usedIds.isEmpty())
    }

    @Test fun lastUserTurnJoinsQuery() {
        val target = mem("\u7528\u6237\u7684\u5988\u5988\u5728\u5fae\u4fe1\u91cc\u5907\u6ce8\u4e3a\u8001\u5988", keywords = listOf("\u5988\u5988", "\u5fae\u4fe1"))
        val block = MemoryContext.build(distractors(10) + target, goal = "\u53d1\u8fc7\u53bb", lastUserTurn = "\u628a\u7167\u7247\u53d1\u7ed9\u6211\u5988\u5988")
        assertEquals(listOf(target.id), block.usedIds)
    }

    @Test fun headerSaysCurrentRequestWins() {
        val block = MemoryContext.build(distractors(10) + mem("\u5916\u5356\u4e0d\u8981\u9999\u83dc"), goal = "\u70b9\u5916\u5356,\u8fd9\u6b21\u591a\u653e\u9999\u83dc", lastUserTurn = null)
        assertTrue(block.message!!.startsWith("Memories about the user (things the user told you; may be out of date; when they conflict with what the user says now, follow what they say now):"))
    }

    @Test fun proceduresOnlyBlockAlsoSaysCurrentRequestWins() {
        val block = MemoryContext.build(
            distractors(10) + mem("\u70b9\u5916\u5356\u65f6\u5148\u6bd4\u4ef7", kind = MemoryKind.procedure), goal = "\u70b9\u5916\u5356", lastUserTurn = null,
        )
        assertTrue(block.message!!.startsWith("Ways of doing things the user approved (when they conflict with what the user says now, follow what they say now):"))
    }

    @Test fun emptyGivesNull() {
        assertEquals(MemoryBlock(null, emptyList()), MemoryContext.build(emptyList(), goal = "\u70b9\u5916\u5356", lastUserTurn = null))
        assertNull(MemoryContext.build(distractors(10), goal = "\u70b9\u5916\u5356", lastUserTurn = null).message)
    }

    @Test fun usedIdsMatchListed() {
        val items = distractors(20) + listOf(
            mem("\u5916\u5356\u4e0d\u8981\u9999\u83dc", keywords = listOf("\u5916\u5356")), mem("\u5916\u5356\u9001\u5230\u516c\u53f8\u524d\u53f0", keywords = listOf("\u5916\u5356")),
            mem("\u7f6e\u9876\u7684\u5bb6\u5ead\u4f4f\u5740\u5728\u5f20\u6c5f", pinned = true),
            mem("\u70b9\u5916\u5356\u65f6\u5148\u6bd4\u4ef7", kind = MemoryKind.procedure),
        )
        val block = MemoryContext.build(items, goal = "\u70b9\u5916\u5356", lastUserTurn = null)
        val msg = block.message!!
        val listed = numberedLines(msg).map { it.substringAfter(". ") }
        val byId = items.associateBy { it.id }
        assertEquals(listed, block.usedIds.map { byId.getValue(it).content })
        assertEquals(4, block.usedIds.size)
    }
}
