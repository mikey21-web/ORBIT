package com.orbit.assistant.core.run.record

import com.orbit.assistant.core.agent.AgentLoop
import com.orbit.assistant.core.agent.FakeModel
import com.orbit.assistant.core.model.ModelReply
import com.orbit.assistant.core.model.Part
import com.orbit.assistant.core.screen.observation.Place
import com.orbit.assistant.core.safety.verify.EvidenceLedger
import com.orbit.assistant.core.model.StopReason
import com.orbit.assistant.core.model.Usage
import com.orbit.assistant.core.screen.uistate.ActionResult
import com.orbit.assistant.core.screen.uistate.ScreenPort
import com.orbit.assistant.core.screen.uistate.ScreenSnapshot
import com.orbit.assistant.core.screen.uistate.UiElement
import com.orbit.assistant.core.tool.FakeScreen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import com.orbit.assistant.core.testing.TOOLS
import com.orbit.assistant.core.assembly.toolDispatcher

private class ListSink : RunSink {
    val events = mutableListOf<RunEvent>()
    val screens = mutableListOf<Pair<Int, ByteArray>>()
    override fun event(e: RunEvent) { events += e }
    override fun media(mediaId: Int, png: ByteArray) { screens += mediaId to png }
}

private var seq = 0
private fun call(name: String, args: String = "{}") = Part.ToolCall("r${++seq}", name, args)
private fun reply(vararg parts: Part, usage: Usage? = null) = ModelReply(parts.toList(), StopReason.ToolUse, usage)

class AgentLoopRecordTest {
    private fun run(model: FakeModel, screen: ScreenPort = FakeScreen(), vision: Boolean = false, frames: Boolean = false, goal: String = "\u5e2e\u6211\u67e5", inline: Boolean = false): ListSink {
        val sink = ListSink()
        kotlinx.coroutines.runBlocking {
            AgentLoop(model, toolDispatcher(screen, vision, recordFrames = frames, inlineScreen = inline), "BASE", sink = sink).run(goal)
        }
        return sink
    }

    @Test fun emitsStartReplyResultEnd() {
        val m = FakeModel(
            reply(Part.Text("\u5148\u770b\u770b"), call("phone_observe")),
            reply(call("phone_tap", """{"x":500,"y":500}""")),
            com.orbit.assistant.core.testing.answerReply("\u597d\u4e86"),
        )
        val ev = run(m).events
        assertEquals(
            // \u5750\u6807\u5904\u6ca1\u6709\u5143\u7d20:\u4e0d\u53ef\u9006\u5224\u5b9a\u65e0\u4ece\u5224\u65ad,\u653e\u884c\u5e76\u8bb0\u4e00\u6761 gate_unresolved
            // \u6700\u540e\u4e00\u6761\u4e0d\u5e26\u8c03\u7528\u7684\u56de\u590d\u662f\u56de\u7b54:\u5148\u5b57\u9762\u6838\u5bf9,\u518d\u8bb0\u4e0b\u4ee3\u7801\u627e\u5230\u7684\u6765\u6e90
            // \u7b2c\u4e00\u6b21\u8bfb\u5c4f\u5c55\u5f00\u624b\u673a\u5de5\u5177\u4e14\u6ca1\u6709\u6e05\u5355\uff1a\u4e0b\u4e00\u8f6e\u5148\u8bb0\u5f55\u8865\u5efa\u63d0\u9192\uff0c\u7ec4\u88c5\u8bf7\u6c42\u65f6\u8bb0\u5f55\u5de5\u5177\u5c55\u5f00\u3002
            listOf("TaskStarted", "PromptVersion", "ModelReply", "ToolResult", "Observed", "Activity", "State", "State", "ModelReply", "ToolResult", "Activity", "State", "ModelReply", "AnswerCheck", "Sources", "TaskEnded"),
            ev.map { it::class.simpleName },
        )
        assertEquals("\u5e2e\u6211\u67e5", (ev[0] as RunEvent.TaskStarted).goal)
        val r1 = ev[2] as RunEvent.ModelReply
        assertEquals(1, r1.step); assertEquals("\u5148\u770b\u770b", r1.text); assertEquals("phone_observe", r1.tool)
        assertEquals(RunEvent.State((ev[6] as RunEvent.State).atMs, "task_progress_plan_reminder", "2"), ev[6])
        assertEquals(RunEvent.State((ev[7] as RunEvent.State).atMs, "tools_opened", "phone"), ev[7])
        val t2 = ev[9] as RunEvent.ToolResult
        assertEquals(2, t2.step); assertEquals("phone_tap", t2.tool)
        assertEquals(RunEvent.State((ev[11] as RunEvent.State).atMs, "gate_unresolved", "phone_tap x=500,y=500 freshRead=true"), ev[11])
        assertEquals("observe", (ev[5] as RunEvent.Activity).kind)
        assertEquals("act", (ev[10] as RunEvent.Activity).kind)
        val end = ev.last() as RunEvent.TaskEnded
        assertEquals("succeeded", end.outcome); assertEquals("\u597d\u4e86", end.answerOrReason)
        // \u89c2\u5bdf\u4fdd\u7559\u91c7\u96c6\u65f6\u523b,\u4f46\u6309\u56e0\u679c\u5173\u7cfb\u8bb0\u5728\u6240\u5c5e\u5de5\u5177\u7ed3\u679c\u4e4b\u540e\u3002
        assertTrue(ev.zipWithNext().all { (a, b) -> a.atMs <= b.atMs || (a is RunEvent.ToolResult && b is RunEvent.Observed) })
    }

