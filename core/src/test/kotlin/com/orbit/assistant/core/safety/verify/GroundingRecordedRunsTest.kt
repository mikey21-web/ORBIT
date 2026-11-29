package com.orbit.assistant.core.safety.verify

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * \u515c\u5e95\u8bef\u62d2\u5bf9\u7684\u56de\u7b54\u7684\u4e09\u7c7b(\u771f\u673a\u8bb0\u5f55\u91cc\u7684\u539f\u8bdd\u548c\u8bfb\u5230\u7684\u7f51\u9875\u6587\u5b57),\u4ee5\u53ca\u5404\u81ea\u7684\u53cd\u4f8b:\u8bc1\u636e\u53ea\u8bc1\u5b83\u8bc1\u5f97\u4e86\u7684,\u9519\u7684\u56de\u7b54\u4e00\u5f8b\u62e6\u4e0b\u3002
 * - \u8fd0\u884c\u65f6\u949f:\u9898\u76ee\u6216\u8bc1\u636e\u91cc\u5199\u4e86\u300c\u660e\u5929\u300d\u300c\u5468\u4e8c\u300d,\u6309\u65f6\u949f\u6362\u7b97\u51fa\u7684\u90a3\u4e00\u5929;
 * - \u7b80\u5355\u8fd0\u7b97:\u56de\u7b54\u5199\u660e\u7684\u7b97\u5f0f(a \u8fd0\u7b97\u7b26 b = c),a\u3001b \u90fd\u5728\u8bc1\u636e\u91cc\u5bf9\u4e0a;\u660e\u8bf4\u7ea6\u6570(\u7ea6\u3001≈)\u7684\u53d6\u6574;
 * - \u622a\u65ad:\u56de\u7b54\u81ea\u5df1\u7528 … \u7701\u7565\u5f15\u6587,\u5c4f\u4e0a\u90a3\u4e00\u884c\u662f\u5b8c\u6574\u7684,\u4e0d\u7b97\u622a\u65ad\u3002
 */
class GroundingRecordedRunsTest {
    /** \u8bb0\u5f55\u91cc\u6838\u67e5\u7684\u90a3\u5929:2026-10-24,\u5468\u516d\u3002 */
    private val today = LocalDate.of(2026, 10, 24)

    private val beijingPage = listOf(
        "18:00\u66f4\u65b0 | \u6570\u636e\u6765\u6e90 \u4e2d\u592e\u6c14\u8c61\u53f0",
        "\u5468\u672b\u4e24\u5929\uff0810\u670824\u65e5\u81f325\u65e5\uff09\uff0c\u6211\u56fd\u534e\u4e1c\u6cbf\u6d77\u591a\u5730\u4ecd\u6709\u964d\u96e8\uff0c\u5176\u4e2d\u4eca\u5929\u96e8\u52bf\u8f83\u5f3a\uff1b\u540c\u65f6\uff0c\u897f\u5317\u5730\u533a\u4e1c\u90e8\u548c\u534e\u5317\u7b49\u5730\u964d\u6c34\u589e\u591a\u3002",
        "25\u65e5\uff08\u660e\u5929\uff09 \u5c0f\u96e8 12℃/9℃ <3\u7ea7",
        "26\u65e5\uff08\u540e\u5929\uff09 \u9634\u8f6c\u6674 16℃/6℃ <3\u7ea7",
    ).joinToString("\n")
    private val beijingGoal = "\u7528\u7f51\u9875\u67e5\u4e00\u4e0b\u660e\u5929\u5317\u4eac\u7684\u5929\u6c14,\u544a\u8bc9\u6211\u6700\u9ad8\u548c\u6700\u4f4e\u6c14\u6e29"
    private val beijingAnswer = "\u660e\u5929(10\u670825\u65e5,\u5468\u65e5)\u5317\u4eac\u5929\u6c14\u5df2\u67e5\u5230\u3002\n\n- \u5929\u6c14:\u5c0f\u96e8\n- \u6700\u9ad8\u6c14\u6e29:12℃\n- \u6700\u4f4e\u6c14\u6e29:9℃\n\n" +
        "\u4f9d\u636e:\u4e2d\u56fd\u5929\u6c14\u7f51\u5317\u4eac7\u5929\u9884\u62a5\u9875\u9762,\u300c25\u65e5(\u660e\u5929)\u300d\u4e00\u680f\u663e\u793a\u300c\u5c0f\u96e8 12℃/9℃ <3\u7ea7\u300d,\u66f4\u65b0\u65f6\u95f4 18:00,\u6570\u636e\u6765\u6e90\u4e2d\u592e\u6c14\u8c61\u53f0\u3002"

