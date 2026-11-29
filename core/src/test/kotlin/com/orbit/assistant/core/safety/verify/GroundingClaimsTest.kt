package com.orbit.assistant.core.safety.verify

import com.orbit.assistant.core.agent.FakeModel
import com.orbit.assistant.core.model.Capabilities
import com.orbit.assistant.core.model.ChatModel
import com.orbit.assistant.core.model.Message
import com.orbit.assistant.core.model.ModelReply
import com.orbit.assistant.core.model.Part
import com.orbit.assistant.core.model.StopReason
import com.orbit.assistant.core.model.ToolSpec
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** \u515c\u5e95\u53ea\u6838\u56de\u7b54\u91cc\u7684\u5177\u4f53\u4e8b\u5b9e:\u56de\u7b54\u81ea\u5df1\u7684\u53d9\u8ff0(\u8ba1\u6570\u3001\u6392\u540d\u3001\u6b65\u6570)\u548c\u5f15\u7528\u7f16\u53f7\u4e0d\u7b97\u8981\u6838\u5bf9\u7684\u503c;\u7f16\u9020\u7684\u503c\u7167\u6837\u62e6\u4e0b\u3002 */
class GroundingClaimsTest {
    private fun reply(s: String) = ModelReply(listOf(Part.Text(s)), StopReason.EndTurn, null)
    private val criteria = Criteria(listOf("\u56de\u7b54\u7ed9\u51fa\u70ed\u699c\u7b2c\u4e00\u7684\u95ee\u9898\u548c\u70ed\u5ea6"), "read", fallback = false)
    private val pass = """{"checks": [{"criterion": "\u56de\u7b54\u7ed9\u51fa\u70ed\u699c\u7b2c\u4e00\u7684\u95ee\u9898\u548c\u70ed\u5ea6", "status": "met", "quote": "1561 \u4e07\u70ed\u5ea6"}], "verdict": "pass", "reason": "\u5c4f\u4e0a\u6709"}"""
    private val hot = "\u5f53\u524d App:com.example.qa\n\u70ed\u699c\n\u4e3a\u4ec0\u4e48\u79cb\u5929\u7684\u5929\u7a7a\u7279\u522b\u84dd\n1561 \u4e07\u70ed\u5ea6\n\u57ce\u5e02\u91cc\u8fd8\u80fd\u770b\u5230\u94f6\u6cb3\u5417\n982 \u4e07\u70ed\u5ea6\n" +
        "\u957f\u671f\u71ac\u591c\u6709\u54ea\u4e9b\u4ee3\u4ef7\n655 \u4e07\u70ed\u5ea6\n\u732b\u4e3a\u4ec0\u4e48\u559c\u6b22\u7eb8\u7bb1\n431 \u4e07\u70ed\u5ea6\n\u7b2c\u4e00\u4efd\u5de5\u4f5c\u8be5\u600e\u4e48\u9009\n307 \u4e07\u70ed\u5ea6"
    private fun screen(fresh: String = hot, shot: ByteArray? = null) =
        Evidence(freshOf(fresh), shot, EvidenceLedger(), listOf("\u7b2c1\u6b65 phone_launch_app(com.example.qa) \u751f\u6548"), protected = false)

