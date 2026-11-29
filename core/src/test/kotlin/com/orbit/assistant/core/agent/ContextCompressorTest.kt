package com.orbit.assistant.core.agent

import com.orbit.assistant.core.model.Author
import com.orbit.assistant.core.assembly.toolDispatcher
import com.orbit.assistant.core.model.ChatModel
import com.orbit.assistant.core.testing.answerReply
import com.orbit.assistant.core.tool.FakeScreen
import kotlinx.coroutines.test.runTest
import com.orbit.assistant.core.model.Message
import com.orbit.assistant.core.model.ModelReply
import com.orbit.assistant.core.model.Part
import com.orbit.assistant.core.model.Role
import com.orbit.assistant.core.model.StopReason
import com.orbit.assistant.core.model.Usage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import com.orbit.assistant.core.testing.TOOLS

class ContextCompressorTest {
    private var seq = 0
    private val pad = "x".repeat(400)
    private val head = listOf(
        Message(Role.User, listOf(Part.Text("\u5e2e\u6211\u67e5\u5929\u6c14")), Author.Orbit),
        Message(Role.User, listOf(Part.Text(ContextBuilder.envelope(ContextKind.Memory, "\u8bb0\u5fc6", "1. \u559c\u6b22\u6444\u6c0f\u5ea6"))), Author.Orbit),
    )

    private fun round(name: String, args: String = "{}", result: String = """{"ok":true,"changed":true,"pad":"$pad"}"""): List<Message> {
        val id = "c${++seq}"
        return listOf(
            Message(Role.Assistant, listOf(Part.ToolCall(id, name, args)), Author.Orbit),
            Message(Role.Tool, listOf(Part.ToolResult(id, result, isError = false)), Author.Orbit),
        )
    }

    private fun taps(n: Int) = (1..n).flatMap { round("phone_tap", """{"target":"\u6309\u94ae$it"}""") }

    @Test fun modelOverrideReachesTheCallerAndMovesTheFirstCompaction() = runTest {
        val history = head + (1..40).flatMap { round("phone_tap", result = """{"pad":"${"x".repeat(1_360)}"}""") }
        assertTrue(uncalibrated(history) in 16_001..18_000)
        suspend fun sent(trigger: Int?): List<Message> {
            val transport = FakeModel(answerReply("ok"), contextTokens = 32_000)
            val model = object : ChatModel by transport {
                override val capabilities = transport.capabilities.copy(compactionTriggerTokens = trigger)
            }
            val caller = ModelCaller(model, toolDispatcher(FakeScreen()), null, SpeedFlags.OFF, RetryPolicy.NONE, {}, { 0 })
            caller.reset("")
            caller.ask(history, emptyList(), step = 1)
            return transport.requests.single()
        }
        assertEquals(history, sent(null))
        assertTrue(uncalibrated(sent(16_000)) < uncalibrated(history))
    }

    @Test fun overflowUsesTheTargetForTheSameModelOverride() {
        // 32K \u7a97\u53e3\uff0c\u81ea\u52a8\u76ee\u6807 12K\uff1b\u624b\u586b 16K \u89e6\u53d1\u65f6\u76ee\u6807\u4e3a 10K\u3002
        val user = Message(Role.User, listOf(Part.Text("x".repeat(26_000))), Author.User)
        val history = listOf(user) + (1..20).flatMap {
            round("phone_tap", """{"target":"ok","note":"${"x".repeat(1_600)}"}""", "{}")
        }
        fun retrySize(trigger: Int?): Int {
            val compressor = ContextCompressor(TOOLS, triggerOverride = trigger)
            assertTrue(compressor.overflow(history, 32_000))
            return uncalibrated(compressor.current(history, 32_000))
        }
        assertTrue(retrySize(null) in 10_001..12_000)
        assertTrue(retrySize(16_000) <= 10_000)
    }
    private fun summary(ms: List<Message>) = ms.firstNotNullOfOrNull { m ->
        m.plainText().takeIf { it.startsWith(ContextCompressor.HEADER) }
    }
    private fun toolRounds(ms: List<Message>) = ms.count { m -> m.role == Role.Assistant && m.parts.any { it is Part.ToolCall } }

