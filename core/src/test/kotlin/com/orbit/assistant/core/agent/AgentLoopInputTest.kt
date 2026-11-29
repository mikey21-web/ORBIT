package com.orbit.assistant.core.agent

import com.orbit.assistant.core.model.ModelReply
import com.orbit.assistant.core.model.Part
import com.orbit.assistant.core.model.Role
import com.orbit.assistant.core.model.StopReason
import com.orbit.assistant.core.run.record.RunEvent
import com.orbit.assistant.core.run.record.RunSink
import com.orbit.assistant.core.tool.FakeScreen
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import com.orbit.assistant.core.assembly.toolDispatcher

private var seq = 0
private fun call(name: String, args: String = "{}") = Part.ToolCall("i${++seq}", name, args)
private fun tools(vararg calls: Part.ToolCall) = ModelReply(calls.toList(), StopReason.ToolUse, null)
private fun text(s: String) = ModelReply(listOf(Part.Text(s)), StopReason.EndTurn, null)
private const val DONE = "\u597d\u4e86"
private fun finish() = com.orbit.assistant.core.testing.answerReply("\u597d\u4e86")

@OptIn(ExperimentalCoroutinesApi::class)
class AgentLoopInputTest {
    private class ListSink : RunSink {
        val events = mutableListOf<RunEvent>()
        override fun event(e: RunEvent) { events += e }
    }

    private fun ask(options: String = ""","options":["\u540c\u4e8b\u5f20\u4f1f","\u540c\u5b66\u5f20\u4f1f"]""") = call("ask_user", """{"prompt":"\u53d1\u7ed9\u54ea\u4e2a\u5f20\u4f1f?"$options}""")
    private fun loop(m: FakeModel, timeoutMs: Long = 15 * 60_000L, sink: RunSink = RunSink.NONE) =
        AgentLoop(m, toolDispatcher(FakeScreen()), "BASE", sink = sink, inputTimeoutMs = timeoutMs)

    /** \u7b2c [i] \u6b21\u8bf7\u6c42\u91cc\u914d\u5bf9 [c] \u7684\u5de5\u5177\u7ed3\u679c,\u5e76\u65ad\u8a00\u540e\u9762\u6ca1\u6709\u53e6\u8d77\u7684\u7528\u6237\u6d88\u606f\u3002 */
    private fun FakeModel.resultFor(c: Part.ToolCall, i: Int = 1): JsonObject {
        val h = requests[i].withoutRuntime()
        val at = h.indexOfFirst { m -> m.parts.any { it is Part.ToolCall && it.id == c.id } }
        val r = h[at + 1].parts.filterIsInstance<Part.ToolResult>().single()
        assertEquals(c.id, r.callId)
        assertEquals("answer is the tool result, no extra user message", at + 2, h.size)
        return Json.parseToJsonElement(r.content).jsonObject
    }

    private fun JsonObject.s(k: String) = this[k]!!.jsonPrimitive.content

    @Test fun answerIsToolResult() = runTest {
        val c = ask()
        val m = FakeModel(tools(c), finish(), finish())
        val l = loop(m)
        val run = async { l.run("t") }
        runCurrent() // advanceUntilIdle \u4f1a\u628a\u865a\u62df\u65f6\u95f4\u63a8\u8fc7\u8ffd\u95ee\u65f6\u9650
        assertEquals(TaskState.WaitingInput("\u53d1\u7ed9\u54ea\u4e2a\u5f20\u4f1f?", listOf("\u540c\u4e8b\u5f20\u4f1f", "\u540c\u5b66\u5f20\u4f1f")), l.state.value)
        assertTrue(l.answerInput("\u5c31\u7b2c\u4e00\u4e2a\u5427"))
        com.orbit.assistant.core.testing.assertAnswered(DONE, run.await())
        // \u7528\u6237\u7b54\u4e86\u3001\u6a21\u578b\u4ec0\u4e48\u4e5f\u6ca1\u505a\u5c31\u8981\u4ea4\u56de\u7b54:\u63d0\u9192\u4e00\u6b21\u7167\u505a(\u6216\u8bf4\u660e\u4e3a\u4ec0\u4e48\u4e0d\u505a),\u7b2c\u4e8c\u6b21\u7167\u5e38\u6536\u4e0b
        val nudge = com.orbit.assistant.core.agent.ContextBuilder.bodyOf(m.requests[2].last()).orEmpty()
        assertTrue(nudge, "\u53d1\u7ed9\u54ea\u4e2a\u5f20\u4f1f?" in nudge && "Carry it out" in nudge)
        assertEquals(3, m.requests.size)
        val r = m.resultFor(c)
        assertEquals("true", r.s("ok")); assertEquals("\u5c31\u7b2c\u4e00\u4e2a\u5427", r.s("answer"))
        assertEquals(Role.Tool, m.requests[1].withoutRuntime().last().role)
    }

