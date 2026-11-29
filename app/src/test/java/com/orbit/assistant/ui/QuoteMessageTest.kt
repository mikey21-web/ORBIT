package com.orbit.assistant.ui

import com.orbit.assistant.core.agent.QuoteMessage
import com.orbit.assistant.i18n.ChineseTexts
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import com.orbit.assistant.chat.ui.AttachmentMessage
import com.orbit.assistant.chat.ui.ChatCopy
import com.orbit.assistant.chat.ui.ChatViewModel
import com.orbit.assistant.chat.ui.ScreenCopy

/** \u5bf9\u8bdd\u9875\u4e0a\u7684\u5f15\u7528:\u548c\u9644\u4ef6\u4e00\u8d77\u65f6\u5404\u5f52\u5404,\u6807\u9898\u91cc\u4e0d\u5e26\u5f15\u7528;\u56de\u7b54\u590d\u5236\u6210\u7eaf\u6587\u5b57\u3002\u5199\u8fdb\u8bdd\u91cc\u7684\u6837\u5b50\u89c1 core \u7684 QuoteMessageTest\u3002 */
class QuoteMessageTest {
    @get:Rule val texts = ChineseTexts()

    private val orbit = QuoteMessage.Quote(QuoteMessage.From.Orbit, "\u660e\u5929\u4e0a\u5348\u6709\u5c0f\u96e8\n\u4e0b\u5348\u8f6c\u6674")

    // \u5f15\u7528\u52a0\u9644\u4ef6:\u9644\u4ef6\u884c\u63a5\u5728\u8bdd\u540e\u9762,\u62c6\u7684\u65f6\u5019\u5404\u5f52\u5404
    @Test fun quotesAndAttachmentsTogether() {
        val goal = ChatViewModel.withAttachments(QuoteMessage.compose(orbit, "\u7167\u8fd9\u4e2a\u6539"), listOf("/workspace/inbox/a.pdf" to 2048L))
        val q = QuoteMessage.parse(goal)
        assertEquals(orbit, q.quote)
        val a = AttachmentMessage.parse(q.words)
        assertEquals("\u7167\u8fd9\u4e2a\u6539", a.words)
        assertEquals(listOf("a.pdf"), a.files.map { it.name })
        // \u53ea\u6709\u5f15\u7528\u548c\u9644\u4ef6\u3001\u6ca1\u5199\u8bdd
        val only = QuoteMessage.parse(ChatViewModel.withAttachments(QuoteMessage.compose(orbit, ""), listOf("/workspace/inbox/a.pdf" to 2048L)))
        assertEquals(orbit, only.quote)
        assertEquals("a.pdf", AttachmentMessage.plain(only.words))
    }

    // \u6807\u9898\u3001\u901a\u77e5\u91cc\u79f0\u547c\u8fd9\u53e5\u8bdd\u65f6\u4e0d\u5e26\u5f15\u7528
    @Test fun titlesSkipTheQuote() {
        val goal = QuoteMessage.compose(orbit, "\u90a3\u8981\u5e26\u4f1e\u5417")
        assertEquals("\u90a3\u8981\u5e26\u4f1e\u5417", ChatCopy.plainTitle(goal))
        assertEquals("\u90a3\u8981\u5e26\u4f1e\u5417", ScreenCopy.plain(goal))
    }

    @Test fun answersCopyAsPlainText() {
        assertEquals(
            "\u4e0a\u6d77\u4eca\u5929\u6674,\u8be6\u89c1 \u5929\u6c14\n\n\u8981\u70b9\n\n• \u65e9\u4e0a 12 \u5ea6\n• \u4e0b\u5348 20 \u5ea6\n\n1. \u5e26\u4f1e\n2. \u7a7f\u5916\u5957\n\n> \u6ce8\u610f\u964d\u6e29\n\nval x = 1\n\n\u57ce\u5e02\t\u5929\u6c14\n\u4e0a\u6d77\t\u6674",
            MarkdownModel.toPlainText(
                "\u4e0a\u6d77\u4eca\u5929**\u6674**,\u8be6\u89c1 [\u5929\u6c14](https://example.com)\n\n## \u8981\u70b9\n\n- \u65e9\u4e0a 12 \u5ea6\n- \u4e0b\u5348 *20* \u5ea6\n\n1. \u5e26\u4f1e\n2. \u7a7f\u5916\u5957\n\n> \u6ce8\u610f\u964d\u6e29\n\n" +
                    "```kotlin\nval x = 1\n```\n\n---\n\n| \u57ce\u5e02 | \u5929\u6c14 |\n| --- | --- |\n| \u4e0a\u6d77 | \u6674 |",
            ),
        )
        assertEquals("", MarkdownModel.toPlainText(""))
    }
}
