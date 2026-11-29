package com.orbit.assistant.core.safety.verify

import com.orbit.assistant.core.agent.FakeModel
import com.orbit.assistant.core.model.ModelReply
import com.orbit.assistant.core.model.Part
import com.orbit.assistant.core.model.StopReason
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** \u4e0d\u540c\u6a21\u578b\u5199\u56de\u7b54\u3001\u5f15\u539f\u6587\u7684\u683c\u5f0f\u5404\u4e0d\u76f8\u540c:\u6bd4\u5bf9\u524d\u4e24\u8fb9\u7edf\u4e00\u5199\u6cd5,\u5bf9\u7684\u56de\u7b54\u4e0d\u56e0\u683c\u5f0f\u5224\u6210\u300c\u627e\u4e0d\u5230\u300d\u3002 */
class GroundingFormatsTest {
    private val screen = listOf("\u5f53\u524d App:com.example.notes\nJetpack Compose \u5165\u95e8\n\u9605\u8bfb 5.3\u4e07\n\u4ef7\u683c ¥128")

    @Test fun citationStylesAreNotPartOfTheAnswer() {
        val styles = listOf(
            "\u6700\u65b0\u4e00\u7bc7\u662f\u300cJetpack Compose \u5165\u95e8\u300d\uff08@e16\uff09\n\u4f9d\u636e: \u5c4f\u4e0a\u6807\u9898\u300cJetpack Compose \u5165\u95e8\u300d(@e16)",
            "\u6700\u65b0\u4e00\u7bc7\u662f\u300cJetpack Compose \u5165\u95e8\u300d[@e16, @e17]\n\u4f9d\u636e: \u300cJetpack Compose \u5165\u95e8\u300d",
            "\u6700\u65b0\u4e00\u7bc7\u662f“Jetpack Compose \u5165\u95e8”[1]\n\u4f9d\u636e\uff1a“Jetpack Compose \u5165\u95e8”[^1]",
            "\u6700\u65b0\u4e00\u7bc7\u662f Jetpack Compose \u5165\u95e8 @e16\u3002\n\u4f9d\u636e: Jetpack Compose \u5165\u95e8\u30102\u3011",
            // \u5168\u89d2\u5b57\u6bcd\u6570\u5b57\u3001\u5168\u89d2\u5192\u53f7
            "\u6700\u65b0\u4e00\u7bc7\u662f\u300c\uff2a\uff45\uff54\uff50\uff41\uff43\uff4b \uff23\uff4f\uff4d\uff50\uff4f\uff53\uff45 \u5165\u95e8\u300d\n\u4f9d\u636e\uff1a\u300c\uff2a\uff45\uff54\uff50\uff41\uff43\uff4b \uff23\uff4f\uff4d\uff50\uff4f\uff53\uff45 \u5165\u95e8\u300d",
        )
        for (a in styles) assertEquals(a, true, Grounding.found("\u6700\u65b0\u4e00\u7bc7\u662f\u4ec0\u4e48", a, screen))
    }

    @Test fun numbersWithUnitsCompareByValue() {
        assertEquals(true, Grounding.found("\u9605\u8bfb\u91cf\u591a\u5c11", "\u9605\u8bfb 53000\n\u4f9d\u636e: \u9605\u8bfb 5.3\u4e07", screen))
        assertEquals(true, Grounding.found("\u9605\u8bfb\u91cf\u591a\u5c11", "5.3\u4e07\u6b21\u9605\u8bfb\n\u4f9d\u636e: \u300c\u9605\u8bfb 5.3\u4e07\u300d", screen))
        assertEquals(true, Grounding.found("\u591a\u5c11\u94b1", "\u4ef7\u683c 128 \u5143\n\u4f9d\u636e\uff1a\u4ef7\u683c ¥128", screen))
        // \u6570\u4e0d\u5bf9\u7167\u6837\u5bf9\u4e0d\u4e0a
        assertEquals(false, Grounding.found("\u9605\u8bfb\u91cf\u591a\u5c11", "\u9605\u8bfb 6.3\u4e07\n\u4f9d\u636e: \u9605\u8bfb 6.3\u4e07", screen))
        assertEquals(false, Grounding.found("\u591a\u5c11\u94b1", "128.5 \u5143(@e3)\n\u4f9d\u636e: \u4ef7\u683c 128.5", screen))
    }

