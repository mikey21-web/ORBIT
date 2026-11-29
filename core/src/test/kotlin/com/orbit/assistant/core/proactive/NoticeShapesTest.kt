package com.orbit.assistant.core.proactive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class NoticeShapesTest {
    private fun rec(pkg: String, title: String, text: String) = NoticeRecord("k", pkg, 1, title, text)
    private fun shaped(pkg: String, title: String, text: String) = NoticeShapes.apply(rec(pkg, title, text))

    // \u771f\u673a\u4e0a\u770b\u5230\u7684 QQ \u7fa4\u901a\u77e5:\u6807\u9898\u300c\u7fa4\u540d(13\u6761\u65b0\u6d88\u606f)\u300d,\u6b63\u6587\u300c\u67d0\u4eba: \u90a3\u53e5\u8bdd\u300d
    @Test fun qqGroup() {
        for (title in listOf("\u4e09\u5e742\u73ed\u5bb6\u957f\u7fa4(13\u6761\u65b0\u6d88\u606f)", "\u4e09\u5e742\u73ed\u5bb6\u957f\u7fa4", "\u4e09\u5e742\u73ed\u5bb6\u957f\u7fa4 (99\u6761\u4ee5\u4e0a\u65b0\u6d88\u606f)")) {
            val r = shaped("com.tencent.mobileqq", title, "\u738b\u8001\u5e08: \u660e\u5929\u4e0b\u5348\u4e09\u70b9\u5f00\u5bb6\u957f\u4f1a")
            assertEquals("\u4e09\u5e742\u73ed\u5bb6\u957f\u7fa4", r.title)
            assertEquals("\u738b\u8001\u5e08", r.sender)
            assertEquals("\u660e\u5929\u4e0b\u5348\u4e09\u70b9\u5f00\u5bb6\u957f\u4f1a", r.text)
            assertEquals(true, r.group)
            assertEquals("\u738b\u8001\u5e08: \u660e\u5929\u4e0b\u5348\u4e09\u70b9\u5f00\u5bb6\u957f\u4f1a", r.said)
        }
        assertEquals("\u738b\u8001\u5e08", shaped("com.tencent.tim", "\u5bb6\u957f\u7fa4(2\u6761\u65b0\u6d88\u606f)", "\u738b\u8001\u5e08: \u597d\u7684").sender)
    }

    // QQ \u79c1\u804a:\u6b63\u6587\u6ca1\u6709\u300c\u67d0\u4eba: \u300d,\u6807\u9898\u5c31\u662f\u5bf9\u65b9
    @Test fun qqPrivate() {
        val r = shaped("com.tencent.mobileqq", "\u5f20\u4e09(2\u6761\u65b0\u6d88\u606f)", "\u660e\u5929\u6765\u5417")
        assertEquals("\u5f20\u4e09", r.title)
        assertNull(r.sender)
        assertEquals("\u660e\u5929\u6765\u5417", r.text)
        assertEquals(false, r.group)
        assertEquals("\u660e\u5929\u6765\u5417", r.said)
        // \u6b63\u6587\u5e26\u7740\u7684\u540d\u5b57\u5c31\u662f\u6807\u9898\u7684,\u4e5f\u662f\u79c1\u804a
        val same = shaped("com.tencent.mobileqq", "\u5f20\u4e09", "\u5f20\u4e09: \u660e\u5929\u6765\u5417")
        assertNull(same.sender)
        assertEquals("\u660e\u5929\u6765\u5417", same.text)
        assertEquals(false, same.group)
    }

    // \u5fae\u4fe1:\u6b63\u6587\u300c[3\u6761]\u67d0\u4eba: \u90a3\u53e5\u8bdd\u300d;\u67d0\u4eba\u5c31\u662f\u6807\u9898\u7684\u662f\u79c1\u804a,\u4e0d\u662f\u7684\u662f\u7fa4
    @Test fun wechat() {
        val private = shaped("com.tencent.mm", "\u5f20\u4e09", "[3\u6761]\u5f20\u4e09: \u660e\u5929\u6765\u5417")
        assertEquals("\u5f20\u4e09", private.title)
        assertNull(private.sender)
        assertEquals("\u660e\u5929\u6765\u5417", private.text)
        assertEquals(false, private.group)
        val group = shaped("com.tencent.mm", "\u5bb6\u957f\u7fa4", "[12\u6761]\u738b\u8001\u5e08: \u660e\u5929\u5f00\u4f1a")
        assertEquals("\u738b\u8001\u5e08", group.sender)
        assertEquals("\u660e\u5929\u5f00\u4f1a", group.text)
        assertEquals(true, group.group)
        // \u6ca1\u6709\u6761\u6570\u7684\u7b2c\u4e00\u6761\u3001\u6ca1\u6709\u300c\u67d0\u4eba: \u300d\u7684(\u770b\u4e0d\u51fa\u662f\u4e0d\u662f\u7fa4):\u53ea\u53bb\u6389\u6761\u6570,\u522b\u7684\u4e0d\u52a8
        assertEquals("\u738b\u8001\u5e08", shaped("com.tencent.mm", "\u5bb6\u957f\u7fa4", "\u738b\u8001\u5e08: \u660e\u5929\u5f00\u4f1a").sender)
        val plain = shaped("com.tencent.mm", "\u5fae\u4fe1\u652f\u4ed8", "[2\u6761]\u4f60\u6709\u4e00\u7b14\u65b0\u7684\u6536\u6b3e")
        assertEquals("\u4f60\u6709\u4e00\u7b14\u65b0\u7684\u6536\u6b3e", plain.text)
        assertNull(plain.sender)
        assertNull(plain.group)
    }

    // \u62c6\u4e0d\u51fa\u6765\u5c31\u539f\u6837\u7559\u7740:\u540d\u5b57\u592a\u957f\u3001\u540d\u5b57\u91cc\u6709\u5192\u53f7\u3001\u5192\u53f7\u540e\u9762\u6ca1\u6709\u7a7a\u683c\u3001\u5192\u53f7\u540e\u9762\u662f\u7a7a\u7684
    @Test fun textThatIsNotSomeoneSayingSomethingIsLeftAlone() {
        val pkg = "com.tencent.mobileqq"
        for (text in listOf("x".repeat(41) + ": \u4f60\u597d", "\u7f51\u5740 http://a.b: \u770b\u770b", "\u65f6\u95f4:\u660e\u5929", "\u738b\u8001\u5e08: ", "\u53ea\u6709\u4e00\u53e5\u8bdd")) {
            val r = shaped(pkg, "\u5bb6\u957f\u7fa4", text)
            assertEquals(text, text.trim(), r.text.trim())
            assertNull(text, r.sender)
        }
    }

    // \u522b\u7684 App \u7684\u901a\u77e5\u4e0d\u52a8;\u5e26\u4f1a\u8bdd\u6837\u5f0f\u3001\u6ca1\u6709\u4f1a\u8bdd\u540d\u7684(\u79c1\u804a)\u4e5f\u4e0d\u52a8
    @Test fun otherAppsAndMessagingStyleAreUntouched() {
        val other = rec("com.shop", "\u8ba2\u5355(2\u6761\u65b0\u6d88\u606f)", "\u5ba2\u670d: \u5df2\u53d1\u8d27")
        assertSame(other, NoticeShapes.apply(other))
        val styled = NoticeRecord("k", "com.tencent.mobileqq", 1, "\u7fa4(2\u6761\u65b0\u6d88\u606f)", "\u7532: \u4e59", listOf(NoticeMessage("\u7532", "\u4e59", 1)), conversation = true)
        assertSame(styled, NoticeShapes.apply(styled))
    }

    // \u4f1a\u8bdd\u6837\u5f0f\u7684\u7fa4\u804a(\u4efb\u4f55 App):\u7cfb\u7edf\u628a\u6807\u9898\u5199\u6210\u300c\u4f1a\u8bdd\u540d: \u53d1\u8a00\u4eba\u300d,\u4f1a\u8bdd\u540d\u53e6\u7ed9\u3002\u6807\u9898\u6362\u6210\u4f1a\u8bdd\u540d——\u4e0d\u7136\u540c\u4e00\u4e2a\u7fa4\u91cc\u6bcf\u4e2a\u4eba\u8bf4\u8bdd\u90fd\u6210\u4e86\u53e6\u4e00\u4e2a\u4f1a\u8bdd
    @Test fun messagingStyleGroupsUseTheSystemsConversationName() {
        fun styled(title: String, conv: String?, group: Boolean?, sender: String) = NoticeShapes.apply(NoticeFilter.sanitize(NoticeRecord(
            "k", "org.chat.any", 1, title, "\u90a3\u53e5\u8bdd", listOf(NoticeMessage(sender, "\u90a3\u53e5\u8bdd", 1)), conversation = true, group = group, conversationTitle = conv)))
        val a = styled("\u5468\u672b\u722c\u5c71\u7fa4: \u5f20\u4e09", "\u5468\u672b\u722c\u5c71\u7fa4", true, "\u5f20\u4e09")
        val b = styled("\u5468\u672b\u722c\u5c71\u7fa4\uff1a\u674e\u56db", "\u5468\u672b\u722c\u5c71\u7fa4", true, "\u674e\u56db")
        assertEquals("\u5468\u672b\u722c\u5c71\u7fa4", a.title)
        assertEquals(a.title, b.title)
        assertEquals(true, a.group)
        assertEquals("\u5f20\u4e09", a.messages.single().sender)
        // \u7cfb\u7edf\u6ca1\u8bf4\u662f\u4e0d\u662f\u7fa4:\u6709\u4f1a\u8bdd\u540d\u5c31\u5f53\u7fa4
        assertEquals(true, styled("\u5468\u672b\u722c\u5c71\u7fa4: \u5f20\u4e09", "\u5468\u672b\u722c\u5c71\u7fa4", null, "\u5f20\u4e09").group)
        // \u6807\u9898\u91cc\u7684\u53d1\u8a00\u4eba\u7559\u7740,\u7ed9\u4eba\u548c\u6a21\u578b\u770b\u7684\u90a3\u4e00\u53e5\u5e26\u4e0a\u4ed6
        assertEquals("\u5f20\u4e09", a.sender)
        assertEquals("\u674e\u56db", b.sender)
        assertEquals("\u5f20\u4e09: \u90a3\u53e5\u8bdd", a.said)
        assertNull(styled("\u5468\u672b\u722c\u5c71\u7fa4", "\u5468\u672b\u722c\u5c71\u7fa4", true, "\u5f20\u4e09").sender)
        // \u53d1\u8a00\u4eba\u5c31\u662f\u4f1a\u8bdd\u540d\u7684(\u4ee5\u5bf9\u65b9\u7684\u540d\u5b57\u5f53\u4f1a\u8bdd\u540d\u7684\u79c1\u804a):\u4e0d\u53e6\u8bb0
        assertNull(styled("\u5f20\u4e09: \u5f20\u4e09", "\u5f20\u4e09", false, "\u5f20\u4e09").sender)
        // \u7cfb\u7edf\u8bf4\u4e0d\u662f\u7fa4\u3001\u5374\u6709\u4f1a\u8bdd\u540d:\u770b\u4e0d\u51fa\u6765(\u8001\u5199\u6cd5\u53ea\u8bbe\u4f1a\u8bdd\u540d\u4e0d\u53e6\u8bf4\u662f\u7fa4,\u65b0\u5199\u6cd5\u4e5f\u80fd\u7ed9\u79c1\u804a\u8d77\u4f1a\u8bdd\u540d),\u4e0d\u786c\u8bf4\u662f\u79c1\u804a
        val unsure = styled("\u5907\u6ce8\u540d: \u5f20\u4e09", "\u5907\u6ce8\u540d", false, "\u5f20\u4e09")
        assertNull(unsure.group)
        assertEquals("\u5907\u6ce8\u540d", unsure.title)
        assertEquals(false, unsure.titleIsSpeaker)
        // \u7fa4\u804a\u5374\u6ca1\u6709\u4f1a\u8bdd\u540d:\u6807\u9898\u662f\u53d1\u8a00\u4eba,\u8ba4\u4e0d\u4e86\u4f1a\u8bdd,\u8bb0\u4e0a\u4e00\u7b14;\u6807\u9898\u4e0d\u52a8
        val nameless = styled("\u5f20\u4e09", null, true, "\u5f20\u4e09")
        assertEquals("\u5f20\u4e09", nameless.title)
        assertTrue(nameless.titleIsSpeaker)
        assertEquals(true, nameless.group)
        // \u79c1\u804a:\u6ca1\u6709\u4f1a\u8bdd\u540d,\u6807\u9898\u5c31\u662f\u5bf9\u65b9
        val p = styled("\u5f20\u4e09", null, false, "\u5f20\u4e09")
        assertEquals("\u5f20\u4e09", p.title)
        assertEquals(false, p.group)
        // \u4f1a\u8bdd\u540d\u53ea\u6709\u7a7a\u767d\u3001\u63a7\u5236\u5b57\u7b26\u7684\u5f53\u6ca1\u6709
        assertEquals("\u5468\u672b\u722c\u5c71\u7fa4: \u5f20\u4e09", styled("\u5468\u672b\u722c\u5c71\u7fa4: \u5f20\u4e09", " \u200B ", true, "\u5f20\u4e09").title)
    }

    // \u5df2\u77e5\u7684\u8bef\u5224(\u5199\u5728\u8bf4\u660e\u91cc):QQ \u79c1\u804a\u91cc\u5bf9\u65b9\u53d1\u6765\u300c\u65f6\u95f4: \u660e\u5929\u300d\u8fd9\u79cd\u8bdd,\u4f1a\u88ab\u5f53\u6210\u7fa4\u91cc\u53eb\u300c\u65f6\u95f4\u300d\u7684\u4eba\u8bf4\u7684;\u4f1a\u8bdd\u8fd8\u662f\u7b97\u5728\u5bf9\u65b9\u5934\u4e0a
    @Test fun knownMisreadKeepsTheConversation() {
        val r = shaped("com.tencent.mobileqq", "\u5f20\u4e09", "\u65f6\u95f4: \u660e\u5929")
        assertEquals("\u5f20\u4e09", r.title)
        assertEquals("\u65f6\u95f4", r.sender)
    }

    // \u62c6\u597d\u4e4b\u540e\u5404\u5904\u770b\u5230\u7684:\u5224\u5b9a\u7684\u8f93\u5165\u3001\u63d0\u9192\u3001\u5f52\u7eb3\u7684\u4e8b\u4ef6\u3001\u6536\u4ef6\u7bb1\u91cc\u5148\u540e\u7684\u51e0\u6bb5,\u7fa4\u91cc\u7684\u90fd\u5e26\u7740\u662f\u8c01\u8bf4\u7684,\u6807\u9898\u662f\u5e72\u51c0\u7684\u4f1a\u8bdd\u540d
    @Test fun shapedRecordIsWhatEveryConsumerSees() {
        val r = NoticeShapes.apply(NoticeRecord("k", "com.tencent.mobileqq", 10, "\u5bb6\u957f\u7fa4(3\u6761\u65b0\u6d88\u606f)", "\u738b\u8001\u5e08: \u660e\u5929\u5f00\u4f1a"))
        val input = NoticeTriage.buildInput(listOf(TriageItem(r)), "English")
        assertTrue(input, "\u5bb6\u957f\u7fa4" in input && "\u738b\u8001\u5e08: \u660e\u5929\u5f00\u4f1a" in input && "\u6761\u65b0\u6d88\u606f" !in input)
        // \u7fa4\u804a\u8fd8\u662f\u79c1\u804a\u5199\u7ed9\u6a21\u578b\u770b,\u5728\u4e0d\u53ef\u4fe1\u90a3\u4e00\u5757\u5916\u9762
        assertTrue(input, input.lines().contains("chat: group"))
        val hints = NoticeHints()
        hints.sync(listOf(r), mapOf("k" to TriageMark.Done(10, TriageVerdict(TriageDecision.Surface, "why"))), true)
        assertEquals("\u5bb6\u957f\u7fa4" to "\u738b\u8001\u5e08: \u660e\u5929\u5f00\u4f1a", hints.state.value.list.single().let { it.title to it.text })
        val buffer = LearnBuffer()
        buffer.capture(r)
        val event = buffer.begin("com.tencent.mobileqq").single()
        assertEquals("\u5bb6\u957f\u7fa4" to "\u738b\u8001\u5e08: \u660e\u5929\u5f00\u4f1a", event.title to event.text)
        assertEquals(true, event.group)
        assertTrue(NoticeLearn.buildInput("com.tencent.mobileqq", listOf(event), emptyList(), "English").lines().contains("chat: group"))
        val inbox = NoticeInbox()
        inbox.add(r)
        inbox.add(NoticeShapes.apply(NoticeRecord("k", "com.tencent.mobileqq", 20, "\u5bb6\u957f\u7fa4(4\u6761\u65b0\u6d88\u606f)", "\u674e\u8001\u5e08: \u6536\u5230")))
        assertEquals(listOf("\u738b\u8001\u5e08: \u660e\u5929\u5f00\u4f1a", "\u674e\u8001\u5e08: \u6536\u5230"), inbox.snapshot().history.getValue("k").map { it.text })
        assertEquals(listOf("\u5bb6\u957f\u7fa4", "\u5bb6\u957f\u7fa4"), inbox.snapshot().history.getValue("k").map { it.title })
        // \u540c\u4e00\u4e2a\u7fa4\u4e0d\u540c\u6761\u6570\u7684\u6807\u9898\u7b97\u51fa\u540c\u4e00\u4e2a\u8054\u7cfb\u4eba
        assertEquals(
            ContactIdentity.of("com.tencent.mobileqq", "k", "\u5bb6\u957f\u7fa4(3\u6761\u65b0\u6d88\u606f)")!!.id,
            ContactIdentity.of(r.packageName, r.key, r.title)!!.id,
        )
    }
}
