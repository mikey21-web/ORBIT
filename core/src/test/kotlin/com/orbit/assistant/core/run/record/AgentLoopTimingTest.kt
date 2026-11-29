package com.orbit.assistant.core.run.record

import com.orbit.assistant.core.agent.AgentLoop
import com.orbit.assistant.core.agent.FakeModel
import com.orbit.assistant.core.model.ChatModel
import com.orbit.assistant.core.model.Message
import com.orbit.assistant.core.model.ModelReply
import com.orbit.assistant.core.model.Part
import com.orbit.assistant.core.model.StopReason
import com.orbit.assistant.core.model.ToolSpec
import com.orbit.assistant.core.screen.uistate.ScreenPort
import com.orbit.assistant.core.tool.FakeScreen
import com.orbit.assistant.core.agent.TaskState
import com.orbit.assistant.core.model.ModelError
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import com.orbit.assistant.core.assembly.toolDispatcher

class AgentLoopTimingTest {
    private var now = 0L
    private val events = mutableListOf<RunEvent>()
    private val sink = object : RunSink {
        override fun event(e: RunEvent) { events += e }
        override fun media(mediaId: Int, png: ByteArray) = Unit
    }
    private var seq = 0
    private fun call(name: String, args: String = "{}") = Part.ToolCall("t${++seq}", name, args)
    private fun reply(c: Part.ToolCall) = ModelReply(listOf(c), StopReason.ToolUse, null)

    /** \u6bcf\u6b21\u8c03\u7528\u628a\u5047\u65f6\u949f\u63a8\u8fdb [ms]\u3002 */
    private fun slow(inner: ChatModel, ms: Long) = object : ChatModel by inner {
        override suspend fun complete(system: String, messages: List<Message>, tools: List<ToolSpec>): ModelReply {
            now += ms
            return inner.complete(system, messages, tools)
        }
    }

    private fun run(model: ChatModel, screen: ScreenPort = FakeScreen()) = runBlocking {
        AgentLoop(model, toolDispatcher(screen, false), "BASE", sink = sink, clock = { now }).run("\u67e5\u4e00\u4e0b")
    }

    @Test fun modelLatencyRecorded() {
        run(slow(FakeModel(reply(call("phone_observe")), com.orbit.assistant.core.testing.answerReply("x")), 1200))
        val replies = events.filterIsInstance<RunEvent.ModelReply>()
        assertEquals(2, replies.size)
        replies.forEach { assertEquals(1200L, it.latencyMs) }
    }

    @Test fun toolDurationRecorded() {
        val screen = object : ScreenPort by FakeScreen() {
            override suspend fun snapshot() = FakeScreen().snapshot().also { now += 300 }
        }
        run(FakeModel(reply(call("phone_observe")), com.orbit.assistant.core.testing.answerReply("x")), screen)
        val results = events.filterIsInstance<RunEvent.ToolResult>()
        val observe = results.first { it.tool == "phone_observe" }
        assertEquals(300L, observe.durationMs)
        assertEquals("model", observe.source)
    }

    // \u7b49\u7528\u6237\u56de\u7b54(ask_user)\u7684\u65f6\u95f4\u4e0d\u7b97\u8fdb\u5de5\u5177\u8017\u65f6:\u90a3\u662f\u7b49\u4eba,\u4e0d\u662f Orbit \u6162
    @OptIn(ExperimentalCoroutinesApi::class)
    @Test fun durationMsExcludesUserWaits() = runTest {
        val m = FakeModel(reply(call("ask_user", """{"prompt":"\u53d1\u7ed9\u8c01?"}""")), com.orbit.assistant.core.testing.answerReply("x"))
        val l = AgentLoop(m, toolDispatcher(FakeScreen(), false), "BASE", sink = sink, clock = { now })
        val run = async { l.run("\u67e5\u4e00\u4e0b") }
        runCurrent()
        assertTrue(l.state.value is TaskState.WaitingInput)
        now += 60_000
        assertTrue(l.answerInput("\u5f20\u4e09"))
        run.await()
        val asked = events.filterIsInstance<RunEvent.ToolResult>().first { it.tool == "ask_user" }
        assertEquals(0L, asked.durationMs)
    }

    // \u91cd\u8bd5\u524d\u82b1\u7684\u65f6\u95f4(\u5931\u8d25\u7684\u90a3\u6b21\u8bf7\u6c42\u548c\u9000\u907f)\u5355\u8bb0 retryWaitMs,\u4e0d\u7b97\u8fdb\u8fd9\u6b21\u56de\u590d\u7684 latencyMs
    @Test fun retryWaitSplitFromLatency() {
        var first = true
        val inner = FakeModel(com.orbit.assistant.core.testing.answerReply("x"))
        val flaky = object : ChatModel by inner {
            override suspend fun complete(system: String, messages: List<Message>, tools: List<ToolSpec>): ModelReply {
                if (first) {
                    first = false
                    now += 500
                    throw ModelError.RateLimited(1)
                }
                now += 1200
                return inner.complete(system, messages, tools)
            }
        }
        run(flaky)
        val r = events.filterIsInstance<RunEvent.ModelReply>().single()
        assertEquals(1200L, r.latencyMs)
        assertEquals(500L, r.retryWaitMs)
        // \u5230\u624b\u65f6\u523b\u542b\u4e4b\u524d\u7684\u91cd\u8bd5:\u7528\u6237\u5728\u8fd9\u65f6\u770b\u5230\u56de\u7b54
        assertEquals(1700L, r.repliedAtMs)
    }

    // \u5e26\u8c03\u7528\u7684\u56de\u590d\u6267\u884c\u5b8c\u624d\u8bb0;\u5230\u624b\u7684\u65f6\u523b\u53e6\u8bb0,\u7b2c\u4e00\u6b21\u53cd\u9988\u6309\u5b83\u7b97
    @Test fun replyArrivalRecordedBeforeToolTime() {
        val screen = object : ScreenPort by FakeScreen() {
            override suspend fun snapshot() = FakeScreen().snapshot().also { now += 300 }
        }
        run(slow(FakeModel(reply(call("phone_observe")), com.orbit.assistant.core.testing.answerReply("x")), 1000), screen)
        val first = events.filterIsInstance<RunEvent.ModelReply>().first()
        assertEquals(1000L, first.repliedAtMs)
        assertTrue(first.atMs >= 1300)
        assertEquals(1000L, RunMetrics.of(events)!!.firstFeedbackMs)
    }

    // \u5931\u8d25\u7684\u7ed3\u5c40\u5e26\u4e0a\u7c7b\u522b
    @Test fun failedEndCarriesItsKind() {
        val broken = object : ChatModel by FakeModel(com.orbit.assistant.core.testing.answerReply("x")) {
            override suspend fun complete(system: String, messages: List<Message>, tools: List<ToolSpec>): ModelReply = throw ModelError.Auth()
        }
        run(broken)
        val end = events.filterIsInstance<RunEvent.TaskEnded>().single()
        assertEquals("failed", end.outcome)
        assertEquals("model", end.kind)
    }
}