    @Test fun underBudgetUntouched() {
        val h = head + taps(20)
        val c = ContextCompressor(TOOLS).compress(h, contextTokens = 128_000)
        // \u6ca1\u8d8a\u8fc7\u89e6\u53d1\u70b9:\u539f\u6837\u53d1,\u4e00\u6761\u4e0d\u88c1
        assertEquals(h, c.messages)
        assertEquals(0, c.foldedSteps)
    }

    /** \u8f6e\u6570\u89e6\u53d1:\u5927\u5c0f\u8fdc\u6ca1\u5230\u89e6\u53d1\u70b9(1M \u7a97\u53e3),\u4f46 40 \u8f6e > keepRecent(12)+foldEvery(16)=28,\u7167\u6837\u6298\u5230\u6700\u8fd1 12 \u8f6e\u3002 */
    @Test fun foldsByRoundCountEvenWhenSizeIsSmall() {
        val h = head + taps(40)
        val c = ContextCompressor(TOOLS, foldEvery = 16).compress(h, contextTokens = 1_000_000)
        assertTrue(c.rewritten)
        assertEquals(28, c.foldedSteps)
        assertEquals(12, toolRounds(c.messages))
        assertTrue(summary(c.messages)!!.contains("Step 28 phone_tap(\u6309\u94ae28) → applied"))
    }

    /** \u8f6e\u6570\u89e6\u53d1\u4e5f\u662f\u952f\u9f7f\u5f0f\u7684:\u4e24\u6b21\u6298\u53e0\u4e4b\u95f4\u53ea\u8ffd\u52a0,\u4e0d\u6bcf\u6b65\u90fd\u538b;\u6298\u53e0\u6570\u8fdc\u5c11\u4e8e\u6b65\u6570\u3002 */
    @Test fun roundCountFoldsInBatchesNotEveryStep() {
        val all = head + taps(120)
        fun h(n: Int) = all.take(head.size + 2 * n)
        val c = ContextCompressor(TOOLS, foldEvery = 16)
        val outs = (1..120).map { c.compress(h(it), contextTokens = 1_000_000) }
        val rewrites = outs.zipWithNext().withIndex().filter { (_, p) -> p.first.messages != p.second.messages.take(p.first.messages.size) }.map { it.index + 2 }
        val folds = outs.zipWithNext().withIndex().filter { (_, p) -> p.first.foldedSteps != p.second.foldedSteps }.map { it.index + 2 }
        assertEquals(folds, rewrites)
        assertTrue("$rewrites", rewrites.isNotEmpty() && rewrites.size <= 10)
        rewrites.zipWithNext().forEach { (a, b) -> assertTrue("$rewrites", b - a > 1) }
    }

    /** \u9ed8\u8ba4\u4e0d\u6309\u8f6e\u6570\u89e6\u53d1(\u53ea\u6309\u5927\u5c0f),40 \u8f6e\u5728 1M \u7a97\u53e3\u91cc\u539f\u6837\u53d1\u3002 */
    @Test fun withoutFoldEveryRoundCountDoesNotTrigger() {
        val h = head + taps(40)
        val c = ContextCompressor(TOOLS).compress(h, contextTokens = 1_000_000)
        assertEquals(h, c.messages)
        assertEquals(0, c.foldedSteps)
    }

    /** \u89e6\u53d1\u70b9\u521a\u597d\u4f4e\u4e8e\u6574\u4efd\u8bf7\u6c42\u7684\u7a97\u53e3:\u538b\u4e00\u6b21\u5c31\u80fd\u56de\u5230\u76ee\u6807\u4ee5\u4e0b,\u7528\u6700\u8f7b\u7684\u4e00\u7ea7(\u7559\u6700\u8fd1 12 \u6b21\u5f80\u8fd4)\u3002 */
    private fun justOver(h: List<Message>) = windowFor(uncalibrated(h)) - 1

    @Test fun foldsOldestKeepsRecent12() {
        val h = head + taps(40)
        val c = ContextCompressor(TOOLS).compress(h, contextTokens = justOver(h))
        assertEquals(28, c.foldedSteps)
        assertEquals(12, toolRounds(c.messages))
        // \u4efb\u52a1\u539f\u8bdd\u4e0e\u6210\u529f\u6807\u51c6\u539f\u6837\u5728\u6700\u524d,\u5176\u540e\u662f\u6458\u8981,\u518d\u540e\u662f\u6700\u8fd1 12 \u6b21\u5f80\u8fd4\u539f\u6837
        assertEquals(head, c.messages.take(2))
        assertTrue(summary(c.messages) == c.messages[2].plainText())
        assertEquals(ContextKind.Notice, ContextBuilder.kindOf(c.messages[2]))
        assertEquals(h.takeLast(24), c.messages.drop(3))
        val s = summary(c.messages)!!
        assertTrue(s, "Step 1 phone_tap(\u6309\u94ae1) → applied" in s && "Step 28 phone_tap(\u6309\u94ae28) → applied" in s && "Step 29" !in s)
    }