    // \u5b9e\u6d4b:\u4f9d\u636e\u91cc\u300c\u53ef\u89c1\u6392\u540d\u4ece1\u52305\u300d\u7684 1\u30015 \u88ab\u5f53\u6210\u5c4f\u4e0a\u7684\u503c,\u5c4f\u4e0a\u53ea\u6709\u300c1561 \u4e07\u70ed\u5ea6\u300d,\u5bf9\u7684\u56de\u7b54\u88ab\u5224\u6210\u6838\u5b9e\u4e0d\u4e86
    @Test fun narrativeCountsAndRanksInBasisAreNotRequired() = runTest {
        val answer = "\u70ed\u699c\u524d\u4e94:\n1. \u4e3a\u4ec0\u4e48\u79cb\u5929\u7684\u5929\u7a7a\u7279\u522b\u84dd(1561\u4e07\u70ed\u5ea6)\n2. \u57ce\u5e02\u91cc\u8fd8\u80fd\u770b\u5230\u94f6\u6cb3\u5417\n3. \u957f\u671f\u71ac\u591c\u6709\u54ea\u4e9b\u4ee3\u4ef7\n4. \u732b\u4e3a\u4ec0\u4e48\u559c\u6b22\u7eb8\u7bb1\n5. \u7b2c\u4e00\u4efd\u5de5\u4f5c\u8be5\u600e\u4e48\u9009\n" +
            "\u4f9d\u636e: \u70ed\u699c\u9875\u53ef\u89c1\u6392\u540d\u4ece1\u52305\u7684\u95ee\u9898\u5217\u8868,\u51715\u6761,\u7b2c1\u6761\u70ed\u5ea61561\u4e07"
        assertEquals(true, Grounding.found("\u70ed\u699c\u524d\u4e94\u662f\u4ec0\u4e48", answer, listOf(hot)))
        assertEquals(Verdict.Pass, Verifier(FakeModel(reply(pass)), null).verify("\u70ed\u699c\u524d\u4e94\u662f\u4ec0\u4e48", criteria, answer, screen()).verdict)
        // \u7ed3\u8bba\u91cc\u7684\u5c0f\u8ba1\u6570\u3001\u6b65\u6570\u540c\u6837\u4e0d\u662f\u503c
        assertEquals(true, Grounding.found("\u70ed\u699c\u7b2c\u4e00\u662f\u4ec0\u4e48", "\u7b2c3\u6b65\u770b\u5230\u70ed\u699c,\u5171 5 \u6761,\u7b2c\u4e00\u662f\u300c\u4e3a\u4ec0\u4e48\u79cb\u5929\u7684\u5929\u7a7a\u7279\u522b\u84dd\u300d\n\u4f9d\u636e: \u70ed\u699c\u9875", listOf(hot)))
    }

    // \u5b9e\u6d4b:\u300c@e46\u663e\u300d\u91cc \b \u4e0d\u8ba4\u6c49\u5b57\u8fb9\u754c,46 \u88ab\u5f53\u6210\u8981\u6838\u5bf9\u7684\u6570
    @Test fun citationRefsGluedToChineseAreStripped() {
        val styles = listOf(
            "\u70ed\u699c\u7b2c\u4e00\u662f\u300c\u4e3a\u4ec0\u4e48\u79cb\u5929\u7684\u5929\u7a7a\u7279\u522b\u84dd\u300d,1561\u4e07\u70ed\u5ea6\n\u4f9d\u636e: @e46\u663e\u793a\u300c\u4e3a\u4ec0\u4e48\u79cb\u5929\u7684\u5929\u7a7a\u7279\u522b\u84dd\u300d,@e47\u663e\u793a1561 \u4e07\u70ed\u5ea6",
            "\u70ed\u699c\u7b2c\u4e00\u662f\u300c\u4e3a\u4ec0\u4e48\u79cb\u5929\u7684\u5929\u7a7a\u7279\u522b\u84dd\u300d@e46,\u70ed\u5ea61561\u4e07@e47\u3002\n\u4f9d\u636e: \u70ed\u699c\u9875(@e46)\u663e\u793a\u8be5\u6807\u9898",
            "\u70ed\u699c\u7b2c\u4e00\u662f\u300c\u4e3a\u4ec0\u4e48\u79cb\u5929\u7684\u5929\u7a7a\u7279\u522b\u84dd\u300d[@e46\u3001@e47]\n\u4f9d\u636e:@v2\u91cc\u5199\u7740\u300c1561 \u4e07\u70ed\u5ea6\u300d",
        )
        for (a in styles) assertEquals(a, true, Grounding.found("\u70ed\u699c\u7b2c\u4e00\u662f\u4ec0\u4e48", a, listOf(hot)))
        assertEquals(" \u663e\u793a", Grounding.stripRefs("@e46\u663e\u793a"))
    }