    @Test fun startRecordsWhoStartedTheRun() {
        fun started(origin: com.orbit.assistant.core.run.RunOrigin): RunEvent.TaskStarted {
            val sink = ListSink()
            val spec = com.orbit.assistant.core.run.RunSpec(com.orbit.assistant.core.run.RunId("r"), "\u67e5\u7535\u91cf", "t",
                provenance = com.orbit.assistant.core.run.RunProvenance(origin, com.orbit.assistant.core.run.Attendance.Reachable))
            kotlinx.coroutines.runBlocking {
                AgentLoop(FakeModel(com.orbit.assistant.core.testing.answerReply("80%")), toolDispatcher(FakeScreen(), runSpec = spec), "BASE", sink = sink)
                    .run(spec, com.orbit.assistant.core.run.RunInbox())
            }
            return sink.events.first() as RunEvent.TaskStarted
        }
        assertEquals("mcp", started(com.orbit.assistant.core.run.RunOrigin.Mcp).origin)
        // \u624b\u673a\u4e0a\u53d1\u8d77\u7684\u4e0d\u5199,\u8bb0\u5f55\u548c\u4ee5\u524d\u4e00\u6837
        assertNull(started(com.orbit.assistant.core.run.RunOrigin.Ui).origin)
        assertEquals("mcp", RunSummary(id = "x", goal = "g", startedAtMs = 0).with(RunEvent.TaskStarted(0, "g", "m", "mcp")).origin)
    }

    @Test fun tokensRecordedFromUsage() {
        val m = FakeModel(
            reply(call("phone_observe"), usage = Usage(1200, 80, 1000)),
            com.orbit.assistant.core.testing.answerReply("x"),
        )
        val replies = run(m).events.filterIsInstance<RunEvent.ModelReply>()
        assertEquals(1200, replies[0].inputTokens); assertEquals(80, replies[0].outputTokens); assertEquals(1000, replies[0].cachedTokens)
        assertNull(replies[1].inputTokens); assertNull(replies[1].outputTokens); assertNull(replies[1].cachedTokens)
    }

