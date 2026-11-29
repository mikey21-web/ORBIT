package com.orbit.assistant.core.proactive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NoticeHintsTest {
    // \u8ba4\u51fa\u6765\u662f\u72b6\u6001\u663e\u793a\u7684\u901a\u77e5:\u63d0\u9192\u62ff\u6389,\u4f46\u4e0d\u662f\u7528\u6237\u5904\u7406\u6389\u7684,\u4e0d\u8bb0\u300c\u6ca1\u770b\u5c31\u5904\u7406\u4e86\u300d
    @Test fun aWithdrawnHintIsNotCountedAsDismissedUnseen() {
        val h = NoticeHints()
        val a = rec("a", pkg = "p1")
        h.sync(listOf(a), surface(a), triageOn = true)
        assertEquals(1, h.state.value.list.size)
        h.withdraw("a")
        assertTrue(h.state.value.list.isEmpty())
        assertEquals(0, h.state.value.dismissedUnseenTotal)
        h.withdraw("nothing")
    }

    private fun rec(key: String, posted: Long = 1, pkg: String = "p", text: String = "x") = NoticeRecord(key, pkg, posted, "t-$key", text)
    private fun done(posted: Long, d: TriageDecision, reason: String = "why") = TriageMark.Done(posted, TriageVerdict(d, reason))
    private fun surface(vararg rs: NoticeRecord) = rs.associate { it.key to done(it.postedAtMs, TriageDecision.Surface) }

    @Test fun onlySurfaceWithMatchingPostTimeCounts() {
        val h = NoticeHints()
        val a = rec("a"); val b = rec("b"); val c = rec("c", posted = 5); val d = rec("d")
        val marks = mapOf(
            "a" to done(1, TriageDecision.Surface, "r-a"),
            "b" to done(1, TriageDecision.Remember),
            "c" to done(4, TriageDecision.Surface), // \u5224\u7684\u662f\u66f4\u65e9\u90a3\u6b21
            "d" to TriageMark.Failed(1),
        )
        h.sync(listOf(a, b, c, d), marks, triageOn = true)
        val s = h.state.value
        assertEquals(listOf("a"), s.list.map { it.key })
        assertEquals(1, s.unseen)
        assertEquals("r-a", s.list.single().reason)
        assertEquals("t-a", s.list.single().title)
    }

    @Test fun newestFirstAndBounded() {
        val h = NoticeHints(limit = 3)
        val rs = (1..5).map { rec("k$it", posted = it.toLong()) }
        h.sync(rs, surface(*rs.toTypedArray()), true)
        assertEquals(listOf("k5", "k4", "k3"), h.state.value.list.map { it.key })
        // \u518d\u540c\u6b65\u4e00\u6b21\u7ed3\u679c\u4e0d\u53d8
        h.sync(rs, surface(*rs.toTypedArray()), true)
        assertEquals(listOf("k5", "k4", "k3"), h.state.value.list.map { it.key })
    }

    @Test fun droppedByBoundDoNotComeBack() {
        val h = NoticeHints(limit = 2)
        val rs = (1..4).map { rec("k$it", posted = it.toLong()) }
        h.sync(rs, surface(*rs.toTypedArray()), true)
        h.markSeen(h.state.value.list)
        h.sync(rs, surface(*rs.toTypedArray()), true)
        assertEquals(listOf("k4", "k3"), h.state.value.list.map { it.key })
        assertEquals(0, h.state.value.unseen)
        // \u6324\u6389\u7684\u90a3\u6761\u66f4\u65b0\u4e86\u3001\u53c8\u5224\u4e3a\u503c\u5f97\u63d0\u9192:\u7b97\u65b0\u7684
        val k1 = rec("k1", posted = 9)
        val now = rs.drop(1) + k1
        h.sync(now, surface(*now.toTypedArray()), true)
        assertEquals(listOf("k1"), h.state.value.list.filter { !it.seen }.map { it.key })
    }

    @Test fun openingMarksSeenKeepsListAndCountsPerApp() {
        val h = NoticeHints()
        val a = rec("a", pkg = "p1"); val b = rec("b", pkg = "p2"); val c = rec("c", pkg = "p1")
        h.sync(listOf(a, b, c), surface(a, b, c), true)
        assertEquals(3, h.state.value.unseen)
        h.markSeen(h.state.value.list)
        val s = h.state.value
        assertEquals(0, s.unseen)
        assertEquals(3, s.list.size)
        assertTrue(s.list.all { it.seen })
        assertEquals(HintFeedback(seen = 2), s.feedback["p1"])
        assertEquals(HintFeedback(seen = 1), s.feedback["p2"])
        // \u518d\u6253\u5f00\u4e00\u6b21\u4e0d\u91cd\u590d\u8ba1
        h.markSeen(h.state.value.list)
        assertEquals(3, h.state.value.seenTotal)
        // \u540c\u6837\u7684\u5224\u5b9a\u518d\u540c\u6b65\u4e5f\u4e0d\u53d8\u56de\u6ca1\u770b\u8fc7
        h.sync(listOf(a, b, c), surface(a, b, c), true)
        assertEquals(0, h.state.value.unseen)
    }

    @Test fun removedFromInboxDisappears() {
        val h = NoticeHints()
        val a = rec("a"); val b = rec("b")
        h.sync(listOf(a, b), surface(a, b), true)
        h.sync(listOf(b), surface(a, b), true) // \u4e0d\u518d\u52fe\u9009\u3001\u88ab\u6324\u6389
        assertEquals(listOf("b"), h.state.value.list.map { it.key })
        assertEquals(0, h.state.value.dismissedUnseenTotal)
    }

    @Test fun userDismissBeforeSeenIsCounted() {
        val h = NoticeHints()
        val a = rec("a", pkg = "p1"); val b = rec("b", pkg = "p1"); val c = rec("c", pkg = "p2")
        h.sync(listOf(a, b, c), surface(a, b, c), true)
        h.dismissed("a")
        h.sync(listOf(b, c), surface(a, b, c), true)
        assertEquals(listOf("b", "c").toSet(), h.state.value.list.map { it.key }.toSet())
        assertEquals(HintFeedback(dismissedUnseen = 1), h.state.value.feedback["p1"])
        // \u770b\u8fc7\u4e4b\u540e\u518d\u5212\u6389\u4e0d\u7b97\u300c\u6ca1\u770b\u5c31\u5904\u7406\u4e86\u300d
        h.markSeen(h.state.value.list)
        h.dismissed("b")
        assertEquals(1, h.state.value.dismissedUnseenTotal)
        assertEquals(2, h.state.value.seenTotal)
        // \u4e0d\u662f\u63d0\u9192\u7684\u952e\u5212\u6389\u6ca1\u6709\u5f71\u54cd
        h.dismissed("zzz")
        assertEquals(1, h.state.value.dismissedUnseenTotal)
    }

    @Test fun reSurfaceAfterSeenOnlyWhenPostedLater() {
        val h = NoticeHints()
        val a1 = rec("a", posted = 10, text = "one")
        h.sync(listOf(a1), surface(a1), true)
        h.markSeen(h.state.value.list)
        assertEquals(0, h.state.value.unseen)
        // \u540c\u4e00\u6b21(\u53d1\u51fa\u65f6\u95f4\u6ca1\u53d8)\u518d\u5224\u4e00\u904d\u4e5f\u4e0d\u53d8\u56de\u6ca1\u770b\u8fc7
        h.sync(listOf(a1), surface(a1), true)
        assertEquals(0, h.state.value.unseen)
        // \u901a\u77e5\u66f4\u65b0\u4e86\u3001\u53c8\u5224\u4e3a\u503c\u5f97\u63d0\u9192:\u7b97\u65b0\u7684
        val a2 = rec("a", posted = 20, text = "two")
        h.sync(listOf(a2), surface(a2), true)
        val s = h.state.value
        assertEquals(1, s.unseen)
        assertEquals("two", s.list.single().text)
    }

    @Test fun updatedNoticeReplacesUnseenItemInPlace() {
        val h = NoticeHints()
        val a1 = rec("a", posted = 10, text = "one")
        h.sync(listOf(a1), surface(a1), true)
        val a2 = rec("a", posted = 20, text = "two")
        // \u65b0\u7684\u90a3\u6b21\u8fd8\u6ca1\u5224:\u5148\u7559\u7740\u539f\u6765\u90a3\u6761
        h.sync(listOf(a2), surface(a1), true)
        assertEquals("one", h.state.value.list.single().text)
        h.sync(listOf(a2), surface(a2), true)
        assertEquals("two", h.state.value.list.single().text)
        assertEquals(1, h.state.value.unseen)
        // \u518d\u66f4\u65b0\u3001\u5224\u6210\u5ffd\u7565:\u62ff\u6389
        val a3 = rec("a", posted = 30)
        h.sync(listOf(a3), mapOf("a" to done(30, TriageDecision.Ignore)), true)
        assertEquals(0, h.state.value.list.size)
    }

    @Test fun seenItemUpdatedButStillPendingStaysSeen() {
        val h = NoticeHints()
        val a1 = rec("a", posted = 10)
        h.sync(listOf(a1), surface(a1), true)
        h.markSeen(h.state.value.list)
        h.sync(listOf(rec("a", posted = 20)), surface(a1), true)
        assertEquals(0, h.state.value.unseen)
        assertEquals(1, h.state.value.list.size)
    }

    @Test fun triageOffClearsListAndSeenOnesDoNotReturn() {
        val h = NoticeHints()
        val a = rec("a"); val b = rec("b")
        h.sync(listOf(a), surface(a), true)
        h.markSeen(h.state.value.list)
        h.sync(listOf(a, b), surface(a, b), true)
        assertEquals(1, h.state.value.unseen)
        // \u5173\u6389\u5224\u5b9a:\u7ed3\u679c\u8fd8\u5728 marks \u91cc,\u4f46\u5217\u8868\u6e05\u7a7a
        h.sync(listOf(a, b), surface(a, b), false)
        assertEquals(0, h.state.value.list.size)
        assertEquals(0, h.state.value.unseen)
        // \u518d\u6253\u5f00:\u770b\u8fc7\u7684 a \u4e0d\u56de\u6765,\u6ca1\u770b\u8fc7\u7684 b \u56de\u6765
        h.sync(listOf(a, b), surface(a, b), true)
        assertEquals(listOf("b"), h.state.value.list.map { it.key })
    }

    // \u70b9\u5f00\u63d0\u9192\u65f6\u53ea\u628a\u5199\u8fdb\u5bf9\u8bdd\u7684\u90a3\u51e0\u6761\u8bb0\u4e3a\u770b\u8fc7:\u5199\u7684\u8fc7\u7a0b\u4e2d\u65b0\u6765\u7684\u3001\u540c\u4e00\u6761\u53c8\u66f4\u65b0\u4e86\u7684,\u8fd8\u6ca1\u7ed9\u7528\u6237\u770b\u8fc7
    @Test fun markSeenOnlyCoversWhatWasShown() {
        val h = NoticeHints()
        val a1 = rec("a", posted = 10, text = "one"); val b = rec("b", posted = 11)
        h.sync(listOf(a1, b), surface(a1, b), true)
        val shown = h.state.value.list
        // \u5199\u7684\u8fc7\u7a0b\u4e2d:a \u66f4\u65b0\u4e86\u5e76\u53c8\u5224\u4e3a\u503c\u5f97\u63d0\u9192,c \u65b0\u6765
        val a2 = rec("a", posted = 20, text = "two"); val c = rec("c", posted = 21)
        h.sync(listOf(a2, b, c), surface(a2, b, c), true)
        h.markSeen(shown)
        val s = h.state.value
        assertEquals(setOf("a", "c"), s.list.filter { !it.seen }.map { it.key }.toSet())
        assertEquals(2, s.unseen)
        assertEquals(1, s.seenTotal)
        // \u5df2\u7ecf\u4e0d\u5728\u7684\u3001\u7a7a\u7684\u90fd\u6ca1\u6709\u5f71\u54cd
        h.markSeen(listOf(NoticeHint("gone", "p", 1, "", "", "")))
        h.markSeen(emptyList())
        assertEquals(2, h.state.value.unseen)
    }

    @Test fun featureOffEmptiesListButKeepsCounters() {
        val h = NoticeHints()
        val a = rec("a")
        h.sync(listOf(a), surface(a), true)
        h.markSeen(h.state.value.list)
        h.sync(emptyList(), emptyMap(), true)
        assertEquals(0, h.state.value.list.size)
        assertEquals(1, h.state.value.seenTotal)
        // \u6536\u4ef6\u7bb1\u6e05\u7a7a\u540e\u540c\u4e00\u4e2a\u952e\u91cd\u65b0\u8fdb\u6765(\u91cd\u65b0\u6253\u5f00\u529f\u80fd)\u7b97\u65b0\u7684
        h.sync(listOf(a), surface(a), true)
        assertEquals(1, h.state.value.unseen)
    }
}