    /** \u56de\u7b54\u91cc\u6709\u7a7a\u5f15\u53f7(JSON \u7684 ""\u3001\u7a7a\u7684\u300c\u300d):\u4ee5\u524d\u5728\u53d6\u5f15\u6587\u65f6\u629b NoSuchElementException,\u6574\u4e2a\u4efb\u52a1\u300c\u5f02\u5e38\u4e2d\u65ad\u300d\u3002 */
    @Test fun emptyQuotesAreSkipped() {
        // \u591a\u4e00\u4e2a\u7a7a\u5b57\u6bb5\u4e0d\u6539\u53d8\u5224\u65ad\u7ed3\u679c(\u952e\u540d\u672c\u8eab\u7b97\u4e0d\u7b97\u5f15\u6587\u662f\u53e6\u4e00\u56de\u4e8b,\u8fd9\u91cc\u53ea\u6bd4\u6709\u65e0\u7a7a\u5f15\u53f7)
        val withEmpty = "```json\n{\"title\": \"Jetpack Compose \u5165\u95e8\", \"recent\": \"\", \"price\": \"¥128\"}\n```"
        val without = "```json\n{\"title\": \"Jetpack Compose \u5165\u95e8\", \"price\": \"¥128\"}\n```"
        assertEquals(Grounding.found("\u6807\u9898\u548c\u4ef7\u683c", without, screen), Grounding.found("\u6807\u9898\u548c\u4ef7\u683c", withEmpty, screen))
        assertEquals(true, Grounding.found("\u6807\u9898", "\u6807\u9898\u662f\u300cJetpack Compose \u5165\u95e8\u300d,\u6807\u7b7e\u300c\u300d", screen))
        assertEquals(false, Grounding.found("\u4ef7\u683c", "{\"price\": \"¥256\", \"recent\": \"\"}", screen))
    }

    @Test fun refsInQuotesStillMatch() {
        assertTrue(Grounding.quoteInReads("Jetpack Compose \u5165\u95e8 (@e16)", screen))
        assertFalse(Grounding.quoteInReads("Kotlin \u534f\u7a0b (@e16)", screen))
    }

    /** \u7f51\u9875\u6807\u9898\u5728\u5de5\u5177\u7ed3\u679c\u91cc\u3001\u4e0d\u5728\u9875\u9762\u6b63\u6587\u91cc:\u4e5f\u662f\u8bc1\u636e,\u6838\u67e5\u5668\u770b\u5f97\u5230,\u515c\u5e95\u4e5f\u8ba4\u3002 */
    @Test fun toolFactsAreEvidence() = runTest {
        val criteria = Criteria(listOf("\u56de\u7b54\u7ed9\u51fa\u9875\u9762\u7684\u5927\u6807\u9898"), "read", fallback = false)
        val pass = """{"checks": [{"criterion": "\u56de\u7b54\u7ed9\u51fa\u9875\u9762\u7684\u5927\u6807\u9898", "status": "met", "quote": "Example Domain"}], "verdict": "pass", "reason": "\u6807\u9898\u5bf9\u5f97\u4e0a"}"""
        val m = FakeModel(ModelReply(listOf(Part.Text(pass)), StopReason.EndTurn, null))
        val e = Evidence(freshOf("\u5f53\u524d\u7f51\u9875:https://example.com/\n\u8fd9\u4e2a\u57df\u540d\u53ef\u7528\u4e8e\u6587\u6863\u793a\u4f8b"), null,
            ledgerOf(facts = listOf("web_navigate:\u7f51\u5740 https://example.com/,\u7f51\u9875\u6807\u9898\u300cExample Domain\u300d,HTTP \u72b6\u6001 200")), listOf("\u7b2c1\u6b65 web_navigate(https://example.com) \u751f\u6548"),
            protected = false, appOpened = false)
        val v = Verifier(m, null).verify("\u6253\u5f00 example.com \u544a\u8bc9\u6211\u5927\u6807\u9898", criteria, "\u9875\u9762\u6807\u9898\u662f\u300cExample Domain\u300d\n\u4f9d\u636e: \u7f51\u9875\u6807\u9898\u300cExample Domain\u300d", e)
        assertEquals(Verdict.Pass, v.verdict)
        val body = (m.requests.single().single().parts.single() as Part.Text).text
        assertTrue(body, "\"kind\":\"fact\"" in body && "Example Domain" in body)
    }

