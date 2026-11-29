package com.orbit.assistant.core.agent

import com.orbit.assistant.core.model.Author
import com.orbit.assistant.core.model.Message
import com.orbit.assistant.core.model.Part
import com.orbit.assistant.core.model.Role
import com.orbit.assistant.core.testing.fakeModel
import com.orbit.assistant.core.tool.FakeScreen
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import com.orbit.assistant.core.testing.TOOLS
import com.orbit.assistant.core.assembly.toolDispatcher

class StructuredCompactionTest {
    private var seq = 0
    private val head = listOf(
        Message(Role.User, listOf(Part.Text("\u5e2e\u6211\u67e5\u4e0a\u6d77\u7684\u5929\u6c14")), Author.User),
        Message(Role.User, listOf(Part.Text(ContextBuilder.envelope(ContextKind.Memory, "\u8bb0\u5fc6", "1. \u559c\u6b22\u6444\u6c0f\u5ea6"))), Author.Orbit),
    )

    private fun round(name: String, args: String = "{}", result: String = """{"ok":true,"changed":true}""", said: String? = null): List<Message> {
        val id = "c${++seq}"
        return listOf(
            Message(Role.Assistant, listOfNotNull(said?.let { Part.Text(it) }, Part.ToolCall(id, name, args)), Author.Orbit),
            Message(Role.Tool, listOf(Part.ToolResult(id, result, isError = false)), Author.Orbit),
        )
    }

    private fun taps(n: Int) = (1..n).flatMap { round("phone_tap", """{"target":"\u6309\u94ae$it"}""") }
    private fun summaries(ms: List<Message>) = ms.mapNotNull { m -> m.plainText().takeIf { it.startsWith(ContextCompressor.HEADER) } }

    @Test fun fourSectionsFromResults() {
        val h = head +
            round("phone_launch_app", """{"package":"com.weather"}""", """{"ok":true,"currentApp":"com.weather"}""", said = "\u5148\u6253\u5f00\u5929\u6c14 App") +
            round("web_navigate", """{"url":"https://wttr.in/"}""", """{"ok":true,"url":"https://wttr.in/Shanghai"}""") +
            round("phone_tap", """{"target":"\u5237\u65b0"}""", """{"ok":false,"error":"ref_expired"}""", said = "\u5237\u65b0\u4e00\u4e0b\u518d\u8bfb") +
            taps(12)
        val s = summaries(ContextCompressor(TOOLS,structured = true).compress(h, contextTokens = 100).messages).single()
        assertEquals(
            listOf(
                ContextCompressor.HEADER,
                ContextCompressor.SUMMARY_REMINDER,
                "Goal: \u5e2e\u6211\u67e5\u4e0a\u6d77\u7684\u5929\u6c14",
                "Confirmed facts:",
                "- apps visited: com.weather",
                "- pages opened: https://wttr.in/Shanghai",
                "Progress:",
                "- Step 1 phone_launch_app(com.weather) → applied",
                "- Step 2 web_navigate → applied",
                "- Step 3 phone_tap(\u5237\u65b0) → ref_expired",
            ) + (4..14).map { "- Step $it phone_tap(\u6309\u94ae${it - 3}) → applied" } +
                "Next: continue from the most recent steps kept below (last stated plan before folding: \u5237\u65b0\u4e00\u4e0b\u518d\u8bfb)",
            s.lines(),
        )
    }

    @Test fun oneSummaryAcrossPinnedRoundsAndPairsIntact() {
        val takeover = round("hand_to_user", """{"reason":"login"}""", """{"outcome":"complete","ok":true}""")
        val h = head + taps(3) + takeover + taps(2) + taps(12)
        val out = ContextCompressor(TOOLS,structured = true).compress(h, contextTokens = 100).messages
        // \u4e00\u4efd\u6458\u8981\u5728\u7b2c\u4e00\u6bb5\u7684\u4f4d\u7f6e;\u63a5\u7ba1\u5f80\u8fd4\u539f\u6837\u4fdd\u7559\u5728\u540e\u9762
        assertEquals(1, summaries(out).size)
        assertTrue(out[2].plainText().startsWith(ContextCompressor.HEADER))
        assertEquals(takeover, out.subList(3, 5))
        val calls = out.flatMap { m -> m.parts.filterIsInstance<Part.ToolCall>().map { it.id } }
        val results = out.flatMap { m -> m.parts.filterIsInstance<Part.ToolResult>().map { it.callId } }
        assertEquals(calls, results)
    }

    @Test fun progressRollsOlderStepsIntoCounts() {
        val h = head + (1..20).flatMap { i ->
            if (i % 5 == 0) round("phone_tap", """{"target":"\u574f$i"}""", """{"ok":false,"error":"ref_expired"}""") else round("phone_tap", """{"target":"\u597d$i"}""")
        } + taps(12)
        val s = summaries(ContextCompressor(TOOLS,structured = true).compress(h, contextTokens = 100).messages).single().lines()
        // \u4e0a\u4e0b\u6587\u5f88\u5c0f,\u53ea\u7559\u6700\u8fd1\u4e00\u6b21\u5f80\u8fd4:\u6298\u4e86 31 \u6b65,\u6700\u8fd1 15 \u6b65\u9010\u6761,\u66f4\u65e9 16 \u6b65\u5e76\u6210\u8ba1\u6570
        assertTrue(s.toString(), "- 16 earlier steps: applied 13, ref_expired 3" in s)
        assertEquals(15, s.count { it.startsWith("- Step ") })
        assertTrue("- Step 17 phone_tap(\u597d17) → applied" in s && s.none { it.startsWith("- Step 16") })
    }

