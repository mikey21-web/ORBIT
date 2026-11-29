package com.orbit.assistant.core.run

import com.orbit.assistant.core.action.ActionExecutor
import com.orbit.assistant.core.action.ActionOutcome
import com.orbit.assistant.core.action.ActionRecorder
import com.orbit.assistant.core.action.Origin
import com.orbit.assistant.core.action.OutwardPacing
import com.orbit.assistant.core.agent.AgentLoop
import com.orbit.assistant.core.agent.TaskState
import com.orbit.assistant.core.assembly.toolDispatcher
import com.orbit.assistant.core.screen.uistate.DwellInterrupted
import com.orbit.assistant.core.cap.web.PageDwell
import com.orbit.assistant.core.cap.web.PagePacing
import com.orbit.assistant.core.safety.guard.OperationGuards
import com.orbit.assistant.core.model.Author
import com.orbit.assistant.core.model.Capabilities
import com.orbit.assistant.core.model.ChatModel
import com.orbit.assistant.core.model.Message
import com.orbit.assistant.core.model.ModelReply
import com.orbit.assistant.core.model.Part
import com.orbit.assistant.core.model.StopReason
import com.orbit.assistant.core.model.ToolSpec
import com.orbit.assistant.core.run.record.RunEvent
import com.orbit.assistant.core.run.record.RunSink
import com.orbit.assistant.core.testing.answerReply
import com.orbit.assistant.core.tool.FakeScreen
import com.orbit.assistant.core.tool.execute
import com.orbit.assistant.core.screen.uistate.ActionResult
import com.orbit.assistant.core.screen.uistate.ScreenPort
import com.orbit.assistant.core.screen.uistate.ScreenSnapshot
import com.orbit.assistant.core.screen.uistate.UiElement
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** \u63d2\u8bdd\u662f\u8865\u5145:\u64a4\u6389\u7b49\u7740\u7684\u6a21\u578b\u8bf7\u6c42\u3001\u63d0\u524d\u7ed3\u675f\u7eaf\u7b49\u5f85\u3001\u6536\u5c3e\u524d\u5230\u7684\u8bdd\u63a5\u7740\u505a;\u505a\u8fc7\u7684\u4e00\u6982\u4fdd\u7559,\u8282\u594f\u4fdd\u62a4\u4e0d\u4e22\u3002 */
class SteerInterruptTest {
    private fun spec() = RunSpec(RunId("r1"), "\u770b\u770b", "thread-1")
    private fun call(id: String, name: String, args: String = "{}") = ModelReply(listOf(Part.ToolCall(id, name, args)), StopReason.ToolUse, null)

    /** \u7b2c n \u6b21\u8bf7\u6c42(\u4ece 1 \u6570)\u4ea4\u7ed9 [reply];\u6536\u5230\u7684\u6d88\u606f\u53e6\u5b58\u4e00\u4efd\u3002 */
    private class Scripted(private val reply: suspend (Int) -> ModelReply) : ChatModel {
        override val capabilities = Capabilities(toolCalls = true, vision = false, contextTokens = 128_000, reasoning = false)
        val requests = mutableListOf<List<Message>>()
        override suspend fun complete(system: String, messages: List<Message>, tools: List<ToolSpec>): ModelReply {
            requests += messages.toList()
            return reply(requests.size)
        }
    }

    private fun List<Message>.steerIndex(text: String) =
        indexOfFirst { m -> m.author == Author.User && m.parts.filterIsInstance<Part.Text>().any { "${AgentLoop.STEER_MARKER}\n$text" == it.text } }

    private fun List<Message>.results() = flatMap { m -> m.parts.filterIsInstance<Part.ToolResult>() }

