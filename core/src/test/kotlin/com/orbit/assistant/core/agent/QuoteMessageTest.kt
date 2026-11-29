package com.orbit.assistant.core.agent

import com.orbit.assistant.core.model.Part
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** \u5f15\u7528\u524d\u9762\u7684\u6d88\u606f:\u5199\u8fdb\u8bdd\u91cc\u7ed9\u6a21\u578b\u7684\u6837\u5b50\u3001\u622a\u65ad\u3001\u62c6\u56de\u6765,\u65e7\u7684\u8bdd\u7167\u539f\u6837;\u5b58\u4e0b\u7684\u8f6e\u6b21\u5e26\u7740\u5f15\u7528\u3002 */
class QuoteMessageTest {
    private val orbit = QuoteMessage.Quote(QuoteMessage.From.Orbit, "\u660e\u5929\u4e0a\u5348\u6709\u5c0f\u96e8\n\u4e0b\u5348\u8f6c\u6674")

    @Test fun theModelSeesWhoIsQuotedAndWhat() {
        assertEquals(
            "> [Quoting your earlier reply]\n> \u660e\u5929\u4e0a\u5348\u6709\u5c0f\u96e8\n> \u4e0b\u5348\u8f6c\u6674\n\n\u90a3\u8981\u5e26\u4f1e\u5417",
            QuoteMessage.compose(orbit, "\u90a3\u8981\u5e26\u4f1e\u5417"),
        )
        assertEquals(
            "> [Quoting my earlier message]\n> \u5e2e\u6211\u67e5\u660e\u5929\u7684\u5929\u6c14\n\n\u6362\u6210\u540e\u5929",
            QuoteMessage.compose(QuoteMessage.Quote(QuoteMessage.From.You, "\u5e2e\u6211\u67e5\u660e\u5929\u7684\u5929\u6c14"), "\u6362\u6210\u540e\u5929"),
        )
        // \u5f15\u7684\u5185\u5bb9\u91cc\u7684\u7a7a\u884c\u5199\u6210\u5355\u72ec\u4e00\u4e2a\u300c>\u300d,\u6574\u5757\u4ecd\u8fde\u5728\u4e00\u8d77
        assertEquals(
            "> [Quoting your earlier reply]\n> \u7b2c\u4e00\u6bb5\n>\n> \u7b2c\u4e8c\u6bb5\n\n\u7ee7\u7eed",
            QuoteMessage.compose(QuoteMessage.Quote(QuoteMessage.From.Orbit, "\u7b2c\u4e00\u6bb5\n\n\u7b2c\u4e8c\u6bb5"), "\u7ee7\u7eed"),
        )
    }

    @Test fun noQuoteLeavesTheWordsAlone() {
        assertEquals("\u67e5\u5929\u6c14", QuoteMessage.compose(null, "\u67e5\u5929\u6c14"))
        assertEquals("\u67e5\u5929\u6c14", QuoteMessage.compose(QuoteMessage.Quote(QuoteMessage.From.Orbit, "  "), "\u67e5\u5929\u6c14"))
    }

    @Test fun longQuotesAreClipped() {
        val long = "\u5b57".repeat(QuoteMessage.MAX_CHARS + 50)
        val clipped = QuoteMessage.clip(long)
        assertEquals(QuoteMessage.MAX_CHARS + 1, clipped.length)
        assertTrue(clipped.endsWith("…"))
        assertEquals("\u77ed\u7684", QuoteMessage.clip("  \u77ed\u7684 \n"))
        val sent = QuoteMessage.compose(QuoteMessage.Quote(QuoteMessage.From.Orbit, long), "\u8fd9\u6bb5\u592a\u957f\u4e86")
        assertEquals(clipped, QuoteMessage.parse(sent).quote?.text)
    }

    @Test fun parsesBackWhatWasComposed() {
        val p = QuoteMessage.parse(QuoteMessage.compose(orbit, "\u90a3\u8981\u5e26\u4f1e\u5417"))
        assertEquals(orbit, p.quote)
        assertEquals("\u90a3\u8981\u5e26\u4f1e\u5417", p.words)
        val blank = QuoteMessage.parse(QuoteMessage.compose(QuoteMessage.Quote(QuoteMessage.From.You, "a\n\nb"), "c"))
        assertEquals("a\n\nb", blank.quote?.text)
        assertEquals("c", blank.words)
    }

    // \u65e7\u5bf9\u8bdd\u91cc\u7684\u8bdd\u6ca1\u6709\u5f15\u7528\u90a3\u4e00\u884c:\u539f\u6837\u663e\u793a;\u4ee5\u300c>\u300d\u5f00\u5934\u7684\u666e\u901a\u8bdd\u4e5f\u4e0d\u5f53\u6210\u5f15\u7528
    @Test fun oldMessagesHaveNoQuote() {
        assertNull(QuoteMessage.parse("\u67e5\u5929\u6c14").quote)
        assertEquals("\u67e5\u5929\u6c14", QuoteMessage.parse("\u67e5\u5929\u6c14").words)
        assertNull(QuoteMessage.parse("> \u8fd9\u53e5\u662f\u6211\u81ea\u5df1\u5199\u7684\n\u540e\u9762").quote)
        assertEquals("> \u8fd9\u53e5\u662f\u6211\u81ea\u5df1\u5199\u7684\n\u540e\u9762", QuoteMessage.words("> \u8fd9\u53e5\u662f\u6211\u81ea\u5df1\u5199\u7684\n\u540e\u9762"))
    }

    // \u5b58\u4e0b\u7684\u8f6e\u6b21\u539f\u6837\u5e26\u7740\u5f15\u7528;\u7ed9\u6a21\u578b\u7684\u4e0a\u6587\u91cc\u4e5f\u770b\u5f97\u51fa\u5f15\u7684\u662f\u4ec0\u4e48
    @Test fun storedTurnsKeepTheQuote() {
        val goal = QuoteMessage.compose(orbit, "\u90a3\u8981\u5e26\u4f1e\u5417")
        val context = (Conversation.context(listOf(Turn(goal, "\u8981\u5e26", "succeeded")))!!.parts.single() as Part.Text).text
        assertTrue(context.contains("[Quoting your earlier reply]"))
        assertTrue(context.contains("\u660e\u5929\u4e0a\u5348\u6709\u5c0f\u96e8"))
    }
}