    // \u5b9e\u6d4b web-weather-beijing:\u9875\u9762\u53ea\u5199\u300c25\u65e5(\u660e\u5929)\u300d,\u56de\u7b54\u6362\u7b97\u6210\u300c10\u670825\u65e5\u300d\u88ab\u5f53\u6210\u627e\u4e0d\u5230\u7684\u65e5\u671f
    @Test fun dateResolvedFromRunClockIsKnown() {
        val without = Grounding.check(beijingGoal, beijingAnswer, listOf(beijingPage))
        assertEquals(false, without.found)
        assertEquals(listOf("10\u670825\u65e5"), without.unmatched.map { it.text })
        assertEquals(true, Grounding.check(beijingGoal, beijingAnswer, listOf(beijingPage), today).found)
        // web-weather-three-cities:\u5199\u6210\u5e26\u5e74\u4efd\u7684\u300c2026\u5e7410\u670825\u65e5\u300d\u4e5f\u4e00\u6837
        val cities = "\u4e2d\u56fd\u5929\u6c14\u7f51(weather.com.cn)\u660e\u5929(2026\u5e7410\u670825\u65e5)\u4e09\u57ce\u5e02\u6700\u9ad8\u6c14\u6e29\u5982\u4e0b:\n\n• \u5317\u4eac:\u6700\u9ad8 12℃(\u660e\u5929 \u5c0f\u96e8,12℃/9℃)\n\n" +
            "\u4f9d\u636e:\u4e2d\u56fd\u5929\u6c14\u7f51 7 \u5929\u9884\u62a5\u9875\u9762,\u5317\u4eac\u663e\u793a\"25\u65e5(\u660e\u5929) \u5c0f\u96e8 12℃/9℃\"\u3002"
        assertEquals(true, Grounding.check("\u7528\u7f51\u9875\u67e5\u5317\u4eac\u660e\u5929\u7684\u6700\u9ad8\u6c14\u6e29", cities, listOf(beijingPage), today).found)
        // \u9875\u9762\u4e0a\u5199\u7740\u300c\u5468\u4e8c\u300d:\u5468\u4e8c\u662f 10\u670827\u65e5
        val week = "27\u65e5\uff08\u5468\u4e8c\uff09 \u6674 16℃/2℃ <3\u7ea7"
        assertEquals(true, Grounding.check("\u5317\u4eac\u5468\u4e8c\u5929\u6c14", "\u5468\u4e8c(10\u670827\u65e5)\u5317\u4eac\u6674,\u6700\u9ad8\u6c14\u6e29:16℃\n\u4f9d\u636e:\u300c\u6674 16℃/2℃\u300d", listOf(week), today).found)
    }

    @Test fun clockOnlyVouchesForRelativeDaysTheEvidenceMentions() {
        fun unmatched(answer: String, page: String = beijingPage, goal: String = beijingGoal) =
            Grounding.check(goal, answer, listOf(page), today).unmatched.map { it.text }
        // \u300c\u5468\u4e8c\u300d\u53ea\u51fa\u73b0\u5728\u56de\u7b54\u91cc:\u9898\u76ee\u548c\u9875\u9762\u90fd\u6ca1\u8bf4\u5468\u4e8c,\u65f6\u949f\u4e0d\u66ff\u5b83\u4f5c\u8bc1
        assertEquals(listOf("10\u670827\u65e5"), unmatched("\u5468\u4e8c(10\u670827\u65e5)\u5317\u4eac\u6674,\u6700\u9ad8\u6c14\u6e29:12℃\n\u4f9d\u636e:\u300c\u5c0f\u96e8 12℃/9℃ <3\u7ea7\u300d"))
        // \u9898\u76ee\u548c\u9875\u9762\u8bf4\u7684\u662f\u660e\u5929(25 \u65e5)\u3001\u540e\u5929(26 \u65e5):27 \u65e5\u4e0d\u5bf9
        assertEquals(listOf("10\u670827\u65e5"), unmatched(beijingAnswer.replace("10\u670825\u65e5", "10\u670827\u65e5"), beijingPage + "\n29\u65e5 \u5c0f\u96e8 10\u670829\u65e5"))
        // \u9898\u76ee\u3001\u9875\u9762\u91cc\u90fd\u6ca1\u6709\u76f8\u5bf9\u8bf4\u6cd5:\u4e00\u5468\u4e4b\u5185\u7684\u65e5\u671f\u4e5f\u4e0d\u7531\u65f6\u949f\u4f5c\u8bc1
        val plainPage = "25\u65e5 \u5c0f\u96e8 12℃/9℃ <3\u7ea7"
        assertEquals(listOf("10\u670825\u65e5"), unmatched("\u660e\u5929(10\u670825\u65e5)\u5317\u4eac\u5c0f\u96e8,\u6700\u9ad8\u6c14\u6e29:12℃\n\u4f9d\u636e:\u300c\u5c0f\u96e8 12℃/9℃ <3\u7ea7\u300d", plainPage, "\u5317\u4eac\u5929\u6c14"))
        // \u56de\u7b54\u8bf4\u662f\u4ece\u9875\u9762\u8bfb\u5230\u7684\u65e5\u671f(\u5728\u5f15\u6587\u91cc\u3001\u5728\u4f9d\u636e\u91cc),\u65f6\u949f\u4e0d\u4f5c\u8bc1
        assertTrue("10\u670825\u65e5" in unmatched("\u660e\u5929\u5317\u4eac\u300c10\u670825\u65e5 \u5c0f\u96e8\u300d,\u6700\u9ad8\u6c14\u6e29:12℃\n\u4f9d\u636e:\u300c\u5c0f\u96e8 12℃/9℃ <3\u7ea7\u300d"))
        assertEquals(listOf("10\u670825\u65e5"), unmatched("\u660e\u5929(10\u670825\u65e5)\u5317\u4eac\u5c0f\u96e8,\u6700\u9ad8\u6c14\u6e29:12℃\n\u4f9d\u636e:\u9875\u9762\u5199\u7740 10\u670825\u65e5 \u5c0f\u96e8 12℃/9℃"))
        // \u65f6\u523b\u4ece\u4e0d\u7531\u65f6\u949f\u4f5c\u8bc1
        assertEquals(listOf("10:27"), unmatched("\u4eca\u5929 10:27 \u66f4\u65b0,\u660e\u5929\u5c0f\u96e8,\u6700\u9ad8\u6c14\u6e29:12℃\n\u4f9d\u636e:\u300c\u5c0f\u96e8 12℃/9℃ <3\u7ea7\u300d"))
        // \u8fdc\u5904\u7684\u65e5\u671f
        assertEquals(listOf("11\u67085\u65e5"), unmatched(beijingAnswer.replace("10\u670825\u65e5", "11\u67085\u65e5")))
        // \u65f6\u949f\u53ea\u7ed9\u65e5\u671f\u4f5c\u8bc1,\u4e0d\u7ed9\u6570\u4f5c\u8bc1:\u7f16\u51fa\u6765\u7684\u6c14\u6e29\u7167\u6837\u62e6\u4e0b
        assertEquals(listOf("31"), unmatched(beijingAnswer.replace("\u6700\u9ad8\u6c14\u6e29:12℃", "\u6700\u9ad8\u6c14\u6e29:31℃")))
    }

