package com.orbit.assistant.core.agent

import com.orbit.assistant.core.model.ModelReply
import com.orbit.assistant.core.model.Part
import com.orbit.assistant.core.model.Role
import com.orbit.assistant.core.model.StopReason
import com.orbit.assistant.core.run.record.RunEvent
import com.orbit.assistant.core.run.record.RunSink
import com.orbit.assistant.core.tool.FakeScreen
import com.orbit.assistant.core.tool.HandBack
import com.orbit.assistant.core.tool.HandBackOutcome
import com.orbit.assistant.core.safety.verify.Verifier
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import com.orbit.assistant.core.assembly.toolDispatcher

private var seq = 0
private fun call(name: String, args: String = "{}") = Part.ToolCall("t${++seq}", name, args)
private fun tools(vararg calls: Part.ToolCall) = ModelReply(calls.toList(), StopReason.ToolUse, null)
private fun text(s: String) = ModelReply(listOf(Part.Text(s)), StopReason.EndTurn, null)
private const val ANSWER = "\u4ed8\u597d\u4e86"
private fun finish() = com.orbit.assistant.core.testing.answerReply("\u4ed8\u597d\u4e86")
private const val FAIL = """{"checks": [{"criterion": "\u5df2\u4ed8\u6b3e", "status": "unmet", "quote": null}], "verdict": "fail", "reason": "\u63a5\u7ba1\u88ab\u8df3\u8fc7,\u6ca1\u6709\u4ed8\u6b3e"}"""

@OptIn(ExperimentalCoroutinesApi::class)
class AgentLoopTakeoverTest {
    private class ListSink : RunSink {
        val events = mutableListOf<RunEvent>()
        override fun event(e: RunEvent) { events += e }
    }

    private fun takeover(args: String = """{"reason":"login","message":"\u8bf7\u767b\u5f55"}""") = call("hand_to_user", args)

    /** \u8dd1\u5230\u7b49\u5f85\u63a5\u7ba1,\u4ea4\u56de [back],\u8fd4\u56de\u7ed3\u675f\u72b6\u6001\u548c\u4ea4\u56de\u540e\u7684\u90a3\u6b21\u6a21\u578b\u8bf7\u6c42\u91cc\u7684\u6700\u540e\u4e00\u6761\u6d88\u606f\u3002 */
    private suspend fun TestScope.handBack(
        back: HandBack, main: FakeModel = FakeModel(tools(takeover()), finish()),
        verifier: Verifier? = null, sink: RunSink = RunSink.NONE,
    ): Pair<TaskState, AgentLoop> {
        val l = AgentLoop(main, toolDispatcher(FakeScreen()), "BASE", sink = sink, verifier = verifier)
        val run = async { l.run("t") }
        advanceUntilIdle()
        assertTrue(l.state.value.toString(), l.state.value is TaskState.WaitingTakeover)
        l.resumeAfterTakeover(back)
        return run.await() to l
    }

    private fun FakeModel.takeoverResult(): JsonObject {
        val r = requests[1].withoutRuntime().last()
        assertEquals(Role.Tool, r.role)
        return Json.parseToJsonElement(r.parts.filterIsInstance<Part.ToolResult>().single().content).jsonObject
    }

    private fun JsonObject.s(k: String) = this[k]!!.jsonPrimitive.content

    @Test fun paymentFieldsCarriedToState() = runTest {
        val main = FakeModel(tools(takeover("""{"reason":"payment","message":"\u8bf7\u4ed8\u6b3e","item":"\u5496\u5561\u8c46 500g ×1","amount":"¥89.00","address":"\u4e0a\u6d77\u5e02\u67d0\u8def 1 \u53f7"}""")), finish())
        val l = AgentLoop(main, toolDispatcher(FakeScreen()), "BASE")
        val run = async { l.run("t") }
        advanceUntilIdle()
        assertEquals(TaskState.WaitingTakeover("payment", "\u8bf7\u4ed8\u6b3e", item = "\u5496\u5561\u8c46 500g ×1", amount = "¥89.00", address = "\u4e0a\u6d77\u5e02\u67d0\u8def 1 \u53f7"), l.state.value)
        l.resumeAfterTakeover(HandBack(HandBackOutcome.complete))
        run.await()
    }