    @Test fun keepsTheAskUserRoundEvenWhenATaskProgressCallComesFirst() {
        // #714 lets a round carry a task_progress call ahead of the one action that
        // actually runs. The compressor must judge the round by that action, not
        // by the progress report, or the user's answer is folded away.
        val ask = listOf(
            Message(Role.Assistant, listOf(
                Part.ToolCall("p1", "task_progress", """{"updates":[]}"""),
                Part.ToolCall("a1", "ask_user", """{"question":"Continue?"}"""),
            ), Author.Orbit),
            Message(Role.Tool, listOf(
                Part.ToolResult("p1", """{"ok":true}""", isError = false),
                Part.ToolResult("a1", """{"answer":"yes"}""", isError = false),
            ), Author.Orbit),
        )
        val h = head + taps(30) + ask + taps(20)
        val c = ContextCompressor(TOOLS).compress(h, contextTokens = justOver(h))
        assertTrue(
            "the ask_user round was folded",
            c.messages.any { m -> m.parts.any { it is Part.ToolCall && it.name == "ask_user" } },
        )
        assertTrue(
            "the user's answer was folded",
            c.messages.any { m -> m.parts.any { it is Part.ToolResult && it.callId == "a1" } },
        )
    }

    @Test fun appendOnlyBetweenCompactions() {
        val all = head + taps(120)
        fun h(n: Int) = all.take(head.size + 2 * n)
        val c = ContextCompressor(TOOLS)
        val ctx = 8000
        val outs = (1..120).map { c.compress(h(it), contextTokens = ctx) }
        val rewrites = outs.zipWithNext().withIndex().filter { (_, p) -> p.first.messages != p.second.messages.take(p.first.messages.size) }.map { it.index + 2 }
        val folds = outs.zipWithNext().withIndex().filter { (_, p) -> p.first.foldedSteps != p.second.foldedSteps }.map { it.index + 2 }
        // \u6bcf\u6b21\u6539\u5199\u90fd\u662f\u4e00\u6b21\u538b\u7f29(\u6298\u53e0\u6570\u53d8\u4e86),\u4e24\u6b21\u538b\u7f29\u4e4b\u95f4\u53ea\u8ffd\u52a0;\u538b\u7f29\u6b21\u6570\u8fdc\u5c11\u4e8e\u6b65\u6570
        assertEquals(folds, rewrites)
        assertTrue("$rewrites", rewrites.isNotEmpty() && rewrites.size <= 10)
        rewrites.zipWithNext().forEach { (a, b) -> assertTrue("$rewrites", b - a > 1) }
        // \u53d1\u51fa\u7684\u6574\u4efd\u8bf7\u6c42\u59cb\u7ec8\u5728\u53ef\u7528\u7a97\u53e3(\u6263\u6389\u8f93\u51fa\u9884\u7559)\u4ee5\u5185
        outs.forEach { assertTrue(uncalibrated(it.messages) <= ContextLimits.of(ctx).usable) }
    }

    @Test fun oversizedNewestResultIsShrunkToFitTheWindow() {
        val huge = round("run_command", """{"command":"cat big.log"}""",
            """{"ok":true,"exitCode":0,"output":"${"\u65e5\u5fd7".repeat(40_000)}"}""")
        val h = head + taps(3) + huge
        val ctx = 16_000
        val c = ContextCompressor(TOOLS).compress(h, contextTokens = ctx, fixedOverhead = 1000)
        assertTrue("${uncalibrated(c.messages, 1000)}", uncalibrated(c.messages, 1000) <= ContextLimits.of(ctx).usable)
        val last = c.messages.last().parts.filterIsInstance<Part.ToolResult>().single()
        assertTrue(last.content, HistoryPruner.OMITTED_READ in last.content && "\"exitCode\":0" in last.content)
        val calls = c.messages.flatMap { m -> m.parts.filterIsInstance<Part.ToolCall>().map { it.id } }
        val results = c.messages.flatMap { m -> m.parts.filterIsInstance<Part.ToolResult>().map { it.callId } }
        assertEquals(calls, results)
    }