    @Test fun remoteInstructionReachesTheExistingLoopAndEmitsItsMessageId() = runTest {
        val inbox = RunInbox()
        val entered = CompletableDeferred<Unit>()
        val events = mutableListOf<RunEvent>()
        val model = Scripted { n ->
            if (n == 1) { entered.complete(Unit); awaitCancellation() }
            else answerReply("\u53ea\u6574\u7406\u4eca\u5929\u7684\u6d88\u606f")
        }
        val run = spec().copy(provenance = RunProvenance(RunOrigin.Mcp, Attendance.Reachable))
        val agent = AgentLoop(model, toolDispatcher(FakeScreen()), "BASE", sink = object : RunSink {
            override fun event(e: RunEvent) { events += e }
        })
        val running = async { agent.run(run, inbox) }
        entered.await()
        assertEquals(InputReceipt.Accepted, inbox.steerCurrent("remote-1", "\u53ea\u6574\u7406\u4eca\u5929"))
        assertTrue(running.await() is TaskState.Succeeded)
        assertEquals(2, model.requests.size)
        assertTrue(model.requests.last().steerIndex("\u53ea\u6574\u7406\u4eca\u5929") >= 0)
        assertTrue(events.filterIsInstance<RunEvent.State>().any { it.name == "steer_received" && it.detail == "remote-1" })
        assertTrue(inbox.handoffUnconsumed().isEmpty())
        assertEquals(InputReceipt.Closed, inbox.steerCurrent("late", "\u4e0d\u8981\u53e6\u8d77\u4efb\u52a1"))
    }

    @Test fun steerDuringModelCallCancelsItAndReasksAfterTheUntouchedHistory() = runTest {
        val inbox = RunInbox()
        val entered = CompletableDeferred<Unit>()
        var cancelled = false
        val model = Scripted { n ->
            when (n) {
                1 -> call("c1", "phone_observe")
                2 -> { entered.complete(Unit); try { awaitCancellation() } finally { cancelled = true } }
                else -> answerReply("\u5b8c\u6210")
            }
        }
        val running = async { AgentLoop(model, toolDispatcher(FakeScreen()), "BASE").run(spec(), inbox) }
        entered.await()
        // \u666e\u901a\u63d2\u8bdd(\u4e0d\u662f Redirect)\u4e5f\u64a4\u6389\u7b49\u7740\u7684\u8bf7\u6c42
        assertEquals(InputReceipt.Accepted, inbox.send(RunInput.Steer("m1", "\u987a\u4fbf\u770b\u770b\u4ef7\u683c")))
        val end = running.await()
        assertTrue(cancelled)
        assertTrue("$end", end is TaskState.Succeeded)
        assertEquals(3, model.requests.size)
        val cut = model.requests[1]
        val again = model.requests[2]
        // \u64a4\u6389\u7684\u90a3\u6b21\u8bf7\u6c42\u53d1\u8fc7\u7684\u6d88\u606f\u539f\u6837\u7559\u5728\u524d\u9762(\u5305\u62ec\u7b2c\u4e00\u6b65\u7684\u5de5\u5177\u7ed3\u679c),\u63d2\u8bdd\u63a5\u5728\u540e\u9762
        assertEquals(cut, again.take(cut.size))
        assertTrue(cut.results().any { it.callId == "c1" })
        assertEquals(cut.size, again.steerIndex("\u987a\u4fbf\u770b\u770b\u4ef7\u683c"))
    }

    /** \u540e\u9000\u8981\u7b49 [release] \u624d\u505a\u5b8c\u3002 */
    private class SlowBack : ScreenPort by FakeScreen() {
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        var backs = 0
        override suspend fun back(): ActionResult { entered.complete(Unit); release.await(); backs++; return ActionResult.Ok(changed = true) }
    }

    @Test fun steerDuringToolExecutionLetsTheToolFinishThenFollowsItsResult() = runTest {
        val inbox = RunInbox()
        val screen = SlowBack()
        val model = Scripted { n -> if (n == 1) call("c1", "phone_back") else answerReply("\u5b8c\u6210") }
        val running = async { AgentLoop(model, toolDispatcher(screen), "BASE").run(spec(), inbox) }
        screen.entered.await()
        assertEquals(InputReceipt.Accepted, inbox.send(RunInput.Steer("m1", "\u56de\u5230\u9996\u9875")))
        screen.release.complete(Unit)
        running.await()
        assertEquals(1, screen.backs)
        assertEquals(2, model.requests.size)
        val next = model.requests[1]
        val resultAt = next.indexOfFirst { m -> m.parts.any { it is Part.ToolResult && it.callId == "c1" } }
        val result = next[resultAt].parts.filterIsInstance<Part.ToolResult>().single { it.callId == "c1" }
        assertFalse(result.content, result.isError)
        assertTrue(next.steerIndex("\u56de\u5230\u9996\u9875") > resultAt)
    }