    @Test fun replyRecordedOnceOnNormalHandBack() = runTest {
        val sink = ListSink()
        handBack(HandBack(HandBackOutcome.complete), sink = sink)
        assertEquals(1, sink.events.count { it is RunEvent.ModelReply && it.tool == "hand_to_user" })
    }

    @Test fun completeResultHasNoteAndCounts() = runTest {
        val main = FakeModel(tools(takeover()), finish())
        val sink = ListSink()
        val (end, _) = handBack(HandBack(HandBackOutcome.complete, durationMs = 4200, inputCount = 3, stoppedAt = "\u8ba2\u5355\u8be6\u60c5"), main, sink = sink)
        com.orbit.assistant.core.testing.assertAnswered(ANSWER, end)
        val r = main.takeoverResult()
        assertTrue(r["ok"]!!.jsonPrimitive.boolean)
        assertEquals("complete", r.s("outcome"))
        assertEquals("4200", r.s("durationMs")); assertEquals("3", r.s("inputCount")); assertEquals("\u8ba2\u5355\u8be6\u60c5", r.s("stoppedAt"))
        assertEquals(UserExchange.HANDBACK_NOTE, r.s("note"))
        assertNull(r["instruction"])
        val ev = sink.events.filterIsInstance<RunEvent.Takeover>().single()
        assertEquals(RunEvent.Takeover(ev.atMs, "login", "complete", 4200, 3), ev)
    }

    @Test fun skippedIsNotSuccess() = runTest {
        // \u8df3\u8fc7\u540e\u6a21\u578b\u76f4\u63a5\u56de\u7b54:\u4ed8\u6b3e\u662f\u4e0d\u53ef\u9006\u7684\u4e8b,\u53e6\u8bf7\u6838\u67e5;\u6838\u67e5\u5668\u62ff\u5230\u7684\u52a8\u4f5c\u6e05\u5355\u5199\u660e\u63a5\u7ba1\u88ab\u8df3\u8fc7,\u5224\u4e0d\u901a\u8fc7,\u56de\u7b54\u6807\u6210\u672a\u786e\u8ba4
        val main = FakeModel(tools(takeover("""{"reason":"payment","message":"\u8bf7\u4ed8\u6b3e","amount":"¥89.00"}""")), finish(), finish(), finish())
        val checker = FakeModel(text(FAIL), text(FAIL), text(FAIL))
        val (end, _) = handBack(HandBack(HandBackOutcome.skipped), main, verifier = Verifier(checker, null))
        val r = main.takeoverResult()
        assertFalse(r["ok"]!!.jsonPrimitive.boolean)
        assertEquals("skipped", r.s("outcome")); assertEquals("takeover_skipped", r.s("reason"))
        assertEquals("false", r.s("counts_as_failure")); assertEquals(UserExchange.NO_HANDBACK_NOTE, r.s("note"))
        val verifierPrompt = checker.requests.first().joinToString("\n") { m -> m.parts.filterIsInstance<Part.Text>().joinToString { it.text } }
        assertTrue(verifierPrompt, "hand_to_user(payment) \u63a5\u7ba1\u88ab\u8df3\u8fc7" in verifierPrompt)
        assertTrue(end.toString(), end is TaskState.Succeeded && !end.verified && end.unconfirmed.isNotEmpty())
    }

    @Test fun handBackWithRestoreFailureReturnsRecoverableToolError() = runTest {
        val main = FakeModel(tools(takeover()), finish())
        val message = "Could not reopen com.chat."
        val (end, _) = handBack(HandBack(HandBackOutcome.complete, appReturnFailure = message), main)

        com.orbit.assistant.core.testing.assertAnswered(ANSWER, end)
        val result = main.takeoverResult()
        assertEquals("complete", result.s("outcome"))
        assertEquals("target_app_restore_failed", result.s("error"))
        assertEquals(message, result.s("message"))
        assertEquals("false", result.s("ok"))
        assertEquals("true", result.s("recoverable"))
        assertEquals("false", result.s("counts_as_failure"))
    }

