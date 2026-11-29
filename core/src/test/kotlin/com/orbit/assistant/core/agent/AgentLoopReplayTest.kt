package com.orbit.assistant.core.agent

import com.orbit.assistant.core.model.ChatModel
import com.orbit.assistant.core.model.Message
import com.orbit.assistant.core.model.ModelReply
import com.orbit.assistant.core.model.Part
import com.orbit.assistant.core.model.Role
import com.orbit.assistant.core.model.StopReason
import com.orbit.assistant.core.model.ToolSpec
import com.orbit.assistant.core.run.record.RunEvent
import com.orbit.assistant.core.learn.replay.Events
import com.orbit.assistant.core.learn.replay.MemRoutes
import com.orbit.assistant.core.learn.replay.Notes
import com.orbit.assistant.core.learn.replay.PagedScreen
import com.orbit.assistant.core.learn.replay.RouteMatcher
import com.orbit.assistant.core.learn.replay.ui
import com.orbit.assistant.core.safety.verify.Verifier
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import com.orbit.assistant.core.assembly.toolDispatcher

class AgentLoopReplayTest {
    private var seq = 0
    private fun call(name: String, args: String = "{}") = ModelReply(listOf(Part.ToolCall("m${++seq}", name, args)), StopReason.ToolUse, null)
    private fun text(s: String) = ModelReply(listOf(Part.Text(s)), StopReason.EndTurn, null)
    private val finish = text("\u5199\u597d\u4e86,\u5c4f\u4e0a\u6709\u65b0\u7b14\u8bb0")
    private val pick = """{"route": 1, "slots": ["\u4eca\u5929\u5929\u6c14\u4e0d\u9519"]}"""
    private val pass = """{"checks": [{"criterion": "t", "status": "met", "quote": "\u65b0\u7b14\u8bb0"}], "verdict": "pass", "reason": "\u5c4f\u4e0a\u6709"}"""
    private val goal = "\u5728\u5907\u5fd8\u5f55\u91cc\u5199\u4eca\u5929\u5929\u6c14\u4e0d\u9519"

    private class Run(val sink: Events, val main: FakeModel, val store: MemRoutes, val screen: PagedScreen)

    private fun run(
        screen: PagedScreen = Notes.screen(), store: MemRoutes = MemRoutes(Notes.route()), main: FakeModel = FakeModel(finish),
        matcher: ChatModel = FakeModel(text(pick)), flags: SpeedFlags = SpeedFlags(replay = true), verifier: Verifier? = null,
        task: String = goal,
        /** \u4ea4\u51fa\u56de\u7b54\u540e\u5224\u7684\u7ed3\u5c40(\u4ea7\u54c1\u91cc\u5728\u7ed3\u679c\u4ea4\u7ed9\u7528\u6237\u4e4b\u540e\u624d\u5224);\u8def\u7ebf\u53ea\u5728\u529e\u6210\u65f6\u8bb0\u6210\u529f\u3002 */
        outcome: RunOutcome = RunOutcome.Done,
    ): Run {
        val sink = Events()
        runBlocking {
            val agent = AgentLoop(main, toolDispatcher(screen), "BASE", sink = sink, flags = flags, verifier = verifier,
                routes = RouteMatcher(matcher, store, null))
            agent.run(task)
            agent.noteOutcome(outcome)
        }
        return Run(sink, main, store, screen)
    }

    /** \u4ea4\u8fd8\u65f6\u8865\u8fdb\u5bf9\u8bdd\u7684\u5168\u90e8\u6587\u5b57:\u8bf4\u660e\u3001\u4ee5\u53ca\u8bfb\u5c4f\u90a3\u5bf9\u8c03\u7528\u7684\u7ed3\u679c\u3002 */
    private fun firstPrompt(r: Run) = r.main.requests.first().drop(1).flatMap { it.parts }.joinToString("") {
        when (it) {
            is Part.Text -> it.text
            is Part.ToolResult -> it.content
            else -> ""
        }
    }

    @Test fun goalsThatNameTheWebAreNotReplayed() {
        val matcher = FakeModel(text(pick))
        val r = run(matcher = matcher, task = "\u7528\u7f51\u9875$goal")
        assertTrue(r.sink.all.filterIsInstance<RunEvent.Replay>().isEmpty())
        assertTrue(matcher.requests.isEmpty())
    }