    @Test fun steerEndsAPureWaitAtOnce() = runTest {
        val inbox = RunInbox()
        var askedAgainAt = -1L
        val model = Scripted { n ->
            when (n) {
                1 -> { launch { delay(1_000); inbox.send(RunInput.Steer("m1", "\u522b\u7b49\u4e86")) }; call("c1", "wait", """{"seconds":10}""") }
                else -> { if (askedAgainAt < 0) askedAgainAt = currentTime; answerReply("\u5b8c\u6210") }
            }
        }
        AgentLoop(model, toolDispatcher(FakeScreen()), "BASE").run(spec(), inbox)
        assertTrue("$askedAgainAt", askedAgainAt in 1_000 until 10_000)
        val result = model.requests[1].results().single { it.callId == "c1" }
        assertEquals(JsonPrimitive(SKIPPED_FOR_NEW_MESSAGE), Json.parseToJsonElement(result.content).jsonObject["error"])
        assertTrue(model.requests[1].steerIndex("\u522b\u7b49\u4e86") >= 0)
    }

    @Test fun steerWhileTheModelGivesUpKeepsTheRunGoing() = runTest {
        val inbox = RunInbox()
        val sink = object : RunSink {
            override fun event(e: RunEvent) {
                if (e is RunEvent.ToolResult && e.callId == "c1") runBlocking { inbox.send(RunInput.Steer("m1", "\u6362\u4e2a\u529e\u6cd5\u8bd5\u8bd5")) }
            }
        }
        val model = Scripted { n -> if (n == 1) call("c1", "end_not_done", """{"message":"\u627e\u4e0d\u5230\u5165\u53e3"}""") else answerReply("\u6362\u4e86\u529e\u6cd5,\u529e\u597d\u4e86") }
        val end = AgentLoop(model, toolDispatcher(FakeScreen()), "BASE", sink = sink).run(spec(), inbox)
        assertEquals("\u6362\u4e86\u529e\u6cd5,\u529e\u597d\u4e86", (end as TaskState.Succeeded).answer)
        assertTrue(model.requests[1].results().any { it.callId == "c1" })
        assertTrue(model.requests[1].steerIndex("\u6362\u4e2a\u529e\u6cd5\u8bd5\u8bd5") >= 0)
    }

    @Test fun steerBeforeTheAnswerIsHandedOverContinuesAndOnlyAClosedRunTakesNextTasks() = runTest {
        val inbox = RunInbox()
        var asked = 0
        // \u56de\u7b54\u5df2\u7ecf\u5199\u5b8c\u3001\u6b63\u8981\u4ea4\u51fa\u65f6\u5230\u7684\u8bdd:\u4e0d\u6536\u5c3e,\u5e26\u7740\u5b83\u63a5\u7740\u505a
        val loop = AgentLoop(Scripted { n -> answerReply("\u7b2c${n}\u6b21") }, toolDispatcher(FakeScreen()), "BASE", beforeAccept = {
            if (++asked == 1) inbox.send(RunInput.Steer("m1", "\u518d\u52a0\u4e00\u6761"))
            com.orbit.assistant.core.agent.BeforeAccept.Accept
        })
        val end = loop.run(spec(), inbox)
        assertEquals("\u7b2c2\u6b21", (end as TaskState.Succeeded).answer)
        assertEquals(InputReceipt.NextTask, inbox.send(RunInput.Steer("m2", "\u4e0b\u4e00\u4ef6")))
    }

    @Test fun closeUnlessSteeredLeavesTheInboxOpenWhileWordsWait() = runTest {
        val inbox = RunInbox()
        inbox.send(RunInput.Steer("m1", "\u4e00"))
        assertFalse(inbox.closeUnlessSteered())
        assertEquals(InputReceipt.Accepted, inbox.send(RunInput.Steer("m2", "\u4e8c")))
        assertEquals(listOf("\u4e00", "\u4e8c"), inbox.takeSteers().map { it.text })
        assertTrue(inbox.closeUnlessSteered())
        assertEquals(InputReceipt.NextTask, inbox.send(RunInput.Steer("m3", "\u4e09")))
    }