    @Test fun downwardCalibrationCannotLetOneHugeScreenBypassCompaction() = runTest {
        val first = ModelReply(
            listOf(Part.ToolCall("open_settings", "phone_launch_app", """{"package":"com.android.settings"}""")),
            StopReason.ToolUse, Usage(inputTokens = 972, outputTokens = 20),
        )
        val transport = FakeModel(first, answerReply("done"), contextTokens = 32_768)
        val caller = ModelCaller(transport, toolDispatcher(FakeScreen()), null, SpeedFlags.OFF, RetryPolicy.NONE, {}, { 0 })
        caller.reset("")
        // \u5b57\u7b26\u6570\u4e0d\u662f token \u6570:\u8fd9\u4efd\u5f00\u5c40\u539f\u6587\u7ea6 8K \u5b57\u7b26;\u5047\u670d\u52a1\u7aef\u62a5 972 \u8f93\u5165 token,\u65e7\u903b\u8f91\u4f1a\u628a\u589e\u91cf\u4f30\u7b97\u538b\u5230\u4e0b\u9650 0.5\u3002
        val opening = listOf(Message(Role.User, listOf(Part.Text("x".repeat(8_000))), Author.User))
        caller.ask(opening, emptyList(), step = 1)
        val reply = Message(Role.Assistant, first.parts, Author.Orbit)
        caller.noteReply(reply, transport, first.usage)

        val elements = (1..400).joinToString(",") { i ->
            """{"ref":"@e$i","role":"TextView","name":"Setting item $i","center":{"x":500,"y":100},"bounds":[0,0,1080,120],"resourceId":"android:id/title"}"""
        }
        val nodes = (1..400).joinToString(",") { i ->
            """{"role":"TextView","ref":"@e$i","text":"Setting item $i","resourceId":"android:id/title","bounds":[0,0,1080,120]}"""
        }
        val screen = """{"ok":true,"snapshotId":"settings","elements":[$elements],"tree":[{"id":1,"type":"application","nodes":[$nodes]}]}"""
        assertTrue("test fixture chars=${screen.length}", screen.length > 90_000)
        assertTrue(
            "test fixture must reproduce the old trigger bypass",
            972 + 20 + UsageMeter.estimate(TokenEstimate.of(screen), 0.5) < ContextLimits.of(32_768).trigger,
        )
        val history = opening + reply + Message(Role.Tool, listOf(Part.ToolResult("open_settings", screen, false)), Author.Orbit)
        caller.ask(history, emptyList(), step = 2)

        val sent = transport.requests[1]
        val result = sent.flatMap { it.parts }.filterIsInstance<Part.ToolResult>().single()
        assertTrue("a single new screen must be capped before sending", HistoryPruner.OMITTED_READ in result.content)
        assertTrue("raw JSON must not be resent at ${screen.length} chars", "android:id/title" !in result.content)
        assertTrue(uncalibrated(sent) <= ContextLimits.of(32_768).usable)
    }

    @Test fun overheadHeavySmallWindowNeverExceedsTheWindow() {
        val all = head + taps(40)
        val ctx = 4000
        val overhead = 1800
        val c = ContextCompressor(TOOLS)
        // \u56fa\u5b9a\u5f00\u9500\u51e0\u4e4e\u5360\u6ee1\u89e6\u53d1\u70b9:\u6bcf\u6b21\u538b\u7f29\u540e\u6709\u56de\u5dee,\u4e0d\u4f1a\u6bcf\u6b65\u90fd\u538b;\u53d1\u51fa\u7684\u6574\u4efd\u8bf7\u6c42\u59cb\u7ec8\u653e\u5f97\u4e0b
        var rewrites = 0
        for (n in 1..40) {
            val out = c.compress(all.take(head.size + 2 * n), contextTokens = ctx, fixedOverhead = overhead)
            if (out.rewritten) rewrites++
            assertTrue("$n: ${uncalibrated(out.messages, overhead)}", uncalibrated(out.messages, overhead) <= ctx)
        }
        assertTrue("$rewrites", rewrites in 1..20)
    }

