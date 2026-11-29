package com.orbit.assistant.core.agent

import com.orbit.assistant.core.model.ChatModel
import com.orbit.assistant.core.model.Message
import com.orbit.assistant.core.model.ModelReply
import com.orbit.assistant.core.model.Part
import com.orbit.assistant.core.model.StopReason
import com.orbit.assistant.core.model.ToolSpec
import com.orbit.assistant.core.run.RunId
import com.orbit.assistant.core.run.RunInbox
import com.orbit.assistant.core.run.RunSpec
import com.orbit.assistant.core.run.record.RunEvent
import com.orbit.assistant.core.run.record.RunSink
import com.orbit.assistant.core.screen.uistate.ScreenSnapshot
import com.orbit.assistant.core.screen.uistate.UiElement
import com.orbit.assistant.core.tool.FakeScreen
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import com.orbit.assistant.core.assembly.toolDispatcher

private class Named(override val name: String, private val inner: FakeModel) : ChatModel by inner {
    val requests get() = inner.requests
    override suspend fun complete(system: String, messages: List<Message>, tools: List<ToolSpec>): ModelReply = inner.complete(system, messages, tools)
}

private class Events : RunSink {
    val list = mutableListOf<RunEvent>()
    override fun event(e: RunEvent) { list += e }
}

private var seq = 0
private fun call(name: String, args: String = "{}") = Part.ToolCall("l${++seq}", name, args)
private fun tools(vararg calls: Part.ToolCall) = ModelReply(calls.toList(), StopReason.ToolUse, null)
private fun finish() = com.orbit.assistant.core.testing.answerReply("done")

/** \u5c4f\u4e0a\u6709\u4e00\u4e2a\u64cd\u4f5c\u6309\u94ae;\u6bcf\u6b21\u8bfb\u53d6\u53e6\u6709\u65b0\u5e8f\u53f7,\u8def\u7531\u6d4b\u8bd5\u4e0d\u4f1a\u88ab\u65e0\u65b0\u6570\u636e\u6536\u5c3e\u6253\u65ad\u3002 */
private class SendScreen(private val label: String = "\u53d1\u9001", private val inner: FakeScreen = FakeScreen()) : com.orbit.assistant.core.screen.uistate.ScreenPort by inner {
    private var reads = 0
    override suspend fun snapshot() = ScreenSnapshot("s1", "com.x",
        listOf(
            UiElement("@e1", "button", label, 500, 500, listOf(400, 450, 600, 550), null, true, false, false),
            UiElement("@e2", "text", "\u8bfb\u53d6 ${++reads}", 500, 700, listOf(400, 650, 600, 750), null, false, false, false),
        ), 1080, 2400)
}

class AgentLoopLightTest {
    private val on = SpeedFlags(lightSteps = true)

    private fun loop(main: ChatModel, light: ChatModel, sink: RunSink = RunSink.NONE, screen: com.orbit.assistant.core.screen.uistate.ScreenPort = FakeScreen()) =
        AgentLoop(main, toolDispatcher(screen), "BASE", sink = sink, flags = on, router = ModelRouter(main, light))

    @Test fun cleanStepsGoToLightAndAreRecorded() = runTest {
        // \u7b2c 1 \u6b65\u4e3b\u6a21\u578b;\u7b2c 2 \u6b65\u524d\u53f0 App \u53ea\u89c1\u8fc7\u4e00\u6b21,\u4e3b\u6a21\u578b;\u7b2c 3 \u6b65\u8d77\u4e24\u6b65\u540c App\u3001\u65e0\u9519 → \u8f7b\u91cf
        val main = Named("main", FakeModel(tools(call("phone_observe")), tools(call("phone_observe")), finish()))
        val light = Named("light", FakeModel(tools(call("phone_observe")), finish()))
        val sink = Events()
        val r = loop(main, light, sink).run("t")
        assertTrue(r is TaskState.Succeeded)
        // \u7b2c 4 \u6b65\u8f7b\u91cf\u6a21\u578b\u60f3\u4ea4\u7ed3\u679c,\u6539\u95ee\u4e3b\u6a21\u578b
        assertEquals(2, light.requests.size)
        assertEquals(3, main.requests.size)
        val replies = sink.list.filterIsInstance<RunEvent.ModelReply>()
        assertEquals(listOf("main", "main", "light", "light_rejected", "main"), replies.map { it.role })
        assertEquals(listOf("main", "main", "light", "light", "main"), replies.map { it.model })
    }