    @Test fun waitingPastTheOldTimeoutKeepsTheSameRunAlive() = runTest {
        val main = FakeModel(tools(takeover()), finish())
        val l = AgentLoop(main, toolDispatcher(FakeScreen()), "BASE")
        val run = async { l.run("t") }
        advanceUntilIdle()
        val waiting = l.state.value
        advanceTimeBy(16 * 60_000L)
        assertTrue(run.isActive)
        assertEquals(waiting, l.state.value)
        assertTrue(main.requests.size == 1)
        l.resumeAfterTakeover(HandBack(HandBackOutcome.complete))
        com.orbit.assistant.core.testing.assertAnswered(ANSWER, run.await())
        assertEquals("complete", main.takeoverResult().s("outcome"))
    }

    @Test fun timeoutResultShape() = runTest {
        val main = FakeModel(tools(takeover()), finish())
        handBack(HandBack(HandBackOutcome.timeout), main)
        val r = main.takeoverResult()
        assertFalse(r["ok"]!!.jsonPrimitive.boolean)
        assertEquals("timeout", r.s("outcome")); assertEquals("takeover_timeout", r.s("reason"))
        assertEquals("false", r.s("counts_as_failure")); assertEquals(UserExchange.NO_HANDBACK_NOTE, r.s("note"))
        assertNull(r["durationMs"])
    }

    @Test fun userFinishedAddsVerifyOnlyRule() = runTest {
        val main = FakeModel(tools(takeover()), finish())
        handBack(HandBack(HandBackOutcome.complete, userFinished = true), main)
        val r = main.takeoverResult()
        assertEquals("complete", r.s("outcome")); assertEquals("true", r.s("userFinished"))
        assertEquals(UserExchange.HANDBACK_NOTE, r.s("note"))
        assertEquals(UserExchange.USER_FINISHED_PROMPT, r.s("instruction"))
    }

    @Test fun takeoverResultPairsWithCall() = runTest {
        val c = takeover()
        val main = FakeModel(tools(c), finish())
        handBack(HandBack(HandBackOutcome.complete), main)
        val history = main.requests[1].withoutRuntime()
        val i = history.indexOfFirst { m -> m.parts.any { it is Part.ToolCall && it.id == c.id } }
        val result = history[i + 1].parts.filterIsInstance<Part.ToolResult>().single()
        assertEquals(c.id, result.callId)
        assertTrue(result.content, "\"outcome\":\"complete\"" in result.content)
        // \u4ea4\u56de\u7ed3\u679c\u5c31\u662f\u5de5\u5177\u7ed3\u679c,\u540e\u9762\u4e0d\u518d\u53e6\u8d77\u4e00\u6761\u7528\u6237\u6d88\u606f
        assertEquals(i + 2, history.size)
    }

    @Test fun abortedCancelsTask() = runTest {
        val sink = ListSink()
        val (end, l) = handBack(HandBack(HandBackOutcome.aborted), sink = sink)
        // \u53d6\u6d88\u4e86\u4e5f\u7559\u4e0b\u8fd9\u6b21\u6a21\u578b\u56de\u590d,\u4e14\u8bb0\u5728\u7b49\u5f85\u63a5\u7ba1\u4e4b\u524d
        val reply = sink.events.indexOfFirst { it is RunEvent.ModelReply && it.tool == "hand_to_user" }
        assertTrue(sink.events.toString(), reply >= 0)
        assertTrue(reply < sink.events.indexOfFirst { it is RunEvent.State && it.name == "waiting_takeover" })
        assertEquals(TaskState.Cancelled, end)
        assertEquals(TaskState.Cancelled, l.state.value)
    }

    @Test fun legacyNoteWrapperStillHandsBack() = runTest {
        val main = FakeModel(tools(takeover()), finish())
        val l = AgentLoop(main, toolDispatcher(FakeScreen()), "BASE")
        val run = async { l.run("t") }
        advanceUntilIdle()
        l.resumeAfterTakeover(AgentLoop.USER_FINISHED_NOTE)
        run.await()
        val r = main.takeoverResult()
        assertEquals("complete", r.s("outcome")); assertEquals(UserExchange.USER_FINISHED_PROMPT, r.s("instruction"))
    }
}