    @Test fun foldedObservationsKeepScreenshotId() {
        val obs = round("phone_observe", "{}", """{"ok":true,"snapshotId":"s1","screenshotId":7,"elements":[],"pad":"$pad"}""")
        val dump = round("phone_list_elements", "{}", """{"ok":true,"snapshotId":"s2","screenshotId":8,"pad":"$pad"}""")
        val h = head + obs + dump + taps(20)
        val s = summary(ContextCompressor(TOOLS).compress(h, contextTokens = 1000).messages)!!
        assertTrue(s, "Step 1 phone_observe #7 → applied" in s && "Step 2 phone_list_elements #8 → applied" in s)
    }

    @Test fun pinnedMessagesKept() {
        val knowledge = Message(Role.User, listOf(Part.Text(ContextBuilder.envelope(ContextKind.AppKnowledge, "\u5929\u6c14 App", "…"))), Author.Orbit)
        val inputRound = round("ask_user", """{"prompt":"\u54ea\u4e2a\u57ce\u5e02?"}""", """{"ok":true}""") +
            Message(Role.User, listOf(Part.Text("\u5317\u4eac")), Author.Orbit)
        // \u8ffd\u95ee\u7684\u56de\u7b54\u4e5f\u53ef\u80fd\u76f4\u63a5\u4f5c\u4e3a\u5de5\u5177\u7ed3\u679c
        val inputAsResult = round("ask_user", """{"prompt":"\u54ea\u5929?"}""", """{"ok":true,"answer":"\u660e\u5929"}""")
        val confirmRound = round("request_confirmation", """{"action":"send"}""", """{"ok":true,"approved":true}""")
        val takeoverRound = round("hand_to_user", """{"reason":"login","message":"\u8bf7\u767b\u5f55"}""", """{"outcome":"complete","ok":true}""")
        val h = head + taps(2) + knowledge + inputRound + taps(2) + takeoverRound + inputAsResult + confirmRound + taps(20)
        val c = ContextCompressor(TOOLS).compress(h, contextTokens = 1000)
        for (m in head + knowledge + inputRound + takeoverRound + inputAsResult + confirmRound) assertTrue("$m", m in c.messages)
        assertTrue(c.foldedSteps > 0)
        val summaries = c.messages.mapNotNull { m -> m.plainText().takeIf { it.startsWith(ContextCompressor.HEADER) } }
        assertTrue(summaries.flatMap { it.lines() }.none { "request_" in it || "hand_to_user" in it })
        // \u4fdd\u7559\u4e0b\u6765\u7684\u987a\u5e8f\u4e0d\u53d8
        val kept = c.messages.filter { it in h }
        assertEquals(h.filter { it in kept }, kept)
    }

    @Test fun domainKnowledgeAfterWebRoundStaysPinned() {
        val nav = round("web_navigate", """{"url":"https://shop.example.com/"}""",
            """{"ok":true,"surface":"web","tabId":"t1","url":"https://shop.example.com/","pad":"$pad"}""")
        val siteKnowledge = Message(Role.User, listOf(Part.Text(ContextBuilder.envelope(ContextKind.SiteKnowledge, "\u597d\u5e97", "\u7f51\u9875\u505a\u6cd5…"))), Author.Orbit)
        val h = head + taps(2) + nav + siteKnowledge + taps(20)
        val c = ContextCompressor(TOOLS).compress(h, contextTokens = 1000)
        assertTrue(c.foldedSteps > 0)
        assertTrue(siteKnowledge in c.messages)
        assertTrue("\u6240\u5728\u7684\u5f80\u8fd4\u88ab\u6298\u53e0\u4e86", nav.first() !in c.messages)
    }