    // \u4e0d\u5e26\u8c03\u7528\u7684\u56de\u590d\u662f\u6700\u7ec8\u56de\u7b54,\u53ea\u7531\u4e3b\u6a21\u578b\u7ed9:\u8f7b\u91cf\u6a21\u578b\u8fd9\u6837\u56de\u5c31\u6539\u95ee\u4e3b\u6a21\u578b
    @Test fun lightAnswerIsAskedAgainOfMain() = runTest {
        val main = Named("main", FakeModel(tools(call("phone_observe")), tools(call("phone_observe")), finish()))
        val light = Named("light", FakeModel(com.orbit.assistant.core.testing.answerReply("LIGHT_ANSWER")))
        val sink = Events()
        val r = loop(main, light, sink).run("t")
        assertTrue(r is TaskState.Succeeded)
        assertEquals(1, light.requests.size)
        assertEquals(3, main.requests.size)
        assertTrue(sink.list.any { it is RunEvent.State && it.name == "light_to_main" && it.detail == "no_tool" })
        assertEquals(listOf("main", "main", "light_rejected", "main"), sink.list.filterIsInstance<RunEvent.ModelReply>().map { it.role })
        // \u6539\u6d3e\u540e\u4e3b\u6a21\u578b\u770b\u5230\u7684\u5386\u53f2\u91cc\u6ca1\u6709\u90a3\u6761\u6ca1\u6267\u884c\u7684\u56de\u590d
        val asked = main.requests.last()
        assertTrue(asked.flatMap { it.parts }.filterIsInstance<Part.Text>().none { "LIGHT_ANSWER" in it.text })
        assertEquals(asked.size, light.requests.single().size)
    }

    @Test fun lightCoordinateAndLocatedTapsGoToMain() = runTest {
        for (args in listOf("""{"x":500,"y":500}""", """{"ref":"@v1"}""", """{"x":900,"y":900}""")) {
            val main = Named("main", FakeModel(tools(call("phone_observe")), tools(call("phone_observe")), tools(call("end_not_done", """{"message":"\u4e0d\u70b9"}"""))))
            val light = Named("light", FakeModel(tools(call("phone_tap", args))))
            val sink = Events()
            loop(main, light, sink, SendScreen()).run("t")
            assertTrue(args, sink.list.any { it is RunEvent.State && it.name == "light_to_main" && it.detail == "phone_tap" })
            assertTrue(args, sink.list.filterIsInstance<RunEvent.ToolResult>().none { it.tool == "phone_tap" })
        }
    }

    @Test fun confirmationBlockedStepForcesMain() = runTest {
        // \u7b2c 2 \u6b65\u4e3b\u6a21\u578b\u70b9\u300c\u63d0\u4ea4\u8ba2\u5355\u300d\u88ab\u786e\u8ba4\u5173\u5361\u62e6\u4e0b:\u4e4b\u540e\u4e24\u6b65\u4e3b\u6a21\u578b,\u7b2c 5 \u6b65\u624d\u8f6e\u5230\u8f7b\u91cf\u6a21\u578b
        val main = Named("main", FakeModel(tools(call("phone_observe")), tools(call("phone_tap", """{"ref":"@e1","snapshotId":"s1"}""")),
            tools(call("phone_observe")), tools(call("phone_observe")), finish()))
        val light = Named("light", FakeModel(tools(call("phone_observe")), finish()))
        val sink = Events()
        loop(main, light, sink, SendScreen("\u63d0\u4ea4\u8ba2\u5355")).run("t")
        assertEquals(listOf("main", "main", "main", "main", "light", "light_rejected", "main"),
            sink.list.filterIsInstance<RunEvent.ModelReply>().map { it.role })
        assertTrue((sink.list.filterIsInstance<RunEvent.ToolResult>().first { it.tool == "phone_tap" }).resultJson.contains("confirmation_required"))
    }

    @Test fun permanentLightErrorsTurnRoutingOffIncludingTheDailyBudget() = runTest {
        for (error in listOf(
            com.orbit.assistant.core.model.ModelError.Auth(),
            com.orbit.assistant.core.model.ModelError.DailyBudgetExceeded("\u8f7b\u91cf\u670d\u52a1\u5546", 10_000, 10_000),
        )) {
            val main = Named("main", FakeModel(*Array(6) { tools(call("phone_observe")) }, finish()))
            val light = Named("light", FakeModel(error))
            val sink = Events()
            val r = loop(main, light, sink, SendScreen()).run("t")
            assertTrue("$error: $r", r is TaskState.Succeeded)
            assertEquals(1, light.requests.size)
            assertEquals(1, sink.list.filterIsInstance<RunEvent.ModelReply>().count { it.role == "light_rejected" })
        }
    }