    @Test fun largeResultsKeptWhole() {
        val els = (1..150).map { UiElement("@e$it", "text", "\u7b2c $it \u884c\u5f88\u957f\u5f88\u957f\u7684\u6587\u5b57\u5185\u5bb9", 10, 10 * it, listOf(0, 0, 10, 10), null, false, false, false) }
        val screen = object : ScreenPort by FakeScreen() {
            override suspend fun snapshot() = ScreenSnapshot("s1", "com.x", els, 1080, 2400)
        }
        val m = FakeModel(reply(call("phone_observe")), com.orbit.assistant.core.testing.answerReply("x"))
        val r = run(m, screen).events.filterIsInstance<RunEvent.ToolResult>().first()
        // \u8bb0\u5f55\u662f\u56de\u653e\u548c\u8c03\u8bd5\u7684\u4f9d\u636e:\u8d85\u8fc7\u666e\u901a\u5b57\u6bb5\u4e0a\u9650\u7684\u5de5\u5177\u7ed3\u679c\u4e5f\u8981\u6574\u6761\u7559\u4e0b
        assertTrue("length ${r.resultJson.length}", r.resultJson.length > RunEvent.MAX_FIELD)
        assertTrue(r.resultJson.contains("\u7b2c 150 \u884c\u5f88\u957f\u5f88\u957f\u7684\u6587\u5b57\u5185\u5bb9"))
        assertTrue(r.resultJson.startsWith("{\"ok\":true"))
    }

    @Test fun screensHandedToSinkWithIds() {
        val m = FakeModel(reply(call("phone_observe")), reply(call("phone_screenshot")), com.orbit.assistant.core.testing.answerReply("x"))
        val sink = run(m, vision = true)
        assertEquals(listOf(1, 2), sink.screens.map { it.first })
        val saved = sink.events.filterIsInstance<RunEvent.Media>()
        assertEquals(listOf(1, 2), saved.map { it.mediaId })
        assertEquals(listOf(1, 2), saved.map { it.step })
        assertEquals("com.x", saved[0].place)
        assertEquals(listOf(1, 2), sink.events.filterIsInstance<RunEvent.ToolResult>().map { it.screenshotId })
    }

    @Test fun textOnlyModelStillRecordsFrames() {
        val m = FakeModel(reply(call("phone_observe")), com.orbit.assistant.core.testing.answerReply("x"))
        val sink = run(m, frames = true)
        assertEquals(listOf(1), sink.screens.map { it.first })
        // \u753b\u9762\u53ea\u8fdb\u8bb0\u5f55,\u4e0d\u53d1\u7ed9\u770b\u4e0d\u4e86\u56fe\u7684\u6a21\u578b
        assertTrue(m.requests[1].none { msg -> msg.parts.any { it is Part.Image } })
        val noFrames = run(FakeModel(reply(call("phone_observe")), com.orbit.assistant.core.testing.answerReply("x")))
        assertTrue(noFrames.screens.isEmpty())
    }

    @Test fun passwordTypedIntoSecretFieldMasked() {
        val screen = FakeScreen().apply { result = ActionResult.Ok(secret = true) }
        val m = FakeModel(reply(call("phone_type_text", """{"text":"hunter2"}""")), com.orbit.assistant.core.testing.answerReply("x"))
        val ev = run(m, screen).events
        val r = ev.filterIsInstance<RunEvent.ModelReply>().first()
        assertFalse(r.argsJson!!.contains("hunter2"))
        assertTrue(r.argsJson!!.contains("***"))
        assertTrue(ev.none { it.toString().contains("hunter2") })
    }

    @Test fun typedTextKeptOnlyWhenPortSaysNotSecret() {
        val m = FakeModel(reply(call("phone_type_text", """{"text":"\u5929\u6c14"}""")), com.orbit.assistant.core.testing.answerReply("x"))
        val r = run(m).events.filterIsInstance<RunEvent.ModelReply>().first()
        assertTrue(r.argsJson!!.contains("\u5929\u6c14"))
    }

    @Test fun failedTypeTextMasked() {
        val screen = FakeScreen().apply { result = ActionResult.Failed("no_focus") }
        val m = FakeModel(reply(call("phone_type_text", """{"text":"hunter2"}""")), com.orbit.assistant.core.testing.answerReply("x"))
        val ev = run(m, screen).events
        assertTrue(ev.none { it.toString().contains("hunter2") })
        assertTrue(ev.filterIsInstance<RunEvent.ModelReply>().first().argsJson!!.contains("***"))
    }