    @Test fun plainSummaryWhenOff() {
        val h = head + taps(15)
        val s = summaries(ContextCompressor(TOOLS).compress(h, contextTokens = 100).messages).single()
        assertTrue("Goal: " !in s && s.lines()[1] == ContextCompressor.SUMMARY_REMINDER && s.lines()[2].startsWith("Step 1"))
    }

    @Test fun calibratedEstimateDecidesWhenToCompact() {
        val h = head + taps(20)
        val context = windowFor(uncalibrated(h))
        val c = ContextCompressor(TOOLS)
        assertEquals(h, c.compress(h, context).messages)
        // \u670d\u52a1\u5546\u62a5\u7684\u6bd4\u7c97\u4f30\u591a\u4e00\u500d:\u540c\u6837\u7684\u5386\u53f2\u6309\u6821\u51c6\u540e\u7684\u4f30\u7b97\u5df2\u8d8a\u8fc7\u89e6\u53d1\u70b9,\u538b\u7f29\u4e00\u6b21
        c.calibrate(1000, 2000)
        assertTrue(c.compress(h, context).foldedSteps > 0)
    }

    @Test fun compactionIsStickyForTheTask() {
        val all = head + taps(20)
        val context = windowFor(uncalibrated(all))
        val c = ContextCompressor(TOOLS)
        assertTrue(c.compress(all, context, fixedOverhead = 100).foldedSteps > 0)
        // \u56de\u5230\u89e6\u53d1\u70b9\u4ee5\u4e0b\u4ecd\u63a5\u7740\u7528\u538b\u7f29\u7684\u7ed3\u679c;\u65b0\u7684\u5b9e\u4f8b(\u65b0\u4efb\u52a1)\u4ece\u539f\u6837\u8d77
        assertTrue(c.compress(all, context).foldedSteps > 0)
        assertEquals(0, ContextCompressor(TOOLS).compress(all, context).foldedSteps)
        c.forget()
        assertEquals(0, c.compress(all, context).foldedSteps)
    }

    @Test fun userTextInFoldedRoundsIsKept() {
        val said = Message(Role.User, listOf(Part.Text("\u987a\u4fbf\u628a\u4eae\u5ea6\u4e5f\u8c03\u4f4e"), Part.Image("PPPP")), Author.User)
        val h = head + round("phone_tap", """{"target":"\u8bbe\u7f6e"}""") + said + taps(14)
        for (structured in listOf(false, true)) {
            val out = ContextCompressor(TOOLS,structured = structured).compress(h, contextTokens = 100).messages
            assertTrue(summaries(out).isNotEmpty() && said in out)
        }
    }

    @Test fun summaryStaysBounded() {
        val long = "x".repeat(5000)
        val h = head + (1..200).flatMap { i ->
            round("tool_$i$long", """{"target":"$long"}""", """{"ok":false,"error":"$long$i","url":"https://e.com/$i$long","currentApp":"app$i"}""", said = long)
        } + taps(12)
        val s = summaries(ContextCompressor(TOOLS,structured = true).compress(h, contextTokens = 100).messages).single()
        assertTrue("${s.length}", s.length < 4000)
        assertTrue(long !in s)
        val plain = summaries(ContextCompressor(TOOLS).compress(h, contextTokens = 100).messages).single()
        assertTrue(plain.lines().drop(2).all { it.length < 120 })
    }

    @Test fun loopUsesStructuredSummaryWhenFlagOn() = runTest {
        val m = fakeModel("main", contextTokens = 100) {
            for (i in 1..14) call("wait", "seconds" to 1 + i / 100.0)
            answer("\u7b49\u5b8c\u4e86")
        }
        AgentLoop(m, toolDispatcher(FakeScreen()), "BASE", flags = SpeedFlags(structuredCompaction = true)).run("\u7b49\u4e00\u4f1a\u513f")
        val s = summaries(m.requests.last().messages).single()
        assertTrue(s, "Goal: \u7b49\u4e00\u4f1a\u513f" in s && "Progress:" in s && "Next: " in s)
    }

    @Test fun calibratedRatioIsSmoothedAndBounded() {
        assertEquals(2.0, TokenEstimate.calibrated(null, 1000, 2000), 1e-9)
        assertEquals(1.0 * 0.7 + 2.0 * 0.3, TokenEstimate.calibrated(1.0, 1000, 2000), 1e-9)
        assertEquals(TokenEstimate.MAX_SCALE, TokenEstimate.calibrated(null, 10, 10_000), 1e-9)
        assertEquals(TokenEstimate.MIN_SCALE, TokenEstimate.calibrated(null, 10_000, 10), 1e-9)
        assertEquals(1.3, TokenEstimate.calibrated(1.3, 0, 500), 1e-9)
    }
}
