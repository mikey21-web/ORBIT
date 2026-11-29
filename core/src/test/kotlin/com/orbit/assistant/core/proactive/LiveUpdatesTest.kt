package com.orbit.assistant.core.proactive

import com.orbit.assistant.core.proactive.LiveUpdates.Verdict
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveUpdatesTest {
    private val t0 = 1_000_000_000L
    private fun post(key: String, at: Long, text: String, silent: Boolean = true, category: String? = null, pkg: String = "com.maps") =
        NoticeRecord(key, pkg, at, "\u6807\u9898", text, category = category, silent = silent)

    // \u5f88\u591a App \u6240\u6709\u63a8\u9001\u5171\u7528\u4e00\u4e2a\u901a\u77e5\u952e:\u4e00\u5206\u949f\u91cc\u6765\u4e86\u51e0\u6761\u5404\u4e0d\u76f8\u5e72\u7684,\u7528\u6237\u4e00\u6761\u6761\u70b9\u5f00\u3001\u5212\u6389\u4e86——\u4e0d\u662f\u540c\u4e00\u6761\u5728\u91cd\u53d1
    @Test fun notificationsTheUserDealtWithOneByOneAreNotCountedAsOneBeingReposted() {
        val live = LiveUpdates()
        repeat(6) { i ->
            assertEquals(Verdict.Normal, live.observe(post("shared", t0 + i * 10_000L, "\u7b2c $i \u4ef6\u4e8b")))
            live.ended("shared")
        }
        // \u6ca1\u5904\u7406\u6389\u7684\u7167\u65e7\u6570
        val other = LiveUpdates()
        assertEquals(listOf(Verdict.Normal, Verdict.Normal, Verdict.Normal, Verdict.BecameLive),
            (0 until 4).map { i -> other.observe(post("shared", t0 + i * 10_000L, "\u7b2c $i \u4ef6\u4e8b")) })
        // \u8ba4\u6210\u72b6\u6001\u663e\u793a\u7684\u90a3\u6761\u88ab\u5212\u6389:\u540c\u4e00\u4e2a\u952e\u7684\u4e0b\u4e00\u6761\u4ece\u5934\u6570;\u771f\u5728\u91cd\u53d1\u7684,\u6570\u591f\u4e86\u7167\u6837\u518d\u8ba4\u51fa\u6765
        other.ended("shared")
        assertEquals(listOf(Verdict.Normal, Verdict.Normal, Verdict.Normal, Verdict.BecameLive, Verdict.Live),
            (5 until 10).map { i -> other.observe(post("shared", t0 + i * 2_500L + 60_000L, "${i} \u7c73\u540e\u53f3\u8f6c")) })
        other.ended("nothing")
    }

    // \u771f\u673a\u4e0a\u770b\u5230\u7684\u5bfc\u822a\u64ad\u62a5:\u4e00\u6761\u666e\u901a\u7684\u53ef\u6e05\u9664\u901a\u77e5,\u6ca1\u6709\u7c7b\u522b,\u4e0d\u51fa\u58f0,\u6bcf\u4e24\u4e09\u79d2\u91cd\u53d1\u4e00\u6b21,\u8ddd\u79bb\u4e00\u53d8\u5c31\u662f\u53e6\u4e00\u6bb5\u5b57
    @Test fun aSilentNotificationRepostedEveryFewSecondsIsAStatusDisplay() {
        val live = LiveUpdates()
        val verdicts = (0 until 40).map { i -> live.observe(post("nav", t0 + i * 2_500L, "${300 - i * 5} \u7c73\u540e\u53f3\u8f6c")) }
        assertEquals(listOf(Verdict.Normal, Verdict.Normal, Verdict.Normal, Verdict.BecameLive), verdicts.take(4))
        assertTrue(verdicts.drop(4).all { it == Verdict.Live })
        // \u505c\u4e86\u4e0d\u5230\u5b89\u9759\u671f\u53c8\u63a5\u7740\u53d1:\u8fd8\u662f\u4e0d\u6536
        assertEquals(Verdict.Live, live.observe(post("nav", t0 + 39 * 2_500L + LiveUpdates.QUIET_MS - 1, "\u5230\u8fbe\u76ee\u7684\u5730\u9644\u8fd1")))
        // \u5b89\u9759\u591f\u4e45\u4e4b\u540e,\u8fd9\u4e2a\u952e\u4e0a\u518d\u6765\u7684\u7167\u5e38\u6536
        val later = t0 + 40 * 2_500L + 3 * LiveUpdates.QUIET_MS
        assertEquals(Verdict.Normal, live.observe(post("nav", later, "\u65b0\u7684\u4e00\u6761")))
        // \u522b\u7684\u952e\u4e0d\u53d7\u5f71\u54cd
        assertEquals(Verdict.Normal, live.observe(post("promo", t0 + 10_000L, "\u6ee1\u51cf\u5238\u5230\u8d26", pkg = "com.shop")))
    }

    // \u9694\u5f97\u5f00\u7684\u66f4\u65b0\u4e0d\u7b97:\u534a\u5206\u949f\u4e00\u6b21\u3001\u51e0\u5206\u949f\u4e00\u6b21\u7684\u72b6\u6001\u53d8\u5316\u662f\u4e00\u4ef6\u4ef6\u7684\u4e8b
    @Test fun spacedOutUpdatesAreOrdinaryNotifications() {
        val live = LiveUpdates()
        assertTrue((0 until 30).all { live.observe(post("order", t0 + it * 25_000L, "\u8ba2\u5355\u72b6\u6001 $it")) == Verdict.Normal })
    }

    // \u4f1a\u51fa\u58f0\u7684\u901a\u77e5\u8981\u5bc6\u5f97\u591a\u624d\u7b97:\u4e00\u5206\u949f\u91cc\u7b2c\u5341\u4e8c\u6b21
    @Test fun aNotificationThatAlertsNeedsFarMoreReposts() {
        val live = LiveUpdates()
        val verdicts = (0 until 14).map { live.observe(post("ticker", t0 + it * 4_000L, "\u7b2c $it \u6b21", silent = false)) }
        assertTrue(verdicts.take(LiveUpdates.LOUD_POSTS - 1).all { it == Verdict.Normal })
        assertEquals(Verdict.BecameLive, verdicts[LiveUpdates.LOUD_POSTS - 1])
        assertEquals(Verdict.Live, verdicts.last())
        // \u4e0d\u5230\u8fd9\u4e48\u5bc6\u7684\u4e0d\u7b97(\u4e94\u79d2\u4e00\u6b21,\u4e00\u5206\u949f\u5341\u4e8c\u6b21\u6574,\u7a97\u53e3\u91cc\u6700\u591a\u5341\u4e8c\u6b21——\u8fd9\u91cc\u653e\u6162\u5230\u516d\u79d2)
        val slower = LiveUpdates()
        assertTrue((0 until 60).all { slower.observe(post("x", t0 + it * 6_000L, "\u7b2c $it \u6b21", silent = false)) == Verdict.Normal })
    }

    // \u804a\u5929\u4e0d\u770b:\u4e00\u4e2a\u4f1a\u8bdd\u7684\u901a\u77e5\u6765\u4e00\u53e5\u66f4\u65b0\u4e00\u6b21\u662f\u5b83\u672c\u6765\u7684\u6837\u5b50(\u4f1a\u8bdd\u6837\u5f0f\u3001\u6d88\u606f\u7c7b\u522b\u3001\u6309\u804a\u5929\u5199\u6cd5\u62c6\u5f00\u4e86\u7684)
    @Test fun conversationsAreNeverTreatedAsStatusDisplays() {
        val styled = { at: Long -> NoticeRecord("c", "com.chat", at, "\u7fa4", "\u4e00\u53e5", listOf(NoticeMessage("\u7532", "\u4e00\u53e5", at)), conversation = true, silent = true) }
        val byCategory = { at: Long -> post("m", at, "\u5f20\u4e09: \u4e00\u53e5", category = "msg") }
        val shaped = { at: Long -> NoticeRecord("q", "com.chat.other", at, "\u7fa4", "\u4e00\u53e5", sender = "\u7532", group = true, silent = true) }
        for (make in listOf(styled, byCategory, shaped)) {
            val live = LiveUpdates()
            assertTrue((0 until 50).all { live.observe(make(t0 + it * 1_000L)) == Verdict.Normal })
        }
    }

    // \u540c\u4e00\u6b21\u53d1\u51fa\u518d\u770b\u4e00\u904d(\u8865\u6536\u65f6\u628a\u901a\u77e5\u680f\u91cc\u7684\u53c8\u8bfb\u4e86\u4e00\u904d)\u4e0d\u591a\u7b97\u4e00\u6b21
    @Test fun readingTheSamePostAgainDoesNotCount() {
        val live = LiveUpdates()
        repeat(20) { assertEquals(Verdict.Normal, live.observe(post("nav", t0, "300 \u7c73\u540e\u53f3\u8f6c"))) }
        assertEquals(Verdict.Normal, live.observe(post("nav", t0 + 1_000L, "290 \u7c73\u540e\u53f3\u8f6c")))
    }

    // \u53ea\u8bb0\u6700\u8fd1\u7528\u5230\u7684\u90a3\u4e9b\u952e
    @Test fun onlyTheMostRecentKeysAreRemembered() {
        val live = LiveUpdates(capacity = 2)
        repeat(3) { live.observe(post("a", t0 + it * 1_000L, "a$it")) }
        live.observe(post("b", t0, "b"))
        live.observe(post("c", t0, "c"))
        // a \u88ab\u6324\u51fa\u53bb\u4e86:\u4ece\u5934\u6570
        assertEquals(Verdict.Normal, live.observe(post("a", t0 + 3_000L, "a3")))
    }
}