    @Test fun pairingIntactAfterFold() {
        val skipped = Part.ToolCall("p2", "phone_tap", "{}")
        val parallel = listOf(
            Message(Role.Assistant, listOf(Part.ToolCall("p1", "phone_observe", "{}"), skipped), Author.Orbit),
            Message(Role.Tool, listOf(Part.ToolResult("p1", """{"ok":true,"elements":[]}""", false),
                Part.ToolResult("p2", """{"ok":false,"error":"parallel_tool_call_skipped"}""", true)), Author.Orbit),
            Message(Role.User, listOf(Part.Text("Current phone screenshot"), Part.Image("aaa")), Author.Orbit),
        )
        val h = head + taps(3) + parallel + taps(3) + parallel.map { m ->
            Message(m.role, m.parts.map { p -> when (p) {
                is Part.ToolCall -> p.copy(id = p.id + "b"); is Part.ToolResult -> p.copy(callId = p.callId + "b"); else -> p } }, Author.Orbit)
        } + taps(12)
        for (aggressive in listOf(false, true)) {
            val out = ContextCompressor(TOOLS).compress(h, contextTokens = 1000, aggressive = aggressive).messages
            val calls = out.flatMap { m -> m.parts.filterIsInstance<Part.ToolCall>().map { it.id } }
            val results = out.flatMap { m -> m.parts.filterIsInstance<Part.ToolResult>().map { it.callId } }
            assertEquals(calls.sorted(), results.sorted())
            out.forEachIndexed { i, m ->
                m.parts.filterIsInstance<Part.ToolResult>().forEach { r ->
                    val prev = out.subList(0, i).last { it.role == Role.Assistant }
                    assertTrue(prev.parts.any { it is Part.ToolCall && it.id == r.callId })
                }
            }
        }
    }

    @Test fun aggressiveKeeps6() {
        val h = head + taps(20)
        // \u6a21\u578b\u5df2\u8bf4\u8d85\u957f:\u4e0d\u8bba\u4f30\u7b97\u591a\u5c11\u90fd\u538b
        val c = ContextCompressor(TOOLS).compress(h, contextTokens = 1_000_000, aggressive = true)
        // \u6298 14 \u6b21,\u7559\u6700\u8fd1 6 \u6b21
        assertEquals(14, c.foldedSteps)
        assertEquals(6, toolRounds(c.messages))
        assertEquals(h.takeLast(12), c.messages.takeLast(12))
    }

    @Test fun summaryLineFormat() {
        val h = head +
            round("phone_tap", """{"ref":"@e3","snapshotId":"s1","target":"\u8bbe\u7f6e"}""", """{"ok":true,"changed":true}""") +
            round("phone_scroll", """{"direction":"down"}""", """{"ok":true,"changed":false}""") +
            round("phone_launch_app", """{"package":"com.x"}""", """{"ok":false,"error":"app_not_found","message":"…"}""") +
            round("phone_back") +
            round("phone_type_text", """{"text":"${"\u5929\u6c14".repeat(30)}"}""", """{"ok":true}""") +
            listOf(Message(Role.Assistant, listOf(Part.Text("\u6211\u60f3\u60f3")), Author.Orbit), Message(Role.User, listOf(Part.Text("nudge")), Author.Orbit)) +
            round("phone_observe", "{}", """{"ok":true,"elements":[]}""") +
            taps(12)
        val s = ContextCompressor(TOOLS).compress(h, contextTokens = 100).let { summary(it.messages)!! }
        assertEquals(
            listOf(
                ContextCompressor.HEADER,
                ContextCompressor.SUMMARY_REMINDER,
                "Step 1 phone_tap(\u8bbe\u7f6e) → applied",
                "Step 2 phone_scroll(down) → no change",
                "Step 3 phone_launch_app(com.x) → app_not_found",
                "Step 4 phone_back → applied",
                "Step 5 phone_type_text(${"\u5929\u6c14".repeat(10)}…) → applied",
                "Step 7 phone_observe → applied",
            ),
            s.lines().take(8),
        )
    }

    @Test fun oneSummaryPerContiguousRun() {
        val takeover = round("hand_to_user", """{"reason":"login"}""", """{"outcome":"complete","ok":true}""")
        val h = head + taps(3) + takeover + taps(2) + taps(12)
        // \u6a21\u578b\u62a5\u8fc7\u8d85\u957f:\u7559\u6700\u8fd1 6 \u6b21\u5f80\u8fd4
        val out = ContextCompressor(TOOLS).compress(h, contextTokens = 1_000_000, aggressive = true).messages
        val texts = out.map { it.plainText() }
        // \u5f00\u5934 2 \u6761,\u7b2c\u4e00\u6bb5\u6458\u8981,\u4fdd\u7559\u7684\u63a5\u7ba1\u5f80\u8fd4,\u7b2c\u4e8c\u6bb5\u6458\u8981,\u6700\u8fd1 6 \u6b21\u5f80\u8fd4
        assertTrue(texts[2]!!.startsWith(ContextCompressor.HEADER) && "Step 3" in texts[2]!! && "Step 5" !in texts[2]!!)
        assertEquals(takeover, out.subList(3, 5))
        assertTrue(texts[5]!!.startsWith(ContextCompressor.HEADER))
        assertEquals(listOf(ContextCompressor.HEADER, ContextCompressor.SUMMARY_REMINDER) + listOf("Step 5 phone_tap(\u6309\u94ae1) → applied", "Step 6 phone_tap(\u6309\u94ae2) → applied") +
            (7..12).map { "Step $it phone_tap(\u6309\u94ae${it - 6}) → applied" },
            texts[5]!!.lines())
        assertEquals(2 + 1 + 2 + 1 + 12, out.size)
    }

