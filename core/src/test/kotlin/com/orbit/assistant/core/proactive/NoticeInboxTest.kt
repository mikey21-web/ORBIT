package com.orbit.assistant.core.proactive

import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NoticeInboxTest {
    private val utc = ZoneId.of("UTC")
    private val day = 86_400_000L
    private fun rec(key: String, pkg: String = "p", text: String = "x") = NoticeRecord(key, pkg, 1, "t", text)

    @Test fun boundedDropsOldest() {
        val inbox = NoticeInbox(capacity = 3, clock = { 0 }, zone = { utc })
        (1..5).forEach { inbox.add(rec("k$it")) }
        assertEquals(listOf("k3", "k4", "k5"), inbox.snapshot().records.map { it.key })
    }

    @Test fun sameKeyKeepsLatestAndMovesToNewest() {
        val inbox = NoticeInbox(clock = { 0 }, zone = { utc })
        inbox.add(rec("a", text = "old")); inbox.add(rec("b")); inbox.add(rec("a", text = "new"))
        val s = inbox.snapshot()
        assertEquals(listOf("b", "a"), s.records.map { it.key })
        assertEquals("new", s.records.last().text)
    }

    @Test fun removeAndRemovePackages() {
        val inbox = NoticeInbox(clock = { 0 }, zone = { utc })
        inbox.add(rec("a", "p1")); inbox.add(rec("b", "p2")); inbox.add(rec("c", "p1"))
        inbox.remove("a")
        inbox.remove("missing")
        assertEquals(listOf("b", "c"), inbox.state.value.records.map { it.key })
        inbox.removePackages { it != "p1" }
        assertEquals(listOf("b"), inbox.state.value.records.map { it.key })
    }

    @Test fun countersResetOnANewDay() {
        var now = 10L
        val inbox = NoticeInbox(clock = { now }, zone = { utc })
        inbox.noteReceived(); inbox.noteReceived(); inbox.add(rec("a"))
        assertEquals(2, inbox.state.value.received)
        assertEquals(1, inbox.state.value.kept)
        now += day
        assertEquals(0, inbox.snapshot().received)
        inbox.noteReceived()
        val s = inbox.snapshot()
        assertEquals(1, s.received)
        assertEquals(0, s.kept)
        assertEquals(1, s.records.size) // \u6362\u5929\u53ea\u6e05\u8ba1\u6570,\u4e0d\u6e05\u8bb0\u5f55
    }

    private fun post(key: String, text: String, at: Long, pkg: String = "p") = NoticeRecord(key, pkg, at, "t", text)
    private fun texts(inbox: NoticeInbox, key: String) = inbox.snapshot().history[key].orEmpty().map { it.text }

    // \u540c\u4e00\u6761\u901a\u77e5\u6bcf\u6765\u4e00\u53e5\u5c31\u91cd\u53d1\u4e00\u904d\u3001\u53ea\u6362\u6b63\u6587:\u5148\u540e\u7684\u8bdd\u90fd\u7559\u7740,\u8bb0\u5f55\u672c\u8eab\u662f\u6700\u65b0\u7684\u90a3\u53e5
    @Test fun repostedTextsAccumulateNewestLast() {
        val inbox = NoticeInbox(clock = { 0 }, zone = { utc })
        inbox.add(post("w", "one", 1)); inbox.add(post("o", "other", 2)); inbox.add(post("w", "two", 3))
        val s = inbox.snapshot()
        assertEquals(listOf("o", "w"), s.records.map { it.key })
        assertEquals("two", s.records.last().text)
        assertEquals(listOf(NoticeLine("t", "one", 1), NoticeLine("t", "two", 3)), s.history["w"])
        assertEquals(listOf("other"), texts(inbox, "o"))
    }

    @Test fun historyIsBoundedPerKey() {
        val inbox = NoticeInbox(clock = { 0 }, zone = { utc }, historyLimit = 3)
        (1..5).forEach { inbox.add(post("w", "m$it", it.toLong())) }
        assertEquals(listOf("m3", "m4", "m5"), texts(inbox, "w"))
        assertEquals(10, NoticeInbox.HISTORY_LIMIT)
    }

    // \u6587\u5b57\u6ca1\u53d8\u7684\u66f4\u65b0\u53ea\u66f4\u65b0\u8bb0\u5f55(\u65f6\u95f4\u3001\u4f4d\u7f6e\u3001\u8ba1\u6570),\u4e0d\u591a\u8bb0\u4e00\u6bb5
    @Test fun equalTextIsNotRecordedTwice() {
        val inbox = NoticeInbox(clock = { 0 }, zone = { utc })
        inbox.add(post("w", "same", 1)); inbox.add(post("o", "x", 2)); inbox.add(post("w", "same", 3))
        val s = inbox.snapshot()
        assertEquals(listOf(NoticeLine("t", "same", 1)), s.history["w"])
        assertEquals(listOf("o", "w"), s.records.map { it.key })
        assertEquals(3L, s.records.last().postedAtMs)
        assertEquals(3, s.kept)
        // \u6807\u9898\u53d8\u4e86\u4e5f\u7b97\u4e0d\u540c
        inbox.add(post("w", "same", 4).copy(title = "t2"))
        assertEquals(2, inbox.snapshot().history["w"]!!.size)
    }

    @Test fun removalDropsHistory() {
        val inbox = NoticeInbox(capacity = 2, clock = { 0 }, zone = { utc })
        inbox.add(post("a", "a1", 1, "p1")); inbox.add(post("a", "a2", 2, "p1")); inbox.add(post("b", "b1", 3, "p2"))
        inbox.remove("a")
        assertFalse("a" in inbox.snapshot().history)
        inbox.add(post("a", "again", 4, "p1"))
        assertEquals(listOf("again"), texts(inbox, "a")) // \u53bb\u6389\u540e\u518d\u6765,\u4ece\u5934\u8bb0
        // \u6ee1\u4e86\u88ab\u6324\u6389
        inbox.add(post("c", "c1", 5, "p2"))
        assertEquals(setOf("a", "c"), inbox.snapshot().history.keys)
        // \u6309\u5305\u540d\u53bb\u6389
        inbox.removePackages { it != "p1" }
        assertEquals(setOf("c"), inbox.snapshot().history.keys)
        inbox.clear()
        assertTrue(inbox.snapshot().history.isEmpty())
    }

    // \u5e26\u6d88\u606f\u5217\u8868\u7684\u901a\u77e5\u81ea\u5df1\u5e26\u7740\u524d\u9762\u7684\u6d88\u606f:\u4e0d\u53e6\u8bb0;\u4ee5\u524d\u8bb0\u7684(\u90a3\u65f6\u8fd8\u6ca1\u6709\u6d88\u606f\u5217\u8868)\u4e5f\u4e22\u6389
    @Test fun messagingRecordsKeepNoHistory() {
        val inbox = NoticeInbox(clock = { 0 }, zone = { utc })
        val chat = NoticeRecord("c", "p", 1, "t", "x", messages = listOf(NoticeMessage("a", "hi", 1)), conversation = true)
        inbox.add(chat); inbox.add(chat.copy(postedAtMs = 2, messages = chat.messages + NoticeMessage("a", "yo", 2)))
        assertFalse("c" in inbox.snapshot().history)
        assertEquals(2, inbox.snapshot().records.single().messages.size)
        inbox.add(post("d", "plain", 3)); inbox.add(chat.copy(key = "d", postedAtMs = 4))
        assertFalse("d" in inbox.snapshot().history)
        // \u4f1a\u8bdd\u6837\u5f0f\u4f46\u6ca1\u6709\u6d88\u606f\u5217\u8868\u7684,\u7167\u666e\u901a\u901a\u77e5\u8bb0
        inbox.add(post("e", "e1", 5).copy(conversation = true))
        assertEquals(listOf("e1"), texts(inbox, "e"))
    }

    // \u548c\u901a\u77e5\u680f\u5bf9\u4e00\u904d:\u4e0d\u5728\u901a\u77e5\u680f\u91cc\u7684\u8bb0\u5f55(\u548c\u5b83\u5148\u540e\u663e\u793a\u8fc7\u7684\u6587\u5b57)\u53bb\u6389,\u8fd8\u5728\u7684\u4e0d\u52a8;\u90fd\u8fd8\u5728\u65f6\u4ec0\u4e48\u90fd\u4e0d\u53d1\u751f
    @Test fun retainKeysDropsRecordsNoLongerInTheShade() {
        val inbox = NoticeInbox(clock = { 0L }, zone = { java.time.ZoneOffset.UTC })
        inbox.add(NoticeRecord("a", "com.chat", 1, "t", "one"))
        inbox.add(NoticeRecord("a", "com.chat", 2, "t", "two"))
        inbox.add(NoticeRecord("b", "com.chat", 3, "t", "three"))
        inbox.add(NoticeRecord("c", "com.mail", 4, "t", "four"))
        assertEquals(0, inbox.retainKeys(setOf("a", "b", "c", "other-apps-notification")))
        assertEquals(3, inbox.state.value.records.size)
        assertEquals(2, inbox.retainKeys(setOf("b", "other-apps-notification")))
        assertEquals(listOf("b"), inbox.state.value.records.map { it.key })
        assertTrue(inbox.state.value.history.keys.none { it == "a" || it == "c" })
        // \u901a\u77e5\u680f\u771f\u7684\u7a7a\u4e86:\u5168\u53bb\u6389
        assertEquals(1, inbox.retainKeys(emptySet()))
        assertTrue(inbox.state.value.records.isEmpty())
    }

    // \u5bf9\u8d26\u53bb\u6389\u7684\u8bb0\u5f55,\u63d0\u9192\u4e5f\u8ddf\u7740\u6ca1\u4e86:\u6570\u5b57\u964d\u4e0b\u6765,\u70b9\u5f00\u65f6\u4e0d\u4f1a\u518d\u5199\u4e00\u6761\u65e9\u5c31\u4e0d\u5728\u901a\u77e5\u680f\u91cc\u7684\u63d0\u9192\u3002
    // \u8fd9\u6837\u53bb\u6389\u7684\u4e0d\u7b97\u7528\u6237\u300c\u6ca1\u770b\u5c31\u5212\u6389\u300d(\u90a3\u662f\u7528\u6237\u81ea\u5df1\u5728\u901a\u77e5\u680f\u91cc\u5904\u7406\u65f6\u624d\u8bb0\u7684)
    @Test fun hintsFollowRecordsDroppedByReconciling() {
        val inbox = NoticeInbox(clock = { 0L }, zone = { java.time.ZoneOffset.UTC })
        val records = listOf(NoticeRecord("a", "com.chat", 1, "t", "one"), NoticeRecord("b", "com.chat", 2, "t", "two"))
        records.forEach(inbox::add)
        val marks = records.associate { it.key to TriageMark.Done(it.postedAtMs, TriageVerdict(TriageDecision.Surface, "why")) }
        val hints = NoticeHints()
        hints.sync(inbox.state.value.records, marks, true)
        assertEquals(2, hints.state.value.unseen)
        val feedback = hints.state.value.feedback
        assertEquals(1, inbox.retainKeys(setOf("b")))
        hints.sync(inbox.state.value.records, marks, true)
        assertEquals(1, hints.state.value.unseen)
        assertEquals(listOf("b"), hints.state.value.list.map { it.key })
        assertEquals(feedback, hints.state.value.feedback)
    }
}
