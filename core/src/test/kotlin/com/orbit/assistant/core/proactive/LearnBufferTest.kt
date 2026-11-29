package com.orbit.assistant.core.proactive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LearnBufferTest {
    private fun rec(key: String, pkg: String = "com.shop", at: Long = 0, title: String = "t $key", text: String = "x $key") =
        NoticeRecord(key, pkg, at, title, text)

    @Test fun oneEventPerDistinctTextOfAKey() {
        val b = LearnBuffer()
        assertTrue(b.capture(rec("a")))
        assertFalse(b.capture(rec("a", at = 5)))
        assertTrue(b.capture(rec("a", text = "changed")))
        assertFalse(b.capture(rec("b", title = " ", text = "")))
        assertEquals(LearnBuffer.Summary(2, 2), b.state.value)
    }

    // \u4f1a\u8bdd\u6837\u5f0f\u7684\u901a\u77e5:\u5f52\u7eb3\u7528\u7684\u662f\u6d88\u606f\u5217\u8868\u91cc\u8fd9\u56de\u624d\u89c1\u5230\u7684\u51e0\u6761(\u5e26\u7740\u8c01\u8bf4\u7684),\u4e0d\u662f\u901a\u77e5\u7684\u6b63\u6587——\u6b63\u6587\u5e38\u5e38\u662f\u7a7a\u7684\u6216\u53ea\u6709\u6700\u540e\u4e00\u53e5
    @Test fun newMessagesOfAConversationAreWhatGetsLearnedFrom() {
        val dedup = NoticeDedup()
        val b = LearnBuffer()
        fun post(at: Long, text: String, vararg messages: Pair<String, Long>) {
            val r = NoticeRecord("chat", "com.chat", at, "Alice", text, conversation = true,
                messages = messages.map { (said, time) -> NoticeMessage("Alice", said, time) })
            dedup.admit(r)?.let { b.capture(r, it.newMessages) }
        }
        // \u6b63\u6587\u662f\u7a7a\u7684,\u8bdd\u5728\u6d88\u606f\u5217\u8868\u91cc
        post(100, "", "\u660e\u5929\u4e09\u70b9\u5f00\u4f1a" to 90)
        // \u9501\u5c4f\u671f\u95f4\u6765\u4e86\u4e24\u53e5,\u901a\u77e5\u7684\u6b63\u6587\u53ea\u6709\u6700\u540e\u4e00\u53e5
        post(200, "\u597d\u7684", "\u660e\u5929\u4e09\u70b9\u5f00\u4f1a" to 90, "\u5e26\u4e0a\u5408\u540c" to 150, "\u597d\u7684" to 190)
        val batch = b.begin("com.chat")
        assertEquals(listOf("Alice: \u660e\u5929\u4e09\u70b9\u5f00\u4f1a", "Alice: \u5e26\u4e0a\u5408\u540c / Alice: \u597d\u7684"), batch.map { it.text })
        // \u53d1\u7ed9\u6a21\u578b\u7684\u8f93\u5165\u91cc\u6709\u8fd9\u4e9b\u8bdd
        val input = NoticeLearn.buildInput("com.chat", batch, emptyList(), "English")
        for (said in listOf("\u660e\u5929\u4e09\u70b9\u5f00\u4f1a", "\u5e26\u4e0a\u5408\u540c", "\u597d\u7684")) assertTrue(said, said in input)
    }

    // \u4e00\u56de\u89c1\u5230\u7684\u65b0\u6d88\u606f\u592a\u591a:\u6700\u591a\u62ff\u6700\u65b0\u7684\u51e0\u6761,\u603b\u957f\u4e5f\u6709\u4e0a\u9650,\u653e\u4e0d\u4e0b\u65f6\u7559\u65b0\u7684
    @Test fun manyNewMessagesAreCappedKeepingTheNewest() {
        val b = LearnBuffer()
        val many = (1..9).map { NoticeMessage("A", "m$it", it.toLong()) }
        assertTrue(b.capture(NoticeRecord("chat", "com.chat", 100, "Alice", "", conversation = true, messages = many), many))
        val text = b.begin("com.chat").single().text
        assertEquals((9 - LearnTuning.NEW_LINES_MAX + 1..9).joinToString(" / ") { "A: m$it" }, text)
        val long = (1..3).map { NoticeMessage("A", "$it" + "x".repeat(120), it.toLong()) }
        val c = LearnBuffer()
        c.capture(NoticeRecord("chat", "com.chat", 100, "Alice", "", conversation = true, messages = long), long)
        val kept = c.begin("com.chat").single().text
        assertTrue(kept.length <= LearnTuning.TEXT_MAX)
        assertTrue(kept.startsWith("A: 3"))
        // \u6ca1\u6709\u65b0\u6d88\u606f\u7684(\u4e0d\u662f\u4f1a\u8bdd\u6837\u5f0f\u7684\u901a\u77e5):\u7167\u65e7\u7528\u6b63\u6587
        val d = LearnBuffer()
        d.capture(NoticeRecord("k", "com.shop", 1, "\u5230\u8d26\u901a\u77e5", "\u6536\u5230 20 \u5143"))
        assertEquals("\u6536\u5230 20 \u5143", d.begin("com.shop").single().text)
    }

    // \u6bcf\u6765\u4e00\u53e5\u628a\u540c\u4e00\u6761\u901a\u77e5\u539f\u6837\u91cd\u53d1\u4e00\u904d\u7684 App:\u540c\u6837\u7684\u6587\u5b57\u9694\u5f97\u4e0d\u4e45\u53ea\u8bb0\u4e00\u6b21,\u8de8\u8fc7\u96f6\u70b9\u51e0\u5206\u949f\u7684\u91cd\u53d1\u4e5f\u4e0d\u7b97\u7b2c\u4e8c\u5929\u7684;
    // \u4f46\u7b2c\u4e8c\u5929\u771f\u7684\u53c8\u53d1\u6765\u7684\u540c\u4e00\u53e5\u8bdd\u662f\u65b0\u7684\u4e00\u6b21(\u8bdd\u9898\u3001\u8054\u7cfb\u4eba\u8981\u9760\u5b83\u6512\u300c\u51fa\u73b0\u4e86\u51e0\u5929\u300d)——\u5f52\u7eb3\u5b8c\u4e86\u7684\u4e5f\u4e00\u6837
    @Test fun theSameTextCountsAgainOnlyAfterALongGap() {
        val day = 24 * 3_600_000L
        val b = LearnBuffer()
        assertTrue(b.capture(rec("greet", at = day - 10 * 60_000, text = "\u65e9\u4e0a\u597d")))
        // \u96f6\u70b9\u521a\u8fc7\u53c8\u539f\u6837\u91cd\u53d1
        assertFalse(b.capture(rec("greet", at = day + 5 * 60_000, text = "\u65e9\u4e0a\u597d")))
        b.begin("com.shop")
        b.finish(emptyMap())
        assertFalse(b.capture(rec("greet", at = day + 30 * 60_000, text = "\u65e9\u4e0a\u597d")))
        // \u7b2c\u4e8c\u5929\u540c\u4e00\u53e5
        assertTrue(b.capture(rec("greet", at = 2 * day - 10 * 60_000, text = "\u65e9\u4e0a\u597d")))
        assertEquals(1, b.pendingCount)
        // \u521a\u597d\u6ca1\u5230\u534a\u5929\u7684\u4e0d\u7b97,\u5230\u4e86\u7684\u7b97(\u4ece\u6700\u8fd1\u4e00\u6b21\u51fa\u73b0\u7b97\u8d77)
        val c = LearnBuffer()
        assertTrue(c.capture(rec("k", at = 0)))
        assertFalse(c.capture(rec("k", at = LearnTuning.REPEAT_WINDOW_MS - 1)))
        assertFalse(c.capture(rec("k", at = LearnTuning.REPEAT_WINDOW_MS)))
        assertFalse(c.capture(rec("k", at = 2 * LearnTuning.REPEAT_WINDOW_MS - 1)))
        assertTrue(c.capture(rec("k", at = 3 * LearnTuning.REPEAT_WINDOW_MS - 1)))
    }

    // \u4e00\u6761\u6ca1\u4eba\u7ba1\u7684\u901a\u77e5\u88ab App \u6bcf\u5c0f\u65f6\u539f\u6837\u91cd\u53d1\u4e00\u904d,\u53d1\u4e86\u4e24\u5929:\u53ea\u7b97\u4e00\u6b21(\u4e0d\u80fd\u51ed\u4e00\u6761\u65e7\u6d88\u606f\u6512\u51fa\u597d\u51e0\u5929);
    // \u5b89\u9759\u4e86\u4e00\u5929\u4e4b\u540e\u53c8\u6765\u7684\u540c\u4e00\u53e5,\u624d\u662f\u65b0\u7684\u4e00\u6b21
    @Test fun aNotificationRepostedForDaysCountsOnce() {
        val hour = 3_600_000L
        val b = LearnBuffer()
        assertTrue(b.capture(rec("stale", at = 0, text = "\u60a8\u6709\u4e00\u5f20\u4f18\u60e0\u5238")))
        for (h in 1..48) assertFalse("$h", b.capture(rec("stale", at = h * hour, text = "\u60a8\u6709\u4e00\u5f20\u4f18\u60e0\u5238")))
        assertEquals(1, b.pendingCount)
        assertTrue(b.capture(rec("stale", at = (48 + 24) * hour, text = "\u60a8\u6709\u4e00\u5f20\u4f18\u60e0\u5238")))
        // \u5230\u671f\u770b\u7684\u8fd8\u662f\u7b2c\u4e00\u6b21\u53d1\u51fa\u7684\u65f6\u95f4(\u91cd\u53d1\u4e0d\u628a\u5b83\u5f80\u540e\u63a8)
        assertEquals("com.shop", b.due(LearnTuning.DUE_AGE_MS, { true }))
    }

    // 32 \u4f4d\u7684 hashCode \u4f1a\u628a\u300cAa\u300d\u548c\u300cBB\u300d\u5f53\u6210\u540c\u4e00\u53e5;\u73b0\u5728\u7684\u6307\u7eb9\u4e0d\u4f1a
    @Test fun differentTextsWithTheSameHashCodeAreBothKept() {
        assertEquals("Aa".hashCode(), "BB".hashCode())
        val b = LearnBuffer()
        assertTrue(b.capture(rec("k", title = "t", text = "Aa")))
        assertTrue(b.capture(rec("k", title = "t", text = "BB")))
        assertEquals(2, b.pendingCount)
    }

    @Test fun textIsCappedAtCapture() {
        val b = LearnBuffer()
        b.capture(rec("a", title = "t".repeat(500), text = "x".repeat(900)))
        val e = b.begin("com.shop").single()
        assertEquals(LearnTuning.TITLE_MAX, e.title.length)
        assertEquals(LearnTuning.TEXT_MAX, e.text.length)
    }

    @Test fun dueByCountOrAge() {
        val b = LearnBuffer()
        repeat(LearnTuning.DUE_COUNT - 1) { b.capture(rec("k$it", at = 1_000)) }
        assertNull(b.due(1_000, { true }))
        assertNull(b.due(1_000 + LearnTuning.DUE_AGE_MS - 1, { true }))
        assertEquals("com.shop", b.due(1_000 + LearnTuning.DUE_AGE_MS, { true }))
        b.capture(rec("last", at = 1_000))
        assertEquals("com.shop", b.due(1_000, { true }))
        assertNull(b.due(1_000) { it != "com.shop" })
    }

    @Test fun oldestDueAppGoesFirstAndBatchIsBounded() {
        val b = LearnBuffer()
        repeat(20) { b.capture(rec("s$it", at = 100L + it)) }
        b.capture(rec("m", pkg = "com.mall", at = 50))
        assertEquals("com.mall", b.due(50 + LearnTuning.DUE_AGE_MS, { true }))
        val batch = b.begin("com.shop")
        assertEquals(LearnTuning.BATCH_MAX, batch.size)
        assertEquals((0 until LearnTuning.BATCH_MAX).map { "s$it" }, batch.map { it.key })
        assertEquals(LearnBuffer.Summary(21, 9), b.state.value)
    }

    @Test fun abortFailFinish() {
        val b = LearnBuffer()
        b.capture(rec("a")); b.capture(rec("b"))
        b.begin("com.shop")
        b.abort()
        assertEquals(2, b.pendingCount)
        val batch = b.begin("com.shop")
        assertEquals(2, b.fail())
        assertEquals(LearnBuffer.Summary(0, 0), b.state.value)
        b.capture(rec("c")); b.capture(rec("d"))
        val again = b.begin("com.shop")
        b.finish(mapOf(again[0].seq to setOf("k1")))
        assertEquals(LearnBuffer.Summary(2, 0), b.state.value)
        assertTrue(batch.isNotEmpty())
        // \u5f52\u7eb3\u5b8c\u7684\u4e0d\u7559\u6587\u5b57
        assertTrue(b.sending().isEmpty())
    }

    @Test fun outcomeGoesToTheLatestEventOfTheKeyOnce() {
        val b = LearnBuffer()
        b.capture(rec("a", text = "one"))
        b.capture(rec("a", text = "two"))
        assertTrue(b.outcome("a", LearnOutcome.Opened).isEmpty())
        val sent = b.begin("com.shop")
        assertEquals(listOf(LearnOutcome.None, LearnOutcome.Opened), sent.map { it.outcome })
        // \u5df2\u7ecf\u6709\u7ed3\u679c\u7684\u4e0d\u6539
        b.outcome("a", LearnOutcome.Dismissed)
        assertEquals(LearnOutcome.Opened, b.sending().last().outcome)
        assertTrue(b.outcome("missing", LearnOutcome.Opened).isEmpty())
    }

    @Test fun lateOutcomeOnDistilledEventReturnsItsTopics() {
        val b = LearnBuffer()
        b.capture(rec("a"))
        val e = b.begin("com.shop").single()
        b.outcome("a", LearnOutcome.None)
        b.finish(mapOf(e.seq to setOf("k1", "k2")))
        assertEquals(setOf("k1", "k2"), b.outcome("a", LearnOutcome.Dismissed))
        assertTrue(b.outcome("a", LearnOutcome.Opened).isEmpty())
        b.capture(rec("z"))
        val z = b.begin("com.shop").single()
        b.finish(mapOf(z.seq to setOf("k1")))
        b.forgetTopics(setOf("k1"))
        assertTrue(b.outcome("z", LearnOutcome.Opened).isEmpty())
    }

    // \u8bdd\u9898\u88ab\u7528\u6237\u5e76\u8fdb\u4e86\u53e6\u4e00\u4e2a:\u5f52\u5230\u5b83\u4e0a\u9762\u7684\u901a\u77e5\u4e4b\u540e\u624d\u88ab\u70b9\u5f00/\u5212\u6389,\u7b97\u5230\u5e76\u8fdb\u53bb\u7684\u90a3\u4e2a\u4e0a
    @Test fun eventsOfAMergedTopicPointAtTheTopicItWentInto() {
        val b = LearnBuffer()
        b.capture(rec("a")); b.capture(rec("z"))
        val (a, z) = b.begin("com.shop")
        b.finish(mapOf(a.seq to setOf("k1", "k2"), z.seq to setOf("k3")))
        b.remapTopic("k1", "k2")
        b.remapTopic("k3", "k4")
        assertEquals(setOf("k2"), b.outcome("a", LearnOutcome.Opened))
        assertEquals(setOf("k4"), b.outcome("z", LearnOutcome.Dismissed))
    }

    // \u300c\u6807\u9898\u662f\u53d1\u8a00\u4eba\u300d\u8fd9\u4e00\u7b14\u8ddf\u7740\u4e8b\u4ef6\u8d70(\u8ba4\u8054\u7cfb\u4eba\u65f6\u8981\u770b)
    @Test fun theSpeakerTitleMarkTravelsWithTheEvent() {
        val b = LearnBuffer()
        b.capture(rec("a").copy(group = true, titleIsSpeaker = true))
        b.capture(rec("b"))
        assertEquals(listOf(true, false), b.begin("com.shop").map { it.titleIsSpeaker })
    }

    // \u88ab\u8ba4\u6210\u72b6\u6001\u663e\u793a\u7684\u90a3\u6761\u901a\u77e5\u4e4b\u540e\u88ab\u5212\u6389:\u5b83\u7684\u4e8b\u4ef6\u5df2\u7ecf\u53bb\u6389\u4e86,\u4e0d\u5f80\u56de\u627e\u540c\u4e00\u4e2a\u952e\u4e0a\u66f4\u65e9\u7684\u3001\u4e0d\u76f8\u5e72\u7684\u90a3\u6761\u7b97\u53cd\u9988
    @Test fun dismissingAWithdrawnStatusDisplayDoesNotReachAnOlderEventOfTheKey() {
        val b = LearnBuffer()
        b.capture(rec("shared", at = 1_000, text = "\u4e00\u5c0f\u65f6\u524d\u7684\u6b63\u5e38\u901a\u77e5"))
        val old = b.begin("com.shop").single()
        b.finish(mapOf(old.seq to setOf("k1")))
        repeat(3) { i -> b.capture(rec("shared", at = 3_600_000L + i * 2_000L, text = "${300 - i * 10} \u7c73\u540e\u53f3\u8f6c")) }
        assertTrue(b.forgetKey("shared", 3_600_000L - 60_000L))
        assertTrue(b.outcome("shared", LearnOutcome.Dismissed).isEmpty())
        // \u53ea\u6321\u8fd9\u4e00\u6b21:\u8fd9\u4e2a\u952e\u4e0a\u53c8\u6536\u4e0b\u65b0\u7684\u4e00\u6761\u4e4b\u540e\u7167\u5e38
        b.forgetKey("shared", 7_200_000L)
        b.capture(rec("shared", at = 9_000_000L, text = "\u65b0\u7684\u6b63\u5e38\u901a\u77e5"))
        val next = b.begin("com.shop").single()
        b.finish(mapOf(next.seq to setOf("k2")))
        assertEquals(setOf("k2"), b.outcome("shared", LearnOutcome.Opened))
    }

    @Test fun evictsDistilledFirstThenOldestPending() {
        val b = LearnBuffer(capacity = 3)
        b.capture(rec("a")); b.capture(rec("b"))
        b.begin("com.shop"); b.finish(emptyMap())
        b.capture(rec("c")); b.capture(rec("d")); b.capture(rec("e"))
        assertEquals(LearnBuffer.Summary(3, 3), b.state.value)
        b.capture(rec("f"))
        assertEquals(listOf("d", "e", "f"), b.begin("com.shop").map { it.key })
    }

    @Test fun purgeAndClear() {
        val b = LearnBuffer()
        b.capture(rec("a")); b.capture(rec("b", pkg = "com.chat"))
        b.purge { it != "com.chat" }
        assertEquals(LearnBuffer.Summary(1, 1), b.state.value)
        b.clear()
        assertEquals(LearnBuffer.Summary(0, 0), b.state.value)
    }
}
