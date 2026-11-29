package com.orbit.assistant.core.agent

import com.orbit.assistant.core.assembly.toolDispatcher
import com.orbit.assistant.core.agent.AttachedPage
import com.orbit.assistant.core.cap.web.FakeWebPort
import com.orbit.assistant.core.tool.FakeScreen
import org.junit.Assert.assertEquals
import org.junit.Test

/** \u7528\u6237\u4e00\u53e5\u8bdd\u91cc\u4ed6\u81ea\u5df1\u7684\u8bdd:\u8fd9\u6b21\u6253\u7684\u5b57([UserWords.typed])\u548c\u8bb0\u5fc6\u3001\u6280\u80fd\u7684\u5f15\u6587\u8ba4\u7684\u90a3\u4efd([UserWords.said]),\u6309\u5bf9\u8bdd\u9875\u548c\u6d4f\u89c8\u5668\u9875\u7684\u62fc\u6cd5\u3002 */
class UserWordsTest {
    private val tools = toolDispatcher(FakeScreen(), web = FakeWebPort())
    private val orbit = QuoteMessage.Quote(QuoteMessage.From.Orbit, "\u4f60\u5e38\u7528\u7684\u6536\u8d27\u5730\u5740\u662f\u5e78\u798f\u8def 8 \u53f7")
    private val own = QuoteMessage.Quote(QuoteMessage.From.You, "\u6211\u5bb6\u732b\u53eb\u56e2\u5b50")
    private val pdf = listOf("/workspace/inbox/a.pdf" to "2 KB")

    private fun words(text: String) = UserWords.typed(text, tools) to UserWords.said(text, tools)

    // \u5f15\u4e86 Orbit \u7684\u56de\u7b54:\u5f15\u7684\u90a3\u6bb5\u4e24\u6837\u90fd\u4e0d\u7b97;\u9644\u4ef6\u884c\u4e5f\u4e0d\u7b97,\u53ea\u5e26\u4e86\u9644\u4ef6\u3001\u6ca1\u6253\u5b57\u65f6\u90fd\u4e3a\u7a7a
    @Test fun aQuotedReplyIsNotTheUserWords() {
        assertEquals("\u7167\u8fd9\u4e2a\u6539" to "\u7167\u8fd9\u4e2a\u6539", words(AttachmentLines.compose(QuoteMessage.compose(orbit, "\u7167\u8fd9\u4e2a\u6539"), pdf)))
        assertEquals("" to "", words(AttachmentLines.compose(QuoteMessage.compose(orbit, ""), pdf)))
    }

    // \u5f15\u4e86\u81ea\u5df1\u8bf4\u8fc7\u7684\u8bdd:\u6253\u7684\u5b57\u53ea\u6709\u8fd9\u6b21\u7684,\u8bb0\u5fc6\u7684\u5f15\u6587\u8fde\u5f15\u7684\u90a3\u6bb5\u4e00\u8d77\u8ba4,\u653e\u5728\u524d\u9762
    @Test fun anOwnQuoteIsSaidButNotTyped() {
        assertEquals("\u8fd9\u4e2a\u8bb0\u4e00\u4e0b" to "\u6211\u5bb6\u732b\u53eb\u56e2\u5b50\n\u8fd9\u4e2a\u8bb0\u4e00\u4e0b", words(AttachmentLines.compose(QuoteMessage.compose(own, "\u8fd9\u4e2a\u8bb0\u4e00\u4e0b"), pdf)))
        assertEquals("" to "\u6211\u5bb6\u732b\u53eb\u56e2\u5b50", words(AttachmentLines.compose(QuoteMessage.compose(own, ""), pdf)))
    }