    @Test fun taskBudgetExhaustionDoesNotFallBackFromLightToMain() = runTest {
        val main = Named("main", FakeModel(tools(call("phone_observe")), tools(call("phone_observe")), finish()))
        val light = Named("light", FakeModel(com.orbit.assistant.core.model.ModelError.TaskBudgetExceeded(5, 5)))
        val end = loop(main, light).run("t")
        assertTrue("$end", end is TaskState.Failed && end.kind == FailKind.TokenLimit)
        assertEquals(1, light.requests.size)
        assertEquals("\u4e0d\u80fd\u7528\u4e3b\u6a21\u578b\u7ee7\u7eed\u6d88\u8017\u540c\u4e00\u4efb\u52a1\u9884\u7b97", 2, main.requests.size)
    }

    @Test fun otherModelsThinkingAndOpaqueAreNotSentAcross() = runTest {
        val mine = Part.ToolCall("m1", "phone_observe", "{}", opaque = "sigM")
        val theirs = Part.ToolCall("x1", "phone_observe", "{}", opaque = "sigL")
        val main = Named("main", FakeModel(ModelReply(listOf(Part.Thinking("tm"), mine), StopReason.ToolUse, null),
            tools(call("phone_observe")), tools(call("phone_observe")), tools(call("phone_observe")), finish()))
        val light = Named("light", FakeModel(ModelReply(listOf(Part.Thinking("tl"), theirs), StopReason.ToolUse, null), finish()))
        loop(main, light).run("t")
        // \u7b2c 3 \u6b65\u8f7b\u91cf\u6a21\u578b;\u7b2c 4 \u6b65\u5b83\u8981\u4ea4\u7ed3\u679c,\u6539\u95ee\u4e3b\u6a21\u578b:\u8f7b\u91cf\u6a21\u578b\u90a3\u6761\u53bb\u6389\u601d\u8003\u548c\u79c1\u6709\u6570\u636e,\u4e3b\u6a21\u578b\u81ea\u5df1\u7684\u539f\u6837
        val toMain = main.requests[2].filter { it.role == com.orbit.assistant.core.model.Role.Assistant }.flatMap { it.parts }
        assertTrue(mine in toMain && Part.Thinking("tm") in toMain)
        assertTrue(theirs.copy(opaque = null) in toMain && Part.Thinking("tl") !in toMain)
        val toLight = light.requests.first().filter { it.role == com.orbit.assistant.core.model.Role.Assistant }.flatMap { it.parts }
        assertTrue(mine.copy(opaque = null) in toLight && toLight.none { it is Part.Thinking })
    }

    @Test fun lightIrreversibleTapIsAskedAgainOfMain() = runTest {
        val tapSend = """{"ref":"@e1","snapshotId":"s1"}"""
        val main = Named("main", FakeModel(tools(call("phone_observe")), tools(call("phone_observe")), tools(call("end_not_done", """{"message":"\u4e0d\u53d1"}"""))))
        val light = Named("light", FakeModel(tools(call("phone_tap", tapSend))))
        val sink = Events()
        loop(main, light, sink, SendScreen()).run("t")
        assertEquals(1, light.requests.size)
        assertTrue(sink.list.any { it is RunEvent.State && it.name == "light_to_main" && it.detail == "phone_tap" })
        assertTrue(sink.list.filterIsInstance<RunEvent.ToolResult>().none { it.tool == "phone_tap" })
    }

    @Test fun screenshotsNeverGoToTextOnlyLight() = runTest {
        val main = Named("main", FakeModel(tools(call("phone_observe")), tools(call("phone_observe")), tools(call("phone_observe")), finish()))
        val light = Named("light", FakeModel())
        // \u4e3b\u6a21\u578b\u770b\u56fe:observe \u9644\u622a\u56fe,\u8f7b\u91cf\u6a21\u578b\u4e0d\u770b\u56fe\u5c31\u4e0d\u63a5
        val seeing = object : ChatModel by main {
            override val capabilities = main.capabilities.copy(vision = true)
        }
        AgentLoop(seeing, toolDispatcher(FakeScreen(), visionEnabled = true), "BASE", flags = on,
            router = ModelRouter(seeing, light)).run("t")
        assertEquals(0, light.requests.size)
    }

