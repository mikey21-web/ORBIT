package com.orbit.assistant.core.proactive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NoticeDedupTest {
    private fun rec(key: String, at: Long, vararg msgAt: Long) = NoticeRecord(key, "com.tencent.mm", at, "t", "x",
        messages = msgAt.map { NoticeMessage("a", "m$it", it) }, conversation = msgAt.isNotEmpty())

    @Test fun samePostIsSeenOnce() {
        val d = NoticeDedup()
        assertTrue(d.accept(rec("k", 1)))
        assertFalse(d.accept(rec("k", 1)))
        assertTrue(d.accept(rec("k", 2)))
        assertTrue(d.accept(rec("other", 2)))
    }

    @Test fun messagingUpdatesCountOnlyNewerMessages() {
        val d = NoticeDedup()
        assertTrue(d.accept(rec("chat", 10, 5, 8)))
        // \u91cd\u65b0\u53d1\u51fa(\u53d1\u51fa\u65f6\u95f4\u53d8\u4e86)\u4f46\u6ca1\u6709\u65b0\u6d88\u606f:\u4e0d\u7b97\u65b0
        assertFalse(d.accept(rec("chat", 11, 5, 8)))
        assertTrue(d.accept(rec("chat", 12, 5, 8, 9)))
        assertFalse(d.accept(rec("chat", 13, 8, 9)))
    }

    @Test fun boundedLeastRecentlyUsed() {
        val d = NoticeDedup(capacity = 3)
        d.accept(rec("a", 1)); d.accept(rec("b", 1)); d.accept(rec("c", 1))
        assertFalse(d.accept(rec("a", 1))) // \u7528\u8fc7\u4e00\u6b21,a \u53d8\u6210\u6700\u8fd1\u7684
        d.accept(rec("d", 1)) // \u6324\u6389\u6700\u4e45\u6ca1\u7528\u7684 b
        assertEquals(3, d.size())
        assertTrue(d.accept(rec("b", 1)))
    }

    @Test fun roundTripKeepsStateAndHostileKeys() {
        val d = NoticeDedup()
        val nasty = "0|pkg|1|\"],\n\t[\\u0000|x"
        d.accept(rec(nasty, 7))
        d.accept(rec("chat", 10, 5, 8))
        val back = NoticeDedup.decode(d.encode())
        assertEquals(2, back.size())
        assertFalse(back.accept(rec(nasty, 7)))
        assertFalse(back.accept(rec("chat", 11, 8)))
        assertTrue(back.accept(rec("chat", 12, 9)))
    }

    @Test fun garbageDecodesToEmpty() {
        for (s in listOf(
            null, "", "not json", "[[1]]", "{\"a\":1}", "[[\"k\",\"x\",1]]",
            "{\"v\":2,\"seen\":[[\"k\",1,1]]}", // id \u4e0d\u50cf id
            "{\"v\":2,\"seen\":[[1234567890123456,1,1]]}", // id \u4e0d\u662f\u5b57\u7b26\u4e32
            "{\"v\":3,\"seen\":[]}",
        )) assertEquals(s, 0, NoticeDedup.decode(s).size())
    }

    // \u5b58\u4e0b\u6765\u7684\u4e1c\u897f\u91cc\u6ca1\u6709\u539f\u59cb\u7684\u952e,\u8fde\u4e00\u5c0f\u6bb5\u90fd\u6ca1\u6709
    @Test fun encodedFormHasNoRawKey() {
        val keys = listOf("0|com.tencent.mm|1|wxid_abcdefg12345@chatroom|10123", "0|p|7|secret-tag|0")
        val d = NoticeDedup()
        keys.forEach { d.accept(rec(it, 1)) }
        val out = d.encode()
        for (k in keys) for (part in k.split('|').filter { it.length >= 4 }) assertFalse(part, out.contains(part))
        assertEquals(16, NoticeDedup.idOf(keys[0]).length)
        assertTrue(NoticeDedup.idOf(keys[0]).all { it in "0123456789abcdef" })
        assertEquals(NoticeDedup.idOf(keys[0]), NoticeDedup.idOf(keys[0]))
        assertFalse(NoticeDedup.idOf(keys[0]) == NoticeDedup.idOf(keys[1]))
        // SHA-256("abc") \u7684\u524d 16 \u4f4d
        assertEquals("ba7816bf8f01cfea", NoticeDedup.idOf("abc"))
    }

    // \u65e7\u683c\u5f0f(\u76f4\u63a5\u8bb0\u539f\u59cb\u952e,v1)\u8bfb\u5230\u5c31\u5f53\u7a7a\u7684,\u4e0d\u4f1a\u88ab\u5f53\u6210\u65b0\u683c\u5f0f\u518d\u539f\u6837\u5199\u56de\u53bb
    @Test fun oldFormatDecodesToEmpty() {
        val v1 = "[[\"0|com.tencent.mm|1|wxid_abc@chatroom|10\",1700000000000,-9223372036854775808],[\"0123456789abcdef\",1,1]]"
        val back = NoticeDedup.decode(v1)
        assertEquals(0, back.size())
        assertFalse(back.encode().contains("wxid"))
    }

    @Test fun decodeRespectsCapacity() {
        val d = NoticeDedup()
        (1..10).forEach { d.accept(rec("k$it", 1)) }
        val back = NoticeDedup.decode(d.encode(), capacity = 4)
        assertEquals(4, back.size())
        assertFalse(back.accept(rec("k10", 1)))
        assertTrue(back.accept(rec("k1", 1)))
    }

    // ---- \u6d88\u606f\u7684\u65f6\u95f4\u662f App \u586b\u7684,\u4e0d\u80fd\u5168\u4fe1 ----

    private fun chat(at: Long, vararg messages: Pair<String, Long>) = NoticeRecord("chat", "com.chat", at, "t", "x",
        messages = messages.map { (text, time) -> NoticeMessage("a", text, time) }, conversation = true)

    // \u586b\u5230\u5c06\u6765\u7684\u65f6\u95f4:\u4e0d\u80fd\u8bb0\u6210\u6c34\u4f4d,\u4e0d\u7136\u4e4b\u540e\u771f\u7684\u65b0\u6d88\u606f\u6c38\u8fdc\u6bd4\u5b83\u65e7
    @Test fun aFutureMessageTimeDoesNotHideLaterMessages() {
        val d = NoticeDedup()
        assertTrue(d.accept(chat(100, "first" to 9_999_999)))
        assertTrue(d.accept(chat(200, "first" to 9_999_999, "second" to 150)))
        assertFalse(d.accept(chat(300, "first" to 9_999_999, "second" to 150)))
        // \u6c34\u4f4d\u91cc\u6ca1\u6709\u90a3\u4e2a\u5c06\u6765\u7684\u65f6\u95f4
        assertFalse("9999999" in d.encode())
    }

    // \u90fd\u586b 0\u3001\u51e0\u6761\u6324\u5728\u540c\u4e00\u6beb\u79d2:\u65b0\u6d88\u606f\u7167\u6837\u7b97\u65b0;\u539f\u6837\u91cd\u53d1\u7684(\u53d1\u51fa\u65f6\u95f4\u53d8\u4e86)\u4e0d\u7b97
    @Test fun zeroAndSameMillisecondTimesStillShowNewMessages() {
        val zero = NoticeDedup()
        assertTrue(zero.accept(chat(100, "one" to 0)))
        assertFalse(zero.accept(chat(110, "one" to 0)))
        assertTrue(zero.accept(chat(120, "one" to 0, "two" to 0)))
        assertFalse(zero.accept(chat(130, "one" to 0, "two" to 0)))
        val same = NoticeDedup()
        assertTrue(same.accept(chat(100, "one" to 50)))
        assertTrue(same.accept(chat(110, "one" to 50, "two" to 50)))
        assertFalse(same.accept(chat(120, "one" to 50, "two" to 50)))
        // App \u628a\u6700\u65e7\u7684\u4e00\u6761\u6324\u51fa\u4e86\u5217\u8868:\u6ca1\u6709\u65b0\u6d88\u606f,\u4e0d\u7b97\u65b0
        assertFalse(same.accept(chat(130, "two" to 50)))
    }

    // \u54ea\u51e0\u6761\u662f\u8fd9\u56de\u624d\u89c1\u5230\u7684(\u7ed9\u5f52\u7eb3\u7528):\u7b2c\u4e00\u6b21\u662f\u5168\u90e8,\u4e4b\u540e\u53ea\u6709\u65b0\u7684;\u4e0d\u662f\u4f1a\u8bdd\u6837\u5f0f\u7684\u6ca1\u6709
    @Test fun admitSaysWhichMessagesAreNew() {
        val d = NoticeDedup()
        assertEquals(listOf("one", "two"), d.admit(chat(100, "one" to 10, "two" to 20))!!.newMessages.map { it.text })
        assertEquals(listOf("three"), d.admit(chat(200, "one" to 10, "two" to 20, "three" to 0))!!.newMessages.map { it.text })
        assertEquals(null, d.admit(chat(300, "two" to 20, "three" to 0)))
        assertEquals(emptyList<NoticeMessage>(), d.admit(rec("plain", 1))!!.newMessages)
    }

    // \u8fdb\u7a0b\u91cd\u542f\u540e(\u6307\u7eb9\u6ca1\u4e86)\u5934\u4e00\u56de\u53ea\u80fd\u770b\u65f6\u95f4:\u65f6\u95f4\u4fe1\u5f97\u8fc7\u7684\u7167\u5e38;\u539f\u6837\u91cd\u53d1\u7684\u4e0d\u7b97\u65b0
    @Test fun afterARestartTimesDecideTheFirstSighting() {
        val before = NoticeDedup()
        before.accept(chat(100, "one" to 10, "two" to 20))
        val saved = before.encode()
        val repost = NoticeDedup.decode(saved)
        assertFalse(repost.accept(chat(300, "one" to 10, "two" to 20)))
        // \u90a3\u4e00\u56de\u4e4b\u540e\u53c8\u6709\u5f97\u6bd4\u4e86
        assertTrue(repost.accept(chat(310, "one" to 10, "two" to 20, "three" to 0)))
        val newer = NoticeDedup.decode(saved)
        assertEquals(listOf("three"), newer.admit(chat(300, "two" to 20, "three" to 250))!!.newMessages.map { it.text })
        // \u53d1\u6d88\u606f\u7684\u670d\u52a1\u5668\u7684\u949f\u6bd4\u624b\u673a\u5feb\u4e00\u70b9(\u6d88\u606f\u7684\u65f6\u95f4\u6bd4\u901a\u77e5\u7684\u53d1\u51fa\u65f6\u95f4\u665a\u4e00\u79d2):\u7167\u6837\u4fe1,\u7167\u6837\u7b97\u65b0
        val skewed = NoticeDedup.decode(saved)
        assertEquals(listOf("three"), skewed.admit(chat(300, "two" to 20, "three" to 1_300))!!.newMessages.map { it.text })
        assertFalse(skewed.accept(chat(310, "two" to 20, "three" to 1_300)))
        // \u5934\u4e00\u56de\u65f6\u95f4\u53c8\u4fe1\u4e0d\u8fc7\u7684:\u7b97\u89c1\u8fc7(\u6ca1\u6cd5\u77e5\u9053),\u4e0b\u4e00\u56de\u8d77\u7167\u5e38
        val blind = NoticeDedup.decode(saved)
        assertFalse(blind.accept(chat(300, "two" to 20, "three" to 0)))
        assertTrue(blind.accept(chat(310, "two" to 20, "three" to 0, "four" to 0)))
    }

    // \u5b58\u7740\u7684\u6c34\u4f4d\u6bd4\u901a\u77e5\u7684\u53d1\u51fa\u65f6\u95f4\u8fd8\u665a(\u88ab App \u586b\u7684\u5c06\u6765\u65f6\u95f4\u5f04\u574f\u7684):\u4e0d\u53ef\u80fd\u662f\u771f\u7684,\u5f53\u6ca1\u6709
    @Test fun aSavedWatermarkFromTheFutureIsIgnored() {
        val id = NoticeDedup.idOf("chat")
        val poisoned = NoticeDedup.decode("""{"v":2,"seen":[["$id",100,9999999]]}""")
        assertTrue(poisoned.accept(chat(200, "one" to 150)))
        assertFalse(poisoned.accept(chat(210, "one" to 150)))
        assertTrue(poisoned.accept(chat(220, "one" to 150, "two" to 215)))
        assertFalse("9999999" in poisoned.encode())
    }

    // \u4e2d\u95f4\u6765\u4e86\u4e00\u56de\u4e0d\u5e26\u6d88\u606f\u7684(\u90fd\u662f\u7a7a\u7684):\u4e0a\u56de\u6d88\u606f\u7684\u6307\u7eb9\u8fd8\u7559\u7740,\u4e0b\u56de\u5e26\u4e86\u7167\u6837\u6bd4\u5185\u5bb9
    @Test fun aSightingWithoutMessagesKeepsWhatWasSeen() {
        val d = NoticeDedup()
        assertTrue(d.accept(chat(100, "one" to 0)))
        assertTrue(d.accept(NoticeRecord("chat", "com.chat", 110, "t", "x", conversation = true)))
        assertFalse(d.accept(chat(120, "one" to 0)))
        assertTrue(d.accept(chat(130, "one" to 0, "two" to 0)))
    }

    // \u5b58\u4e0b\u6765\u7684\u8fd8\u662f\u539f\u6765\u7684\u6837\u5b50:\u952e\u7684 id\u3001\u53d1\u51fa\u65f6\u95f4\u3001\u6700\u65b0\u6d88\u606f\u65f6\u95f4;\u6ca1\u6709\u5185\u5bb9\u7684\u6307\u7eb9
    @Test fun encodedFormIsUnchanged() {
        val d = NoticeDedup()
        d.accept(chat(100, "one" to 10, "two" to 20))
        assertEquals("""{"v":2,"seen":[["${NoticeDedup.idOf("chat")}",100,20]]}""", d.encode())
    }
}