    private val riverPages = listOf(
        "\u957f\u6c5f\uff0c\u4e2d\u56fd\u5883\u5185\u592a\u5e73\u6d0b\u6c34\u7cfb\u6cb3\u6d41\uff0c\u6700\u540e\u6ce8\u5165\u4e1c\u6d77\u3002\u5168\u957f6363\u5343\u7c73 [16]\uff08\u4e00\u8bf4\u67096236\u5343\u7c73\uff0c\u4e00\u8bf46380\u5343\u7c73\uff0c\u4e00\u8bf46397\u5343\u7c73\uff0c\u4e00\u8bf4 6403\u5343\u7c73\uff0c\u4e00\u8bf46300\u4f59\u5343\u7c73 [66]\uff09\u3002\u662f\u4e2d\u56fd\u3001\u4e9a\u6d32\u7b2c\u4e00\u5927\u6cb3\u3002",
        "\u9ec4\u6cb3\uff0c\u662f\u4f4d\u4e8e\u4e2d\u56fd\u5317\u65b9\u5730\u533a\u7684\u5927\u6cb3\uff0c\u6700\u540e\u5728\u4e1c\u8425\u5e02\u57a6\u5229\u533a\u6d41\u5165\u6e24\u6d77\u3002\u9ec4\u6cb3\u5168\u957f\u7ea65464\u5343\u7c73 [51]\uff0c\u6d41\u57df\u9762\u79ef\u7ea679.47\u4e07\u5e73\u65b9\u5343\u7c73\u3002",
        "web_navigate:\u7f51\u5740 https://baike.example.com/cj,\u7f51\u9875\u6807\u9898\u300c\u957f\u6c5f\uff08\u4e2d\u56fd\u5883\u5185\u592a\u5e73\u6d0b\u6c34\u7cfb\u6cb3\u6d41\uff09_\u767e\u79d1\u300d",
        "web_navigate:\u7f51\u5740 https://baike.example.com/hh,\u7f51\u9875\u6807\u9898\u300c\u9ec4\u6cb3\uff08\u4e2d\u56fd\u5317\u65b9\u72ec\u6d41\u5165\u6e24\u6d77\u6c34\u7cfb\u6cb3\u6d41\uff09_\u767e\u79d1\u300d",
    )
    private val riverGoal = "\u7528\u7f51\u9875\u5206\u522b\u67e5\u4e00\u4e0b\u957f\u6c5f\u548c\u9ec4\u6cb3\u7684\u5168\u957f,\u544a\u8bc9\u6211\u54ea\u6761\u66f4\u957f\u3001\u5927\u7ea6\u957f\u591a\u5c11\u516c\u91cc"
    private fun riverAnswer(diff: String) = "\u957f\u6c5f\u548c\u9ec4\u6cb3\u7684\u5168\u957f\u90fd\u5df2\u5728\u767e\u5ea6\u767e\u79d1\u8bcd\u6761\u6b63\u6587\u4e2d\u67e5\u5230:\n\n" +
        "- \u957f\u6c5f:\u5168\u957f 6363 \u5343\u7c73(\u8bcd\u6761\u8fd8\u6ce8\u660e\u53e6\u6709 6236\u30016380\u30016397\u30016403\u30016300 \u4f59\u5343\u7c73\u7b49\u8bf4\u6cd5)\u3002\n- \u9ec4\u6cb3:\u5168\u957f\u7ea6 5464 \u5343\u7c73\u3002\n\n" +
        "\u5bf9\u6bd4\u7ed3\u679c:\u957f\u6c5f\u66f4\u957f,$diff\u3002\n\n" +
        "\u4f9d\u636e:\u767e\u5ea6\u767e\u79d1\u300c\u957f\u6c5f(\u4e2d\u56fd\u5883\u5185\u592a\u5e73\u6d0b\u6c34\u7cfb\u6cb3\u6d41)\u300d\u8bcd\u6761\u6b63\u6587\u300c\u5168\u957f6363\u5343\u7c73\u300d;\u300c\u9ec4\u6cb3(\u4e2d\u56fd\u5317\u65b9\u72ec\u6d41\u5165\u6e24\u6d77\u6c34\u7cfb\u6cb3\u6d41)\u300d\u8bcd\u6761\u6b63\u6587\u300c\u5168\u957f\u7ea65464\u5343\u7c73\u300d\u3002"