    /** \u4e00\u5c4f\u53ea\u6709\u4e00\u4e2a\u300c\u7acb\u5373\u6c9f\u901a\u300d;\u8bb0\u4e0b\u70b9\u4e86\u51e0\u6b21\u3002 */
    private class GreetPage : ScreenPort by FakeScreen() {
        val taps = mutableListOf<String>()
        private val shown = listOf(UiElement("@e1", "button", "\u7acb\u5373\u6c9f\u901a", 900, 300, listOf(800, 100, 999, 160), null, true, false, false))
        override suspend fun snapshot() = ScreenSnapshot("s1", "com.jobs", shown, 1080, 2400)
        override suspend fun peek() = snapshot()
        override suspend fun tapRef(ref: String, snapshotId: String) = ActionResult.Ok(changed = true).also { taps += ref }
    }

    @Test fun steerDuringTheOutwardGapSkipsTheActionAndTheGapStillHoldsNextTime() = runTest {
        val inbox = RunInbox()
        val screen = GreetPage()
        val tools = toolDispatcher(screen)
        tools.execute(Part.ToolCall("o", "phone_observe", "{}"))
        val pacing = OutwardPacing.human(Random(9))
        val executor = ActionExecutor(tools, OperationGuards(), null, gate = {}, recorder = ActionRecorder(RunSink.NONE, { currentTime }), autonomous = true, pacing = pacing)
        suspend fun tap(id: String) = withContext(inbox.signal) {
            executor.run(Part.ToolCall(id, "phone_tap", """{"ref":"@e1","snapshotId":"s1"}"""), Origin.Model(1))
        }
        tap("c1")
        val gap = pacing.waitBefore("com.jobs", currentTime)
        assertTrue("$gap", gap > 2_000)
        val t0 = currentTime
        val sent = launch { delay(1_000); inbox.send(RunInput.Steer("m1", "\u5148\u522b\u53d1")) }
        val cut = tap("c2") as ActionOutcome.Ran
        sent.join()
        assertEquals(JsonPrimitive(SKIPPED_FOR_NEW_MESSAGE), cut.exec.content["error"])
        assertEquals(1_000L, currentTime - t0)
        assertEquals(listOf("@e1"), screen.taps)
        // \u6a21\u578b\u8bfb\u5230\u63d2\u8bdd\u4e4b\u540e\u8fd8\u8981\u53d1:\u4f59\u4e0b\u7684\u95f4\u9694\u7167\u6837\u8865\u4e0a\u518d\u505a
        inbox.takeSteers()
        assertEquals(gap - 1_000, pacing.waitBefore("com.jobs", currentTime))
        tap("c3")
        assertTrue(currentTime - t0 >= gap)
        assertEquals(listOf("@e1", "@e1"), screen.taps)
    }

    @Test fun steerDuringPageDwellStopsItAndTheDwellIsKeptBeforeTheNextPageChange() = runTest {
        val inbox = RunInbox()
        val d = dwell()
        d.seen("https://shop.example.com/")
        d.seen("https://shop.example.com/list?page=2")
        val owed = PagePacing.human(Random(11)).let { p -> p.noteLoad("https://shop.example.com/", 0); p.noteLoad("https://shop.example.com/list?page=2", 0) }
        assertTrue("$owed", owed > 2_000)
        launch { delay(1_000); inbox.send(RunInput.Steer("m1", "\u6362\u4e00\u5bb6")) }
        val stopped = runCatching { withContext(inbox.signal) { d.before() } }.exceptionOrNull()
        assertTrue("$stopped", stopped is DwellInterrupted)
        assertEquals(1_000L, currentTime)
        inbox.takeSteers()
        // \u6ca1\u505c\u591f\u7684\u90a3\u90e8\u5206\u4e0d\u7b97\u505c\u8fc7:\u4e0b\u6b21\u6362\u9875\u4e4b\u524d\u8865\u8db3
        assertEquals(owed - 1_000, withContext(inbox.signal) { d.before() })
        assertEquals(owed, currentTime)
        assertEquals(0, d.before())
    }

    private fun TestScope.dwell() = PageDwell(PagePacing.human(Random(11)), clock = { currentTime }, sleep = { delay(it) })
}