    @Test fun guardStopBeforeExecutionMasked() {
        // \u540c\u4e00\u4e2a\u8f93\u5165\u53cd\u590d\u505a\uff0c\u53ea\u6709\u5b9e\u9645\u754c\u9762\u4e0d\u53d8\u624d\u4f1a\u88ab\u5b88\u536b\u53eb\u505c\uff1b\u8bb0\u5f55\u4ecd\u8981\u8131\u654f
        val m = FakeModel(reply(call("phone_type_text", """{"text":"hunter2"}""")), repeatLast = true)
        val ev = run(m, FakeScreen().apply { result = ActionResult.Ok(changed = false, secret = true) }).events
        val end = ev.last() as RunEvent.TaskEnded
        assertEquals("failed", end.outcome)
        assertTrue(end.answerOrReason, end.answerOrReason.contains("no_progress"))
        val last = ev.filterIsInstance<RunEvent.ModelReply>().last()
        assertEquals(ev.filterIsInstance<RunEvent.ToolResult>().size, ev.filterIsInstance<RunEvent.ModelReply>().size)
        assertFalse(last.argsJson!!.contains("hunter2"))
        assertTrue(last.argsJson!!.contains("***"))
    }

    @Test fun throwingSinkDoesNotBreakTask() {
        val sink = object : RunSink {
            override fun event(e: RunEvent) { throw StackOverflowError("boom") }
            override fun media(mediaId: Int, png: ByteArray) { throw IllegalStateException() }
        }
        val m = FakeModel(reply(call("phone_observe")), com.orbit.assistant.core.testing.answerReply("ok"))
        val end = kotlinx.coroutines.runBlocking { AgentLoop(m, toolDispatcher(FakeScreen(), true), "BASE", sink = sink).run("g") }
        com.orbit.assistant.core.testing.assertAnswered("ok", end)
    }

    @Test fun eventsRoundTripAsJsonLines() {
        val all = listOf(
            RunEvent.TaskStarted(1, "g", "m"),
            RunEvent.Criteria(2, listOf("a"), listOf("b")),
            RunEvent.ModelReply(3, 1, "t", "phone_tap", "{}", 1, 2, 3),
            RunEvent.ToolResult(4, 1, "phone_tap", "{}", true, 1),
            RunEvent.Media(5, 1, 1, "com.x"),
            RunEvent.Observed(5, 1, "\u5f53\u524d App:com.x\n\u641c\u7d22", 3, "read", "phone", Place.app("com.x"), inputs = listOf("\u641c\u7d22"), focused = "\u641c\u7d22"),
            RunEvent.Activity(5, 1, "observe", "phone_observe", "com.x", "completed", listOf(3), callId = "r1"),
            RunEvent.State(6, "waiting_input", "?"),
            RunEvent.Confirmation(7, "send", "\u5f20\u4e09", "hi", null, "approved"),
            RunEvent.Takeover(8, "login", "handed_back", 1000, 3),
            RunEvent.Barrier(9, "login_wall"),
            RunEvent.Verifier(10, "pass", "{}", 3),
            RunEvent.Compressed(11, 5),
            RunEvent.TaskEnded(12, "succeeded", "ok"),
        )
        for (e in all) {
            val line = RunEvent.encode(e)
            assertFalse(line.contains('\n'))
            assertEquals(e, RunEvent.decode(line))
        }
        assertTrue(RunEvent.encode(all[0]).contains("\"type\":\"task_started\""))
    }