    @Test fun lightErrorFallsBackToMain() = runTest {
        val main = Named("main", FakeModel(tools(call("phone_observe")), tools(call("phone_observe")), finish()))
        val light = Named("light", FakeModel(com.orbit.assistant.core.model.ModelError.Network()))
        val r = loop(main, light).run("t")
        assertTrue(r is TaskState.Succeeded)
        // \u8f7b\u91cf\u6a21\u578b\u51fa\u9519\u4e0d\u91cd\u8bd5,\u8fd9\u4e00\u6b65\u76f4\u63a5\u6539\u95ee\u4e3b\u6a21\u578b
        assertEquals(1, light.requests.size)
        assertEquals(3, main.requests.size)
    }

    @Test fun light503FallsBackImmediately() = runTest {
        val main = Named("main", FakeModel(tools(call("phone_observe")), tools(call("phone_observe")), finish()))
        val light = Named("light", FakeModel(com.orbit.assistant.core.model.ModelError.Server(503)))
        val r = loop(main, light).run("t")
        assertTrue(r is TaskState.Succeeded)
        // 503 \u6ca1\u6709\u91cd\u53d1\u7ed9\u8f7b\u91cf\u6a21\u578b,\u8fd9\u4e00\u6b65\u7531\u4e3b\u6a21\u578b\u63a5
        assertEquals(1, light.requests.size)
        assertEquals(3, main.requests.size)
    }

    @Test fun light429FallsBackImmediatelyWithoutConsumingTaskWaitBudget() = runTest {
        val main = Named("main", FakeModel(tools(call("phone_observe")), tools(call("phone_observe")), finish()))
        val light = Named("light", FakeModel(com.orbit.assistant.core.model.ModelError.RateLimited(300_000)))
        val r = loop(main, light).run("t")
        assertTrue(r is TaskState.Succeeded)
        assertEquals(1, light.requests.size)
        assertEquals(3, main.requests.size)
    }

    // \u7528\u6237\u63d2\u4e86\u8bdd\u7684\u90a3\u4e00\u6b65\u8981\u91cd\u65b0\u7406\u89e3\u76ee\u6807:\u7ed9\u4e3b\u6a21\u578b,\u4e0d\u7ed9\u8f7b\u91cf\u6a21\u578b;\u4e4b\u540e\u7167\u5e38\u5206\u5de5
    @Test fun stepAfterUserSteerGoesToMain() = runTest {
        val main = Named("main", FakeModel(tools(call("phone_observe")), tools(call("phone_observe")), tools(call("phone_observe")), finish()))
        val light = Named("light", FakeModel(tools(call("phone_observe")), finish()))
        val inbox = RunInbox()
        // \u7b2c 3 \u6b65\u8f7b\u91cf\u6a21\u578b\u8bfb\u5c4f\u65f6\u7528\u6237\u63d2\u8bdd:\u4e0d\u5728\u6a21\u578b\u8bf7\u6c42\u8fdb\u884c\u4e2d\u53d1,\u4e0d\u4f1a\u64a4\u6389\u8bf7\u6c42
        val screen = object : com.orbit.assistant.core.screen.uistate.ScreenPort by FakeScreen() {
            private var sent = false
            override suspend fun snapshot(): ScreenSnapshot {
                if (!sent && light.requests.size == 1) { sent = true; inbox.steer("m1", "STEER_WORDS") }
                return ScreenSnapshot("s${light.requests.size}", "com.x", emptyList(), 1080, 2400)
            }
        }
        val sink = Events()
        val end = AgentLoop(main, toolDispatcher(screen), "BASE", sink = sink, flags = on, router = ModelRouter(main, light))
            .run(RunSpec(RunId("r1"), "t", "thread-1"), inbox)
        assertTrue("$end", end is TaskState.Succeeded)
        assertEquals(listOf("main", "main", "light", "main", "light_rejected", "main"),
            sink.list.filterIsInstance<RunEvent.ModelReply>().map { it.role })
        fun List<Message>.saidSteer() = flatMap { it.parts }.filterIsInstance<Part.Text>().any { "STEER_WORDS" in it.text }
        assertTrue("\u63d2\u8bdd\u4e4b\u540e\u7684\u90a3\u4e00\u6b65\u95ee\u7684\u662f\u4e3b\u6a21\u578b", main.requests[3].saidSteer())
        assertTrue(!light.requests[0].saidSteer())
    }
}