    @Test fun divergedHandsBackWithSummaryAndFullScreen() {
        val s = Notes.screen()
        s.pages["home"] = listOf(ui("@e4", "text", "\u8bf7\u5148\u767b\u5f55", listOf(0, 0, 999, 60), clickable = false))
        val r = run(screen = s)
        val msg = firstPrompt(r)
        assertTrue(msg, msg.contains("1 of 3 steps were run automatically, following a way that worked before"))
        assertTrue(msg, msg.contains("1. phone_launch_app com.notes"))
        assertTrue(msg, msg.contains("Step 2 expected"))
        assertTrue(msg, msg.contains("\u8bf7\u5148\u767b\u5f55"))
        // \u5e26\u7740\u4e00\u4efd\u5168\u91cf\u8bfb\u5c4f(\u7f16\u53f7\u4e0e snapshotId),\u6a21\u578b\u53ef\u76f4\u63a5\u63a5\u7740\u505a
        assertTrue(msg, msg.contains("\"snapshotId\"") && msg.contains("\"ref\":\"@e4\""))
        // \u8bfb\u5c4f\u662f\u4e00\u5bf9\u8c03\u7528\u4e0e\u7ed3\u679c(\u52a9\u624b\u7684\u8c03\u7528\u5728\u524d,\u7ed3\u679c\u7d27\u8ddf),\u5404\u5bb6\u63a5\u53e3\u7684\u914d\u5bf9\u8981\u6c42\u90fd\u6ee1\u8db3
        val h = r.main.requests.first().withoutRuntime()
        val callAt = h.indexOfFirst { m -> m.role == Role.Assistant && m.parts.any { it is Part.ToolCall && it.id == "replay_handback" && it.name == "phone_list_elements" } }
        assertTrue(callAt > 0)
        assertEquals("replay_handback", (h[callAt + 1].parts.single() as Part.ToolResult).callId)
        assertEquals(callAt + 2, h.size)
        assertEquals(listOf(true, false), r.sink.all.filterIsInstance<RunEvent.Replay>().map { it.matched })
        assertEquals(1, r.store.m["r1"]!!.consecutiveMisses)
        assertFalse(r.store.m["r1"]!!.disabled)
    }

    @Test fun executedButUnchangedStepToldToModel() {
        val s = Notes.screen().apply { links.clear() }
        val msg = firstPrompt(run(screen = s))
        assertTrue(msg, msg.contains("Step 2 was run, but the expected change did not show"))
    }

    @Test fun unreadableHandbackScreenStillContinues() {
        val s = Notes.screen().apply { failReads = true }
        val r = run(screen = s)
        val msg = firstPrompt(r)
        assertTrue(msg, msg.contains("The current screen could not be read"))
        assertEquals("succeeded", r.sink.all.filterIsInstance<RunEvent.TaskEnded>().single().outcome)
    }

    @Test fun completedStillRequiresAnAnswer() {
        // \u8d70\u5b8c\u4e86\u4e5f\u8981\u6a21\u578b\u81ea\u5df1\u56de\u7b54;\u56de\u7b54\u6838\u5b9e\u8fc7\u624d\u7b97\u8def\u7ebf\u7684\u4e00\u6b21\u6210\u529f:\u8fd9\u4e2a\u56de\u7b54\u5f15\u7528\u7684\u300c\u65b0\u7b14\u8bb0\u300d\u8bfb\u5230\u8fc7(\u5b57\u9762\u6838\u5bf9\u5bf9\u4e0a\u4e86,\u4e0d\u7528\u53e6\u8bf7\u6838\u67e5)
        val ok = run(main = FakeModel(text("\u5199\u597d\u4e86,\u5728\u300c\u65b0\u7b14\u8bb0\u300d\u91cc")), verifier = Verifier(FakeModel(text(pass)), null))
        assertTrue(firstPrompt(ok).contains("All steps of the earlier way of doing this were run"))
        assertEquals(1, ok.main.requests.size)
        assertTrue(ok.sink.all.none { it is RunEvent.Verifier })
        assertEquals(1, ok.store.m["r1"]!!.successes)

        val gaveUp = run(main = FakeModel(call("end_not_done", """{"message":"\u6ca1\u5199\u4e0a"}""")), verifier = Verifier(FakeModel(text(pass)), null))
        assertTrue(gaveUp.sink.all.none { it is RunEvent.Verifier })
        assertEquals(0, gaveUp.store.m["r1"]!!.successes)

        // \u56de\u7b54\u91cc\u6ca1\u6709\u53ef\u6838\u5bf9\u7684\u503c\u3001\u4e5f\u6ca1\u8bf7\u6838\u67e5:\u5224\u4e0b\u6765\u529e\u6210\u5c31\u8bb0\u6210\u529f(\u5b66\u4e60\u770b\u7ed3\u5c40,\u4e0d\u770b\u6838\u67e5)
        assertEquals(1, run().store.m["r1"]!!.successes)
        // \u6838\u5bf9\u8fc7\u5374\u6ca1\u5bf9\u4e0a(\u9000\u56de\u4e00\u6b21\u540e\u4ecd\u6807\u6210\u672a\u786e\u8ba4):\u4e0d\u8bb0\u6210\u529f
        val doubtful = run(main = FakeModel(text("\u5199\u597d\u4e86,\u5728\u300c\u65e7\u8349\u7a3f 42 \u53f7\u300d\u91cc"), text("\u5199\u597d\u4e86,\u5728\u300c\u65e7\u8349\u7a3f 42 \u53f7\u300d\u91cc")))
        assertEquals(0, doubtful.store.m["r1"]!!.successes)
    }