    @Test fun oldScreenEventsDecodeAsObservationAndMedia() {
        val read = RunEvent.decode("""{"type":"screen_text","atMs":7,"step":2,"app":"com.x","names":["\u641c\u7d22","\u7ed3\u679c"],"inputs":["\u5173\u952e\u5b57"],"focused":"\u5173\u952e\u5b57"}""")
        assertEquals(RunEvent.Observed(7, 2, "\u641c\u7d22\n\u7ed3\u679c", source = "phone", place = Place.app("com.x"), inputs = listOf("\u5173\u952e\u5b57"), focused = "\u5173\u952e\u5b57"), read)
        val frame = RunEvent.decode("""{"type":"screen_saved","atMs":8,"step":2,"screenshotId":3,"app":"com.x"}""")
        assertEquals(RunEvent.Media(8, 3, 2, "com.x"), frame)
    }

    @Test fun observationKeptWholeWhenResultIsClipped() {
        val els = (1..150).map { UiElement("@e$it", "text", "\u7b2c $it \u884c\u5f88\u957f\u5f88\u957f\u7684\u6587\u5b57\u5185\u5bb9", 10, 10 * it, listOf(0, 0, 10, 10), null, false, false, false) }
        val screen = object : ScreenPort by FakeScreen() {
            override suspend fun snapshot() = ScreenSnapshot("s1", "com.x", els, 1080, 2400)
        }
        val m = FakeModel(reply(call("phone_observe")), reply(call("phone_tap", """{"x":1,"y":1}""")), com.orbit.assistant.core.testing.answerReply("x"))
        val texts = run(m, screen).events.filterIsInstance<RunEvent.Observed>()
        // \u8bfb\u754c\u9762\u8bb0\u4e00\u4efd(\u548c\u8d26\u672c\u91cc\u90a3\u4e00\u6761\u4e00\u6837,\u5e26\u7f16\u53f7);tap \u5e26\u56de\u7684\u90a3\u4e00\u5c4f\u4e5f\u8bb0(\u89c1 actionReturnedScreenIsRecorded)
        assertEquals(1, texts[0].step)
        assertEquals(1, texts[0].id)
        assertEquals(Place.app("com.x"), texts[0].place)
        assertEquals(listOf("\u5f53\u524d App:com.x") + els.map { it.name }, texts[0].text.lines())
    }

    @Test fun actionReturnedScreenIsRecorded() {
        for ((inline, vision) in listOf(true to false, false to true)) {
            val els = listOf(UiElement("@e1", "text", "\u660e\u5929\u6674 25 \u5ea6", 10, 10, listOf(0, 0, 10, 10), null, false, false, false))
            val screen = object : ScreenPort by FakeScreen() {
                override suspend fun snapshot() = ScreenSnapshot("s1", "com.x", els, 1080, 2400)
            }
            val m = FakeModel(reply(call("phone_tap", """{"x":1,"y":1}""")), com.orbit.assistant.core.testing.answerReply("\u660e\u5929\u6674 25 \u5ea6"))
            val sink = run(m, screen, vision = vision, inline = inline)
            val texts = sink.events.filterIsInstance<RunEvent.Observed>()
            assertEquals("inline=$inline vision=$vision", listOf("\u5f53\u524d App:com.x", "\u660e\u5929\u6674 25 \u5ea6"), texts.single().text.lines())
            // \u8bc4\u6d4b\u53d6\u8bc1\u636e\u7684\u53e3\u5f84\u80fd\u627e\u5230\u53ea\u51fa\u73b0\u5728\u52a8\u4f5c\u5e26\u56de\u7684\u5c4f\u5e55\u91cc\u7684\u7b54\u6848
            assertTrue(com.orbit.assistant.core.eval.Checks.grounded("\u660e\u5929\u6674 25 \u5ea6", com.orbit.assistant.core.eval.RunFacts.evidence(sink.events, TOOLS, "", "\u660e\u5929\u6674 25 \u5ea6"), 1))
        }
    }

