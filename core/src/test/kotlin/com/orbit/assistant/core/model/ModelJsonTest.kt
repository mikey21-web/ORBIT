package com.orbit.assistant.core.model

import com.orbit.assistant.core.agent.FakeModel
import com.orbit.assistant.core.model.ModelJson.field
import com.orbit.assistant.core.safety.verify.Criteria
import com.orbit.assistant.core.safety.verify.Evidence
import com.orbit.assistant.core.safety.verify.Verdict
import com.orbit.assistant.core.safety.verify.Verifier
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** \u5404\u5bb6\u6a21\u578b\u4ea4\u56de JSON \u7684\u6837\u5b50\u4e0d\u540c:\u4e00\u4e2a\u5bb9\u5fcd\u7684\u8bfb\u6cd5,\u8bfb\u4e0d\u51fa\u518d\u95ee\u4e00\u6b21\u53ea\u8981 JSON\u3002 */
class ModelJsonTest {
    private val verdict = """{"checks": [{"criterion": "\u7535\u91cf", "status": "met", "quote": "86%"}], "verdict": "pass", "reason": "\u5c4f\u4e0a\u6709"}"""

    @Test fun readsObjectsInTheShapesModelsReplyIn() {
        val shapes = listOf(
            verdict,
            "```json\n$verdict\n```",
            "\u597d\u7684,\u6838\u5bf9\u7ed3\u679c\u5982\u4e0b:\n$verdict\n\u4ee5\u4e0a\u3002",
            // \u5bf9\u8c61\u540e\u9762\u53c8\u8ddf\u4e00\u6bb5\u5e26\u82b1\u62ec\u53f7\u7684\u8bf4\u660e:\u4e0d\u80fd\u4ece\u7b2c\u4e00\u4e2a { \u53d6\u5230\u6700\u540e\u4e00\u4e2a }
            "$verdict\n\u6ce8:\u5f15\u7528\u683c\u5f0f\u4e3a {\u539f\u6587}\u3002",
            // \u524d\u9762\u5148\u6709\u4e00\u6bb5\u4e0d\u662f JSON \u7684\u82b1\u62ec\u53f7
            "\u6309 {checks, verdict} \u7684\u683c\u5f0f\u56de\u7b54:$verdict",
            // \u5b57\u7b26\u4e32\u91cc\u7684\u62ec\u53f7\u4e0d\u6253\u4e71\u914d\u5e73
            """{"checks": [{"criterion": "\u6807\u9898\u542b } \u548c {", "status": "met", "quote": "a}b{"}], "verdict": "pass", "reason": "x"}""",
        )
        for (s in shapes) assertTrue(s, Verifier.parse(s)?.verdict == Verdict.Pass)
        assertNull(ModelJson.firstObject("\u6ca1\u6709 JSON"))
        assertNull(ModelJson.firstObject("{\u574f\u7684"))
    }

    @Test fun keyVariantsAreAccepted() {
        val o = ModelJson.firstObject("""{"Final_Verdict": "x", "VERDICT": "pass"}""")!!
        assertEquals("pass", o.field("verdict")!!.jsonPrimitive.content)
        val v = Verifier.parse("""{"Checks": [{"Criterion": "\u7535\u91cf", "Status": "MET", "Quote": "86%"}], "Verdict": "Pass", "Reason": "ok"}""")!!
        assertEquals(Verdict.Pass, v.verdict)
        assertEquals("met", v.checks.single().status)
    }

    @Test fun verifierRetriesOnceAskingForJsonOnly() = runTest {
        val criteria = Criteria(listOf("\u7535\u91cf"), "read", fallback = false)
        val ev = Evidence(com.orbit.assistant.core.safety.verify.freshOf("\u5f53\u524d App:\u8bbe\u7f6e\n\u7535\u91cf 86%"), null, com.orbit.assistant.core.safety.verify.EvidenceLedger(), emptyList(), protected = false)
        fun reply(s: String) = ModelReply(listOf(Part.Text(s)), StopReason.EndTurn, null)
        val m = FakeModel(reply("\u6211\u8ba4\u4e3a\u901a\u8fc7\u4e86\u3002"), reply(verdict))
        val v = Verifier(m, null).verify("\u770b\u7535\u91cf", criteria, "\u7535\u91cf 86%\n\u4f9d\u636e: \u300c\u7535\u91cf 86%\u300d", ev)
        assertEquals(Verdict.Pass, v.verdict)
        assertEquals(2, m.requests.size)
        assertEquals(ModelJson.JSON_ONLY, (m.requests[1].last().parts.single() as Part.Text).text)
        // \u4e24\u6b21\u90fd\u8bfb\u4e0d\u51fa:\u6ca1\u80fd\u6838\u5b9e,\u539f\u56e0\u7167\u5b9e\u8bf4
        val bad = Verifier(FakeModel(reply("\u901a\u8fc7"), reply("\u8fd8\u662f\u901a\u8fc7")), null).verify("\u770b\u7535\u91cf", criteria, "\u7535\u91cf 86%\n\u4f9d\u636e: \u300c\u7535\u91cf 86%\u300d", ev)
        assertEquals(Verdict.CannotVerify, bad.verdict)
        assertEquals("\u6838\u67e5\u5668\u7684\u56de\u590d\u65e0\u6cd5\u89e3\u6790", bad.reason)
    }
}