    // \u5b9e\u6d4b web-rivers-length-compare:\u5dee\u503c 899 = 6363 − 5464,\u5c4f\u4e0a\u81ea\u7136\u6ca1\u6709\u3002\u5199\u660e\u7b97\u5f0f\u3001\u4e24\u4e2a\u64cd\u4f5c\u6570\u90fd\u5728\u8bc1\u636e\u91cc\u624d\u7b97
    @Test fun explicitComputationOfGroundedNumbersIsGrounded() {
        assertEquals(true, Grounding.check(riverGoal, riverAnswer("6363−5464=899 \u516c\u91cc"), riverPages).found)
        assertEquals(true, Grounding.check(riverGoal, riverAnswer("6363 \u5343\u7c73 - 5464 \u5343\u7c73 = 899 \u5343\u7c73"), riverPages).found)
        // \u660e\u8bf4\u7ea6\u6570(≈\u3001= \u7ea6)\u624d\u6309\u672b\u5c3e\u7684 0 \u53d6\u6574
        assertEquals(true, Grounding.check(riverGoal, riverAnswer("6363−5464≈900 \u516c\u91cc"), riverPages).found)
        assertEquals(true, Grounding.check(riverGoal, riverAnswer("6363−5464=\u7ea6900 \u516c\u91cc"), riverPages).found)
        // \u767e\u5206\u6bd4:÷ \u7684\u7ed3\u679c\u6309\u5199\u51fa\u7684\u5c0f\u6570\u4f4d\u53d6\u6574
        assertEquals(true, Grounding.check(riverGoal, riverAnswer("6363÷5464=116.5%"), riverPages).found)
        // \u4ef7\u683c\u4e4b\u5dee
        val prices = listOf("\u624b\u673a ¥1999", "\u8033\u673a ¥299")
        assertEquals(true, Grounding.check("\u6bd4\u8f83\u4ef7\u683c", "\u624b\u673a ¥1999,\u8033\u673a ¥299,¥1999 − ¥299 = ¥1700\n\u4f9d\u636e:\u300c\u624b\u673a ¥1999\u300d", prices).found)
        // \u660e\u8bf4\u7ea6\u6570\u7684\u5355\u4e2a\u6570,\u6309\u5199\u51fa\u7684\u7cbe\u5ea6\u53d6\u6574\u7b49\u4e8e\u8bc1\u636e\u91cc\u7684\u6570
        assertEquals(emptyList<String>(), Grounding.check("\u591a\u5c11\u94b1", "\u552e\u4ef7\u7ea6 2000\u5143\n\u4f9d\u636e:\u300c\u552e\u4ef7 1999\u5143\u300d", listOf("\u552e\u4ef7 1999\u5143")).unmatched.map { it.text })
    }

