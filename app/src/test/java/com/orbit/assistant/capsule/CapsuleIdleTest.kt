package com.orbit.assistant.capsule

import com.orbit.assistant.chat.CurrentChat
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * \u70b9\u5f00\u7a7a\u95f2\u56fe\u6807\u65f6\u5361\u7247\u63a5\u7740\u54ea\u4e2a\u5bf9\u8bdd:\u7528\u6237\u5728 App \u91cc\u6240\u5728\u7684\u90a3\u4e2a([CurrentChat]),\u6ca1\u6709\u8bb0\u5f55\u65f6\u63a5\u7740\u6700\u8fd1\u90a3\u4e2a(\u8c03\u7528\u65b9\u8bfb\u51fa\u6765\u7684\u515c\u5e95),
 * \u65b0\u5f00\u8fd8\u6ca1\u8bf4\u8bdd\u7684\u5bf9\u8bdd\u662f\u4e00\u5f20\u65b0\u5bf9\u8bdd\u5361\u7247\u3002\u7eaf\u903b\u8f91,\u4e0d\u8bfb\u76d8\u3002
 */
class CapsuleIdleTest {
    private val recent = CardView.Chat("c-old", title = "\u8ba2\u7968")

    @Test fun noRecordFallsBackToTheMostRecentConversation() {
        assertEquals(recent, CapsuleIdle.chat(null, recent))
        // \u4e00\u4e2a\u5bf9\u8bdd\u90fd\u6ca1\u6709:\u65b0\u5bf9\u8bdd\u5361\u7247
        assertEquals(CardView.Chat(null), CapsuleIdle.chat(null, null))
    }

    @Test fun aBrandNewConversationIsAFreshCard() {
        val card = CapsuleIdle.chat(CurrentChat.Fresh, recent)
        assertEquals(CardView.Chat(null, fresh = true), card)
        // \u6ca1\u6709\u7f16\u53f7:\u5728\u5361\u7247\u91cc\u8bf4\u8bdd\u65f6\u7531\u8c03\u7528\u65b9\u65b0\u5f00\u4e00\u4e2a
        assertEquals(null, card.target)
    }

    @Test fun theConversationOnScreenWins() {
        val asked = mutableListOf<String>()
        val card = CapsuleIdle.chat(CurrentChat.Open("c-new"), recent) { id -> asked += id; "\u67e5\u5feb\u9012" }
        assertEquals(CardView.Chat("c-new", title = "\u67e5\u5feb\u9012", current = true), card)
        // \u53ea\u67e5\u5b83\u7684\u6807\u9898:\u515c\u5e95\u90a3\u4e2a\u7684\u6807\u9898\u7528\u4e0d\u4e0a
        assertEquals(listOf("c-new"), asked)
        // \u8bb0\u7740\u5b83\u662f\u300c\u7528\u6237\u6b64\u523b\u5728\u7684\u90a3\u4e2a\u300d,\u5361\u7247\u90a3\u8fb9\u636e\u6b64\u4e0d\u8ba9\u65e7\u4efb\u52a1\u538b\u8fc7\u6765
        assertEquals(true, card.current)
    }

    /** \u6ca1\u6709\u6807\u9898\u7684\u5bf9\u8bdd(\u7f16\u53f7\u5df2\u6709\u3001\u8fd8\u6ca1\u8d77\u597d\u540d\u5b57)\u7167\u6837\u63a5\u7740\u5b83,\u53ea\u662f\u5361\u7247\u9876\u4e0a\u4e0d\u5199\u6807\u9898\u3002 */
    @Test fun aConversationWithoutATitleIsStillContinued() {
        val card = CapsuleIdle.chat(CurrentChat.Open("c-new"), recent) { null }
        assertEquals(CardView.Chat("c-new", title = null, current = true), card)
        assertEquals("c-new", card.target)
    }
}