    @Test fun madeUpNumberWithUnitIsCaught() = runTest {
        val answer = "\u70ed\u699c\u7b2c\u4e00\u662f\u300c\u4e3a\u4ec0\u4e48\u79cb\u5929\u7684\u5929\u7a7a\u7279\u522b\u84dd\u300d,\u70ed\u5ea6 1800 \u4e07\n\u4f9d\u636e: \u70ed\u699c\u9875\u7b2c1\u6761"
        val g = Grounding.check("\u70ed\u699c\u7b2c\u4e00\u662f\u4ec0\u4e48", answer, listOf(hot))
        assertEquals(false, g.found)
        assertEquals(listOf("1800\u4e07"), g.unmatched.map { it.text })
        val v = Verifier(FakeModel(reply(pass)), null).verify("\u70ed\u699c\u7b2c\u4e00\u662f\u4ec0\u4e48", criteria, answer, screen())
        assertEquals(Verdict.CannotVerify, v.verdict)
        assertEquals(Verifier.NOT_IN_READS, v.reason)
        assertEquals(listOf("1800\u4e07"), v.notFound)
        // \u770b\u8fc7\u622a\u56fe\u4e5f\u4e0d\u653e\u8fc7:\u6570\u80fd\u5199\u6210\u6587\u5b57,\u6587\u5b57\u91cc\u6ca1\u6709\u5c31\u662f\u6ca1\u6709
        val seen = Verifier(FakeModel(reply(pass)), FakeModel(reply(pass))).verify("\u70ed\u699c\u7b2c\u4e00\u662f\u4ec0\u4e48", criteria, answer, screen(shot = byteArrayOf(1)))
        assertEquals(Verdict.CannotVerify, seen.verdict)
        // \u4ef7\u683c\u3001\u767e\u5206\u6bd4\u540c\u7406
        assertEquals(false, Grounding.found("\u591a\u5c11\u94b1", "\u73b0\u4ef7 ¥39\n\u4f9d\u636e: \u5546\u54c1\u9875", listOf("\u5546\u54c1\u9875\n\u73b0\u4ef7 ¥49")))
        assertEquals(false, Grounding.found("\u597d\u8bc4\u7387", "\u597d\u8bc4\u7387 97%\n\u4f9d\u636e: \u5546\u54c1\u9875", listOf("\u5546\u54c1\u9875\n\u597d\u8bc4\u7387 96%")))
    }

    @Test fun madeUpQuotedTitleIsCaught() = runTest {
        val answer = "\u70ed\u699c\u7b2c\u4e00\u662f\u300c\u79cb\u5929\u4e3a\u4ec0\u4e48\u5bb9\u6613\u72af\u56f0\u300d\n\u4f9d\u636e: \u70ed\u699c\u9875\u7b2c1\u6761\u300c\u79cb\u5929\u4e3a\u4ec0\u4e48\u5bb9\u6613\u72af\u56f0\u300d"
        assertEquals(false, Grounding.found("\u70ed\u699c\u7b2c\u4e00\u662f\u4ec0\u4e48", answer, listOf(hot)))
        val v = Verifier(FakeModel(reply(pass)), null).verify("\u70ed\u699c\u7b2c\u4e00\u662f\u4ec0\u4e48", criteria, answer, screen())
        assertEquals(Verdict.CannotVerify, v.verdict)
        assertEquals(listOf("\u79cb\u5929\u4e3a\u4ec0\u4e48\u5bb9\u6613\u72af\u56f0"), v.notFound)
        // \u4e0d\u52a0\u5f15\u53f7\u7684\u300c\u6807\u7b7e:\u503c\u300d\u4e0d\u662f\u5b57\u9762\u8981\u6838\u7684\u4e8b\u5b9e(\u503c\u7684\u6587\u5b57\u5bf9\u4e0d\u5bf9\u7531\u6838\u67e5\u6a21\u578b\u5224,\u63d0\u793a\u8bcd\u8981\u6c42\u540d\u79f0\u3001\u6807\u9898\u6709\u539f\u6587);\u5199\u6210\u5f15\u6587\u5c31\u6838
        val detail = listOf("\u6807\u9898:\u4e3a\u4ec0\u4e48\u79cb\u5929\u7684\u5929\u7a7a\u7279\u522b\u84dd\n\u4f5c\u8005 \u5c0f\u738b")
        assertEquals(false, Grounding.found("\u6587\u7ae0\u6807\u9898", "\u6807\u9898:\u300c\u79cb\u5929\u4e3a\u4ec0\u4e48\u5bb9\u6613\u72af\u56f0\u300d\n\u4f9d\u636e: \u8be6\u60c5\u9875", detail))
        assertEquals(true, Grounding.found("\u6587\u7ae0\u6807\u9898", "\u6807\u9898:\u300c\u4e3a\u4ec0\u4e48\u79cb\u5929\u7684\u5929\u7a7a\u7279\u522b\u84dd\u300d\n\u4f9d\u636e: \u8be6\u60c5\u9875", detail))
        assertTrue(Verifier.PROMPT, "\u540d\u79f0\u3001\u6807\u9898" in Verifier.PROMPT)
        // \u56de\u7b54\u81ea\u5df1\u7684\u7ed3\u6784(\u300c\u7ed3\u8bba:\u300d)\u4e0d\u662f\u5c4f\u4e0a\u7684\u5b57\u6bb5
        assertEquals(true, Grounding.found("\u70ed\u699c\u7b2c\u4e00", "\u7ed3\u8bba:\u7b2c\u4e00\u6761\u6700\u70ed,\u662f\u300c\u4e3a\u4ec0\u4e48\u79cb\u5929\u7684\u5929\u7a7a\u7279\u522b\u84dd\u300d\n\u4f9d\u636e: \u70ed\u699c\u9875", listOf(hot)))
    }

