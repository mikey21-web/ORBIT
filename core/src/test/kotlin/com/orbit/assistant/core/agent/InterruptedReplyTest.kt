package com.orbit.assistant.core.agent

import com.orbit.assistant.core.assembly.toolDispatcher
import com.orbit.assistant.core.model.Author
import com.orbit.assistant.core.model.Capabilities
import com.orbit.assistant.core.model.ChatModel
import com.orbit.assistant.core.model.Message
import com.orbit.assistant.core.model.ModelReply
import com.orbit.assistant.core.model.Part
import com.orbit.assistant.core.model.Role
import com.orbit.assistant.core.model.ToolSpec
import com.orbit.assistant.core.run.record.RunEvent
import com.orbit.assistant.core.run.record.RunSink
import com.orbit.assistant.core.run.InputReceipt
import com.orbit.assistant.core.run.RunId
import com.orbit.assistant.core.run.RunInbox
import com.orbit.assistant.core.run.RunInput
import com.orbit.assistant.core.run.RunSpec
import com.orbit.assistant.core.testing.InterruptibleStream
import com.orbit.assistant.core.testing.answerReply
import com.orbit.assistant.core.testing.fakeModel
import com.orbit.assistant.core.tool.FakeScreen
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * \u63d2\u8bdd\u64a4\u6389\u6b63\u5728\u6d41\u5f0f\u8f93\u51fa\u7684\u8bf7\u6c42\u65f6,\u7528\u6237\u5df2\u7ecf\u770b\u5230\u7684\u90a3\u6bb5\u5b57\u8bb0\u8fdb\u5386\u53f2,\u63a5\u5728\u63d2\u8bdd\u524d\u9762;
 * \u56de\u590d\u521a\u597d\u5148\u8bf4\u5b8c\u3001\u63d2\u8bdd\u968f\u540e\u624d\u5230\u65f6,\u8bf4\u5b8c\u7684\u90a3\u6bb5\u6302\u5230\u63d2\u8bdd\u4e0a\u65b9(\u754c\u9762\u4e0d\u4e22)\u3002
 */
class InterruptedReplyTest {
    private fun spec() = RunSpec(RunId("r1"), "\u67e5\u4eca\u5929\u7684\u5929\u6c14", "thread-1")
    private val steerText = "\u6539\u6210\u67e5\u660e\u5929"

    private class Events : RunSink {
        val interrupted = mutableListOf<String>()
        override fun event(e: RunEvent) {
            if (e is RunEvent.State && e.name == "reply_interrupted") interrupted += e.detail
        }
    }

    /** \u8dd1\u4e00\u6b21:\u7b2c\u4e00\u6b21\u8bf7\u6c42\u6d41\u51fa [chunks] \u540e\u505c\u4f4f,\u63d2\u4e00\u53e5\u8bdd,\u6a21\u578b\u968f\u540e\u56de\u7b54\u3002\u8fd4\u56de\u7b2c\u4e8c\u6b21\u8bf7\u6c42\u770b\u5230\u7684\u6d88\u606f\u3002 */
    private suspend fun kotlinx.coroutines.test.TestScope.steerDuring(
        chunks: List<String>, events: Events = Events(), streamReplies: Boolean = true,
    ): List<Message> {
        val inner = fakeModel("main") { answer("\u660e\u5929\u591a\u4e91\u3002") }
        val model = InterruptibleStream(inner, chunks)
        val inbox = RunInbox()
        val running = async {
            AgentLoop(model, toolDispatcher(FakeScreen()), "BASE", streamReplies = streamReplies, sink = events).run(spec(), inbox)
        }
        model.entered.await()
        assertEquals(InputReceipt.Accepted, inbox.send(RunInput.Steer("m1", steerText)))
        val end = running.await()
        assertTrue(model.cancelled)
        assertTrue(end is TaskState.Succeeded)
        assertEquals(1, inner.requests.size)
        return inner.requests[0].messages
    }

    private fun List<Message>.orbitTexts() =
        filter { it.role == Role.Assistant && it.author == Author.Orbit }.map { m -> m.parts.filterIsInstance<Part.Text>().joinToString("") { it.text } }

    @Test fun keepsTheTextTheUserSawRightBeforeTheSteer() = runTest {
        val events = Events()
        val messages = steerDuring(listOf("\u597d\u7684,\u6211\u5148", "\u597d\u7684,\u6211\u5148\u67e5\u4eca\u5929\u7684\u5929\u6c14 "), events)
        val kept = messages.indexOfLast { it.role == Role.Assistant }
        assertEquals(listOf("\u597d\u7684,\u6211\u5148\u67e5\u4eca\u5929\u7684\u5929\u6c14"), messages.orbitTexts())
        assertEquals(listOf(Part.Text("\u597d\u7684,\u6211\u5148\u67e5\u4eca\u5929\u7684\u5929\u6c14")), messages[kept].parts)
        val next = messages[kept + 1]
        assertEquals(Author.User, next.author)
        assertEquals("${AgentLoop.STEER_MARKER}\n$steerText", (next.parts.first() as Part.Text).text)
        assertEquals(listOf("\u597d\u7684,\u6211\u5148\u67e5\u4eca\u5929\u7684\u5929\u6c14"), events.interrupted)
    }

