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

/** \u6c99\u7bb1\u4efb\u52a1\u3001\u7f51\u9875\u4efb\u52a1\u7684\u4f9d\u636e\u4e0d\u5728\u624b\u673a\u5c4f\u5e55\u4e0a:\u547d\u4ee4\u8f93\u51fa\u3001\u7528\u6237\u7684\u56de\u7b54\u540c\u6837\u662f\u8bc1\u636e,Grounding \u7167\u6837\u6838\u3002 */
class VerifierSourcesTest {
    private val criteria = Criteria(listOf("\u56de\u7b54\u7ed9\u51fa\u6587\u4ef6\u7684\u884c\u6570"), "read", fallback = false)
    private val pass = """{"checks": [{"criterion": "\u56de\u7b54\u7ed9\u51fa\u6587\u4ef6\u7684\u884c\u6570", "status": "met", "quote": "1287 data.csv"}], "verdict": "pass", "reason": "\u8f93\u51fa\u91cc\u6709"}"""
    private fun reply(s: String) = ModelReply(listOf(Part.Text(s)), StopReason.EndTurn, null)

    private fun sandboxOnly(outputs: List<String>, facts: List<String> = emptyList()) =
        Evidence(freshOf(""), null, ledgerOf(outputs = outputs), listOf("\u7b2c1\u6b65 run_command(wc -l data.csv) \u751f\u6548"), protected = false, appOpened = false,
            userFacts = facts)

    @Test fun commandOutputGroundsTheAnswer() = runTest {
        val m = FakeModel(reply(pass))
        val v = Verifier(m, null).verify("data.csv \u6709\u51e0\u884c", criteria, "\u5171 1287 \u884c\n\u4f9d\u636e: \u300c1287 data.csv\u300d",
            sandboxOnly(listOf("run_command\u300cwc -l data.csv\u300d\u9000\u51fa\u7801 0:\n1287 data.csv")))
        assertEquals(Verdict.Pass, v.verdict)
        val body = (m.requests.single().single().parts.single() as Part.Text).text
        assertTrue(body, "\"kind\":\"output\"" in body && "run_command(wc -l data.csv)" in body)
        assertFalse(body, Verifier.NOTHING_READ in body)
    }

    @Test fun numberMissingFromTheOutputIsNotPass() = runTest {
        val v = Verifier(FakeModel(reply(pass)), null).verify("data.csv \u6709\u51e0\u884c", criteria, "\u5171 1300 \u884c\n\u4f9d\u636e: \u300c1300 data.csv\u300d",
            sandboxOnly(listOf("run_command\u300cwc -l data.csv\u300d\u9000\u51fa\u7801 0:\n1287 data.csv")))
        assertEquals(Verdict.CannotVerify, v.verdict)
        assertEquals(Verifier.NOT_IN_READS, v.reason)
    }

    @Test fun userAnswersAreEvidenceToo() = runTest {
        val c = Criteria(listOf("\u56de\u7b54\u7ed9\u51fa\u9884\u7b97"), "read", fallback = false)
        val ok = """{"checks": [{"criterion": "\u56de\u7b54\u7ed9\u51fa\u9884\u7b97", "status": "met", "quote": "300"}], "verdict": "pass", "reason": "\u7528\u6237\u8bf4\u7684"}"""
        val v = Verifier(FakeModel(reply(ok)), null).verify("\u6309\u9884\u7b97\u627e", c, "\u9884\u7b97 300 \u5143\n\u4f9d\u636e: \u7528\u6237\u8bf4\u300c300\u300d",
            sandboxOnly(emptyList(), listOf("\u95ee\u7528\u6237\u300c\u9884\u7b97\u591a\u5c11\u300d,\u7528\u6237\u7b54:300")))
        assertEquals(Verdict.Pass, v.verdict)
    }
}