    @Test fun routeSuccessOnlyWhenJudgedDone() {
        // \u56de\u7b54\u6838\u5b9e\u8fc7,\u4f46\u5224\u4e0b\u6765\u53ea\u529e\u4e86\u4e00\u90e8\u5206\u3001\u6ca1\u529e\u6210\u6216\u6ca1\u5224\u6210:\u90fd\u4e0d\u8bb0\u6210\u529f
        for (o in listOf(RunOutcome.Partial, RunOutcome.NotPossible, RunOutcome.Unknown)) {
            val r = run(main = FakeModel(text("\u5199\u597d\u4e86,\u5728\u300c\u65b0\u7b14\u8bb0\u300d\u91cc")), verifier = Verifier(FakeModel(text(pass)), null), outcome = o)
            assertEquals(o.wire, 0, r.store.m["r1"]!!.successes)
        }
    }

    @Test fun twoMissesAtSameStepDisableRoute() {
        val store = MemRoutes(Notes.route())
        fun broken() = Notes.screen().apply { pages["home"] = listOf(ui("@e4", "text", "\u8bf7\u5148\u767b\u5f55", listOf(0, 0, 999, 60), clickable = false)) }
        run(screen = broken(), store = store)
        assertFalse(store.m["r1"]!!.disabled)
        run(screen = broken(), store = store)
        assertTrue(store.m["r1"]!!.disabled)
        // \u505c\u7528\u4e4b\u540e\u4e0d\u518d\u662f\u5019\u9009:\u5339\u914d\u6a21\u578b\u4e0d\u4f1a\u88ab\u8c03\u7528
        val m = FakeModel()
        run(store = store, matcher = m)
        assertTrue(m.requests.isEmpty())
    }

    @Test fun replayOffNoMatcherCall() {
        val m = FakeModel()
        val r = run(matcher = m, flags = SpeedFlags.OFF)
        assertTrue(m.requests.isEmpty())
        assertTrue(r.sink.all.none { it is RunEvent.Replay })
        assertTrue(r.screen.typed.isEmpty())
    }

    @Test fun noModelCallsDuringReplay() {
        val s = Notes.screen()
        var typedWhenFirstAsked: List<String>? = null
        // \u4e3b\u6a21\u578b\u4e00\u88ab\u8c03\u7528\u5c31\u8bb0\u4e0b\u5f53\u65f6\u7aef\u53e3\u6536\u5230\u7684\u8f93\u5165:\u56de\u653e\u5168\u7a0b\u4e0d\u78b0\u4e3b\u6a21\u578b
        val main = object : ChatModel by FakeModel() {
            override suspend fun complete(system: String, messages: List<Message>, tools: List<ToolSpec>): ModelReply {
                if (typedWhenFirstAsked == null) typedWhenFirstAsked = s.typed.toList()
                return finish
            }
        }
        val sink = Events()
        val matcher = FakeModel(text(pick))
        runBlocking {
            AgentLoop(main, toolDispatcher(s), "BASE", sink = sink, flags = SpeedFlags(replay = true),
                routes = RouteMatcher(matcher, MemRoutes(Notes.route()), null)).run(goal)
        }
        assertEquals(listOf("\u4eca\u5929\u5929\u6c14\u4e0d\u9519"), typedWhenFirstAsked)
        assertEquals(1, matcher.requests.size)
        val firstReply = sink.all.indexOfFirst { it is RunEvent.ModelReply }
        assertTrue(sink.all.withIndex().filter { it.value is RunEvent.Replay }.all { it.index < firstReply })
    }
}