    @Test fun resultOutcomes() {
        fun one(result: Part.ToolResult?): String {
            val id = "r${++seq}"
            val r = listOf(Message(Role.Assistant, listOf(Part.ToolCall(id, "phone_tap", "{}")), Author.Orbit)) +
                listOfNotNull(result?.let { Message(Role.Tool, listOf(it.copy(callId = id)), Author.Orbit) })
            val h = head + r + taps(12)
            return summary(ContextCompressor(TOOLS).compress(h, contextTokens = 100).messages)!!.lines()[2].substringAfter(" → ")
        }
        assertEquals("no result", one(null))
        assertEquals("failed", one(Part.ToolResult("", """{"message":"boom"}""", isError = true)))
        assertEquals("ref_expired", one(Part.ToolResult("", """{"error":"ref_expired"}""", isError = true)))
        assertEquals("timeout", one(Part.ToolResult("", "timeout", isError = true)))
        assertEquals("failed", one(Part.ToolResult("", "\u51fa\u4e86\u70b9\u95ee\u9898", isError = true)))
        assertEquals("applied", one(Part.ToolResult("", "done", isError = false)))
    }

    @Test fun fixedOverheadCountsAgainstBudget() {
        val h = head + taps(20)
        val context = windowFor(uncalibrated(h))
        assertEquals(0, ContextCompressor(TOOLS).compress(h, context).foldedSteps)
        assertTrue(ContextCompressor(TOOLS).compress(h, context, fixedOverhead = 100).foldedSteps > 0)
    }

    @Test fun keepsLatestFullReadAndDiffChain() {
        val full = round("phone_observe", "{}", """{"ok":true,"snapshotId":"s1","elements":[{"ref":"@e1"}],"pad":"$pad"}""")
        val diffs = (2..3).flatMap { round("phone_back", "{}", """{"ok":true,"screen":{"snapshotId":"s$it","full":false,"added":[]},"pad":"$pad"}""") }
        val h = head + taps(3) + full + diffs + taps(20)
        val out = ContextCompressor(TOOLS,diffScreens = true).compress(h, contextTokens = 1000).messages
        val kept = out.flatMap { it.parts }.filterIsInstance<Part.ToolResult>().map { it.content }
        assertTrue(kept.any { "\"s1\"" in it })
        // \u4e4b\u524d\u7684\u666e\u901a\u5f80\u8fd4\u7167\u5e38\u6298\u53e0
        assertTrue(summary(out)!!.contains("tap(\u6309\u94ae1)"))
        // \u72e0\u538b\u7f29\u65f6\u4e0d\u4fdd\u7559
        val hard = ContextCompressor(TOOLS,diffScreens = true).compress(h, contextTokens = 1000, aggressive = true).messages
        assertTrue(hard.flatMap { it.parts }.filterIsInstance<Part.ToolResult>().none { "\"s1\"" in it.content })
    }