    @Test fun datesAndTimesAreClaims() {
        val s = listOf("\u8ba2\u5355\u8be6\u60c5\n\u4e0b\u5355\u65f6\u95f4 2026-10-23 14:05\n\u5df2\u53d1\u8d27")
        assertEquals(true, Grounding.found("\u4ec0\u4e48\u65f6\u5019\u4e0b\u7684\u5355", "10\u670823\u65e5 14:05 \u4e0b\u7684\u5355\n\u4f9d\u636e: \u8ba2\u5355\u8be6\u60c5\u300c\u5df2\u53d1\u8d27\u300d", s))
        assertEquals(false, Grounding.found("\u4ec0\u4e48\u65f6\u5019\u4e0b\u7684\u5355", "10\u670822\u65e5 14:05 \u4e0b\u7684\u5355\n\u4f9d\u636e: \u8ba2\u5355\u8be6\u60c5\u300c\u5df2\u53d1\u8d27\u300d", s))
        assertEquals(false, Grounding.found("\u4ec0\u4e48\u65f6\u5019\u4e0b\u7684\u5355", "10\u670823\u65e5 15:05 \u4e0b\u7684\u5355\n\u4f9d\u636e: \u8ba2\u5355\u8be6\u60c5\u300c\u5df2\u53d1\u8d27\u300d", s))
    }

    // \u5355\u9009\u6846\u9009\u4e2d\u3001\u5f00\u5173\u5f00\u7740\u8fd9\u7c7b\u72b6\u6001\u4e0d\u5728\u6587\u5b57\u91cc:\u770b\u8fc7\u622a\u56fe\u7684\u6838\u67e5\u5668\u5224 pass \u65f6\u7b97\u6570,\u8bb0\u4e3a\u770b\u56fe\u6838\u5b9e
    @Test fun visualStateIsGroundedByImageOnlyWhenAnImageWasSent() = runTest {
        val shown = "\u914d\u9001\u65b9\u5f0f\n\u6807\u51c6\u914d\u9001\n\u52a0\u6025\u914d\u9001\n¥12"
        val answer = "\u73b0\u5728\u9009\u7684\u662f\u300c\u6807\u51c6\u914d\u9001\u300d\u300c\u5df2\u9009\u4e2d\u300d,\u8fd0\u8d39 ¥12\n\u4f9d\u636e: \u914d\u9001\u65b9\u5f0f\u4e00\u680f"
        val crit = Criteria(listOf("\u56de\u7b54\u7ed9\u51fa\u5f53\u524d\u9009\u4e2d\u7684\u914d\u9001\u65b9\u5f0f"), "read", fallback = false)
        val ok = """{"checks": [{"criterion": "\u56de\u7b54\u7ed9\u51fa\u5f53\u524d\u9009\u4e2d\u7684\u914d\u9001\u65b9\u5f0f", "status": "met", "quote": "\u6807\u51c6\u914d\u9001"}], "verdict": "pass", "reason": "\u622a\u56fe\u91cc\u6807\u51c6\u914d\u9001\u662f\u9009\u4e2d\u7684"}"""
        val v = Verifier(FakeModel(reply(ok)), FakeModel(reply(ok))).verify("\u73b0\u5728\u9009\u7684\u662f\u54ea\u79cd\u914d\u9001", crit, answer, screen(shown, shot = byteArrayOf(1)))
        assertEquals(Verdict.Pass, v.verdict)
        assertEquals(Verifier.IMAGE, v.groundedBy)
        assertEquals(listOf("\u5df2\u9009\u4e2d"), v.notFound)
        // \u6ca1\u6709\u622a\u56fe:\u540c\u4e00\u6761\u56de\u7b54\u6838\u5b9e\u4e0d\u4e86
        val noImage = Verifier(FakeModel(reply(ok)), null).verify("\u73b0\u5728\u9009\u7684\u662f\u54ea\u79cd\u914d\u9001", crit, answer, screen(shown))
        assertEquals(Verdict.CannotVerify, noImage.verdict)
        // \u6587\u5b57\u5168\u5bf9\u4e0a\u65f6\u7167\u5e38\u662f\u6587\u5b57\u6838\u5b9e
        val plain = Verifier(FakeModel(reply(ok)), FakeModel(reply(ok))).verify("\u73b0\u5728\u9009\u7684\u662f\u54ea\u79cd\u914d\u9001", crit, "\u9009\u7684\u662f\u300c\u6807\u51c6\u914d\u9001\u300d\n\u4f9d\u636e: \u914d\u9001\u65b9\u5f0f\u4e00\u680f", screen(shown, byteArrayOf(1)))
        assertEquals(null, plain.groundedBy)
    }