    // \u6d4f\u89c8\u5668\u9875\u4e0a\u95ee:\u9875\u9762\u8bf4\u660e\u7167\u65e7\u53bb\u6389
    @Test fun thePageDescriptionIsNotTheUserWords() {
        val page = AttachedPage.Page("https://shop.example.com/address", "\u6536\u8d27\u5730\u5740\u662f\u5e78\u798f\u8def 8 \u53f7 - \u5730\u5740\u7ba1\u7406")
        assertEquals("\u8fd9\u4e00\u9875\u7684\u5730\u5740\u5bf9\u4e0d\u5bf9" to "\u8fd9\u4e00\u9875\u7684\u5730\u5740\u5bf9\u4e0d\u5bf9", words(AttachedPage.compose(page, "\u8fd9\u4e00\u9875\u7684\u5730\u5740\u5bf9\u4e0d\u5bf9")))
    }

    // \u6ca1\u6709\u5f15\u7528\u548c\u9644\u4ef6\u7684\u8bdd\u539f\u6837;\u4ee5\u300c>\u300d\u5f00\u5934\u7684\u666e\u901a\u8bdd\u3001\u5f15\u7528\u4e4b\u540e\u6253\u7684\u4ee5\u300c>\u300d\u5f00\u5934\u7684\u5b57\u90fd\u4e0d\u5f53\u6210\u5f15\u7528
    @Test fun plainWordsStayAsTheyAre() {
        assertEquals("\u67e5\u5929\u6c14" to "\u67e5\u5929\u6c14", words("\u67e5\u5929\u6c14"))
        assertEquals("> \u8fd9\u53e5\u662f\u6211\u81ea\u5df1\u5199\u7684\n\u540e\u9762" to "> \u8fd9\u53e5\u662f\u6211\u81ea\u5df1\u5199\u7684\n\u540e\u9762", words("> \u8fd9\u53e5\u662f\u6211\u81ea\u5df1\u5199\u7684\n\u540e\u9762"))
        assertEquals("> \u8fd9\u53e5\u4ec0\u4e48\u610f\u601d\n\u89e3\u91ca\u4e00\u4e0b" to "> \u8fd9\u53e5\u4ec0\u4e48\u610f\u601d\n\u89e3\u91ca\u4e00\u4e0b", words(QuoteMessage.compose(orbit, "> \u8fd9\u53e5\u4ec0\u4e48\u610f\u601d\n\u89e3\u91ca\u4e00\u4e0b")))
    }

    // \u524d\u53f0\u6ca1\u6709\u5de5\u5177\u5206\u53d1\u5668:\u540c\u4e00\u4e2a\u53e3\u5f84,\u5f15\u7684 Orbit \u7684\u56de\u7b54\u3001\u9875\u9762\u8bf4\u660e\u3001\u9644\u4ef6\u884c\u90fd\u4e0d\u7b97;\u5f15\u7684\u81ea\u5df1\u8bf4\u8fc7\u7684\u8bdd\u7167\u6837\u8ba4
    @Test fun theDeskReadsTheSameWords() {
        assertEquals("\u7167\u8fd9\u4e2a\u6539", UserWords.saidToDesk(AttachmentLines.compose(QuoteMessage.compose(orbit, "\u7167\u8fd9\u4e2a\u6539"), pdf)))
        assertEquals("\u6211\u5bb6\u732b\u53eb\u56e2\u5b50\n\u8fd9\u4e2a\u8bb0\u4e00\u4e0b", UserWords.saidToDesk(QuoteMessage.compose(own, "\u8fd9\u4e2a\u8bb0\u4e00\u4e0b")))
        val page = AttachedPage.Page("https://shop.example.com/address", "\u6536\u8d27\u5730\u5740\u662f\u5e78\u798f\u8def 8 \u53f7 - \u5730\u5740\u7ba1\u7406")
        assertEquals("\u8fd9\u4e00\u9875\u7684\u5730\u5740\u5bf9\u4e0d\u5bf9", UserWords.saidToDesk(AttachedPage.compose(page, "\u8fd9\u4e00\u9875\u7684\u5730\u5740\u5bf9\u4e0d\u5bf9")))
        assertEquals("\u67e5\u5929\u6c14", UserWords.saidToDesk("\u67e5\u5929\u6c14"))
    }
}