    // #263:\u53ea\u6298\u5230\u7559 12 \u8f6e\u90a3\u4e00\u6863\u65f6,\u7559\u4e0b\u7684\u5f80\u8fd4\u91cc\u7684\u5c4f\u5e55\u81ea\u5df1\u770b\u5f97\u61c2(\u7b2c\u4e00\u4efd\u662f\u5168\u91cf s9),\u8fb9\u754c\u524d\u90a3\u4efd\u5168\u91cf s1 \u7167\u5e38\u6298\u53e0;
    // s9 \u662f\u63a5\u5728 s3 \u540e\u9762\u7684\u5dee\u5f02\u65f6 s1 \u7167\u65e7\u7559\u7740(\u6cbf\u7528\u539f\u6765\u7684\u505a\u6cd5;s3 \u5df2\u6362\u6210\u5360\u4f4d,s1 \u5e76\u4e0d\u8db3\u4ee5\u770b\u61c2 s9)
    @Test fun dropsEarlierFullReadWhenKeptScreensAreSelfContained() {
        val (folded, kept) = compressWithLatest("""{"snapshotId":"s9","full":true,"elements":[{"ref":"@e1"}]}""")
        assertTrue(kept.any { "\"s9\"" in it } && kept.none { "\"s1\"" in it })
        val (foldedWithBase, keptWithBase) = compressWithLatest("""{"snapshotId":"s9","base":"s3","full":false,"added":[]}""")
        assertTrue(keptWithBase.any { "\"s9\"" in it } && keptWithBase.any { "\"s1\"" in it })
        // \u4e24\u6b21\u90fd\u505c\u5728\u7559 12 \u8f6e\u90a3\u4e00\u6863:\u524d 30 \u6b21\u70b9\u6309\u3001\u4e24\u6b21\u5dee\u5f02\u548c(\u7b2c\u4e00\u6b21)s1 \u6298\u6389
        assertEquals(listOf(38, 37), listOf(folded, foldedWithBase))
    }

    @Test fun keepsTableObservationAsBaseForLaterDiff() {
        val (_, kept) = compressWithLatest("""{"snapshotId":"s9","base":"s1","full":false,"added":[]}""",
            rows = """"elementTables":[{"columns":["ref"],"rows":[["@e1"]]}]""")
        assertTrue(kept.any { "elementTables" in it && "\"s1\"" in it })
    }

    // \u624b\u673a\u548c\u7f51\u9875\u5404\u6709\u5404\u7684\u5dee\u5f02\u94fe:\u7559\u4e0b\u7684\u5f80\u8fd4\u91cc\u5148\u6709\u7f51\u9875\u7684\u5168\u91cf,\u624b\u673a\u7684\u5dee\u5f02\u4ecd\u63a5\u5728\u8fb9\u754c\u524d\u624b\u673a\u90a3\u4efd\u5168\u91cf\u540e\u9762,\u5b83\u4e0d\u80fd\u6298
    @Test fun keepsPhoneBaseWhenKeptRoundsStartWithAWebFullScreen() {
        val web = round("web_interact", "{}", """{"ok":true,"screen":{"snapshotId":"w1","full":true,"elements":[{"ref":"@w1"}]},"pad":"$pad"}""")
        val (folded, kept) = compressWithLatest("""{"snapshotId":"p2","base":"s3","full":false,"added":[]}""", before = web)
        assertTrue(kept.any { "\"w1\"" in it } && kept.any { "\"s1\"" in it })
        assertEquals(37, folded)
    }

    /** \u8fb9\u754c\u524d:30 \u6b21\u70b9\u6309\u3001\u5168\u91cf s1\u3001\u4e24\u6b21\u5dee\u5f02\u30015 \u6b21\u70b9\u6309;\u7559\u4e0b\u7684 12 \u6b21:[before]\u3001\u5e26 [screen] \u7684\u4e00\u6b21\u8fd4\u56de\u3001\u5176\u4f59\u70b9\u6309\u3002\u8fd4\u56de\u6298\u4e86\u51e0\u6b65\u548c\u7559\u4e0b\u7684\u5de5\u5177\u7ed3\u679c\u3002 */
    private fun compressWithLatest(screen: String, before: List<Message> = emptyList(), rows: String = """"elements":[{"ref":"@e1"}]"""): Pair<Int, List<String>> {
        val full = round("phone_observe", "{}", """{"ok":true,"snapshotId":"s1",$rows,"pad":"$pad"}""")
        val diffs = (2..3).flatMap { round("phone_back", "{}", """{"ok":true,"screen":{"snapshotId":"s$it","base":"s${it - 1}","full":false,"added":[]},"pad":"$pad"}""") }
        val latest = round("phone_back", "{}", """{"ok":true,"screen":$screen,"pad":"$pad"}""")
        val h = head + taps(30) + full + diffs + taps(5) + before + latest + taps(11 - before.size / 2)
        val c = ContextCompressor(TOOLS, diffScreens = true).compress(h, contextTokens = 10_000)
        return c.foldedSteps to c.messages.flatMap { it.parts }.filterIsInstance<Part.ToolResult>().map { it.content }
    }
}