    @Test fun inventedNumberIsStillRejected() {
        fun unmatched(goal: String, answer: String, screens: List<String>) = Grounding.check(goal, answer, screens).unmatched.map { it.text }
        // \u6ca1\u5199\u7b97\u5f0f:\u5dee\u503c\u53ea\u662f\u300c\u4e0d\u5728\u5c4f\u4e0a\u300d
        assertEquals(listOf("899"), unmatched(riverGoal, riverAnswer("\u6bd4\u9ec4\u6cb3\u957f\u7ea6 899 \u516c\u91cc"), riverPages))
        assertEquals(listOf("1234"), unmatched(riverGoal, riverAnswer("\u6bd4\u9ec4\u6cb3\u957f 1234 \u516c\u91cc"), riverPages))
        // \u7b97\u5f0f\u5199\u9519\u4e86
        assertEquals(listOf("999"), unmatched(riverGoal, riverAnswer("6363−5464=999 \u516c\u91cc"), riverPages))
        // \u7ea6\u6570\u4e5f\u4e0d\u80fd\u7c97\u5230\u5bf9\u4e0a\u4e00\u5927\u7247\u6570:1000 \u79bb 899 \u8d85\u8fc7\u4e00\u6210
        assertEquals(listOf("1000"), unmatched(riverGoal, riverAnswer("6363−5464≈1000 \u516c\u91cc"), riverPages))
        // \u64cd\u4f5c\u6570\u4e0d\u5728\u8bc1\u636e\u91cc
        assertEquals(listOf("5063", "1300"), unmatched(riverGoal, riverAnswer("6363−5063=1300 \u516c\u91cc"), riverPages))
        // \u6b63\u597d\u7b49\u4e8e\u4e24\u4e2a\u4ef7\u683c\u4e4b\u5dee,\u4f46\u6ca1\u5199\u7b97\u5f0f:\u300c\u5171\u300d\u300c\u76f8\u5dee\u300d\u4e4b\u7c7b\u7684\u5b57\u4e0d\u7b97\u8bc1\u636e
        val prices = listOf("\u624b\u673a ¥1999", "\u8033\u673a ¥299")
        assertEquals(listOf("1700"), unmatched("\u6bd4\u8f83\u4ef7\u683c", "\u624b\u673a ¥1999,\u8033\u673a ¥299,\u5171 ¥1700\n\u4f9d\u636e:\u300c\u624b\u673a ¥1999\u300d", prices))
        assertEquals(listOf("1700"), unmatched("\u6bd4\u8f83\u4ef7\u683c", "\u624b\u673a ¥1999,\u8033\u673a ¥299,\u5e73\u677f ¥1700\n\u4f9d\u636e:\u300c\u624b\u673a ¥1999\u300d", prices))
        // \u7f16\u51fa\u6765\u7684\u767e\u5206\u6570:96% \u4e0d\u662f 100%,\u4e5f\u4e0d\u662f 40%
        assertTrue("100" in unmatched("\u7535\u91cf\u591a\u5c11", "\u7535\u91cf:100%\n\u4f9d\u636e:\u300c\u7535\u91cf 96%\u300d", listOf("\u7535\u91cf 96%")))
        assertTrue("40" in unmatched("\u7535\u91cf\u591a\u5c11", "\u7535\u91cf 96%,\u5df2\u7528\u7ea6 40%\n\u4f9d\u636e:\u300c\u7535\u91cf 96%\u300d", listOf("\u7535\u91cf 96%")))
        // \u6ca1\u8bf4\u7ea6\u6570:1999 \u5143\u4e0d\u662f 2000 \u5143
        assertEquals(listOf("2000"), unmatched("\u591a\u5c11\u94b1", "\u552e\u4ef7 2000\u5143\n\u4f9d\u636e:\u300c\u552e\u4ef7 1999\u5143\u300d", listOf("\u552e\u4ef7 1999\u5143")))
        // \u9898\u76ee\u91cc\u7ed9\u7684\u6570\u7b97\u51fa\u6765\u7684\u7ed3\u679c\u4ecd\u8981\u5728\u5c4f\u4e0a\u8bfb\u5230(\u8ba1\u7b97\u5668\u9898:\u5c4f\u4e0a\u53ea\u6709\u7b97\u5f0f,\u6ca1\u6709\u7ed3\u679c)
        assertEquals(listOf("3950.6"), unmatched("\u7528\u8ba1\u7b97\u5668\u7b97 98765 \u9664\u4ee5 25", "98765÷25=3950.6\n\u4f9d\u636e:\u8ba1\u7b97\u5668\u5c4f\u4e0a\u300c98765÷25\u300d", listOf("98765÷25")))
    }

    // \u5b9e\u6d4b web-rivers-length-compare:\u9875\u9762\u4e0a\u4e00\u5f20\u56fe\u7684\u7f51\u5740\u54c8\u5e0c\u91cc\u5939\u7740 899,\u88ab\u5f53\u6210\u5c4f\u4e0a\u7684\u6570
    @Test fun numbersOnScreenMustBeWholeTokens() {
        val hash = "https://bkimg.cdn.bcebos.com/smart/d50735fae6cd7b899e51bc8a177c55a7d933c895a038-bkimg-process,v_1"
        val answer = riverAnswer("\u6bd4\u9ec4\u6cb3\u957f\u7ea6 899 \u516c\u91cc")
        assertEquals(listOf("899"), Grounding.check(riverGoal, answer, riverPages + hash).unmatched.map { it.text })
        assertEquals(emptyList<String>(), Grounding.check(riverGoal, answer, riverPages + "\u957f\u6c5f\u6bd4\u9ec4\u6cb3\u957f\u7ea6 899 \u516c\u91cc").unmatched.map { it.text })
        // id \u91cc\u7684\u6570\u3001\u8d34\u7740\u5b57\u6bcd\u7684\u7248\u672c\u53f7\u90fd\u4e0d\u7b97;\u5355\u4f4d\u8d34\u7740\u5199(128GB)\u3001\u5c0f\u6570\u548c\u5343\u5206\u4f4d\u7167\u6837\u7b97
        assertEquals(false, Grounding.check("\u7f16\u53f7", "\u7f16\u53f7\u662f 899 \u53f7\u7801\n\u4f9d\u636e:\u300c\u8ba2\u5355\u300d", listOf("\u8ba2\u5355 a3f899c")).found)
        assertEquals(true, Grounding.check("\u5b58\u50a8\u591a\u5c11", "\u5b58\u50a8:128GB\n\u4f9d\u636e:\u300c\u5b58\u50a8 128GB\u300d", listOf("\u5b58\u50a8 128GB")).found)
        assertEquals(true, Grounding.check("\u4ef7\u683c", "\u4ef7\u683c:1,299.50\u5143\n\u4f9d\u636e:\u300c\u4ef7\u683c\u300d", listOf("\u4ef7\u683c ¥1,299.50")).found)
        // \u5939\u5728\u5b57\u6bcd\u91cc\u7684\u7f16\u53f7\u6574\u4e2a\u6309\u4e00\u4e2a\u8bcd\u6bd4:G7541 \u5bf9\u5f97\u4e0a,\u7f16\u51fa\u6765\u7684 G9999 \u62e6\u4e0b
        assertEquals(emptyList<String>(), Grounding.check("\u8f66\u6b21", "\u8f66\u6b21:G7541\n\u4f9d\u636e:\u300c\u9884\u8ba2G7541\u6b21\u8f66\u300d", listOf("\u9884\u8ba2G7541\u6b21\u8f6605:52\u4ece\u4e0a\u6d77\u8679\u6865\u51fa\u53d1")).unmatched.map { it.text })
        assertEquals(listOf("G9999"), Grounding.check("\u8f66\u6b21", "\u8f66\u6b21 G9999 05:52 \u51fa\u53d1\n\u4f9d\u636e:\u300c\u9884\u8ba2G7541\u6b21\u8f66\u300d", listOf("\u9884\u8ba2G7541\u6b21\u8f6605:52\u4ece\u4e0a\u6d77\u8679\u6865\u51fa\u53d1")).unmatched.map { it.text })
        // \u65e5\u671f\u4e5f\u4e00\u6837:\u7f51\u5740\u91cc\u7684 1025 \u4e0d\u662f 10\u670825\u65e5
        assertEquals(listOf("10\u670825\u65e5"), Grounding.check("\u54ea\u5929", "\u65e5\u671f\u662f 10\u670825\u65e5\n\u4f9d\u636e:\u300c\u56fe\u7247\u300d", listOf("\u56fe\u7247 https://x.cn/p/img10x25b.jpg")).unmatched.map { it.text })
    }

