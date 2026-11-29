package com.orbit.assistant.core.proactive

import java.time.ZoneOffset
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ContactPoolTest {
    private val day = LearnTuning.DAY_MS
    private val start = 20_000 * day
    private val utc = ZoneOffset.UTC
    private val s = ContactIdStrategy.Key

    private fun ev(i: Int, key: String, title: String, atMs: Long, pkg: String = "com.chat") =
        LearnEvent(i.toLong(), key, pkg, atMs, title, "text $i")

    private fun cid(key: String, pkg: String = "com.chat") = ContactIdentity.of(pkg, key, "x", s)!!.id

    /** \u67d0\u4e00\u5929\u91cc\u8fd9\u4e2a\u4f1a\u8bdd\u53d1\u4e86 [n] \u6761,\u6a21\u578b\u628a\u5b83\u4eec\u5f52\u6210\u4e00\u6761\u8054\u7cfb\u4eba\u3002 */
    private fun ContactPool.day(
        d: Int,
        relation: ContactRelation,
        key: String = "alice",
        title: String = "Alice",
        n: Int = 1,
        type: ContactType = ContactType.Person,
        topics: Map<Int, Set<String>> = emptyMap(),
        allowSensitive: Boolean = false,
        pkg: String = "com.chat",
    ): ContactPool.Applied {
        val at = start + d * day + 3_600_000L
        val events = (0 until n).map { ev(it, key, title, at + it, pkg) }
        return apply(events, listOf(ContactSignal(events.indices.toList(), type, relation)), topics, at + n, utc, allowSensitive, s)
    }

    // ---- \u8eab\u4efd\u53ea\u770b\u4f1a\u8bdd\u540d(\u73b0\u5728\u7684\u9ed8\u8ba4):\u901a\u77e5\u952e\u53d8\u4e86\u8fd8\u662f\u540c\u4e00\u4e2a\u8054\u7cfb\u4eba ----

    private val old = ContactIdStrategy.KeyAndTitle
    private fun oldId(key: String, title: String, pkg: String = "com.chat") = ContactIdentity.of(pkg, key, title, old)!!.id
    private fun nowId(title: String, pkg: String = "com.chat") = ContactIdentity.of(pkg, "", title)!!.id

    /** \u9ed8\u8ba4\u7684\u7b97\u6cd5\u4e0b,\u67d0\u4e00\u5929\u8fd9\u4e2a\u4f1a\u8bdd\u6765\u4e86\u4e00\u6761(\u901a\u77e5\u952e\u662f [key])\u3002 */
    private fun ContactPool.seen(d: Int, key: String, title: String, relation: ContactRelation = ContactRelation.Unknown, pkg: String = "com.chat", group: Boolean? = true) {
        val at = start + d * day + 3_600_000L
        val e = LearnEvent(1, key, pkg, at, title, "text", group = group)
        apply(listOf(e), listOf(ContactSignal(listOf(0), ContactType.Group, relation)), emptyMap(), at + 1, utc)
    }

    // \u6709\u7684\u804a\u5929 App \u7684\u901a\u77e5 id \u987a\u7740\u5f80\u4e0a\u52a0:\u540c\u4e00\u4e2a\u7fa4\u4e09\u5929\u91cc\u6362\u4e86\u4e09\u4e2a\u952e,\u8fd8\u662f\u4e00\u4e2a\u8054\u7cfb\u4eba,\u65e5\u5b50\u6512\u5f97\u8d77\u6765
    @Test fun theSameConversationUnderChangingNotificationKeysIsOneContact() {
        val p = ContactPool()
        p.seen(0, "0|com.chat|512|null|1", "\u4e09\u5e742\u73ed\u5bb6\u957f\u7fa4(3\u6761\u65b0\u6d88\u606f)")
        p.seen(1, "0|com.chat|517|null|1", "\u4e09\u5e742\u73ed\u5bb6\u957f\u7fa4(99+\u6761\u65b0\u6d88\u606f)")
        p.seen(2, "0|com.chat|521|null|1", "\u4e09\u5e742\u73ed\u5bb6\u957f\u7fa4")
        val c = p.all().single()
        assertEquals(nowId("\u4e09\u5e742\u73ed\u5bb6\u957f\u7fa4"), c.id)
        assertEquals(listOf(20_000L, 20_001L, 20_002L), c.days)
        assertTrue(c.established)
        assertEquals("\u4e09\u5e742\u73ed\u5bb6\u957f\u7fa4", c.name)
        // \u53e6\u4e00\u4e2a\u7fa4\u3001\u53e6\u4e00\u4e2a App \u91cc\u540c\u540d\u7684\u7fa4:\u5404\u662f\u5404\u7684
        p.seen(2, "0|com.chat|521|null|1", "\u4e09\u5e743\u73ed\u5bb6\u957f\u7fa4")
        p.seen(2, "0|com.other|521|null|1", "\u4e09\u5e742\u73ed\u5bb6\u957f\u7fa4", pkg = "com.other")
        assertEquals(3, p.all().size)
    }

    // \u4ee5\u524d\u6309\u300c\u952e + \u6807\u9898\u300d\u5b58\u4e0b\u6765\u7684:\u540c\u4e00\u4e2a\u7fa4\u6bcf\u6362\u4e00\u6b21\u952e\u5c31\u591a\u5b58\u4e86\u4e00\u6761\u3002\u6362\u6210\u73b0\u5728\u7684\u8eab\u4efd\u65f6\u5e76\u56de\u4e00\u6761
    @Test fun storedDuplicatesOfOneConversationAreMergedIntoOne() {
        fun stored(key: String, d: Long, last: Long, name: String = "\u4e09\u5e742\u73ed\u5bb6\u957f\u7fa4", topics: List<String> = emptyList(),
                   relation: ContactRelation? = null, votes: Map<ContactRelation, List<Long>> = emptyMap()) =
            ObservedContact(oldId(key, name), "com.chat", name, firstSeenMs = last - 10, lastSeenMs = last, days = listOf(d),
                typeVotes = mapOf(ContactType.Group to listOf(d)), relationVotes = votes, topics = topics, userRelation = relation)
        val p = ContactPool(ContactPoolData(contacts = listOf(
            stored("k512", 20_000, start + 100, topics = listOf("t1", "t2"), votes = mapOf(ContactRelation.Classmate to listOf(20_000L))),
            stored("k517", 20_001, start + day + 100, topics = listOf("t2", "t3"), relation = ContactRelation.Family),
            stored("k521", 20_002, start + 2 * day + 100, votes = mapOf(ContactRelation.Classmate to listOf(20_002L), ContactRelation.Unknown to listOf(20_002L))),
            stored("k600", 20_002, start + 2 * day, name = "\u53e6\u4e00\u4e2a\u7fa4"),
            ObservedContact(oldId("k1", "\u5f20\u4e09", "com.mail"), "com.mail", "\u5f20\u4e09", 1, 2, days = listOf(20_000L)),
        )))
        assertTrue(p.adoptIdentities())
        assertEquals(3, p.all().size)
        val c = p[nowId("\u4e09\u5e742\u73ed\u5bb6\u957f\u7fa4")]!!
        assertEquals(listOf(20_000L, 20_001L, 20_002L), c.days)
        assertEquals(mapOf(ContactType.Group to listOf(20_000L, 20_001L, 20_002L)), c.typeVotes)
        assertEquals(listOf(20_000L, 20_002L), c.relationVotes[ContactRelation.Classmate])
        assertEquals(listOf(20_002L), c.relationVotes[ContactRelation.Unknown])
        assertEquals(start + 90, c.firstSeenMs)
        assertEquals(start + 2 * day + 100, c.lastSeenMs)
        // \u7528\u6237\u5b9a\u8fc7\u7684\u5173\u7cfb\u4e0d\u4e22(\u6700\u8fd1\u7684\u90a3\u4e00\u6761\u6ca1\u5b9a\u8fc7,\u7528\u5b9a\u8fc7\u7684\u90a3\u4e00\u6761\u7684)
        assertEquals(ContactRelation.Family, c.userRelation)
        assertEquals(listOf("t1", "t2", "t3"), c.topics)
        assertTrue(c.established)
        assertEquals("com.mail", p[nowId("\u5f20\u4e09", "com.mail")]!!.packageName)
        // \u518d\u6765\u65b0\u901a\u77e5,\u843d\u5728\u5e76\u597d\u7684\u8fd9\u4e00\u6761\u4e0a
        p.seen(3, "0|com.chat|530|null|1", "\u4e09\u5e742\u73ed\u5bb6\u957f\u7fa4(2\u6761\u65b0\u6d88\u606f)")
        assertEquals(4, p[nowId("\u4e09\u5e742\u73ed\u5bb6\u957f\u7fa4")]!!.days.size)
        assertEquals(3, p.all().size)
        // \u5df2\u7ecf\u90fd\u662f\u73b0\u5728\u7684\u8eab\u4efd:\u4e0d\u518d\u52a8
        assertFalse(p.adoptIdentities())
        // \u4e24\u6761\u90fd\u5b9a\u8fc7\u5173\u7cfb\u7684:\u7528\u6700\u8fd1\u51fa\u73b0\u8fc7\u7684\u90a3\u4e00\u6761\u7684
        val q = ContactPool(ContactPoolData(contacts = listOf(
            stored("a", 20_000, start, relation = ContactRelation.Friend), stored("b", 20_001, start + day, relation = ContactRelation.Colleague))))
        assertTrue(q.adoptIdentities())
        assertEquals(ContactRelation.Colleague, q.all().single().userRelation)
    }

    // \u300c\u4e0d\u518d\u8bb0\u5f55\u300d\u7684\u540d\u5355\u91cc\u662f\u6309\u4ee5\u524d\u7684\u7b97\u6cd5\u8bb0\u7684 id:\u6362\u4e86\u7b97\u6cd5\u4e5f\u4e0d\u80fd\u8ba9\u5220\u6389\u7684\u8054\u7cfb\u4eba\u56de\u6765
    @Test fun theBlockListSurvivesTheChangeOfIdentity() {
        val key = "0|com.chat|7|null|1"
        // \u4ee5\u524d\u5220\u8fc7\u7684(\u8054\u7cfb\u4eba\u5df2\u7ecf\u4e0d\u5728\u4e86,\u53ea\u5269\u540d\u5355\u91cc\u7684\u65e7 id):\u540c\u4e00\u4e2a\u952e\u3001\u540c\u4e00\u4e2a\u540d\u5b57\u518d\u6765,\u8ba4\u5f97\u51fa\u6765,\u540d\u5355\u91cc\u6362\u6210\u73b0\u5728\u7684 id
        val p = ContactPool(ContactPoolData(blocked = listOf(oldId(key, "\u5f20\u4e09"))))
        val first = p.apply(listOf(LearnEvent(1, key, "com.chat", start, "\u5f20\u4e09", "text", group = false)),
            listOf(ContactSignal(listOf(0), ContactType.Person, ContactRelation.Unknown)), emptyMap(), start + 1, utc)
        assertTrue(p.all().isEmpty())
        // \u540d\u5355\u53d8\u4e86:\u7b97\u6539\u52a8(\u8c03\u7528\u65b9\u636e\u6b64\u5b58\u76d8)\u3002\u5b58\u4e0b\u6765\u7684\u540d\u5355\u91cc\u662f\u73b0\u5728\u7684 id,\u65e7\u7684\u90a3\u4e2a\u6362\u6389\u4e86(\u4e00\u6b21\u5220\u9664\u53ea\u5360\u4e00\u4e2a\u4f4d\u7f6e)
        assertTrue(first.changed)
        assertEquals(listOf(nowId("\u5f20\u4e09")), p.data().blocked)
        // \u518d\u6765\u4e00\u6b21\u6ca1\u6709\u65b0\u7684\u53ef\u8bb0:\u4e0d\u7b97\u6539\u52a8
        assertFalse(p.apply(listOf(LearnEvent(2, key, "com.chat", start + 5, "\u5f20\u4e09", "text", group = false)),
            listOf(ContactSignal(listOf(0), ContactType.Person, ContactRelation.Unknown)), emptyMap(), start + 6, utc).changed)
        // \u4e4b\u540e\u6362\u4e86\u952e\u4e5f\u4e0d\u56de\u6765
        p.seen(1, "0|com.chat|8|null|1", "\u5f20\u4e09(2\u6761\u65b0\u6d88\u606f)", group = false)
        assertTrue(p.all().isEmpty())
        // \u8865\u505a\u4e00\u6b21\u4ee5\u524d\u6ca1\u5b58\u4e0a\u7684\u5220\u9664(\u5220\u7684\u662f\u65e7 id \u7684\u90a3\u6761):\u540c\u540d\u7684\u53e6\u5916\u51e0\u6761\u4e0d\u80fd\u501f\u7740\u5408\u5e76\u56de\u6765
        val q = ContactPool(ContactPoolData(contacts = listOf(
            ObservedContact(oldId("k1", "\u5bb6\u957f\u7fa4"), "com.chat", "\u5bb6\u957f\u7fa4", 1, 2, days = listOf(20_000L)),
            ObservedContact(oldId("k2", "\u5bb6\u957f\u7fa4"), "com.chat", "\u5bb6\u957f\u7fa4", 3, 4, days = listOf(20_001L)),
            ObservedContact(oldId("k3", "\u522b\u7684\u7fa4"), "com.chat", "\u522b\u7684\u7fa4", 3, 4, days = listOf(20_001L)),
        )))
        assertTrue(q.delete(oldId("k1", "\u5bb6\u957f\u7fa4")))
        assertTrue(q.adoptIdentities())
        assertEquals(listOf("\u522b\u7684\u7fa4"), q.all().map { it.name })
        q.seen(2, "0|com.chat|9|null|1", "\u5bb6\u957f\u7fa4")
        assertEquals(listOf("\u522b\u7684\u7fa4"), q.all().map { it.name })
        // \u91cd\u65b0\u5141\u8bb8\u4e4b\u540e\u624d\u4f1a\u518d\u8bb0
        assertTrue(q.allowAgain())
        q.seen(3, "0|com.chat|9|null|1", "\u5bb6\u957f\u7fa4")
        assertEquals(2, q.all().size)
    }

    // \u4ee5\u524d\u540c\u4e00\u4e2a\u7fa4\u5b58\u6210\u4e86\u597d\u51e0\u6761,\u7528\u6237\u5220\u6389\u4e86\u51e0\u6761\u91cd\u590d\u7684\u3001\u7559\u7740\u4e00\u6761\u3002\u7559\u7740\u7684\u90a3\u6761\u6362\u6210\u4e86\u73b0\u5728\u7684\u8eab\u4efd;\u4e4b\u540e\u5220\u6389\u7684\u67d0\u4e2a\u901a\u77e5\u952e\u53c8\u6765\u4e86:
    // \u4e0d\u80fd\u56e0\u6b64\u628a\u7559\u7740\u7684\u8fd9\u6761\u8bb0\u8fdb\u300c\u4e0d\u518d\u8bb0\u5f55\u300d——\u90a3\u6837\u5b83\u8fd8\u5728\u9875\u9762\u4e0a,\u5374\u518d\u4e5f\u4e0d\u52a8\u4e86
    @Test fun aKeptContactIsNotBlockedByADeletedDuplicateOfIt() {
        val p = ContactPool(ContactPoolData(
            contacts = listOf(ObservedContact(oldId("k1", "\u5bb6\u957f\u7fa4"), "com.chat", "\u5bb6\u957f\u7fa4", 1, 2, days = listOf(19_999L))),
            blocked = listOf(oldId("k2", "\u5bb6\u957f\u7fa4"), oldId("k3", "\u5bb6\u957f\u7fa4")),
        ))
        assertTrue(p.adoptIdentities())
        p.seen(0, "k2", "\u5bb6\u957f\u7fa4")
        val c = p.all().single()
        assertEquals(nowId("\u5bb6\u957f\u7fa4"), c.id)
        assertEquals(listOf(19_999L, 20_000L), c.days)
        assertEquals(2, p.blockedCount)
        // \u7528\u6237\u8fd9\u65f6\u5220\u6389\u5b83:\u6309\u4f1a\u8bdd\u540d\u8bb0,\u4e4b\u540e\u6362\u4ec0\u4e48\u952e\u90fd\u4e0d\u518d\u8bb0
        assertTrue(p.delete(c.id))
        p.seen(1, "k9", "\u5bb6\u957f\u7fa4(3\u6761\u65b0\u6d88\u606f)")
        assertTrue(p.all().isEmpty())
    }

    // \u8865\u505a\u8bb0\u7740\u7684\u5220\u9664:\u8054\u7cfb\u4eba\u4e0d\u5728\u4e86(\u8bfb\u51fa\u6765\u7684\u662f\u6362\u8eab\u4efd\u4e4b\u524d\u7684\u6587\u4ef6)\u4e5f\u8981\u8bb0\u8fdb\u300c\u4e0d\u518d\u8bb0\u5f55\u300d,\u63a5\u7740\u6362\u8eab\u4efd\u65f6\u540c\u540d\u7684\u624d\u4e0d\u4f1a\u56de\u6765
    @Test fun aRememberedDeleteBlocksTheIdEvenWhenTheContactIsNotThere() {
        val p = ContactPool(ContactPoolData(contacts = listOf(
            ObservedContact(oldId("k1", "\u5bb6\u957f\u7fa4"), "com.chat", "\u5bb6\u957f\u7fa4", 1, 2, days = listOf(20_000L)),
            ObservedContact(oldId("k2", "\u5bb6\u957f\u7fa4"), "com.chat", "\u5bb6\u957f\u7fa4", 3, 4, days = listOf(20_001L)),
            ObservedContact(oldId("k3", "\u522b\u7684\u7fa4"), "com.chat", "\u522b\u7684\u7fa4", 3, 4, days = listOf(20_001L)),
        )))
        assertTrue(p.forget(nowId("\u5bb6\u957f\u7fa4")))
        // \u5df2\u7ecf\u8bb0\u7740\u7684\u4e0d\u7b97\u6539\u52a8
        assertFalse(p.forget(nowId("\u5bb6\u957f\u7fa4")))
        assertEquals(3, p.all().size)
        assertTrue(p.adoptIdentities())
        assertEquals(listOf("\u522b\u7684\u7fa4"), p.all().map { it.name })
        // \u8fd8\u5728\u7684\u7167\u5e38\u5220
        assertTrue(p.forget(nowId("\u522b\u7684\u7fa4")))
        assertTrue(p.all().isEmpty())
    }

    // \u300c\u4e0d\u518d\u8bb0\u5f55\u300d\u7684\u540d\u5355\u6ee1\u7740(\u90fd\u662f\u4ee5\u524d\u7684 id)\u3002\u6362\u6210\u73b0\u5728\u7684 id \u662f\u66ff\u6362,\u4e0d\u662f\u518d\u6dfb\u4e00\u4e2a:\u4e0d\u7136\u6362\u4e00\u4e2a\u5c31\u6324\u6389\u4e00\u4e2a\u522b\u7684\u3001\u8fd8\u6ca1\u6362\u8fc7\u6765\u7684\u5220\u9664,
    // \u7528\u6237\u4e00\u6b21\u90fd\u6ca1\u591a\u5220,\u5220\u6389\u7684\u8054\u7cfb\u4eba\u5374\u56de\u6765\u4e86\u3002\u9875\u9762\u4e0a\u7684\u4e2a\u6570\u4e5f\u8fd8\u662f\u90a3\u4e48\u591a\u4e2a\u4f1a\u8bdd
    @Test fun carryingABlockedIdentityOverDoesNotPushOutAnotherDeletedContact() {
        val cap = LearnTuning.CONTACT_BLOCKED_CAP
        val p = ContactPool(ContactPoolData(blocked = (0 until cap).map { oldId("key-$it", "\u8054\u7cfb\u4eba$it") }))
        p.seen(0, "key-${cap - 1}", "\u8054\u7cfb\u4eba${cap - 1}", group = false)
        assertTrue(p.all().isEmpty())
        assertEquals(cap, p.blockedCount)
        p.seen(0, "key-0", "\u8054\u7cfb\u4eba0", group = false)
        assertTrue(p.all().isEmpty())
        assertEquals(cap, p.blockedCount)
        assertTrue(nowId("\u8054\u7cfb\u4eba0") in p.data().blocked)
        assertFalse(oldId("key-0", "\u8054\u7cfb\u4eba0") in p.data().blocked)
    }

    // \u4ee5\u524d\u7684\u51e0\u6761\u5e76\u6210\u4e00\u6761\u65f6,\u8fde\u7740\u7684\u8bdd\u9898\u8d85\u51fa\u4e0a\u9650\u7559\u6700\u8fd1\u7684:\u8f83\u65b0\u90a3\u4e00\u6761\u4e5f\u8fde\u7740\u7684\u8bdd\u9898\u4e0d\u80fd\u56e0\u4e3a\u5728\u8f83\u65e7\u90a3\u4e00\u6761\u91cc\u6392\u5f97\u9760\u524d\u5c31\u88ab\u6324\u6389
    @Test fun mergingStoredDuplicatesKeepsTheTopicsTheNewerOneStillLinks() {
        val cap = LearnTuning.CONTACT_TOPICS
        val older = ObservedContact(oldId("k1", "\u5de5\u4f5c\u7fa4"), "com.chat", "\u5de5\u4f5c\u7fa4", 1, 100, days = listOf(1), topics = (1..cap).map { "topic$it" })
        val newer = ObservedContact(oldId("k2", "\u5de5\u4f5c\u7fa4"), "com.chat", "\u5de5\u4f5c\u7fa4", 101, 200, days = listOf(2), topics = listOf("topic1", "topic${cap + 1}"))
        val p = ContactPool(ContactPoolData(contacts = listOf(older, newer)))
        assertTrue(p.adoptIdentities())
        assertEquals((3..cap).map { "topic$it" } + listOf("topic1", "topic${cap + 1}"), p.all().single().topics)
    }

    // \u540d\u5b57\u662f\u7a7a\u7684\u3001\u7b97\u4e0d\u51fa\u73b0\u5728\u7684\u8eab\u4efd\u7684\u65e7\u6761\u76ee:\u539f\u6837\u7559\u7740(\u7b49\u5b83\u6de1\u5fd8),\u4e0d\u4e22\u4e5f\u4e0d\u4e71\u5e76
    @Test fun storedEntriesWithoutAUsableNameAreLeftAsTheyAre() {
        val odd = ObservedContact("b0123456789abcdef", "com.chat", " ", 1, 2, days = listOf(20_000L))
        val p = ContactPool(ContactPoolData(contacts = listOf(odd, ObservedContact(oldId("k", "\u5f20\u4e09"), "com.chat", "\u5f20\u4e09", 1, 2))))
        assertTrue(p.adoptIdentities())
        assertEquals(setOf("b0123456789abcdef", nowId("\u5f20\u4e09")), p.all().map { it.id }.toSet())
    }

    @Test fun oneVotePerDayAndManyMessagesAreOneVote() {
        val p = ContactPool()
        p.day(0, ContactRelation.Friend, n = 10)
        p.day(0, ContactRelation.Friend, n = 3)
        val c = p[cid("alice")]!!
        assertEquals(listOf(20_000L), c.days)
        assertEquals(mapOf(ContactRelation.Friend to listOf(20_000L)), c.relationVotes)
        assertEquals(mapOf(ContactType.Person to listOf(20_000L)), c.typeVotes)
        assertEquals("Alice", c.name)
        // \u53ea\u6709\u4e00\u5929\u7684\u7968:\u8fd8\u4e0d\u663e\u793a
        assertEquals(ContactRelation.Unknown, c.relation)
    }

    @Test fun shownRelationNeedsTwoDaysAndAMajority() {
        val p = ContactPool()
        p.day(0, ContactRelation.Family)
        p.day(1, ContactRelation.Family)
        assertEquals(ContactRelation.Family, p[cid("alice")]!!.relation)
        // \u300c\u4e0d\u786e\u5b9a\u300d\u4e5f\u7b97\u5728\u603b\u6570\u91cc:2 \u6bd4 2 \u4e0d\u8fc7\u534a
        p.day(2, ContactRelation.Unknown)
        p.day(3, ContactRelation.Colleague)
        assertEquals(ContactRelation.Unknown, p[cid("alice")]!!.relation)
        p.day(4, ContactRelation.Family)
        assertEquals(ContactRelation.Family, p[cid("alice")]!!.relation)
    }

    @Test fun establishedAtThreeDays() {
        val p = ContactPool()
        p.day(0, ContactRelation.Friend)
        p.day(1, ContactRelation.Friend)
        assertFalse(p[cid("alice")]!!.established)
        p.day(5, ContactRelation.Friend)
        assertTrue(p[cid("alice")]!!.established)
        assertEquals(3, p[cid("alice")]!!.days.size)
    }

    @Test fun userRelationWinsAndSurvivesVotesAndPersistence() {
        val p = ContactPool()
        p.day(0, ContactRelation.Friend)
        assertTrue(p.setRelation(cid("alice"), ContactRelation.Classmate))
        repeat(5) { p.day(it + 1, ContactRelation.Colleague) }
        assertEquals(ContactRelation.Classmate, p[cid("alice")]!!.relation)
        assertTrue(p[cid("alice")]!!.userSet)
        val json = Json.encodeToString(ContactPoolData.serializer(), p.data())
        val back = ContactPool(Json.decodeFromString(ContactPoolData.serializer(), json))
        assertEquals(p.data(), back.data())
        assertEquals(ContactRelation.Classmate, back[cid("alice")]!!.relation)
        // \u4ea4\u56de\u53bb\u6309\u7968\u6570\u731c
        assertTrue(back.setRelation(cid("alice"), null))
        assertEquals(ContactRelation.Colleague, back[cid("alice")]!!.relation)
    }

    @Test fun typeIsTheTopVote() {
        val p = ContactPool()
        p.day(0, ContactRelation.Family, type = ContactType.Group)
        p.day(1, ContactRelation.Family, type = ContactType.Group)
        p.day(2, ContactRelation.Family, type = ContactType.Person)
        assertEquals(ContactType.Group, p[cid("alice")]!!.type)
    }

    @Test fun sameKeyNewTitleKeepsOneContactAndUpdatesTheName() {
        val p = ContactPool()
        p.day(0, ContactRelation.Friend, title = "Alice")
        p.day(1, ContactRelation.Friend, title = "Alice (work)")
        p.day(2, ContactRelation.Friend, title = " ")
        assertEquals(1, p.all().size)
        assertEquals("Alice (work)", p.all().single().name)
        // \u4e0d\u540c\u7684\u952e\u3001\u540c\u6837\u7684\u6807\u9898:\u662f\u53e6\u4e00\u4e2a
        p.day(2, ContactRelation.Friend, key = "stranger", title = "Alice (work)")
        assertEquals(2, p.all().size)
    }

    @Test fun firstSightingWithoutAUsableNameIsNotRecorded() {
        val p = ContactPool()
        val r = p.day(0, ContactRelation.Friend, title = "")
        assertTrue(p.all().isEmpty())
        assertEquals(mapOf(ContactDrop.NoIdentity to 1), r.dropped)
        assertEquals(0, r.accepted)
    }

    // \u53ea\u663e\u793a\u6210\u53f7\u7801\u7684\u53d1\u4ef6\u4eba\u4e0d\u4f1a\u6210\u4e3a\u8054\u7cfb\u4eba
    @Test fun aSenderShownOnlyAsAPhoneNumberIsNotRecorded() {
        val p = ContactPool()
        val r = p.day(0, ContactRelation.Friend, title = "13812345678")
        assertTrue(p.all().isEmpty())
        assertEquals(mapOf(ContactDrop.NoIdentity to 1), r.dropped)
        // \u5df2\u7ecf\u8bb0\u4e0b\u7684\u8054\u7cfb\u4eba,\u67d0\u4e00\u6279\u91cc\u6807\u9898\u6210\u4e86\u53f7\u7801:\u540d\u5b57\u6cbf\u7528\u65e7\u7684
        p.day(0, ContactRelation.Friend, title = "Alice")
        p.day(1, ContactRelation.Friend, title = "13812345678")
        assertEquals("Alice", p.all().single().name)
    }

    @Test fun oneEntryOverSeveralIdentitiesVotesForEach() {
        val p = ContactPool()
        val at = start + 3_600_000L
        val events = listOf(ev(0, "a", "A", at), ev(1, "b", "B", at), ev(2, "a", "A", at))
        val r = p.apply(events, listOf(ContactSignal(listOf(0, 1, 2), ContactType.Person, ContactRelation.Friend)), emptyMap(), at, utc, false, s)
        assertEquals(1, r.accepted)
        assertEquals(setOf("A", "B"), p.all().map { it.name }.toSet())
        p.all().forEach { assertEquals(listOf(20_000L), it.relationVotes.getValue(ContactRelation.Friend)) }
    }

    @Test fun partnerNeedsTheSensitiveSwitch() {
        val p = ContactPool()
        p.day(0, ContactRelation.Partner)
        assertEquals(setOf(ContactRelation.Unknown), p.all().single().relationVotes.keys)
        assertFalse(p.all().single().sensitive)
        p.day(1, ContactRelation.Partner, allowSensitive = true)
        assertTrue(p.all().single().sensitive)
        assertTrue(p.deleteSensitive())
        assertFalse(p.all().single().sensitive)
        assertEquals(setOf(ContactRelation.Unknown), p.all().single().relationVotes.keys)
    }

    @Test fun deletionBlocksRecreationButClearsDoNot() {
        val p = ContactPool()
        p.day(0, ContactRelation.Friend)
        assertTrue(p.delete(cid("alice")))
        val r = p.day(1, ContactRelation.Friend)
        assertTrue(p.all().isEmpty())
        assertEquals(mapOf(ContactDrop.Blocked to 1), r.dropped)
        assertEquals(1, p.blockedCount)
        // \u300c\u4e0d\u518d\u8bb0\u5f55\u300d\u91cc\u53ea\u6709 id
        assertFalse(p.data().blocked.single().contains("alice"))
        assertTrue(p.allowAgain())
        p.day(2, ContactRelation.Friend)
        assertEquals(1, p.all().size)

        // \u6e05\u6389\u67d0\u4e2a App \u7684\u3001\u6e05\u7a7a\u5168\u90e8:\u662f\u91cd\u6765,\u4e0d\u6321
        p.day(2, ContactRelation.Friend, key = "bob", title = "Bob", pkg = "com.other")
        assertTrue(p.clearApp("com.chat"))
        assertEquals(listOf("Bob"), p.all().map { it.name })
        p.day(3, ContactRelation.Friend)
        assertEquals(2, p.all().size)
        assertTrue(p.clear())
        p.day(4, ContactRelation.Friend)
        assertEquals(1, p.all().size)
        assertEquals(0, p.blockedCount)
    }

    // \u8bdd\u9898\u88ab\u7528\u6237\u5e76\u8fdb\u4e86\u53e6\u4e00\u4e2a:\u8fde\u7740\u5b83\u7684\u6539\u8fde\u90a3\u4e00\u4e2a,\u4f4d\u7f6e\u4e0d\u53d8;\u4e24\u4e2a\u90fd\u8fde\u7740\u7684\u53ea\u7559\u4e00\u4e2a
    @Test fun aMergedTopicsLinksMoveToTheTopicItWentInto() {
        val p = ContactPool()
        p.day(0, ContactRelation.Friend, topics = mapOf(0 to setOf("k1")))
        p.day(1, ContactRelation.Friend, topics = mapOf(0 to setOf("k2")))
        p.day(2, ContactRelation.Friend, topics = mapOf(0 to setOf("k3")))
        p.day(2, ContactRelation.Friend, key = "bob", title = "Bob", topics = mapOf(0 to setOf("k3")))
        fun topics(name: String) = p.all().single { it.name == name }.topics
        assertEquals(listOf("k1", "k2", "k3"), topics("Alice"))
        assertTrue(p.remapTopic("k1", "k9"))
        assertEquals(listOf("k9", "k2", "k3"), topics("Alice"))
        assertEquals(listOf("k3"), topics("Bob"))
        assertTrue(p.remapTopic("k2", "k3"))
        assertEquals(listOf("k9", "k3"), topics("Alice"))
        // \u6ca1\u6709\u8c01\u8fde\u7740\u5b83:\u6ca1\u6709\u6539\u52a8
        assertFalse(p.remapTopic("k1", "k3"))
    }

    // \u6ca1\u6709\u4f1a\u8bdd\u540d\u7684\u7fa4\u804a:\u901a\u77e5\u6807\u9898\u662f\u53d1\u8a00\u4eba,\u4e0d\u662f\u4f1a\u8bdd\u3002\u4e0d\u8bb0\u8054\u7cfb\u4eba——\u8bb0\u4e86\u7684\u8bdd\u7fa4\u91cc\u6bcf\u4e2a\u4eba\u5404\u6210\u4e00\u6761,\u8fd8\u4f1a\u548c\u540c\u540d\u7684\u79c1\u804a\u6df7\u6210\u4e00\u4e2a
    @Test fun aGroupWhoseTitleIsOnlyTheSpeakerIsNotRecorded() {
        val p = ContactPool()
        val at = start + 3_600_000L
        val events = listOf(
            LearnEvent(1, "g", "com.chat", at, "\u5f20\u4e09", "\u660e\u5929\u89c1", group = true, titleIsSpeaker = true),
            LearnEvent(2, "p", "com.chat", at, "\u5f20\u4e09", "\u5728\u5417", group = false),
        )
        val r = p.apply(events, listOf(ContactSignal(listOf(0), ContactType.Group, ContactRelation.Friend),
            ContactSignal(listOf(1), ContactType.Person, ContactRelation.Friend)), mapOf(0 to setOf("k1"), 1 to setOf("k2")), at + 1, utc)
        assertEquals(1, r.accepted)
        assertEquals(1, r.dropped[ContactDrop.NoIdentity])
        val c = p.all().single()
        assertEquals(ContactType.Person, c.type)
        // \u7fa4\u91cc\u90a3\u6761\u7684\u8bdd\u9898\u4e5f\u4e0d\u8fde\u5230\u79c1\u804a\u7684\u8fd9\u4e2a\u4eba\u4e0a
        assertEquals(listOf("k2"), c.topics)
    }

    @Test fun topicLinksAreMechanicalBoundedAndPruned() {
        val p = ContactPool()
        p.day(0, ContactRelation.Friend, topics = mapOf(0 to setOf("k1", "k2")))
        assertEquals(listOf("k1", "k2"), p.all().single().topics.sorted())
        // \u6ca1\u6709\u8054\u7cfb\u4eba\u5f52\u7c7b,\u4f46\u901a\u77e5\u5c5e\u4e8e\u5df2\u6709\u7684\u8054\u7cfb\u4eba:\u8bdd\u9898\u7167\u6837\u8fde\u4e0a
        val at = start + day
        p.apply(listOf(ev(0, "alice", "Alice", at), ev(1, "shop", "Promo", at)), emptyList(), mapOf(0 to setOf("k3"), 1 to setOf("k4")), at, utc, false, s)
        assertEquals(listOf("k1", "k2", "k3"), p.all().single().topics.sorted())
        assertEquals(1, p.all().size)
        (10 until 30).forEach { p.day(1, ContactRelation.Friend, topics = mapOf(0 to setOf("k$it"))) }
        assertEquals(LearnTuning.CONTACT_TOPICS, p.all().single().topics.size)
        assertEquals("k29", p.all().single().topics.last())
        assertTrue(p.forgetTopics(setOf("k29")))
        assertFalse("k29" in p.all().single().topics)
        assertTrue(p.maintain(at, liveTopics = setOf("k28")))
        assertEquals(listOf("k28"), p.all().single().topics)
    }

    @Test fun forgettingSparesUserSetAndCapApplies() {
        val p = ContactPool()
        p.day(0, ContactRelation.Friend)
        p.day(0, ContactRelation.Friend, key = "bob", title = "Bob")
        p.setRelation(cid("bob"), ContactRelation.Family)
        // \u5f88\u4e45\u6ca1\u51fa\u73b0:\u731c\u7684\u5fd8\u6389,\u7528\u6237\u8bbe\u8fc7\u7684\u7559\u7740
        p.maintain(start + 400 * day, emptySet())
        assertEquals(listOf("Bob"), p.all().map { it.name })

        val q = ContactPool()
        repeat(LearnTuning.CONTACT_CAP + 5) { q.day(0, ContactRelation.Friend, key = "c$it", title = "C$it") }
        q.day(1, ContactRelation.Friend, key = "c0", title = "C0")
        q.maintain(start + day, emptySet())
        assertEquals(LearnTuning.CONTACT_CAP, q.all().size)
        // \u5f3a\u5ea6\u9ad8\u7684(\u4e24\u5929)\u7559\u7740
        assertTrue(q[cid("c0")] != null)
        assertNull(ContactPool()[cid("c0")])
    }

    // \u4e00\u6b21\u56de\u590d\u5bf9\u4e00\u4e2a\u8054\u7cfb\u4eba\u6700\u591a\u8bb0\u4e00\u5929\u3001\u6bcf\u79cd\u5173\u7cfb\u6700\u591a\u4e00\u7968:\u8de8\u4e86\u5348\u591c\u7684\u4e00\u6279\u3001\u51e0\u6761\u5f52\u7c7b\u843d\u5728\u540c\u4e00\u4e2a\u4eba\u4e0a,\u90fd\u4e0d\u80fd\u51ed\u4e00\u6b21\u5224\u65ad\u5c31\u8ba9\u5173\u7cfb\u663e\u793a\u51fa\u6765
    @Test fun oneReplyCountsAsOneDayPerContact() {
        val at = start + 3_600_000L
        val events = listOf(ev(0, "alice", "Alice", at), ev(1, "alice", "Alice", at + day))
        fun check(signals: List<ContactSignal>) {
            val p = ContactPool()
            p.apply(events, signals, emptyMap(), at + day, utc, false, s)
            val c = p[cid("alice")]!!
            // \u8bb0\u5728\u5f15\u7528\u7684\u901a\u77e5\u91cc\u6700\u65b0\u90a3\u6761\u7684\u65e5\u5b50\u4e0a
            assertEquals(listOf(20_001L), c.days)
            assertEquals(mapOf(ContactRelation.Family to listOf(20_001L)), c.relationVotes)
            assertEquals(mapOf(ContactType.Person to listOf(20_001L)), c.typeVotes)
            assertEquals(ContactRelation.Unknown, c.relation)
            assertEquals(at, c.firstSeenMs)
            assertEquals(at + day, c.lastSeenMs)
        }
        check(listOf(ContactSignal(listOf(0, 1), ContactType.Person, ContactRelation.Family)))
        // \u62c6\u6210\u4e24\u6761\u3001\u5404\u5f15\u7528\u4e00\u5929\u7684,\u4e5f\u4e00\u6837
        check(listOf(
            ContactSignal(listOf(0), ContactType.Person, ContactRelation.Family),
            ContactSignal(listOf(1), ContactType.Person, ContactRelation.Family),
        ))
    }

    // \u540c\u4e00\u4e2a\u56de\u590d\u91cc\u5bf9\u540c\u4e00\u4e2a\u4eba\u8bf4\u4e86\u4e24\u79cd\u5173\u7cfb:\u5404\u8bb0\u4e00\u7968,\u90fd\u5728\u540c\u4e00\u5929
    @Test fun twoRelationsInOneReplyAreOneVoteEach() {
        val at = start + 3_600_000L
        val events = listOf(ev(0, "alice", "Alice", at), ev(1, "alice", "Alice", at + day))
        val p = ContactPool()
        val r = p.apply(events, listOf(
            ContactSignal(listOf(0), ContactType.Person, ContactRelation.Friend),
            ContactSignal(listOf(1), ContactType.Group, ContactRelation.Colleague),
        ), emptyMap(), at + day, utc, false, s)
        assertEquals(2, r.accepted)
        val c = p[cid("alice")]!!
        assertEquals(mapOf(ContactRelation.Friend to listOf(20_001L), ContactRelation.Colleague to listOf(20_001L)), c.relationVotes)
        assertEquals(mapOf(ContactType.Person to listOf(20_001L), ContactType.Group to listOf(20_001L)), c.typeVotes)
        assertEquals(listOf(20_001L), c.days)
    }

    // \u7968\u7684\u65e5\u5b50\u662f\u901a\u77e5\u53d1\u51fa\u7684\u90a3\u5929,\u4e0d\u662f\u5224\u65ad\u7684\u90a3\u5929
    @Test fun judgingOnAnotherDayAddsNoDayOrVote() {
        val at = start + 3_600_000L
        val p = ContactPool()
        val one = listOf(ContactSignal(listOf(0), ContactType.Person, ContactRelation.Family))
        p.apply(listOf(ev(0, "alice", "Alice", at)), one, emptyMap(), at, utc, false, s)
        p.apply(listOf(ev(0, "alice", "Alice", at + 60_000L)), one, emptyMap(), at + day, utc, false, s)
        val c = p[cid("alice")]!!
        assertEquals(listOf(20_000L), c.days)
        assertEquals(ContactRelation.Unknown, c.relation)
    }

    // \u901a\u77e5\u7684\u5199\u6cd5\u8bf4\u5f97\u6e05\u662f\u7fa4\u8fd8\u662f\u79c1\u804a\u65f6,\u7c7b\u578b\u6309\u5b83\u7b97,\u4e0d\u542c\u6a21\u578b\u7684;\u8bf4\u4e0d\u6e05\u7684(\u522b\u7684 App)\u624d\u7528\u6a21\u578b\u7ed9\u7684
    @Test fun typeFollowsTheNotificationShapeWhenItIsKnown() {
        val at = start + 3_600_000L
        fun type(group: Boolean?, model: ContactType): ContactType {
            val p = ContactPool()
            val events = listOf(ev(0, "g", "\u5bb6\u957f\u7fa4", at).copy(group = group), ev(1, "g", "\u5bb6\u957f\u7fa4", at + 1).copy(group = group))
            p.apply(events, listOf(ContactSignal(listOf(0, 1), model, ContactRelation.Unknown)), emptyMap(), at + 2, utc, false, s)
            return p.all().single().type
        }
        assertEquals(ContactType.Group, type(true, ContactType.Person))
        assertEquals(ContactType.Person, type(false, ContactType.Group))
        assertEquals(ContactType.Group, type(null, ContactType.Group))
        // \u5f15\u7528\u5230\u7684\u51e0\u6761\u4e92\u76f8\u4e0d\u4e00\u81f4:\u7528\u6a21\u578b\u7ed9\u7684
        val p = ContactPool()
        val mixed = listOf(ev(0, "g", "\u5bb6\u957f\u7fa4", at).copy(group = true), ev(1, "g", "\u5bb6\u957f\u7fa4", at + 1).copy(group = false))
        p.apply(mixed, listOf(ContactSignal(listOf(0, 1), ContactType.Person, ContactRelation.Unknown)), emptyMap(), at + 2, utc, false, s)
        assertEquals(ContactType.Person, p.all().single().type)
    }
}
