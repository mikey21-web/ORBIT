package com.orbit.assistant.core.learn.memory

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MemoryIndexTest {
    @Test fun tokenizeBigramsSingleHanAndWords() {
        assertEquals(listOf("\u4e0d\u8981", "\u8981\u9999", "\u9999\u83dc"), Tokenize.terms("\u4e0d\u8981\u9999\u83dc"))
        assertEquals(listOf("\u9999"), Tokenize.terms("\u9999"))
        assertEquals(listOf("\u7528", "didi", "\u6253\u8f66", "100"), Tokenize.terms("\u7528 DiDi \u6253\u8f66,100"))
        assertEquals(listOf("\u9999\u83dc", "\u9999", "\u83dc", "\u8fa3"), Tokenize.terms("\u9999\u83dc \u8fa3", withUnigrams = true))
    }

    @Test fun singleSharedTermHitsWithOneItemAndWith499Distractors() {
        val target = mem("\u5916\u5356\u4e0d\u8981\u9999\u83dc", keywords = listOf("\u5916\u5356"))
        assertEquals(target, MemoryIndex(listOf(target)).search("\u70b9\u5916\u5356", 8).single().first)
        val big = MemoryIndex(distractors(499) + target).search("\u70b9\u5916\u5356", 8)
        assertEquals(target, big.single().first)
        assertTrue(big.single().second >= MemoryContext.MIN_SCORE)
    }

    @Test fun singleRareTermWithoutKeywordNoHit() {
        // \u53ea\u6b64\u4e00\u6761\u6709\u300c\u4ee5\u540e\u300d,\u4f46\u5b83\u4e0d\u662f\u68c0\u7d22\u8bcd:\u4e0d\u7b97\u76f8\u5173
        val index = MemoryIndex(distractors(20) + mem("\u7528\u6237\u4ee5\u540e\u90fd\u7528\u652f\u4ed8\u5b9d\u4ed8\u6b3e", keywords = listOf("\u652f\u4ed8\u5b9d", "\u4ed8\u6b3e")))
        assertTrue(index.search("\u4ee5\u540e\u518d\u8bf4\u5427", 8).isEmpty())
        assertTrue(MemoryIndex(listOf(mem("\u5916\u5356\u4e0d\u8981\u9999\u83dc"))).search("\u70b9\u5916\u5356", 8).isEmpty())
    }

    @Test fun stopTermOnlyNoHit() {
        val index = MemoryIndex(distractors(499) + mem("\u5916\u5356\u4e0d\u8981\u9999\u83dc"))
        assertTrue(index.search("\u4e0d\u8981\u653e\u8471", 8).isEmpty())
    }

    @Test fun commonSingleTermNotRelevant() {
        val many = (1..60).map { mem("\u5916\u5356\u7b2c${it}\u5355\u9001\u5230\u4e86") }
        assertTrue(MemoryIndex(many).search("\u5916\u5356", 8).isEmpty())
    }

    @Test fun singleCharKeywordMatches() {
        val target = mem("\u8ba2\u9910\u53e3\u5473\u6e05\u6de1", keywords = listOf("\u8fa3"))
        assertEquals(target, MemoryIndex(distractors(10) + target).search("\u4e0d\u8981\u8fa3\u7684", 8).single().first)
    }

    @Test fun chineseBigramMatches() {
        val target = mem("\u4e0d\u8981\u9999\u83dc", keywords = listOf("\u9999\u83dc"))
        val hits = MemoryIndex(distractors(10) + target).search("\u5916\u5356\u9999\u83dc", limit = 3)
        assertEquals(target, hits.first().first)
        assertEquals(1, hits.size)
    }

    @Test fun keywordsBridgeSynonyms() {
        val target = mem("\u8ba2\u9910\u4e0d\u8981\u8fa3", keywords = listOf("\u5916\u5356", "\u53e3\u5473"))
        val hits = MemoryIndex(distractors(10) + target).search("\u70b9\u5916\u5356", limit = 3)
        assertEquals(target, hits.single().first)
    }

    @Test fun pendingExcludedByDefault() {
        val pending = mem("\u70b9\u5916\u5356\u5148\u6bd4\u4ef7", kind = MemoryKind.procedure, status = MemoryStatus.pending, keywords = listOf("\u5916\u5356"))
        val index = MemoryIndex(distractors(5) + pending)
        assertTrue(index.search("\u5916\u5356", limit = 8).isEmpty())
        assertEquals(pending, index.search("\u5916\u5356", limit = 8, includePending = true).single().first)
    }

    @Test fun englishCaseInsensitive() {
        val target = mem("Use DiDi for rides", keywords = listOf("didi"))
        val hits = MemoryIndex(distractors(5) + target).search("didi", limit = 8)
        assertEquals(target, hits.single().first)
    }

    @Test fun rankedByScoreAndLimited() {
        val strong = mem("\u5916\u5356\u4e0d\u8981\u9999\u83dc\u4e0d\u8981\u8471")
        val weak = mem("\u5916\u5356\u5e38\u70b9\u9762\u6761")
        val hits = MemoryIndex(distractors(10) + weak + strong).search("\u5916\u5356\u4e0d\u8981\u9999\u83dc", limit = 1)
        assertEquals(listOf(strong), hits.map { it.first })
    }
}
