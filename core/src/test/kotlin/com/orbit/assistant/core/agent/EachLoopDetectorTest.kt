package com.orbit.assistant.core.agent

import com.orbit.assistant.core.tool.Verb
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class EachLoopDetectorTest {
    private fun EachLoopDetector.feedAll(verbs: List<Verb>, ok: Boolean = true): List<Boolean> =
        verbs.map { feed(it, ok) }

    @Test fun openActBackThreeTimesFiresOnceAtTheNinth() {
        val d = EachLoopDetector()
        val rounds = List(4) { listOf(Verb.Observe, Verb.Tap, Verb.Back) }.flatten()
        val fired = d.feedAll(rounds)
        assertEquals(fired.indices.filter { fired[it] }, listOf(8))
    }

    @Test fun tapWaitBackThreeTimesFiresOnceAtTheNinth() {
        val d = EachLoopDetector()
        // \u5f00\u8be6\u60c5→\u7b49\u52a0\u8f7d→\u8fd4\u56de \u7684\u9010\u6761\u5e72\u6d3b:wait \u4e0d\u65ad streak(\u5bf9\u9f50 do_each.md \u7684\u542b\u7b49\u5f85\u793a\u4f8b)
        val rounds = List(4) { listOf(Verb.Tap, Verb.Wait, Verb.Back) }.flatten()
        val fired = d.feedAll(rounds)
        assertEquals(listOf(8), fired.indices.filter { fired[it] })
    }

    @Test fun tapBackPairFiresAtTheSixth() {
        val d = EachLoopDetector()
        val fired = d.feedAll(List(4) { listOf(Verb.Tap, Verb.Back) }.flatten())
        assertEquals(listOf(5), fired.indices.filter { fired[it] })
    }

    @Test fun feedScrollingNeverFires() {
        val d = EachLoopDetector()
        assertFalse(d.feedAll(List(6) { listOf(Verb.Observe, Verb.Scroll) }.flatten()).any { it })
    }

    @Test fun twoScreenCompareNeverFires() {
        val d = EachLoopDetector()
        // motif \u91cc\u5fc5\u987b\u6070\u4e00\u4e2a Back \u4e14\u81f3\u5c11\u4e00\u4e2a Tap:[Observe, Back] \u4e0d\u542b Tap,\u4e0d\u89e6\u53d1
        assertFalse(d.feedAll(List(4) { listOf(Verb.Observe, Verb.Back) }.flatten()).any { it })
    }

    @Test fun failureBreaksTheStreak() {
        val d = EachLoopDetector()
        assertFalse(d.feedAll(List(2) { listOf(Verb.Tap, Verb.Back) }.flatten()).any { it })
        assertFalse(d.feed(Verb.Tap, false))
        // \u5931\u8d25\u540e\u91cd\u65b0\u6512\u6ee1 3 \u6b21\u624d\u89e6\u53d1(\u8bc1\u660e\u5931\u8d25\u524d\u7684\u534a\u622a\u6ca1\u7b97\u8fdb\u53bb)
        val fired = d.feedAll(List(3) { listOf(Verb.Tap, Verb.Back) }.flatten())
        assertEquals(listOf(5), fired.indices.filter { fired[it] })
    }

    @Test fun usedDoEachDisarms() {
        val d = EachLoopDetector()
        d.feed(Verb.DoEach, true)
        assertFalse(d.feedAll(List(3) { listOf(Verb.Tap, Verb.Back) }.flatten()).any { it })
    }

    @Test fun nonScreenVerbBreaksTheStreak() {
        val d = EachLoopDetector()
        d.feedAll(List(2) { listOf(Verb.Tap, Verb.Back) }.flatten())
        d.feed(Verb.WebSearch, true)
        val fired = d.feedAll(List(3) { listOf(Verb.Tap, Verb.Back) }.flatten())
        assertEquals(listOf(5), fired.indices.filter { fired[it] })
    }

    @Test fun resetClearsHalfFormedStreak() {
        val d = EachLoopDetector()
        d.feedAll(List(2) { listOf(Verb.Tap, Verb.Back) }.flatten())
        d.reset()
        val fired = d.feedAll(List(3) { listOf(Verb.Tap, Verb.Back) }.flatten())
        assertEquals(listOf(5), fired.indices.filter { fired[it] })
    }
}