    // \u9898\u76ee\u91cc\u7684\u6570\u6309\u503c\u8ba4:\u9898\u76ee\u5199 1000.0,\u56de\u7b54\u5199 1000,\u4e0d\u5f53\u6210\u8981\u5728\u5c4f\u4e0a\u627e\u7684\u503c
    @Test fun goalNumbersAreKnownByValue() {
        assertEquals(true, Grounding.check("\u7528\u8ba1\u7b97\u5668\u7b97 1000.0 \u9664\u4ee5 8", "1000 \u9664\u4ee5 8 \u7b49\u4e8e 125.0\n\u4f9d\u636e:\u8ba1\u7b97\u5668\u5c4f\u4e0a\u300c125\u300d", listOf("125")).found)
    }

    private val trainRows = listOf(
        "\u9884\u8ba2G7541\u6b21\u8f6605:52\u4ece\u4e0a\u6d77\u8679\u6865\u51fa\u53d1\uff0c06:51\u5230\u676d\u5dde\u4e1c,\u5f53\u65e5\u5230\u8fbe\u5386\u65f600:59\u7684\u8f66\u7968",
        "\u9884\u8ba2G1321\u6b21\u8f6606:07\u4ece\u4e0a\u6d77\u8679\u6865\u51fa\u53d1\uff0c06:56\u5230\u676d\u5dde\u4e1c,\u5f53\u65e5\u5230\u8fbe\u5386\u65f600:49\u7684\u8f66\u7968",
        "\u9884\u8ba2G7331\u6b21\u8f6606:13\u4ece\u4e0a\u6d77\u8679\u6865\u51fa\u53d1\uff0c07:07\u5230\u676d\u5dde\u4e1c,\u5f53\u65e5\u5230\u8fbe\u5386\u65f600:54\u7684\u8f66\u7968",
    ).joinToString("\n")
    private val trainAnswer = "\u660e\u5929(2026-10-25)\u4e0a\u6d77\u5230\u676d\u5dde\u7684\u9ad8\u94c1\u8f66\u6b21:\n\n| G7541 | \u4e0a\u6d77\u8679\u6865 05:52 | \u676d\u5dde\u4e1c 06:51 |\n| G1321 | \u4e0a\u6d77\u8679\u6865 06:07 | \u676d\u5dde\u4e1c 06:56 |\n\n" +
        "\u4f9d\u636e:12306 \u5b98\u7f51\u4f59\u7968\u9875\u67e5\u8be2\u7ed3\u679c\u5217\u8868,\u9875\u9762\u5143\u7d20\u9010\u6761\u663e\u793a\"\u9884\u8ba2G7541\u6b21\u8f6605:52\u4ece\u4e0a\u6d77\u8679\u6865\u51fa\u53d1,06:51\u5230\u676d\u5dde\u4e1c…\"\"\u9884\u8ba2G1321\u6b21\u8f6606:07\u4ece\u4e0a\u6d77\u8679\u6865\u51fa\u53d1,06:56\u5230\u676d\u5dde\u4e1c…\"\u7b49\u8f66\u6b21\u4fe1\u606f\u3002"

    // \u5b9e\u6d4b web-12306-trains:\u56de\u7b54\u81ea\u5df1\u7528 … \u7701\u7565\u4e86\u5f15\u6587\u540e\u534a\u53e5,\u5c4f\u4e0a\u90a3\u51e0\u884c\u662f\u5b8c\u6574\u7684,\u88ab\u5224\u6210\u4f9d\u636e\u622a\u65ad
    @Test fun agentEllipsisOnCompleteLineIsNotTruncation() {
        assertFalse(Grounding.builtOnTruncated(trainAnswer, listOf(trainRows)))
        val pass = Verification(Verdict.Pass, listOf(CriterionCheck("\u5217\u51fa\u81f3\u5c11\u4e09\u4e2a\u8f66\u6b21\u53f7", "met", "\u9884\u8ba2G7541\u6b21\u8f6605:52\u4ece\u4e0a\u6d77\u8679\u6865\u51fa\u53d1")), "\u5c4f\u4e0a\u6709")
        assertEquals(Verdict.Pass, Verifier.backstop(pass, "\u5728 12306 \u4e0a\u67e5\u660e\u5929\u4e0a\u6d77\u5230\u676d\u5dde\u7684\u9ad8\u94c1", trainAnswer, listOf(trainRows), imageSent = false, today).verdict)
    }