    @Test fun nothingIsKeptWhenNoTextWasShown() = runTest {
        val events = Events()
        val messages = steerDuring(emptyList(), events)
        assertTrue(messages.orbitTexts().isEmpty())
        assertTrue(events.interrupted.isEmpty())
    }

    @Test fun textClearedByARetryIsNotKept() = runTest {
        val events = Events()
        val messages = steerDuring(listOf("\u5148\u770b\u4e00\u4e0b", ""), events)
        assertTrue(messages.orbitTexts().isEmpty())
        assertTrue(events.interrupted.isEmpty())
    }

    @Test fun nothingIsKeptWhenRepliesAreNotStreamedToTheScreen() = runTest {
        val events = Events()
        val messages = steerDuring(listOf("\u597d\u7684,\u6211\u5148\u67e5\u4eca\u5929\u7684\u5929\u6c14"), events, streamReplies = false)
        assertTrue(messages.orbitTexts().isEmpty())
        assertTrue(events.interrupted.isEmpty())
    }

    @Test fun aModelThatDoesNotStreamLeavesNothingBehind() = runTest {
        val entered = CompletableDeferred<Unit>()
        val requests = mutableListOf<List<Message>>()
        val model = object : ChatModel {
            override val capabilities = Capabilities(toolCalls = true, vision = false, contextTokens = 128_000, reasoning = false)
            override suspend fun complete(system: String, messages: List<Message>, tools: List<ToolSpec>): ModelReply {
                requests += messages
                if (requests.size == 1) { entered.complete(Unit); awaitCancellation() }
                return answerReply("\u660e\u5929\u591a\u4e91\u3002")
            }
        }
        val inbox = RunInbox()
        val running = async { AgentLoop(model, toolDispatcher(FakeScreen()), "BASE", streamReplies = true).run(spec(), inbox) }
        entered.await()
        inbox.send(RunInput.Steer("m1", steerText))
        running.await()
        assertTrue(requests[1].orbitTexts().isEmpty())
    }

    private class AllStates : RunSink {
        val states = mutableListOf<Pair<String, String>>()
        override fun event(e: RunEvent) { if (e is RunEvent.State) states += e.name to e.detail }
        fun detail(name: String) = states.filter { it.first == name }.map { it.second }
    }

    // \u56de\u590d\u521a\u597d\u5148\u8bf4\u5b8c\u3001\u63d2\u8bdd\u968f\u540e\u624d\u5230:\u56de\u590d\u7167\u5e38\u8bb0\u8fdb\u5386\u53f2,\u8bf4\u5b8c\u7684\u90a3\u6bb5(\u5168\u6587,\u4e0d\u622a\u77ed)\u53d1\u7ed9\u754c\u9762\u6302\u5230\u63d2\u8bdd\u4e0a\u65b9,\u4e0d\u7b97\u88ab\u6253\u65ad
    @Test fun aReplyThatFinishedJustBeforeTheSteerIsKeptOnScreen() = runTest {
        val full = "\u4eca\u5929\u6674,\u6700\u9ad8 25 \u5ea6,\u508d\u665a\u6709\u98ce\u3002"
        val inbox = RunInbox()
        val all = AllStates()
        val sink = object : RunSink {
            override fun event(e: RunEvent) {
                all.event(e)
                if (e is RunEvent.ModelReply && e.step == 1) runBlocking { inbox.send(RunInput.Steer("late", steerText)) }
            }
        }
        val model = FakeModel(answerReply(full), answerReply("\u660e\u5929\u591a\u4e91\u3002"))
        val end = AgentLoop(model, toolDispatcher(FakeScreen()), "BASE", streamReplies = true, sink = sink).run(spec(), inbox)
        assertEquals("\u660e\u5929\u591a\u4e91\u3002", (end as TaskState.Succeeded).answer)
        assertEquals(listOf(full), model.requests[1].orbitTexts())
        assertEquals(listOf(full), all.detail("reply_finished_before_steer"))
        assertTrue(all.detail("reply_interrupted").isEmpty())
        assertEquals(listOf("reply_finished_before_steer", "steer_received"),
            all.states.map { it.first }.filter { it == "reply_finished_before_steer" || it == "steer_received" })
    }

    // \u6ca1\u663e\u793a\u8fc7\u5b57(\u4e0d\u6d41\u5f0f\u663e\u793a)\u65f6\u6ca1\u6709\u4ec0\u4e48\u8981\u6302\u7684,\u63d2\u8bdd\u7167\u5e38\u63a5\u4e0a
    @Test fun nothingIsAttachedWhenTheFinishedReplyWasNotShown() = runTest {
        val inbox = RunInbox()
        val all = AllStates()
        val sink = object : RunSink {
            override fun event(e: RunEvent) {
                all.event(e)
                if (e is RunEvent.ModelReply && e.step == 1) runBlocking { inbox.send(RunInput.Steer("late", steerText)) }
            }
        }
        val model = FakeModel(answerReply("\u4eca\u5929\u6674\u3002"), answerReply("\u660e\u5929\u591a\u4e91\u3002"))
        AgentLoop(model, toolDispatcher(FakeScreen()), "BASE", sink = sink).run(spec(), inbox)
        assertEquals(2, model.requests.size)
        assertTrue(all.detail("reply_finished_before_steer").isEmpty())
        assertEquals(1, all.detail("steer_received").size)
    }
}
