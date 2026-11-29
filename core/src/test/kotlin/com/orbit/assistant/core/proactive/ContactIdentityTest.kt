package com.orbit.assistant.core.proactive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ContactIdentityTest {
    private val pkg = "com.chat"
    private fun id(key: String, title: String, s: ContactIdStrategy) = ContactIdentity.of(pkg, key, title, s)!!.id

    // \u73b0\u5728\u53ea\u770b\u4f1a\u8bdd\u540d:\u901a\u77e5\u952e\u4e0d\u662f\u4e00\u4e2a\u4f1a\u8bdd\u4e00\u4e2a(\u6709\u7684 App \u7684\u901a\u77e5 id \u987a\u7740\u5f80\u4e0a\u52a0),\u540c\u4e00\u4e2a\u7fa4\u6362\u4e86\u952e\u8fd8\u662f\u540c\u4e00\u4e2a\u8054\u7cfb\u4eba
    @Test fun defaultLooksAtTheConversationNameOnly() {
        assertEquals(ContactIdStrategy.Title, LearnTuning.CONTACT_ID)
        val ids = (512..521).map { ContactIdentity.of(pkg, "0|com.chat|$it|null|10234", "\u4e09\u5e742\u73ed\u5bb6\u957f\u7fa4(${it - 500}\u6761\u65b0\u6d88\u606f)")!!.id }
        assertEquals(1, ids.toSet().size)
        assertTrue(ids.first().startsWith("t"))
        // \u4e0d\u540c\u7684\u4f1a\u8bdd\u3001\u4e0d\u540c\u7684 App \u8fd8\u662f\u5206\u5f97\u5f00
        assertNotEquals(ids.first(), ContactIdentity.of(pkg, "0|com.chat|512|null|10234", "\u4e09\u5e743\u73ed\u5bb6\u957f\u7fa4")!!.id)
        assertNotEquals(ids.first(), ContactIdentity.of("com.other", "0|com.chat|512|null|10234", "\u4e09\u5e742\u73ed\u5bb6\u957f\u7fa4")!!.id)
    }

    // \u8eab\u4efd\u548c\u663e\u793a\u540d\u51fa\u81ea\u540c\u4e00\u4e2a\u5b57\u7b26\u4e32:\u5b58\u7740\u7684\u8054\u7cfb\u4eba\u53ea\u6709\u663e\u793a\u540d,\u4ece\u5b83\u7b97\u51fa\u6765\u7684\u8eab\u4efd\u8981\u548c\u65b0\u901a\u77e5\u7684\u4e00\u6837(\u5f88\u957f\u7684\u540d\u5b57\u4e5f\u662f)
    @Test fun aStoredNameGivesTheSameIdentityAsTheLiveTitle() {
        for (title in listOf("\u4e09\u5e742\u73ed\u5bb6\u957f\u7fa4", "\u4e09\u5e742\u73ed\u5bb6\u957f\u7fa4(12\u6761\u65b0\u6d88\u606f)", "\u4e09\u5e742\u73ed\u5bb6\u957f\u7fa4\uff0899+\u6761\u65b0\u6d88\u606f\uff09", "  Alice\u0000  Bob  ", "\u5f88\u957f\u7684\u7fa4\u540d".repeat(30), "x".repeat(300) + "(3\u6761\u65b0\u6d88\u606f)")) {
            val live = ContactIdentity.of(pkg, "k1", title)!!
            val stored = ContactIdentity.conversationName(title)
            assertTrue(title, stored.length <= LearnTuning.CONTACT_NAME_MAX)
            assertEquals(title, live.id, ContactIdentity.ofStored(pkg, stored))
            assertEquals(title, live.id, ContactIdentity.ofStored(pkg, live.name!!))
        }
        // \u4ee5\u524d\u7684\u7b97\u6cd5\u53ea\u6709\u663e\u793a\u540d\u7b97\u4e0d\u51fa\u6765
        assertNull(ContactIdentity.ofStored(pkg, "Alice", ContactIdStrategy.KeyAndTitle))
    }

    // \u771f\u673a\u4e0a\u770b\u5230\u7684:\u4f1a\u8bdd\u540d\u7ed3\u5c3e\u62ec\u53f7\u91cc\u7684\u6570\u4f1a\u53d8(\u300c\u7fa4\u540d\uff081,234\uff09\u300d\u8fc7\u4e00\u4f1a\u513f\u662f\u300c\u7fa4\u540d\uff081,236\uff09\u300d)\u3002\u8ba4\u4f1a\u8bdd\u65f6\u4e0d\u770b\u5b83;\u663e\u793a\u540d\u91cc\u7559\u7740
    @Test fun aTrailingBracketedNumberDoesNotSplitTheConversation() {
        val s = ContactIdStrategy.Title
        val ids = listOf("\u5468\u672b\u722c\u5c71\u7fa4\uff081,234\uff09", "\u5468\u672b\u722c\u5c71\u7fa4\uff081,236\uff09", "\u5468\u672b\u722c\u5c71\u7fa4 (987)", "\u5468\u672b\u722c\u5c71\u7fa4(99+)", "\u5468\u672b\u722c\u5c71\u7fa4").map { id("k", it, s) }
        assertEquals(1, ids.toSet().size)
        assertEquals("\u5468\u672b\u722c\u5c71\u7fa4\uff081,234\uff09", ContactIdentity.displayName("\u5468\u672b\u722c\u5c71\u7fa4\uff081,234\uff09"))
        // \u540d\u5b57\u52a0\u4e0a\u90a3\u4e2a\u6570\u521a\u597d\u8d85\u8fc7\u663e\u793a\u540d\u7684\u4e0a\u9650(\u62ec\u53f7\u88ab\u622a\u6389\u4e00\u534a)\u65f6\u4e5f\u4e00\u6837\u8ba4
        val long = "\u7fa4".repeat(LearnTuning.CONTACT_NAME_MAX - 4)
        assertEquals(id("k", long, s), id("k", "$long\uff081,234\uff09", s))
        assertEquals(id("k", long, s), id("k", "$long\uff081,301\uff09", s))
        // \u540d\u5b57\u672c\u8eab\u5c31\u6bd4\u4e0a\u9650\u957f\u7684:\u53ea\u770b\u5f00\u5934\u90a3\u4e00\u6bb5,\u540e\u9762\u5e26\u4e0d\u5e26\u6570\u90fd\u4e00\u6837
        val longer = "\u7fa4".repeat(LearnTuning.CONTACT_NAME_MAX + 10)
        assertEquals(id("k", longer, s), id("k", "$longer\uff087\uff09", s))
        // \u5b58\u7740\u7684\u663e\u793a\u540d(\u5e26\u7740\u90a3\u4e2a\u6570)\u7b97\u51fa\u6765\u7684\u4e5f\u662f\u540c\u4e00\u4e2a
        assertEquals(ids.first(), ContactIdentity.ofStored(pkg, "\u5468\u672b\u722c\u5c71\u7fa4\uff081,236\uff09"))
        // \u4e0d\u5728\u7ed3\u5c3e\u7684\u3001\u4e0d\u662f\u7eaf\u6570\u7684\u62ec\u53f7\u8fd8\u662f\u540d\u5b57\u7684\u4e00\u90e8\u5206
        for (title in listOf("\u5468\u672b\u722c\u5c71\u7fa4(\u7b2c3\u671f)", "(3)\u5468\u672b\u722c\u5c71\u7fa4", "\u5468\u672b\u722c\u5c71\u7fa4(3)\u4e8c\u961f")) assertNotEquals(title, ids.first(), id("k", title, s))
        // \u53bb\u6389\u4e4b\u540e\u4ec0\u4e48\u90fd\u4e0d\u5269:\u7b97\u4e0d\u51fa\u8eab\u4efd
        assertNull(ContactIdentity.of(pkg, "k", "(12)", s))
    }

    // \u4ee5\u524d\u7684\u7b97\u6cd5(\u952e + \u6807\u9898)\u539f\u6837\u7559\u7740:\u6309\u5b83\u7b97\u7684 id \u8fd8\u5b58\u5728\u300c\u4e0d\u518d\u8bb0\u5f55\u300d\u7684\u540d\u5355\u91cc,\u8981\u8ba4\u5f97\u51fa\u6765
    @Test fun theOldKeyAndTitleIdsAreStillComputedTheSameWay() {
        val old = ContactIdStrategy.KeyAndTitle
        assertEquals("b" + NoticeDedup.idOf("contact\u0000com.chat\u0000k1\n" + TopicPool.normalize("\u4e09\u5e742\u73ed\u5bb6\u957f\u7fa4")), id("k1", "\u4e09\u5e742\u73ed\u5bb6\u957f\u7fa4(2\u6761\u65b0\u6d88\u606f)", old))
        // \u4ee5\u524d\u4e0d\u8ba4\u300c99+\u300d\u8fd9\u79cd\u5199\u6cd5:\u6309\u4ee5\u524d\u7684\u7b97\u6cd5\u5b83\u8fd8\u662f\u540d\u5b57\u7684\u4e00\u90e8\u5206
        assertNotEquals(id("k1", "\u4e09\u5e742\u73ed\u5bb6\u957f\u7fa4", old), id("k1", "\u4e09\u5e742\u73ed\u5bb6\u957f\u7fa4(99+\u6761\u65b0\u6d88\u606f)", old))
        assertNotEquals(id("k1", "Alice", old), id("k2", "Alice", old))
    }

    @Test fun keyStrategyIgnoresTheTitle() {
        val s = ContactIdStrategy.Key
        // \u540c\u4e00\u4e2a\u952e,\u6807\u9898\u6539\u4e86:\u8fd8\u662f\u540c\u4e00\u4e2a\u8054\u7cfb\u4eba,\u663e\u793a\u540d\u7528\u65b0\u7684
        assertEquals(id("k1", "Alice", s), id("k1", "Alice 🌸", s))
        assertEquals("Alice 🌸", ContactIdentity.of(pkg, "k1", "Alice 🌸", s)!!.name)
        // \u4e0d\u540c\u7684\u952e\u3001\u540c\u6837\u7684\u6807\u9898:\u4e0d\u540c\u7684\u8054\u7cfb\u4eba(\u964c\u751f\u4eba\u6539\u6210\u540c\u6837\u7684\u6635\u79f0\u4e5f\u5e76\u4e0d\u8fdb\u6765)
        assertNotEquals(id("k1", "\u5988\u5988", s), id("k2", "\u5988\u5988", s))
        // \u6807\u9898\u662f\u7a7a\u7684\u4e5f\u6709\u8eab\u4efd,\u53ea\u662f\u7ed9\u4e0d\u51fa\u663e\u793a\u540d
        assertNull(ContactIdentity.of(pkg, "k1", "  ", s)!!.name)
    }

    @Test fun titleStrategyIgnoresTheKey() {
        val s = ContactIdStrategy.Title
        assertEquals(id("k1", "Alice", s), id("k2", "\uff41\uff4c\uff49\uff43\uff45 ", s))
        assertNotEquals(id("k1", "Alice", s), id("k1", "Bob", s))
        assertNull(ContactIdentity.of(pkg, "k1", " ", s))
    }

    @Test fun keyAndTitleNeedsBoth() {
        val s = ContactIdStrategy.KeyAndTitle
        assertEquals(id("k1", "Alice", s), id("k1", "Alice", s))
        assertNotEquals(id("k1", "Alice", s), id("k1", "Bob", s))
        assertNotEquals(id("k1", "Alice", s), id("k2", "Alice", s))
        assertNull(ContactIdentity.of(pkg, "k1", "", s))
    }

    @Test fun idsAreHashesPrefixedByStrategyAndScopedToTheApp() {
        val ids = ContactIdStrategy.entries.map { id("k1", "Alice", it) }
        assertEquals(3, ids.toSet().size)
        ids.forEach { assertFalse(it.contains("Alice") || it.contains("k1")) }
        assertTrue(ids[0].startsWith("k") && ids[1].startsWith("t") && ids[2].startsWith("b"))
        assertNotEquals(id("k1", "Alice", ContactIdStrategy.Title), ContactIdentity.of("com.other", "k1", "Alice", ContactIdStrategy.Title)!!.id)
    }

    @Test fun displayNameIsCleanedCappedAndFiltered() {
        assertEquals("Alice Bob", ContactIdentity.displayName(" Alice\u0000‮  Bob "))
        assertEquals(LearnTuning.CONTACT_NAME_MAX, ContactIdentity.displayName("x".repeat(100))!!.length)
        assertNull(ContactIdentity.displayName(" "))
        assertNull(ContactIdentity.displayName("\u9a8c\u8bc1\u7801 482913"))
        assertNull(ContactIdentity.displayName("\u767b\u5f55\u7801 4829"))
    }

    // \u6807\u9898\u5c31\u662f\u53f7\u7801\u7684\u53d1\u4ef6\u4eba\u3001\u5e26\u5355\u53f7\u6216\u7f51\u5740\u7684\u63a8\u9001:\u4e0d\u5f53\u540d\u5b57\u5b58(\u548c\u65b0\u8bdd\u9898\u540d\u67e5\u7684\u662f\u540c\u6837\u4e24\u6837);\u8eab\u4efd\u7167\u6837\u7b97\u5f97\u51fa\u6765
    @Test fun displayNameIsNotAPhoneNumberAnOrderNumberOrAUrl() {
        assertNull(ContactIdentity.displayName("13812345678"))
        assertNull(ContactIdentity.displayName("+86 138-1234-5678".replace("-", "")))
        assertNull(ContactIdentity.displayName("\uff11\uff13\uff18\uff11\uff12\uff13\uff14\uff15\uff16\uff17\uff18")) // \u5168\u89d2\u6570\u5b57\u4e5f\u4e00\u6837
        assertNull(ContactIdentity.displayName("\u8ba2\u5355 2026111012345 \u5df2\u53d1\u8d27"))
        assertNull(ContactIdentity.displayName("\u9886\u5238 example.com/x"))
        assertNull(ContactIdentity.displayName("https://t.cn/abc"))
        // \u77ed\u7684\u6570\u5b57\u3001\u666e\u901a\u7684\u540d\u5b57\u7167\u5e38
        assertEquals("10086", ContactIdentity.displayName("10086"))
        assertEquals("\u4e09\u5e742\u73ed\u5bb6\u957f\u7fa4", ContactIdentity.displayName("\u4e09\u5e742\u73ed\u5bb6\u957f\u7fa4"))
        assertEquals("Node.js \u4ea4\u6d41", ContactIdentity.displayName("Node.js \u4ea4\u6d41"))
        val id = ContactIdentity.of(pkg, "k1", "13812345678", ContactIdStrategy.KeyAndTitle)!!
        assertNull(id.name)
    }

    // \u771f\u673a\u4e0a\u770b\u5230:QQ \u628a\u672a\u8bfb\u6761\u6570\u5199\u5728\u6807\u9898\u540e\u9762(\u300c\u7fa4\u540d(2\u6761\u65b0\u6d88\u606f)\u300d)\u3002\u4e0d\u53bb\u6389\u7684\u8bdd,\u540c\u4e00\u4e2a\u4f1a\u8bdd\u6bcf\u591a\u4e00\u6761\u5c31\u6210\u4e86\u53e6\u4e00\u4e2a\u8054\u7cfb\u4eba,
    // \u6c38\u8fdc\u6512\u4e0d\u591f\u5929\u6570,\u5220\u6389\u7684\u4e5f\u4f1a\u6362\u4e2a\u6837\u5b50\u518d\u56de\u6765
    @Test fun unreadCountSuffixIsNotPartOfTheIdentityOrTheName() {
        val s = ContactIdStrategy.KeyAndTitle
        val base = ContactIdentity.of(pkg, "k1", "\u4e09\u5e742\u73ed\u5bb6\u957f\u7fa4", s)!!
        for (title in listOf("\u4e09\u5e742\u73ed\u5bb6\u957f\u7fa4(2\u6761\u65b0\u6d88\u606f)", "\u4e09\u5e742\u73ed\u5bb6\u957f\u7fa4 (12\u6761\u65b0\u6d88\u606f)", "\u4e09\u5e742\u73ed\u5bb6\u957f\u7fa4\uff083\u6761\u65b0\u6d88\u606f\uff09", "\u4e09\u5e742\u73ed\u5bb6\u957f\u7fa4(99\u6761\u4ee5\u4e0a\u65b0\u6d88\u606f)")) {
            val v = ContactIdentity.of(pkg, "k1", title, s)!!
            assertEquals(title, base.id, v.id)
            assertEquals(title, "\u4e09\u5e742\u73ed\u5bb6\u957f\u7fa4", v.name)
        }
        // \u6761\u6570\u591a\u4e86\u7684\u5199\u6cd5(\u300c99+\u300d):\u73b0\u5728\u7684\u7b97\u6cd5\u4e5f\u8ba4
        for (title in listOf("\u4e09\u5e742\u73ed\u5bb6\u957f\u7fa4(99+\u6761\u65b0\u6d88\u606f)", "\u4e09\u5e742\u73ed\u5bb6\u957f\u7fa4\uff0899+ \u6761\u65b0\u6d88\u606f\uff09")) {
            assertEquals(title, id("k1", "\u4e09\u5e742\u73ed\u5bb6\u957f\u7fa4", ContactIdStrategy.Title), id("k7", title, ContactIdStrategy.Title))
            assertEquals(title, "\u4e09\u5e742\u73ed\u5bb6\u957f\u7fa4", ContactIdentity.displayName(title))
        }
        assertEquals(id("k9", "Alice", ContactIdStrategy.Title), id("k1", "Alice(5\u6761\u65b0\u6d88\u606f)", ContactIdStrategy.Title))
        // \u53ea\u53bb\u6389\u7ed3\u5c3e\u8fd9\u4e00\u79cd\u5199\u6cd5:\u540d\u5b57\u91cc\u672c\u6765\u5c31\u6709\u7684\u62ec\u53f7\u3001\u6570\u5b57\u4e0d\u52a8
        for (title in listOf("\u9879\u76ee\u7fa4(2)", "(2\u6761\u65b0\u6d88\u606f)\u901a\u77e5", "\u8bfb\u4e66\u4f1a(\u7b2c3\u671f)", "3\u6761\u65b0\u6d88\u606f")) {
            assertNotEquals(title, base.id, ContactIdentity.of(pkg, "k1", title, s)!!.id)
            assertEquals(title, ContactIdentity.displayName(title))
        }
        // \u53bb\u6389\u4e4b\u540e\u4ec0\u4e48\u90fd\u4e0d\u5269\u7684:\u6ca1\u6709\u540d\u5b57,\u6309\u6807\u9898\u7b97\u7684\u8eab\u4efd\u4e5f\u7b97\u4e0d\u51fa\u6765
        assertNull(ContactIdentity.displayName("(2\u6761\u65b0\u6d88\u606f)"))
        assertNull(ContactIdentity.of(pkg, "k1", "(2\u6761\u65b0\u6d88\u606f)", s))
    }
}