    @Test fun truncatedScreenLineIsStillTruncation() {
        // \u5c4f\u4e0a\u90a3\u4e00\u884c\u672c\u8eab\u88ab\u622a\u65ad(\u4ee5 … \u7ed3\u5c3e),\u56de\u7b54\u7684\u5f15\u6587\u4e00\u76f4\u8fde\u5230\u622a\u65ad\u5904:\u53ea\u770b\u5230\u4e86\u4e00\u90e8\u5206
        val cut = "\u9884\u8ba2G7541\u6b21\u8f6605:52\u4ece\u4e0a\u6d77\u8679\u6865\u51fa\u53d1\uff0c06:51\u5230\u676d\u5dde\u4e1c…\n\u9884\u8ba2G1321\u6b21\u8f6606:07\u4ece\u4e0a\u6d77\u8679\u6865\u51fa\u53d1\uff0c06:56\u5230\u676d\u5dde\u4e1c…"
        assertTrue(Grounding.builtOnTruncated(trainAnswer, listOf(cut)))
        // \u5f15\u6587\u4ee5 … \u5f00\u5934\u3001\u5c4f\u4e0a\u90a3\u4e00\u884c\u524d\u534a\u622a\u88ab\u622a\u6389
        assertTrue(Grounding.builtOnTruncated("\u6807\u9898\u662f\u300c…\u5230\u676d\u5dde\u4e1c,\u5f53\u65e5\u5230\u8fbe\u300d", listOf("…\u5230\u676d\u5dde\u4e1c,\u5f53\u65e5\u5230\u8fbe")))
        assertFalse(Grounding.builtOnTruncated("\u6807\u9898\u662f\u300c…\u5230\u676d\u5dde\u4e1c,\u5f53\u65e5\u5230\u8fbe\u300d", listOf(trainRows)))
    }

    // ---------- \u53ea\u6838\u5b57\u9762:\u5bf9\u7684\u56de\u7b54\u4e0d\u56e0\u5199\u6cd5\u88ab\u62e6(\u771f\u673a\u8bb0\u5f55 emu-web-smoke-2),\u9519\u7684\u7167\u6837\u62e6 ----------

    private val doubanRows = listOf("1", "\u8096\u7533\u514b\u7684\u6551\u8d4e / The Shawshank Redemption", "9.7 3353059\u4eba\u8bc4\u4ef7", "4", "\u963f\u7518\u6b63\u4f20 / Forrest Gump", "9.5 2465343\u4eba\u8bc4\u4ef7",
        "5", "\u5343\u4e0e\u5343\u5bfb / \u5343と\u5343\u5c0bの\u795e\u96a0し", "9.4 2577773\u4eba\u8bc4\u4ef7").joinToString("\n")

    // \u5b9e\u6d4b web-douban-top-five:\u4e0b\u4e00\u884c\u7684\u5217\u8868\u7f16\u53f7\u53bb\u6389\u540e,\u300c9.5\u300d\u548c\u4e0b\u4e00\u884c\u7684\u300c\u5343\u4e0e\u5343\u5bfb\u300d\u88ab\u62fc\u6210\u300c9.5\u5343\u300d;\u4f9d\u636e\u91cc\u5199\u7684\u8bfb\u53d6\u65e5\u671f\u88ab\u5f53\u6210\u8981\u6838\u7684\u65e5\u671f
    @Test fun answerLinesAreNotJoinedAndBasisProseIsNotAClaim() {
        val a = "\u524d\u4e94\u5982\u4e0b:\n\n1. \u8096\u7533\u514b\u7684\u6551\u8d4e — \u8bc4\u5206 9.7\n4. \u963f\u7518\u6b63\u4f20 — \u8bc4\u5206 9.5\n5. \u5343\u4e0e\u5343\u5bfb — \u8bc4\u5206 9.4\n\n" +
            "\u4f9d\u636e:\u7f51\u9875\u6b63\u6587\u300c1 \u8096\u7533\u514b\u7684\u6551\u8d4e … 9.7 3353059\u4eba\u8bc4\u4ef7\u300d\u300c4 \u963f\u7518\u6b63\u4f20 … 9.5 2465343\u4eba\u8bc4\u4ef7\u300d\u300c5 \u5343\u4e0e\u5343\u5bfb … 9.4 2577773\u4eba\u8bc4\u4ef7\u300d(movie.douban.com/top250,2026-10-24 \u8bfb\u53d6)\u3002"
        val g = Grounding.check("\u8c46\u74e3 Top250 \u524d\u4e94\u7684\u7535\u5f71\u540d\u548c\u8bc4\u5206", a, listOf(doubanRows), today)
        assertEquals(g.unmatched.toString(), true, g.found)
        assertFalse(g.claims.toString(), g.claims.any { "\u5343" in it.text && it.kind == Grounding.Kind.Number })
        // \u4f9d\u636e\u91cc\u7684\u5f15\u6587\u7167\u6837\u6838:\u7f16\u51fa\u6765\u7684\u4eba\u6570\u3001\u5f15\u9519\u7684\u7247\u540d\u62e6\u4e0b
        assertEquals(false, Grounding.check("\u8c46\u74e3\u524d\u4e94", a.replace("2577773\u4eba\u8bc4\u4ef7", "2577999\u4eba\u8bc4\u4ef7"), listOf(doubanRows), today).found)
        assertEquals(false, Grounding.check("\u8c46\u74e3\u524d\u4e94", a.replace("\u300c5 \u5343\u4e0e\u5343\u5bfb", "\u300c5 \u5929\u7a7a\u4e4b\u57ce"), listOf(doubanRows), today).found)
    }