    @Test fun observationRedactedAndCapped() {
        val key = "sk-" + "a".repeat(30)
        val els = listOf(UiElement("@e1", "text", "\u5bc6\u94a5 $key", 1, 1, listOf(0, 0, 1, 1), null, false, false, false)) +
            (2..2000).map { UiElement("@e$it", "text", "x".repeat(50) + it, 1, 1, listOf(0, 0, 1, 1), null, false, false, false) }
        val screen = object : ScreenPort by FakeScreen() {
            override suspend fun snapshot() = ScreenSnapshot("s1", "com.x", els, 1080, 2400)
        }
        val m = FakeModel(reply(call("phone_list_elements")), com.orbit.assistant.core.testing.answerReply("x"))
        val t = run(m, screen).events.filterIsInstance<RunEvent.Observed>().single()
        assertFalse(key in t.text)
        assertTrue(t.text.length <= EvidenceLedger.READ_CHARS)
    }

    // \u65b0\u8bb0\u5f55\u91cc\u6bcf\u6761\u8fdb\u8d26\u7684\u89c2\u5bdf\u90fd\u8bb0\u4e0b\u4e86:\u79bb\u7ebf\u91cd\u5efa\u7684\u8d26\u672c\u548c\u8fd0\u884c\u65f6\u7684\u4e00\u6a21\u4e00\u6837(\u8bfb\u754c\u9762\u3001\u52a8\u4f5c\u5e26\u56de\u7684\u754c\u9762\u3001\u547d\u4ee4\u8f93\u51fa\u3001\u5de5\u5177\u4e8b\u5b9e)
    @Test fun recordedObservationsRebuildTheSameLedger() {
        val sb = com.orbit.assistant.core.cap.sandbox.FakeSandbox().apply {
            next = { r -> com.orbit.assistant.core.cap.sandbox.CommandResult(0, false, false, 10, "\u5171 42 \u884c ${r.argv}", 0, false) }
        }
        val m = FakeModel(
            reply(call("phone_observe")),
            reply(call("phone_launch_app", """{"package":"com.x"}""")),
            reply(call("phone_tap", """{"x":1,"y":1}""")),
            reply(call("run_command", """{"command":"wc -l data.csv"}""")),
            com.orbit.assistant.core.testing.answerReply("\u5171 42 \u884c"),
        )
        val sink = ListSink()
        val tools = toolDispatcher(FakeScreen(), true, inlineScreen = true, sandbox = sb, workspace = { "w" })
        kotlinx.coroutines.runBlocking { AgentLoop(m, tools, "BASE", sink = sink).run("\u6570\u4e00\u4e0b\u884c\u6570") }
        val live = kotlinx.coroutines.runBlocking { tools.evidence(fresh = false) }.ledger.all
        assertTrue(live.size >= 3)
        assertEquals(live, com.orbit.assistant.core.eval.RunFacts.ledger(sink.events, TOOLS).all)
        // \u6bcf\u6761\u90fd\u8ddf\u5728\u8bfb\u5230\u5b83\u7684\u90a3\u6b21\u8c03\u7528\u7684\u7ed3\u679c\u540e\u9762
        val ev = sink.events
        ev.forEachIndexed { i, e -> if (e is RunEvent.Observed) assertTrue(ev[i - 1] is RunEvent.ToolResult || ev[i - 1] is RunEvent.Observed) }
    }

    @Test fun barrierEventRecorded() {
        val m = FakeModel(
            reply(call("handle_obstacle", """{"kind":"access_blocked","reason":"\u64cd\u4f5c\u9891\u7e41"}""")),
            reply(call("handle_obstacle", """{"kind":"bogus"}""")),
            com.orbit.assistant.core.testing.answerReply("x"),
        )
        val ev = run(m).events
        // \u53ea\u6709\u5408\u6cd5\u7684\u4e0a\u62a5\u8bb0\u4e00\u6761\u969c\u788d,\u4e14\u7d27\u8ddf\u5b83\u7684\u5de5\u5177\u7ed3\u679c
        val b = ev.filterIsInstance<RunEvent.Barrier>()
        assertEquals(listOf("access_blocked"), b.map { it.kind })
        val at = ev.indexOf(b.single())
        assertEquals("handle_obstacle", (ev[at - 1] as RunEvent.ToolResult).tool)
    }
}