    @Test fun timeoutGrowsWithEvidenceAndIsCapped() {
        assertEquals(Verifier.TIMEOUT_MS, Verifier.timeoutMs(500, 0))
        assertTrue(Verifier.timeoutMs(40 * 1024, 1) > Verifier.timeoutMs(500, 1))
        assertTrue(Verifier.timeoutMs(500, 1) > Verifier.timeoutMs(500, 0))
        assertEquals(Verifier.MAX_TIMEOUT_MS, Verifier.timeoutMs(10_000_000, 3))
    }

    @Test fun timeoutRetriesOnceWithTrimmedEvidence() = runTest {
        val bodies = mutableListOf<String>()
        val slowOnce = object : ChatModel {
            override val capabilities = Capabilities(toolCalls = false, vision = false, contextTokens = 8_000, reasoning = false)
            override suspend fun complete(system: String, messages: List<Message>, tools: List<ToolSpec>): ModelReply {
                bodies += (messages.single().parts.first() as Part.Text).text
                if (bodies.size == 1) delay(Verifier.MAX_TIMEOUT_MS + 1_000)
                return reply(pass)
            }
        }
        // \u6bcf\u6761\u90fd\u542b\u6709\u56de\u7b54\u91cc\u7684\u503c:\u91cd\u95ee\u65f6\u6761\u76ee\u4e00\u6761\u4e0d\u4e22,\u8282\u9009\u66f4\u77ed,\u52a8\u4f5c\u53ea\u7559\u6700\u8fd1\u7684
        val old = (1..5).map { "\u65e7\u8bfb\u5c4f$it\n" + "\u5b57".repeat(1_500) + "\n" + "\u5b57".repeat(1_500) + "\n1561 \u4e07\u70ed\u5ea6\n" + "\u5b57".repeat(1_500) }
        val e = Evidence(freshOf(hot), null, ledgerOf(old), (1..30).map { "\u7b2c${it}\u6b65 tap \u751f\u6548" }, protected = false)
        val v = Verifier(slowOnce, null).verify("\u70ed\u699c\u7b2c\u4e00\u662f\u4ec0\u4e48", criteria, "\u70ed\u699c\u7b2c\u4e00\u662f\u300c\u4e3a\u4ec0\u4e48\u79cb\u5929\u7684\u5929\u7a7a\u7279\u522b\u84dd\u300d,1561\u4e07\u70ed\u5ea6\n\u4f9d\u636e: \u70ed\u699c\u9875", e)
        assertEquals(Verdict.Pass, v.verdict)
        assertEquals(2, bodies.size)
        assertTrue("\u7b2c1\u6b65" in bodies[0] && bodies[0].length < 12_000)
        assertFalse(bodies[1], "\u7b2c1\u6b65 tap" in bodies[1])
        assertTrue("\u7b2c30\u6b65" in bodies[1] && bodies[1].length < bodies[0].length)
        assertEquals(6, Regex("1561 \u4e07\u70ed\u5ea6").findAll(bodies[1]).count())
    }
}