    // \u5c4f\u4e0a\u88ab\u622a\u65ad\u7684\u6587\u5b57(\u4ee5 … \u7ed3\u5c3e)\u53ea\u662f\u503c\u7684\u4e00\u90e8\u5206:\u5efa\u7acb\u5728\u5b83\u4e0a\u9762\u7684\u56de\u7b54\u4e0d\u7b97\u5b8c\u6574\u6838\u5b9e
    @Test fun truncatedTextIsPartialEvidence() = runTest {
        val shown = listOf("\u5f53\u524d App:com.example.jobs\nAndroid \u5de5\u7a0b\u5e08 · Kotlin + Jetpack…\n\u85aa\u8d44 25-40K")
        assertTrue(Grounding.builtOnTruncated("\u5c97\u4f4d\u8981\u6c42\u300c…Kotlin + Jetpack ...\u300d\n\u4f9d\u636e: \u5217\u8868\u7b2c\u4e00\u6761", shown))
        assertTrue(Grounding.builtOnTruncated("\u8981\u6c42 Kotlin + Jetpack...\n\u4f9d\u636e: \u5217\u8868\u7b2c\u4e00\u6761", shown))
        assertTrue(Grounding.builtOnTruncated("\u8981\u6c42\u300cKotlin + Jetpack\u300d\n\u4f9d\u636e: \u5217\u8868\u7b2c\u4e00\u6761", shown))
        // \u6ca1\u622a\u65ad\u7684\u503c\u3001\u6216\u53e6\u6709\u5b8c\u6574\u539f\u6587:\u7167\u5e38
        assertFalse(Grounding.builtOnTruncated("\u85aa\u8d44\u300c25-40K\u300d\n\u4f9d\u636e: \u5217\u8868\u7b2c\u4e00\u6761", shown))
        assertFalse(Grounding.builtOnTruncated("\u8981\u6c42\u300cKotlin + Jetpack\u300d\n\u4f9d\u636e: \u8be6\u60c5\u9875", shown + "\u5c97\u4f4d\u8981\u6c42 Kotlin + Jetpack Compose"))

        val criteria = Criteria(listOf("\u56de\u7b54\u7ed9\u51fa\u5c97\u4f4d\u8981\u6c42"), "read", fallback = false)
        val pass = """{"checks": [{"criterion": "\u56de\u7b54\u7ed9\u51fa\u5c97\u4f4d\u8981\u6c42", "status": "met", "quote": "Kotlin + Jetpack…"}], "verdict": "pass", "reason": "\u6709"}"""
        val v = Verifier(FakeModel(ModelReply(listOf(Part.Text(pass)), StopReason.EndTurn, null)), null).verify("\u5c97\u4f4d\u8981\u6c42\u662f\u4ec0\u4e48", criteria,
            "\u8981\u6c42\u300cKotlin + Jetpack…\u300d\n\u4f9d\u636e: \u5217\u8868\u7b2c\u4e00\u6761\u300cKotlin + Jetpack…\u300d",
            Evidence(freshOf(shown.single()), null, EvidenceLedger(), emptyList(), protected = false))
        assertEquals(Verdict.CannotVerify, v.verdict)
        assertEquals(Verifier.TRUNCATED, v.reason)
        assertTrue("\u622a\u65ad" in Verifier.PROMPT)
    }
}