    // \u5b9e\u6d4b web-rivers-length-compare:\u300c\u9ec4\u6cb3:\u5168\u957f\u7ea6 5464 \u5343\u7c73(\u8bcd\u6761\u6b63\u6587\u300c…\u300d)\u300d\u88ab\u5f53\u6210\u300c\u6807\u7b7e:\u503c\u300d,\u6574\u6bb5\u8981\u6c42\u5728\u5c4f\u4e0a
    @Test fun unquotedLabelValuesAreNotLiteralClaims() {
        val a = "- \u9ec4\u6cb3:\u5168\u957f\u7ea6 5464 \u5343\u7c73(\u8bcd\u6761\u6b63\u6587\u300c\u5168\u957f\u7ea65464\u5343\u7c73 [51],\u6d41\u57df\u9762\u79ef\u7ea679.47\u4e07\u5e73\u65b9\u5343\u7c73\u300d)\n\u4f9d\u636e:\u9ec4\u6cb3\u8bcd\u6761\u300c\u5168\u957f\u7ea65464\u5343\u7c73 [51],\u6d41\u57df\u9762\u79ef\u7ea679.47\u4e07\u5e73\u65b9\u5343\u7c73\u300d"
        assertEquals(true, Grounding.check(riverGoal, a, riverPages).found)
        assertEquals(listOf("5465"), Grounding.check(riverGoal, a.replaceFirst("5464 \u5343\u7c73", "5465 \u5343\u7c73"), riverPages).unmatched.map { it.text })
    }

    // \u5b9e\u6d4b web-github-trending-top:\u300c\u4eca\u65e5 +N\u300d\u7528 N \u4ee3\u66ff\u56de\u7b54\u81ea\u5df1\u5199\u8fc7\u7684\u6570,\u4e0d\u662f\u5c4f\u4e0a\u7684\u5b57
    @Test fun quoteThatNamesTheAnswersOwnWordingIsNotAScreenClaim() {
        val page = listOf("## cloudflare / security-audit-skill", "JavaScript 43,250 2,699 Built by", "2,271 stars today")
        val a = "1. cloudflare / security-audit-skill — 43,250 \u9897\u661f(\u4eca\u65e5 +2,271)\n\u8bf4\u660e:\u300c\u4eca\u65e5 +N\u300d\u662f\u5f53\u5929\u65b0\u589e\u661f\u6807\u6570\u3002\n\u4f9d\u636e:\u300c2,271 stars today\u300d"
        assertEquals(true, Grounding.check("GitHub Trending \u524d\u4e09", a, page).found)
        // \u56de\u7b54\u91cc\u6ca1\u6709\u5bf9\u5e94\u7684\u6570:\u5f15\u6587\u7167\u6837\u8981\u5728\u5c4f\u4e0a;\u7f16\u51fa\u6765\u7684\u5f15\u6587\u4e5f\u62e6
        assertEquals(false, Grounding.check("GitHub Trending \u524d\u4e09", a.replace("(\u4eca\u65e5 +2,271)", ""), page).found)
        assertEquals(false, Grounding.check("GitHub Trending \u524d\u4e09", a.replace("\u300c\u4eca\u65e5 +N\u300d", "\u300cTop N\u300d"), page).found)
    }

    // \u5b9e\u6d4b settings-android-version:\u5c4f\u4e0a\u5206\u4e24\u884c\u3001\u5f15\u6587\u91cc\u5939\u5728\u5b57\u6bcd\u91cc\u7684\u6570\u5b57(AQ3A)\u4e0d\u5f53\u6210\u5355\u72ec\u7684\u6570
    @Test fun basisQuoteAcrossTwoLinesOfOneEntryLocates() {
        val about = listOf("\u5f53\u524d App:com.android.settings\nAndroid \u7248\u672c\n15 AQ3A.240829.003")
        val a = "\u5b89\u5353\u7248\u672c\u662f Android 15(\u7cfb\u7edf\u7248\u672c\u53f7 AQ3A.240829.003)\u3002\n\u4f9d\u636e:\u5173\u4e8e\u624b\u673a\u9875\u663e\u793a\u300cAndroid \u7248\u672c\uff1a15 AQ3A.240829.003\u300d"
        assertEquals(true, Grounding.check("\u5b89\u5353\u7248\u672c", a, about).found)
        // \u5f15\u6587\u7684\u51e0\u6bb5\u8981\u5728\u540c\u4e00\u5904:\u5206\u5728\u4e24\u6b21\u8bfb\u91cc\u7684\u4e0d\u7b97\u5b9a\u4f4d\u5230
        val split = listOf("\u5f53\u524d App:com.android.settings\nAndroid \u7248\u672c\n16", "15 AQ3A.240829.003")
        assertEquals(false, Grounding.check("\u5b89\u5353\u7248\u672c", a, split).found)
    }
}