    @Test fun optionTextReturnedVerbatim() = runTest {
        val c = ask()
        val m = FakeModel(tools(c), finish())
        val l = loop(m)
        val run = async { l.run("t") }
        runCurrent() // advanceUntilIdle \u4f1a\u628a\u865a\u62df\u65f6\u95f4\u63a8\u8fc7\u8ffd\u95ee\u65f6\u9650
        l.answerInput("\u540c\u5b66\u5f20\u4f1f")
        run.await()
        assertEquals("\u540c\u5b66\u5f20\u4f1f", m.resultFor(c).s("answer"))
    }

    @Test fun timeoutIsErrorNotEmptyAnswer() = runTest {
        val c = ask()
        val m = FakeModel(tools(c), finish())
        val l = loop(m, timeoutMs = 60_000)
        val run = async { l.run("t") }
        runCurrent()
        advanceTimeBy(59_000); runCurrent()
        assertTrue(l.state.value is TaskState.WaitingInput)
        advanceTimeBy(2_000); runCurrent()
        com.orbit.assistant.core.testing.assertAnswered(DONE, run.await())
        val r = m.resultFor(c)
        assertEquals("false", r.s("ok")); assertEquals("no_answer", r.s("error"))
        assertEquals("No answer came within the time limit.", r.s("message")); assertEquals("true", r.s("recoverable"))
        assertEquals("false", r.s("counts_as_failure"))
        assertNull(r["answer"])
        // \u8d85\u65f6\u540e\u624d\u5230\u7684\u56de\u7b54\u4e0d\u7b97\u6570,\u754c\u9762\u636e\u6b64\u544a\u8bc9\u7528\u6237\u6765\u665a\u4e86
        assertFalse(l.answerInput("\u665a\u4e86"))
    }

    @Test fun defaultTimeoutIsFifteenMinutes() = runTest {
        val c = ask()
        val m = FakeModel(tools(c), finish())
        val l = AgentLoop(m, toolDispatcher(FakeScreen()), "BASE")
        val run = async { l.run("t") }
        runCurrent()
        advanceTimeBy(15 * 60_000L - 1_000); runCurrent()
        assertTrue(l.state.value is TaskState.WaitingInput)
        advanceTimeBy(2_000)
        run.await()
        assertEquals("no_answer", m.resultFor(c).s("error"))
    }

    @Test fun cancelDuringWaitEndsCancelled() = runTest {
        val m = FakeModel(tools(ask()))
        val l = loop(m)
        val run = async { l.run("t") }
        advanceTimeBy(1_000); runCurrent()
        assertTrue(l.state.value is TaskState.WaitingInput)
        l.cancel()
        assertEquals(TaskState.Cancelled, run.await())
        assertEquals(TaskState.Cancelled, l.state.value)
        assertEquals(1, m.requests.size)
    }

    @Test fun answerNotWrittenToRunRecord() = runTest {
        val sink = ListSink()
        val m = FakeModel(tools(ask(options = "")), finish())
        val l = loop(m, sink = sink)
        val run = async { l.run("t") }
        runCurrent() // advanceUntilIdle \u4f1a\u628a\u865a\u62df\u65f6\u95f4\u63a8\u8fc7\u8ffd\u95ee\u65f6\u9650
        l.answerInput("\u9a8c\u8bc1\u7801 834921")
        run.await()
        assertFalse(sink.events.toString(), "834921" in sink.events.toString())
        assertTrue(sink.events.any { it is RunEvent.ToolResult && it.tool == "ask_user" })
    }

}
