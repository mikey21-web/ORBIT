package com.orbit.assistant.core.proactive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NoticeJournalTest {
    private var now = 1_000_000_000L
    private fun journal(capacity: Int = 100, keepMs: Long = 48 * 3_600_000L, data: NoticeJournalData? = null) =
        NoticeJournal(data, capacity, keepMs) { now }
    private fun plain(key: String, text: String, at: Long = now, title: String = "T", pkg: String = "com.chat") =
        NoticeRecord(key, pkg, at, title, text)

    // \u6536\u4ef6\u7bb1\u91cc\u7684\u901a\u77e5\u88ab\u70b9\u5f00\u3001\u5212\u6389\u4e4b\u540e\u5c31\u6ca1\u4e86;\u65e5\u5fd7\u91cc\u7684\u8fd8\u5728,\u800c\u4e14\u540c\u4e00\u6761\u901a\u77e5\u5148\u540e\u7684\u6bcf\u4e00\u6bb5\u6587\u5b57\u90fd\u5728
    @Test fun keepsEveryDistinctTextOfANotificationInOrder() {
        val j = journal()
        assertEquals(1, j.add(plain("k", "[1\u6761]A: \u5728\u5417", at = now + 1)))
        assertEquals(1, j.add(plain("k", "[2\u6761]A: \u660e\u5929\u6765\u5417", at = now + 2)))
        // \u539f\u6837\u91cd\u53d1\u7684\u4e0d\u91cd\u590d\u8bb0
        assertEquals(0, j.add(plain("k", "[2\u6761]A: \u660e\u5929\u6765\u5417", at = now + 3)))
        assertEquals(1, j.add(plain("other", "\u5feb\u9012\u5230\u4e86", at = now + 4, pkg = "com.mail")))
        assertEquals(listOf("[1\u6761]A: \u5728\u5417", "[2\u6761]A: \u660e\u5929\u6765\u5417", "\u5feb\u9012\u5230\u4e86"), j.between(0, Long.MAX_VALUE).map { it.text })
        assertEquals(listOf("com.chat", "com.chat", "com.mail"), j.between(0, Long.MAX_VALUE).map { it.packageName })
        // \u90fd\u662f\u7a7a\u7684\u4e0d\u8bb0
        assertEquals(0, j.add(plain("e", "", title = "")))
    }

    // \u5e26\u4f1a\u8bdd\u6837\u5f0f\u7684\u901a\u77e5\u6bcf\u6b21\u91cd\u53d1\u90fd\u5e26\u7740\u524d\u9762\u7684\u6d88\u606f:\u6bcf\u6761\u6d88\u606f\u53ea\u8bb0\u4e00\u6b21,\u5e26\u7740\u662f\u8c01\u8bf4\u7684\u548c\u5b83\u81ea\u5df1\u7684\u65f6\u95f4
    // \u6307\u7eb9\u53ea\u6709 32 \u4f4d,\u4e0d\u540c\u7684\u4e24\u53e5\u4f1a\u649e\u4e0a:\u649e\u4e0a\u4e86\u8981\u6bd4\u539f\u6587,\u4e24\u53e5\u90fd\u5f97\u8bb0\u4e0b
    @Test fun differentTextsWithTheSameFingerprintAreBothRecorded() {
        // \u300cAa\u300d\u300cBB\u300d\u7684 hashCode \u4e00\u6837,\u6574\u6761\u7684\u6307\u7eb9\u4e5f\u5c31\u4e00\u6837
        assertEquals(listOf("T", null, "Aa").hashCode(), listOf("T", null, "BB").hashCode())
        val j = journal()
        assertEquals(1, j.add(plain("k", "Aa", at = now + 1)))
        assertEquals(1, j.add(plain("k", "BB", at = now + 2)))
        assertEquals(0, j.add(plain("k", "BB", at = now + 3)))
        assertEquals(listOf("Aa", "BB"), j.between(0, Long.MAX_VALUE).map { it.text })
        // \u4f1a\u8bdd\u6837\u5f0f\u7684\u4e5f\u4e00\u6837
        val said = now
        assertEquals(listOf("a", "Aa", said).hashCode(), listOf("a", "BB", said).hashCode())
        val styled = journal()
        fun chat(at: Long, vararg texts: String) = NoticeRecord("c", "com.chat", at, "T", "", conversation = true,
            messages = texts.map { NoticeMessage("a", it, said) })
        assertEquals(1, styled.add(chat(now + 1, "Aa")))
        assertEquals(1, styled.add(chat(now + 2, "Aa", "BB")))
        assertEquals(0, styled.add(chat(now + 3, "Aa", "BB")))
    }

    // \u539f\u6837\u91cd\u53d1\u7684\u4e0d\u91cd\u590d\u8bb0;\u4f46\u9694\u4e86\u534a\u5929\u4ee5\u4e0a\u53c8\u53d1\u6765\u7684\u540c\u4e00\u53e5(\u7b2c\u4e8c\u5929\u7684\u95ee\u5019)\u662f\u65b0\u7684\u4e00\u6b21,\u8981\u8bb0——\u4e0d\u7136\u90a3\u4e00\u5929\u7684\u5f52\u7eb3\u91cc\u6ca1\u6709\u5b83
    @Test fun theSameTextIsRecordedAgainAfterALongGap() {
        val j = journal()
        val t0 = now
        assertEquals(1, j.add(plain("k", "\u65e9\u4e0a\u597d", at = t0)))
        assertEquals(0, j.add(plain("k", "\u65e9\u4e0a\u597d", at = t0 + LearnTuning.REPEAT_WINDOW_MS - 1)))
        now = t0 + LearnTuning.REPEAT_WINDOW_MS
        assertEquals(1, j.add(plain("k", "\u65e9\u4e0a\u597d", at = now)))
        assertEquals(2, j.between(0, Long.MAX_VALUE).size)
    }

    @Test fun messagingStyleRecordsEachMessageOnce() {
        val j = journal()
        val m1 = NoticeMessage("Alice", "hi", now + 1); val m2 = NoticeMessage("Bob", "hello", now + 2); val m3 = NoticeMessage(null, "ok", 0)
        assertEquals(2, j.add(NoticeRecord("k", "com.chat", now + 2, "Group", "hello", listOf(m1, m2))))
        assertEquals(1, j.add(NoticeRecord("k", "com.chat", now + 9, "Group", "ok", listOf(m1, m2, m3))))
        val all = j.between(0, Long.MAX_VALUE)
        assertEquals(listOf("Alice" to "hi", "Bob" to "hello", null to "ok"), all.map { it.sender to it.text })
        assertTrue(all.all { it.title == "Group" })
        // \u6d88\u606f\u81ea\u5df1\u6ca1\u5e26\u65f6\u95f4\u7684,\u7528\u901a\u77e5\u7684\u53d1\u51fa\u65f6\u95f4
        assertEquals(listOf(now + 1, now + 2, now + 9), all.map { it.atMs })
    }

    @Test fun readsATimeRangeOldestFirst() {
        val j = journal()
        j.add(plain("b", "second", at = now + 200))
        j.add(plain("a", "first", at = now + 100))
        j.add(plain("c", "third", at = now + 300))
        assertEquals(listOf("first", "second"), j.between(now + 100, now + 300).map { it.text })
        assertEquals(emptyList<String>(), j.between(now + 301, now + 400).map { it.text })
    }

    @Test fun boundedByAgeAndCount() {
        val j = journal(capacity = 3, keepMs = 1_000)
        j.add(plain("old", "too old", at = now - 5_000))
        assertEquals(0, j.size)
        (1..5).forEach { j.add(plain("k$it", "t$it", at = now + it)) }
        assertEquals(listOf("t3", "t4", "t5"), j.between(0, Long.MAX_VALUE).map { it.text })
        now += 2_000
        j.add(plain("new", "fresh", at = now))
        assertEquals(listOf("fresh"), j.between(0, Long.MAX_VALUE).map { it.text })
    }

    // \u53d6\u6d88\u52fe\u9009\u6216\u7981\u7528\u7684 App:\u5b83\u7684\u8bb0\u5f55\u4e00\u5e76\u53bb\u6389;\u529f\u80fd\u5173\u6389:\u5168\u6e05,\u5e76\u8bb0\u4e0b\u662f\u4ece\u4ec0\u4e48\u65f6\u5019\u91cd\u65b0\u5f00\u59cb\u7684
    @Test fun purgeByAppAndClear() {
        val j = journal()
        val started = j.sinceMs
        j.add(plain("a", "x", pkg = "com.chat"))
        j.add(plain("b", "y", pkg = "com.mail"))
        j.removePackages { it != "com.chat" }
        assertEquals(listOf("y"), j.between(0, Long.MAX_VALUE).map { it.text })
        assertEquals(started, j.sinceMs)
        now += 60_000
        j.clear()
        assertEquals(0, j.size)
        assertEquals(now, j.sinceMs)
        // \u6e05\u6389\u4e4b\u540e\u540c\u6837\u7684\u5185\u5bb9\u518d\u6765,\u7167\u5e38\u8bb0(\u53bb\u91cd\u7684\u8bb0\u5f55\u4e5f\u6e05\u4e86)
        assertEquals(1, j.add(plain("b", "y", pkg = "com.mail")))
    }

    // \u5b58\u4e0b\u6765\u518d\u8bfb\u56de(\u91cd\u542f):\u5185\u5bb9\u3001\u4ece\u4ec0\u4e48\u65f6\u5019\u5f00\u59cb\u8bb0\u90fd\u63a5\u7740\u4e0a\u6b21\u7684
    @Test fun dataRoundTripKeepsEntriesAndSince() {
        val j = journal()
        val since = j.sinceMs
        j.add(plain("a", "one", at = now + 1))
        j.add(NoticeRecord("s", "com.chat", now + 2, "Group", "x", listOf(NoticeMessage("Alice", "hi", now + 2))))
        now += 3_600_000
        val back = journal(data = j.data())
        assertEquals(since, back.sinceMs)
        assertEquals(j.between(0, Long.MAX_VALUE), back.between(0, Long.MAX_VALUE))
        assertEquals(listOf("one", "hi"), back.between(0, Long.MAX_VALUE).map { it.text })
        // \u952e\u53ea\u5b58\u4e86\u54c8\u5e0c
        assertTrue(back.data().entries.none { it.keyId == "a" || it.keyId == "s" })
        assertEquals(NoticeDedup.idOf("a"), back.data().entries.first().keyId)
    }

    // \u91cd\u542f\u4e4b\u540e\u540c\u4e00\u6761\u901a\u77e5\u539f\u6837\u91cd\u53d1\u3001\u6216\u5e26\u7740\u524d\u9762\u51e0\u6761\u6d88\u606f\u91cd\u53d1:\u53ea\u8bb0\u65b0\u7684\u90a3\u4e00\u6bb5
    @Test fun repostsAfterRestartAreNotRecordedAgain() {
        val j = journal()
        val m1 = NoticeMessage("Alice", "hi", now + 1); val m2 = NoticeMessage("Bob", "hello", now + 2)
        j.add(NoticeRecord("s", "com.chat", now + 2, "Group", "hello", listOf(m1, m2)))
        j.add(plain("p", "[2\u6761]A: \u660e\u5929\u6765\u5417", at = now + 3))
        val back = journal(data = j.data())
        assertEquals(0, back.add(plain("p", "[2\u6761]A: \u660e\u5929\u6765\u5417", at = now + 9)))
        val m3 = NoticeMessage("Alice", "new one", now + 10)
        assertEquals(1, back.add(NoticeRecord("s", "com.chat", now + 10, "Group", "new one", listOf(m1, m2, m3))))
        assertEquals(listOf("hi", "hello", "[2\u6761]A: \u660e\u5929\u6765\u5417", "new one"), back.between(0, Long.MAX_VALUE).map { it.text })
    }

    // \u5230\u671f\u7684\u8981\u5220:\u6ca1\u6709\u65b0\u901a\u77e5\u6765\u4e5f\u4e00\u6837,\u8bfb\u56de\u6765\u7684\u65f6\u5019\u4e5f\u4e00\u6837
    @Test fun expiresWithoutNewNotifications() {
        val j = journal(keepMs = 1_000)
        j.add(plain("a", "old", at = now))
        now += 500
        j.add(plain("b", "newer", at = now))
        assertFalse(j.expire())
        now += 600
        assertTrue(j.expire())
        assertEquals(listOf("newer"), j.between(0, Long.MAX_VALUE).map { it.text })
        val saved = j.data()
        now += 1_000
        assertEquals(0, journal(keepMs = 1_000, data = saved).size)
    }

    // \u5df2\u7ecf\u5f52\u7eb3\u5b8c\u7684\u90a3\u4e00\u5929:\u6574\u6bb5\u53bb\u6389
    @Test fun removeBeforeDropsADigestedDay() {
        val j = journal()
        j.add(plain("a", "yesterday", at = now + 1))
        j.add(plain("b", "today", at = now + 100))
        assertTrue(j.removeBefore(now + 50))
        assertEquals(listOf("today"), j.between(0, Long.MAX_VALUE).map { it.text })
        assertFalse(j.removeBefore(now + 50))
    }

    // \u5206\u6bb5\u5f52\u7eb3\u8981\u7528\u7684:\u54ea\u4e2a App \u5230\u671f\u3001\u5b83\u8fd8\u6ca1\u5f52\u7eb3\u8fc7\u7684\u662f\u54ea\u4e9b;\u505a\u8fc7\u7684(\u6210\u6ca1\u6210\u90fd\u7b97)\u4e0d\u518d\u51fa\u73b0,\u5b58\u4e0b\u6765\u4e4b\u540e\u4e5f\u4e00\u6837
    @Test fun pendingDueAndNoted() {
        val j = journal()
        (1..3).forEach { j.add(plain("a$it", "a$it", at = now + it, pkg = "com.a")) }
        j.add(plain("b1", "b1", at = now + 10, pkg = "com.b"))
        assertNull(j.due(now + 20, { true }, dueCount = 5, dueAgeMs = 1_000))
        assertEquals("com.a", j.due(now + 20, { true }, dueCount = 3, dueAgeMs = 1_000))
        // \u5230\u4e86\u65f6\u95f4\u7684\u4e5f\u7b97;\u51e0\u4e2a\u90fd\u5230\u671f\u5148\u505a\u6700\u65e7\u7684;\u4e0d\u5f52\u7eb3\u7684 App \u4e0d\u770b
        assertEquals("com.a", j.due(now + 2_000, { true }, dueCount = 50, dueAgeMs = 1_000))
        assertEquals("com.b", j.due(now + 2_000, { it != "com.a" }, dueCount = 50, dueAgeMs = 1_000))
        val batch = j.pending("com.a", limit = 2)
        assertEquals(listOf("a1", "a2"), batch.map { it.text })
        assertTrue(j.markNoted(batch))
        assertFalse(j.markNoted(batch))
        assertEquals(listOf("a3"), j.pending("com.a", 10).map { it.text })
        assertEquals(2, j.pendingCount)
        val back = journal(data = j.data())
        assertEquals(listOf("a3"), back.pending("com.a", 10).map { it.text })
        // \u5f52\u7eb3\u8fc7\u7684\u8fd8\u7559\u7740(\u5f53\u5929\u8981\u67e5\u539f\u6587\u65f6\u7528)
        assertEquals(4, back.size)
    }

    // \u6d88\u606f\u81ea\u5df1\u5e26\u7684\u65f6\u95f4\u662f\u53d1\u901a\u77e5\u7684 App \u586b\u7684:\u586b\u5230\u5c06\u6765\u7684\u6309\u901a\u77e5\u7684\u53d1\u51fa\u65f6\u95f4\u7b97(\u4e0d\u7136\u8fc7\u4e0d\u4e86\u671f,\u8fd8\u4f1a\u7b97\u5230\u5c06\u6765\u7684\u67d0\u4e00\u5929)
    @Test fun aMessageTimeInTheFutureIsClampedToThePostTime() {
        val j = journal(keepMs = 1_000)
        val future = NoticeMessage("Eve", "from the future", now + 10_000_000)
        val ok = NoticeMessage("Bob", "fine", now - 10)
        j.add(NoticeRecord("s", "com.chat", now, "Group", "x", listOf(ok, future)))
        assertEquals(listOf(now - 10, now), j.between(0, Long.MAX_VALUE).map { it.atMs })
        now += 2_000
        assertTrue(j.expire())
        assertEquals(0, j.size)
    }

    // \u6761\u6570\u6ee1\u4e86\u6324\u6389\u8fc7\u65e7\u7684:\u300c\u4ece\u4ec0\u4e48\u65f6\u5019\u8d77\u662f\u5168\u7684\u300d\u8ddf\u7740\u5f80\u540e\u632a(\u4e0d\u7136\u901a\u77e5\u6700\u591a\u7684\u90a3\u5929\u53cd\u800c\u88ab\u5f53\u6210\u5168\u7684),\u5b58\u4e0b\u6765\u3001\u8bfb\u56de\u6765\u8fd8\u5728;\u6e05\u7a7a\u540e\u91cd\u65b0\u7b97
    @Test fun completeSinceMovesWhenTheCapEvicts() {
        val j = journal(capacity = 3)
        val started = j.sinceMs
        (1..3).forEach { j.add(plain("k$it", "t$it", at = now + it)) }
        assertEquals(started, j.completeSinceMs)
        (4..5).forEach { j.add(plain("k$it", "t$it", at = now + it)) }
        assertEquals(now + 2, j.completeSinceMs)
        assertEquals(started, j.sinceMs)
        val back = journal(capacity = 3, data = j.data())
        assertEquals(now + 2, back.completeSinceMs)
        // \u8fc7\u4e86\u4fdd\u7559\u671f\u88ab\u5220\u6389\u7684\u4e0d\u7b97\u300c\u6324\u6389\u300d
        val k = journal(capacity = 100, keepMs = 1_000)
        k.add(plain("a", "x", at = now))
        now += 5_000
        k.add(plain("b", "y", at = now))
        assertEquals(k.sinceMs, k.completeSinceMs)
        now += 10
        back.clear()
        assertEquals(now, back.completeSinceMs)
    }

    // \u4e00\u53e5\u5206\u6bb5\u5f52\u7eb3\u662f\u7167\u7740\u54ea\u4e9b\u901a\u77e5\u5199\u7684:\u6309 App\u3001\u4f1a\u8bdd\u540d\u3001\u8d77\u6b62\u65f6\u95f4(\u90fd\u542b)\u627e;\u4f1a\u8bdd\u540d\u6309\u5b58\u53e5\u5b50\u65f6\u540c\u6837\u7684\u529e\u6cd5\u7b97(\u53bb\u6389\u672a\u8bfb\u6761\u6570)
    @Test fun aroundFindsOneChatsEntriesInsideTheWindow() {
        val j = NoticeJournal(clock = { 10_000L })
        fun rec(key: String, pkg: String, at: Long, title: String, text: String) = NoticeRecord(key, pkg, at, title, text)
        j.add(rec("a", "com.chat", 1_000, "\u5bb6\u957f\u7fa4(2\u6761\u65b0\u6d88\u606f)", "\u738b\u8001\u5e08: \u660e\u5929\u5f00\u4f1a"))
        j.add(rec("a", "com.chat", 2_000, "\u5bb6\u957f\u7fa4(3\u6761\u65b0\u6d88\u606f)", "\u674e\u8001\u5e08: \u6536\u5230"))
        j.add(rec("b", "com.chat", 2_500, "\u540c\u4e8b\u7fa4", "\u5f20\u4e09: \u5468\u62a5"))
        j.add(rec("c", "com.mail", 2_000, "\u5bb6\u957f\u7fa4", "\u522b\u7684 App"))
        j.add(rec("a", "com.chat", 9_000, "\u5bb6\u957f\u7fa4(4\u6761\u65b0\u6d88\u606f)", "\u738b\u8001\u5e08: \u6539\u5230\u540e\u5929"))
        assertEquals(listOf("\u738b\u8001\u5e08: \u660e\u5929\u5f00\u4f1a", "\u674e\u8001\u5e08: \u6536\u5230"), j.around("com.chat", "\u5bb6\u957f\u7fa4", 1_000, 2_000).map { it.text.substringAfter("]") })
        // \u6ca1\u8bb0\u4f1a\u8bdd\u540d\u7684\u90a3\u79cd\u53e5\u5b50(\u4f9d\u636e\u7684\u51e0\u6bb5\u4e0d\u662f\u540c\u4e00\u4e2a\u4f1a\u8bdd):\u8fd9\u4e2a App \u8fd9\u6bb5\u65f6\u95f4\u7684\u90fd\u7ed9
        assertEquals(3, j.around("com.chat", null, 1_000, 2_500).size)
        assertTrue(j.around("com.chat", "\u5bb6\u957f\u7fa4", 3_000, 8_000).isEmpty())
        assertTrue(j.around("com.other", null, 0, 10_000).isEmpty())
    }
}
