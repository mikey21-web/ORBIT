package com.orbit.assistant.core.agent

import com.orbit.assistant.core.safety.guard.DIAGNOSTIC_VERBS
import com.orbit.assistant.core.model.Author
import com.orbit.assistant.core.model.Capabilities
import com.orbit.assistant.core.model.ChatModel
import com.orbit.assistant.core.model.Message
import com.orbit.assistant.core.model.ModelError
import com.orbit.assistant.core.model.ModelReply
import com.orbit.assistant.core.model.Part
import com.orbit.assistant.core.model.Role
import com.orbit.assistant.core.model.StopReason
import com.orbit.assistant.core.model.StreamingChatModel
import com.orbit.assistant.core.model.ToolSpec
import com.orbit.assistant.core.model.Usage
import com.orbit.assistant.core.run.record.RunEvent
import com.orbit.assistant.core.run.record.RunSink
import com.orbit.assistant.core.run.RunId
import com.orbit.assistant.core.run.RunInbox
import com.orbit.assistant.core.run.RunSpec
import com.orbit.assistant.core.model.usage.UsagePurpose
import com.orbit.assistant.core.model.usage.UsageSource
import com.orbit.assistant.core.model.usage.metered
import com.orbit.assistant.core.screen.uistate.ActionResult
import com.orbit.assistant.core.screen.uistate.ScreenPort
import com.orbit.assistant.core.screen.uistate.ScreenSnapshot
import com.orbit.assistant.core.screen.uistate.UiElement
import com.orbit.assistant.core.tool.FakeScreen
import com.orbit.assistant.core.testing.ScriptedScreen
import com.orbit.assistant.core.testing.Screen
import com.orbit.assistant.core.testing.button
import com.orbit.assistant.core.testing.label
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.currentTime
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
import com.orbit.assistant.core.testing.verb
import com.orbit.assistant.core.assembly.toolDispatcher

/** \u6309\u811a\u672c\u56de\u590d;\u811a\u672c\u9879\u662f\u56de\u590d\u6216\u8981\u629b\u51fa\u7684\u5f02\u5e38\u3002 */
/** \u5f53\u770b\u56fe\u6a21\u578b\u7528\u65f6\u9ed8\u8ba4\u6309\u5b9a\u4f4d\u51c6\u5ea6\u5df2\u9a8c\u8bc1([groundingVerified]);\u6ca1\u9a8c\u8bc1\u7684\u60c5\u5f62\u5355\u72ec\u6d4b\u3002 */
class FakeModel(vararg script: Any, private val repeatLast: Boolean = false, contextTokens: Int = 128_000, groundingVerified: Boolean = true) : ChatModel {
    override val capabilities = Capabilities(toolCalls = true, vision = false, contextTokens = contextTokens, reasoning = false, groundingVerified = groundingVerified)
    private val script = script.toMutableList()
    val requests = mutableListOf<List<Message>>()
    val offeredTools = mutableListOf<List<String>>()
    var system: String? = null

    override suspend fun complete(system: String, messages: List<Message>, tools: List<ToolSpec>): ModelReply {
        this.system = system
        requests += messages
        offeredTools += tools.map { it.name }
        val next = if (repeatLast && script.size == 1) script[0] else script.removeAt(0)
        if (next is Throwable) throw next
        return next as ModelReply
    }
}

private var callSeq = 0
private fun call(name: String, args: String = "{}") = Part.ToolCall("call${++callSeq}", name, args)
private fun reply(vararg parts: Part) = ModelReply(parts.toList(), StopReason.ToolUse, null)
private fun tools(vararg calls: Part.ToolCall) = reply(*calls)
private const val DONE = "done"
private fun finish(answer: String = DONE) = com.orbit.assistant.core.testing.answerReply(answer)

private fun Message.results() = parts.filterIsInstance<Part.ToolResult>()
private fun Part.ToolResult.json() = Json.parseToJsonElement(content).jsonObject
private fun JsonObject.s(k: String) = this[k]!!.jsonPrimitive.content
/** \u4e0d\u6296\u52a8\u7684\u91cd\u8bd5:\u7b49\u5f85\u6b63\u597d\u662f\u9000\u907f\u7684\u4e0a\u9650,\u865a\u62df\u65f6\u95f4\u53ef\u65ad\u8a00\u3002 */
private val FIXED_RETRY = RetryPolicy(jitter = { 1.0 })

@OptIn(ExperimentalCoroutinesApi::class)
class AgentLoopTest {
    /** \u53ea\u6709\u624b\u673a\u3001\u5c55\u5f00\u4e86\u624b\u673a\u4e00\u7ec4\u4e4b\u540e\u7684\u7cfb\u7edf\u63d0\u793a\u8bcd:\u51e0\u7ec4\u7684\u5165\u53e3\u3001\u4ea4\u7ed9\u7528\u6237\u7684\u89c4\u77e9\u3001\u624b\u673a\u4e00\u6bb5(\u53bb\u6389\u6ca1\u63d0\u4f9b\u7684\u5de5\u5177\u90a3\u51e0\u884c)\u3002 */
    private fun phoneOpenedPrompt(base: String) = listOf(
        base, com.orbit.assistant.core.capability.PromptEnv(setOf("phone_launch_app", "phone_set_alarm"), false).gate(SystemPrompt.read("groups")), SystemPrompt.read("handover"),
        SystemPrompt.read("phone").lines().filterNot { "<!-- needs: phone_open_link -->" in it || "<!-- needs: phone_find_visually -->" in it || "<!-- needs: phone_sms_login -->" in it }.joinToString("\n"),
    ).joinToString("\n\n")

    private fun loop(
        model: ChatModel, screen: FakeScreen = FakeScreen(), maxSteps: Int = 60, vision: Boolean = false, sink: RunSink = RunSink.NONE,
        gate: suspend (setWaiting: (TaskState?) -> Unit) -> Unit = {},
    ) = AgentLoop(model, toolDispatcher(screen, vision), "BASE", maxSteps, gate, sink = sink, retry = FIXED_RETRY)

    @Test fun discussionToolProposalIsReplacedByDirectAnswer() = runTest {
        val main = FakeModel(tools(call("phone_list_apps")), finish("\u53ef\u4ee5\uff0c\u5148\u8ba8\u8bba\u5177\u4f53\u6d41\u7a0b\u3002"))
        val judge = FakeModel(finish("DISCUSS"))
        val events = mutableListOf<RunEvent>()
        val end = AgentLoop(main, toolDispatcher(FakeScreen()), "BASE", intentJudge = judge,
            sink = object : RunSink { override fun event(e: RunEvent) { events += e } })
            .run("\u4ee5\u540e\u53ef\u4ee5\u5e2e\u6211\u628a\u5185\u5bb9\u540c\u6b65\u5230\u516c\u4f17\u53f7\u5e76\u53d1\u9001\uff0c\u5bf9\u5427\uff1f")
        assertTrue(end is TaskState.Succeeded)
        assertEquals(2, main.requests.size)
        assertTrue(main.offeredTools.first().contains("phone_list_apps"))
        assertTrue(main.offeredTools.last().isEmpty())
        assertTrue(events.none { it is RunEvent.ToolResult })
        assertTrue(events.filterIsInstance<RunEvent.State>().any { it.name == "intent_gate" && it.detail == "Discuss" })
    }

    @Test fun typedIntentDecisionUsesExistingDiscussionGateAndIsRecorded() = runTest {
        val main = FakeModel(tools(call("phone_list_apps")), finish("\u53ef\u4ee5\uff0c\u5148\u8ba8\u8bba\u5177\u4f53\u6d41\u7a0b\u3002"))
        val judge = FakeModel()
        val events = mutableListOf<RunEvent>()
        val end = AgentLoop(main, toolDispatcher(FakeScreen()), "BASE", intentJudge = judge,
            intentDecision = com.orbit.assistant.core.model.decision.DecisionModel { _, _, _, _ ->
                com.orbit.assistant.core.model.decision.DecisionChoice("DISCUSS", 0.98)
            }, sink = object : RunSink { override fun event(e: RunEvent) { events += e } })
            .run("\u4ee5\u540e\u53ef\u4ee5\u5e2e\u6211\u628a\u5185\u5bb9\u540c\u6b65\u5230\u516c\u4f17\u53f7\u5e76\u53d1\u9001\uff0c\u5bf9\u5427\uff1f")
        assertTrue(end is TaskState.Succeeded)
        assertTrue(judge.requests.isEmpty())
        assertTrue(events.none { it is RunEvent.ToolResult })
        assertTrue(events.filterIsInstance<RunEvent.State>().any { it.name == "jev_intent" && it.detail == "selected:Discuss" })
    }

    // \u5224\u65ad\u4e0d\u51fa\u610f\u56fe(\u5224\u65ad\u6a21\u578b\u548c\u515c\u5e95\u7684\u4e3b\u6a21\u578b\u90fd\u6ca1\u7ed9\u51fa\u4e09\u4e2a\u8bcd\u4e4b\u4e00)\u65f6\u7167\u4e3b\u6a21\u578b\u539f\u6765\u7684\u51b3\u5b9a\u6267\u884c,\u4e0d\u6539\u6210\u6587\u5b57\u56de\u7b54
    @Test fun unclearIntentKeepsProposedTool() = runTest {
        val main = FakeModel(tools(call("phone_list_apps")), finish("\u6211\u89c9\u5f97\u662f\u8981\u64cd\u4f5c"), finish())
        val judge = FakeModel(finish("maybe"))
        val events = mutableListOf<RunEvent>()
        val end = AgentLoop(main, toolDispatcher(FakeScreen()), "BASE", intentJudge = judge,
            sink = object : RunSink { override fun event(e: RunEvent) { events += e } })
            .run("\u5e2e\u6211\u770b\u770b\u88c5\u4e86\u54ea\u4e9b App")
        assertTrue(end is TaskState.Succeeded)
        assertTrue(events.filterIsInstance<RunEvent.State>().any { it.name == "intent_gate" && it.detail == "unavailable" })
        assertTrue(events.any { it is RunEvent.ToolResult })
        assertEquals(1, judge.requests.size)
    }

    @Test fun currentLookupStillUsesTool() = runTest {
        val main = FakeModel(tools(call("phone_list_apps")), finish())
        val judge = FakeModel(finish("READ"))
        val events = mutableListOf<RunEvent>()
        val end = AgentLoop(main, toolDispatcher(FakeScreen()), "BASE", intentJudge = judge,
            sink = object : RunSink { override fun event(e: RunEvent) { events += e } })
            .run("\u73b0\u5728\u770b\u770b\u88c5\u4e86\u54ea\u4e9b App")
        assertTrue(end is TaskState.Succeeded)
        assertEquals(2, main.requests.size)
        assertTrue(events.any { it is RunEvent.ToolResult && it.tool == "phone_list_apps" })
    }

    @Test fun discussionSkipsMatchingReplayBeforeAnyAction() = runTest {
        val goal = "\u4ee5\u540e\u6253\u5f00\u5907\u5fd8\u5f55\u770b\u770b\uff0c\u5bf9\u5427\uff1f"
        val route = com.orbit.assistant.core.learn.replay.Route("discussion", goal, 0, emptyList(), emptyMap(), emptyList(), lastUsedMs = 0)
        val store = object : com.orbit.assistant.core.learn.replay.RouteStore {
            override fun all() = listOf(route)
            override fun put(r: com.orbit.assistant.core.learn.replay.Route) = Unit
            override fun remove(id: String) = Unit
            override fun clear() = Unit
            override fun count() = 1
        }
        val picker = FakeModel(finish("{\"route\":1,\"slots\":[]}"))
        val main = FakeModel(finish("\u53ef\u4ee5\u5148\u8ba8\u8bba\u3002"))
        val judge = FakeModel(finish("DISCUSS"))
        val events = mutableListOf<RunEvent>()
        AgentLoop(main, toolDispatcher(FakeScreen()), "BASE", intentJudge = judge,
            routes = com.orbit.assistant.core.learn.replay.RouteMatcher(picker, store, null),
            flags = SpeedFlags(replay = true),
            sink = object : RunSink { override fun event(e: RunEvent) { events += e } }).run(goal)
        assertTrue(picker.requests.isEmpty())
        assertTrue(events.none { it is RunEvent.Replay || it is RunEvent.ToolResult })
        assertEquals(1, main.requests.size)
    }

    @Test fun phoneRunRequeriesAcrossScreensAndRecordsEachAction() = runTest {
        val screen = ScriptedScreen(listOf(
            Screen("com.example.app", listOf(button("@e1", "\u7fa4\u804a"))),
            Screen("com.example.app", listOf(button("@e1", "\u6d88\u606f"))),
            Screen("com.example.app", listOf(label("@e1", "\u5b8c\u6210"))),
        ))
        var screenshots = 0
        val port = object : ScreenPort by screen {
            override suspend fun screenshotPng(): ByteArray? { screenshots++; return byteArrayOf(1) }
        }
        val events = mutableListOf<RunEvent>()
        val model = FakeModel(reply(call("phone_run", """{"commands":[{"op":"tap","targetText":"\u7fa4\u804a"},{"op":"tap","targetText":"\u6d88\u606f"}]}""")), finish())
        val end = AgentLoop(model, toolDispatcher(port, inlineScreen = true, recordFrames = true), "BASE", sink = object : RunSink {
            override fun event(e: RunEvent) { events += e }
        }).run("\u6253\u5f00\u6d88\u606f")
        assertTrue(end is TaskState.Succeeded)
        assertEquals(2, model.requests.size)
        assertEquals(2, screen.calls.size)
        assertEquals(0, screenshots)
        assertEquals(2, events.filterIsInstance<RunEvent.ToolResult>().count { it.source == "script" && it.tool == "phone_tap" })
        assertEquals("true", model.requests[1].withoutRuntime().last().results().single().json().s("ok"))
    }

    @Test fun lightStepsOffAlwaysMain() = runTest {
        val main = FakeModel(tools(call("phone_observe")), tools(call("phone_observe")), tools(call("phone_observe")), finish())
        val light = FakeModel()
        val r = AgentLoop(main, toolDispatcher(FakeScreen()), "BASE", router = ModelRouter(main, light)).run("t")
        assertTrue(r is TaskState.Succeeded)
        assertEquals(0, light.requests.size)
        assertEquals(4, main.requests.size)
    }

    @Test fun inlineScreenPromptOnlyWhenFlagOn() = runTest {
        val off = FakeModel(reply(call("phone_observe")), finish())
        AgentLoop(off, toolDispatcher(FakeScreen()), SystemPrompt.identity()).run("t")
        assertEquals(phoneOpenedPrompt(SystemPrompt.identity()), off.system)
        assertTrue("You do not need to observe after every" !in off.system!!)
        // \u624b\u673a\u4e00\u7ec4\u8fd8\u6536\u7740\u65f6\u6ca1\u6709\u5c4f,\u4e5f\u5c31\u6ca1\u6709\u52a8\u4f5c\u81ea\u5e26\u5c4f\u5e55\u7684\u8bf4\u660e
        val collapsed = FakeModel(finish())
        AgentLoop(collapsed, toolDispatcher(FakeScreen(), inlineScreen = true), SystemPrompt.identity(), flags = SpeedFlags(inlineScreen = true)).run("t")
        assertTrue("You do not need to observe after every" !in collapsed.system!!)
        val on = FakeModel(reply(call("phone_observe")), finish())
        AgentLoop(on, toolDispatcher(FakeScreen(), inlineScreen = true), SystemPrompt.identity(),
            flags = SpeedFlags(inlineScreen = true)).run("t")
        assertTrue(on.system!!.startsWith(SystemPrompt.identity()))
        assertTrue("already includes the screen after the action\n  (`screen`: only elements that appeared, disappeared or changed" in on.system!!)
        assertTrue("You do not need to observe after every\n  action" in on.system!!)
    }

    @Test fun stuckGuardSeesInlineScreens() = runTest {
        // \u4e0d observe,\u53cd\u590d\u70b9\u540c\u4e00\u5904\u3001\u753b\u9762\u4e00\u76f4\u4e0d\u53d8:\u9760\u52a8\u4f5c\u7ed3\u679c\u5e26\u7684\u5c4f\u5e55\u4e5f\u80fd\u8ba4\u51fa\u6ca1\u8fdb\u5c55
        val m = FakeModel(*Array(8) { reply(call("phone_back")) }, finish())
        AgentLoop(m, toolDispatcher(FakeScreen(), inlineScreen = true), "BASE", flags = SpeedFlags(inlineScreen = true)).run("t")
        val seen = m.requests.last().flatMap { it.parts }.filterIsInstance<Part.ToolResult>().map { it.content }
        assertTrue(seen.any { "no_progress" in it })
        // \u5f00\u5173\u5173\u7740\u3001\u4e5f\u4e0d observe:\u52a8\u4f5c\u81ea\u5df1\u62a5\u7684\u6548\u679c(no_effect)\u4e5f\u8ba4\u5f97\u51fa\u6ca1\u8fdb\u5c55
        val off = FakeModel(*Array(8) { reply(call("phone_back")) }, finish())
        AgentLoop(off, toolDispatcher(FakeScreen()), "BASE").run("t")
        val offSeen = off.requests.last().flatMap { it.parts }.filterIsInstance<Part.ToolResult>().map { it.content }
        assertTrue(offSeen.any { "no_progress" in it })
        assertTrue(offSeen.all { "\"kind\":\"no_effect\"" in it || "ok\":true" !in it })
    }

    @Test fun visibleScreensListsUnprunedReads() {
        val calls = listOf(Part.ToolCall("a", "phone_observe", "{}"), Part.ToolCall("b", "phone_tap", "{}"), Part.ToolCall("c", "phone_back", "{}"), Part.ToolCall("d", "phone_observe", "{}"))
        val results = listOf(
            Part.ToolResult("a", """{"ok":true,"snapshotId":"s1","elements":"${HistoryPruner.OMITTED}"}""", false),
            Part.ToolResult("b", """{"ok":true,"screen":{"snapshotId":"s2","full":false,"added":[]}}""", false),
            Part.ToolResult("c", """{"ok":true,"screen":"${HistoryPruner.OMITTED}"}""", false),
            Part.ToolResult("d", """{"ok":true,"snapshotId":"s4","elements":[]}""", false),
        )
        val h = calls.zip(results).flatMap { (c, r) -> listOf(Message(Role.Assistant, listOf(c), Author.Orbit), Message(Role.Tool, listOf(r), Author.Orbit)) }
        assertEquals(setOf("s2", "s4"), visibleReads(h))
    }

    @Test fun batchCountsAsOneStepButEachActionGuarded() = runTest {
        val backs = { n: Int -> call("do_steps", """{"steps":[${List(n) { """{"tool":"phone_back","args":{}}""" }.joinToString(",")}]}""") }
        val m = FakeModel(reply(backs(3)), finish())
        val r = AgentLoop(m, toolDispatcher(FakeScreen().apply { result = ActionResult.Ok(changed = true) }), "BASE", maxSteps = 2, flags = SpeedFlags(batchSteps = true)).run("t")
        // \u6574\u6279\u5bf9\u6b65\u6570\u4e0a\u9650\u53ea\u7b97\u4e00\u6b65
        assertTrue(r is TaskState.Succeeded)
        // \u4e00\u6b21\u591a\u6b65\u8ddf\u7740\u6709\u5c4f\u5e55\u7684\u7ec4\u8d70:\u624b\u673a\u4e00\u7ec4\u6536\u7740\u65f6\u4e0d\u7ed9,\u6279\u91cc\u7684\u624b\u673a\u52a8\u4f5c\u5c55\u5f00\u5b83\u4e4b\u540e\u624d\u6709
        assertTrue("do_steps" !in m.offeredTools.first())
        assertTrue("do_steps" in m.offeredTools[1])
        val result = m.requests[1].withoutRuntime().last().results().single().json()
        assertEquals("true", result.s("ok"))
        // \u8de8\u6279\u7d2f\u8ba1\u76f8\u540c\u52a8\u4f5c\u4e5f\u53ef\u7ee7\u7eed\u6267\u884c
        val m2 = FakeModel(reply(backs(5)), reply(backs(5)), reply(backs(5)), finish())
        val r2 = AgentLoop(m2, toolDispatcher(FakeScreen().also { it.result = ActionResult.Ok(changed = true) }), "BASE", flags = SpeedFlags(batchSteps = true)).run("t")
        assertTrue(r2 is TaskState.Succeeded)
        assertEquals(4, m2.requests.size)
    }

    @Test fun batchSubStepsNoticeRepeatedInputWithoutUiProgress() = runTest {
        val typing = call("do_steps", """{"steps":[{"tool":"phone_type_text","args":{"text":"\u5496\u5561"}},{"tool":"phone_back","args":{}}]}""")
        val again = call("do_steps", """{"steps":[{"tool":"phone_type_text","args":{"text":"\u5496\u5561"}},{"tool":"phone_back","args":{}}]}""")
        val m = FakeModel(reply(typing), reply(again), finish())
        AgentLoop(m, toolDispatcher(FakeScreen()), "BASE", flags = SpeedFlags(batchSteps = true)).run("t")
        assertTrue(m.requests[1].withoutRuntime().last().results().single().json()["advice"] == null)
        assertTrue(m.requests[2].withoutRuntime().last().results().single().json()["advice"] != null)
    }

    @Test fun doStepsAbsentWhenFlagOff() = runTest {
        val m = FakeModel(reply(call("do_steps", """{"steps":[{"tool":"phone_back","args":{}},{"tool":"phone_back","args":{}}]}""")), finish())
        val s = FakeScreen()
        AgentLoop(m, toolDispatcher(s), SystemPrompt.identity()).run("t")
        assertTrue("do_steps" !in m.offeredTools.first())
        assertTrue("do_steps" !in m.system!!)
        assertEquals("unknown_tool", m.requests[1].withoutRuntime().last().results().single().json().s("error"))
        assertTrue(s.calls.isEmpty())
        val on = FakeModel(reply(call("phone_observe")), finish())
        AgentLoop(on, toolDispatcher(FakeScreen()), SystemPrompt.identity(), flags = SpeedFlags(batchSteps = true)).run("t")
        assertTrue("give them in one do_steps call" in on.system!!)
    }

    @Test fun completesWithTextAnswer() = runTest {
        val m = FakeModel(reply(Part.Thinking("t"), Part.Text("\u770b\u4e00\u4e0b"), call("phone_observe")), finish("\u627e\u5230\u4e86"))
        val l = loop(m)
        val r = l.run("\u5e2e\u6211\u67e5")
        com.orbit.assistant.core.testing.assertAnswered("\u627e\u5230\u4e86", r)
        assertEquals(r, l.state.value)
        assertEquals(phoneOpenedPrompt("BASE"), m.system)
        val second = m.requests[1].withoutRuntime()
        assertEquals(Role.User, second[0].role)
        assertEquals("\u5e2e\u6211\u67e5", (second[0].parts.single() as Part.Text).text)
        // \u52a9\u624b\u56de\u590d\u539f\u6837\u5165\u5386\u53f2(\u542b Thinking \u4e0e ToolCall),\u7136\u540e\u662f\u4e00\u6761 Tool \u6d88\u606f\u3002
        assertEquals(Role.Assistant, second[1].role)
        assertTrue(second[1].parts.any { it is Part.Thinking })
        assertEquals(Role.Tool, second[2].role)
        assertEquals("true", second[2].results().single().json().s("ok"))
    }

    @Test fun opaqueToolCallIsReplayed() = runTest {
        val c = Part.ToolCall("x1", "phone_observe", "{}", opaque = "sig")
        val m = FakeModel(reply(c), finish())
        loop(m).run("t")
        assertEquals(c, m.requests[1][1].parts.single())
        assertEquals("x1", m.requests[1][2].results().single().callId)
    }

    @Test fun stopsAtMaxSteps() = runTest {
        val m = FakeModel(tools(call("wait", """{"seconds":0.2}""")), repeatLast = true)
        val r = loop(m, maxSteps = 3).run("t")
        assertTrue(r is TaskState.Failed && "3" in r.reason && r.kind == FailKind.StepLimit)
        // 3 \u6b65 + \u6700\u540e\u4e00\u8f6e\u6536\u5c3e(\u6a21\u578b\u8fd8\u60f3 wait,\u4e0d\u7b97\u6570)
        assertEquals(4, m.requests.size)
    }

    @Test fun tokenBudgetExhaustionEndsAsTokenLimitEvenDuringCloseout() = runTest {
        val raw = FakeModel(tools(call("wait", """{"seconds":0.2}""")).copy(usage = Usage(3, 2)), finish())
        val model = raw.metered(UsageSource("p", "P", "m", UsagePurpose.Main), sink = { _, _ -> })
        val events = mutableListOf<RunEvent>()
        val end = loop(model, maxSteps = 1, sink = object : RunSink {
            override fun event(e: RunEvent) { events += e }
        }).run(RunSpec(RunId("budget"), "t", "test", tokenBudget = 5), RunInbox())
        assertTrue("$end", end is TaskState.Failed && end.kind == FailKind.TokenLimit)
        assertTrue(end is TaskState.Failed && "5" in end.reason)
        assertEquals("\u8fbe\u5230\u9884\u7b97\u540e\u4e0d\u80fd\u53e6\u53d1\u6536\u5c3e\u8bf7\u6c42", 1, raw.requests.size)
        assertEquals(5L, (events.first() as RunEvent.TaskStarted).tokenBudget)
    }

    @Test fun dailyBudgetExhaustionEndsAsTokenLimitWithoutARequestOrCloseout() = runTest {
        val raw = FakeModel(finish())
        val model = raw.metered(UsageSource("p", "\u670d\u52a1\u5546\u7532", "m", UsagePurpose.Main), { _, _ -> }) {
            throw ModelError.DailyBudgetExceeded("\u670d\u52a1\u5546\u7532", 10_000, 10_000)
        }
        val end = loop(model).run("t")
        assertTrue("$end", end is TaskState.Failed && end.kind == FailKind.TokenLimit)
        assertTrue(end is TaskState.Failed && "\u670d\u52a1\u5546\u7532" in end.reason)
        assertEquals(0, raw.requests.size)
    }


    private fun waits(n: Int) = (1..n).map { tools(call("wait", """{"seconds":${1 + it / 10.0}}""")) }.toTypedArray()

    @Test fun finalTurnOffersOnlyReportFailure() = runTest {
        val m = FakeModel(*waits(3), tools(call("end_not_done", """{"message":"\u67e5\u8fc7\u641c\u7d22\u548c\u4e3b\u83dc\u5355,\u6ca1\u6709\u8fd9\u4e2a\u83dc\u5355"}""")))
        val r = loop(m, maxSteps = 3).run("t")
        assertEquals(TaskState.Failed("\u67e5\u8fc7\u641c\u7d22\u548c\u4e3b\u83dc\u5355,\u6ca1\u6709\u8fd9\u4e2a\u83dc\u5355", FailKind.GaveUp), r)
        assertEquals(listOf("end_not_done"), m.offeredTools.last())
        assertTrue(m.offeredTools.first().size > 2)
        val note = (m.requests.last().withoutRuntime().last().parts.single() as Part.Text).text
        assertTrue(note, "out of steps" in note && "in text" in note)
    }

    @Test fun finalTurnTextIsTheAnswer() = runTest {
        com.orbit.assistant.core.testing.assertAnswered("\u67e5\u8fc7\u4e86,\u6ca1\u627e\u5230", loop(FakeModel(*waits(3), finish("\u67e5\u8fc7\u4e86,\u6ca1\u627e\u5230")), maxSteps = 3).run("t"))
        // \u6700\u540e\u4e00\u8f6e\u56de\u4e86\u7a7a\u8bdd\u6216\u53c8\u60f3\u8c03\u522b\u7684\u5de5\u5177:\u7b97\u6b65\u6570\u7528\u5b8c
        val empty = loop(FakeModel(*waits(3), reply(Part.Text(""))), maxSteps = 3).run("t")
        assertTrue("$empty", empty is TaskState.Failed && empty.kind == FailKind.StepLimit)
    }

    @Test fun finalTurnUnreadValueIsLabelledNotRetried() = runTest {
        // \u6700\u540e\u4e00\u8f6e\u6ca1\u6709\u6b65\u6570\u53ef\u9000\u56de\u4e86:\u6ca1\u8bfb\u5230\u8fc7\u7684\u503c\u76f4\u63a5\u6807\u6210\u672a\u786e\u8ba4
        val m = FakeModel(*waits(3), finish("\u7ed3\u679c\u662f 3.6"))
        val r = loop(m, maxSteps = 3).run("t")
        assertEquals(listOf("3.6"), (r as TaskState.Succeeded).unconfirmed)
        assertEquals(4, m.requests.size)
    }

    // \u4e0d\u5e26\u8c03\u7528\u7684\u56de\u590d\u5c31\u662f\u56de\u7b54,\u4efb\u52a1\u7ed3\u675f;\u4e0d\u7528\u518d\u63d0\u9192
    @Test fun plainTextEndsTheTask() = runTest {
        val m = FakeModel(reply(Part.Text("\u6211\u60f3\u60f3")), finish())
        com.orbit.assistant.core.testing.assertAnswered("\u6211\u60f3\u60f3", loop(m).run("t"))
        assertEquals(1, m.requests.size)
    }

    @Test fun emptyTextIsNudgedOnceThenFails() = runTest {
        val m = FakeModel(reply(Part.Text("")), reply(Part.Text("  ")))
        val r = loop(m).run("t")
        assertEquals(StopRules.noAnswer(), r)
        val nudge = m.requests[1].withoutRuntime().last()
        assertEquals(Role.User, nudge.role)
        assertTrue("empty" in (nudge.parts.single() as Part.Text).text)
    }

    @Test fun toolTurnResetsEmptyNudge() = runTest {
        val m = FakeModel(reply(Part.Text("")), tools(call("phone_observe")), reply(Part.Text("")), finish())
        com.orbit.assistant.core.testing.assertAnswered(DONE, loop(m).run("t"))
    }

    @Test fun onlyFirstToolCallExecuted() = runTest {
        val s = FakeScreen()
        val m = FakeModel(tools(call("phone_tap", """{"x":500,"y":500}"""), call("phone_back")), finish())
        loop(m, s).run("t")
        assertEquals(listOf("tapXY 540 1201"), s.calls)
        val results = m.requests[1].withoutRuntime().last().results()
        assertEquals(2, results.size)
        assertEquals("parallel_tool_call_skipped", results[1].json().s("error"))
        assertTrue(results[1].isError)
        assertFalse(results[0].isError)
    }

    @Test fun unknownToolReturnsErrorToModel() = runTest {
        val m = FakeModel(tools(call("fly")), finish())
        com.orbit.assistant.core.testing.assertAnswered(DONE, loop(m).run("t"))
        val r = m.requests[1].withoutRuntime().last().results().single()
        assertTrue(r.isError)
        assertEquals("unknown_tool", r.json().s("error"))
    }

    @Test fun authErrorStopsWithReason() = runTest {
        val r = loop(FakeModel(ModelError.Auth())).run("t")
        assertTrue(r is TaskState.Failed && "API Key" in r.reason && r.kind == FailKind.Model)
    }

    @Test fun otherFatalModelErrorsFailWithoutRetry() = runTest {
        for (e in listOf(ModelError.QuotaExceeded(), ModelError.ModelNotFound(), ModelError.ContentRefused())) {
            val m = FakeModel(e, finish())
            val r = loop(m).run("t")
            assertTrue("$e", r is TaskState.Failed && (r as TaskState.Failed).reason.isNotBlank())
            assertEquals(1, m.requests.size)
        }
    }

    @Test fun rateLimitedFollowsRetryAfter() = runTest {
        val m = FakeModel(ModelError.RateLimited(5000), finish())
        com.orbit.assistant.core.testing.assertAnswered(DONE, loop(m).run("t"))
        assertTrue("cooldown should be close to Retry-After: $currentTime", currentTime in 4_000..5_000)
    }

    // \u4e00\u65f6\u7684\u6545\u969c(\u9650\u6d41\u3001\u7f51\u7edc\u30015xx)\u5171\u7528\u4e00\u4efd\u91cd\u8bd5\u6b21\u6570,\u6309\u6307\u6570\u9000\u907f\u7b49:1 s\u30012 s\u30014 s
    @Test fun transientErrorsShareBoundedBackoff() = runTest {
        val m = FakeModel(ModelError.RateLimited(null), ModelError.Network(), ModelError.Server(503), finish())
        com.orbit.assistant.core.testing.assertAnswered(DONE, loop(m).run("t"))
        assertEquals(4, m.requests.size)
        assertTrue("backoff should total close to 7s: $currentTime", currentTime in 6_000..7_000)

        val always = FakeModel(ModelError.Network(), ModelError.Network(), ModelError.Network(), ModelError.Network(), finish())
        val r = loop(always).run("t")
        assertTrue("$r", r is TaskState.Failed && r.kind == FailKind.Model)
        assertEquals(4, always.requests.size)
    }

    @Test fun serverErrorsRetryOnly5xx() = runTest {
        val down = FakeModel(ModelError.Server(500), finish())
        com.orbit.assistant.core.testing.assertAnswered(DONE, loop(down).run("t"))
        assertEquals(2, down.requests.size)

        val bad = FakeModel(ModelError.Server(400), finish())
        val r = loop(bad).run("t")
        assertTrue("$r", r is TaskState.Failed && "400" in r.reason)
        assertEquals(1, bad.requests.size)
    }

    // \u6bcf\u6b21\u91cd\u8bd5\u90fd\u8fdb\u8fd0\u884c\u8bb0\u5f55:\u6545\u969c\u540d\u3001\u7b2c\u51e0\u6b21\u3001\u7b49\u4e86\u591a\u4e45
    @Test fun retriesAreRecorded() = runTest {
        val events = mutableListOf<RunEvent>()
        val sink = object : RunSink {
            override fun event(e: RunEvent) { events += e }
            override fun media(mediaId: Int, png: ByteArray) = Unit
        }
        loop(FakeModel(ModelError.Server(502), ModelError.RateLimited(1500), finish()), sink = sink).run("t")
        val retries = events.filterIsInstance<RunEvent.State>().filter { it.name == "model_retry" }.map { it.detail }
        assertEquals(listOf("main server_502 #1 1000ms", "main rate_limited #2 1500ms"), retries)
    }

    // \u9000\u907f\u7b49\u5f85\u4e2d\u53d6\u6d88\u4efb\u52a1:\u4e0d\u518d\u53d1\u8bf7\u6c42,\u4efb\u52a1\u6309\u53d6\u6d88\u7ed3\u675f
    @Test fun cancelDuringBackoff() = runTest {
        val m = FakeModel(ModelError.Server(503), finish())
        val l = loop(m)
        val run = async { l.run("t") }
        runCurrent()
        l.cancel()
        assertEquals(TaskState.Cancelled, run.await())
        assertEquals(1, m.requests.size)
    }

    @Test fun unexpectedModelExceptionFails() = runTest {
        val l = loop(FakeModel(IllegalStateException("boom")))
        assertEquals(TaskState.Failed("\u6a21\u578b\u8c03\u7528\u5f02\u5e38:boom", FailKind.Model), l.run("t"))
        assertEquals(TaskState.Failed("\u6a21\u578b\u8c03\u7528\u5f02\u5e38:boom", FailKind.Model), l.state.value)
    }

    @Test fun rateLimitWaitIsCapped() = runTest {
        loop(FakeModel(ModelError.RateLimited(600_000), finish())).run("t")
        assertTrue("cooldown should be capped near 30s: $currentTime", currentTime in 29_000..30_000)
    }

    // \u6d41\u5f0f\u56de\u590d\u6ca1\u6536\u5c3e\u8fde\u63a5\u5c31\u65ad\u4e86:\u56de\u590d\u8fd8\u6ca1\u8fdb\u5386\u53f2\u3001\u4e5f\u6ca1\u6267\u884c\u5de5\u5177,\u539f\u6837\u91cd\u53d1;\u754c\u9762\u4e0a\u90a3\u534a\u622a\u5b57\u5728\u91cd\u8bd5\u524d\u5c31\u6e05\u6389
    @Test fun streamCutIsRetriedWithoutKeepingPartialText() = runTest {
        lateinit var l: AgentLoop
        val previews = mutableListOf<String?>()
        val requests = mutableListOf<List<Message>>()
        fun preview() = (l.state.value as? TaskState.Running)?.preview
        val model = object : StreamingChatModel {
            override val capabilities = Capabilities(toolCalls = true, vision = false, contextTokens = 128_000, reasoning = false)
            override suspend fun complete(system: String, messages: List<Message>, tools: List<ToolSpec>): ModelReply = error("\u5e94\u8d70\u6d41\u5f0f")
            override suspend fun completeStreaming(
                system: String, messages: List<Message>, tools: List<ToolSpec>, onText: (String) -> Unit,
            ): ModelReply {
                requests += messages
                if (requests.size == 1) {
                    onText("\u534a\u53e5")
                    previews += preview()
                    throw ModelError.StreamCut()
                }
                previews += preview()
                onText(DONE)
                return finish()
            }
        }
        l = AgentLoop(model, toolDispatcher(FakeScreen()), "BASE", retry = FIXED_RETRY, streamReplies = true)
        com.orbit.assistant.core.testing.assertAnswered(DONE, l.run("t"))
        assertEquals(listOf("\u534a\u53e5", null), previews)
        assertEquals(2, requests.size)
        assertEquals(requests[0], requests[1])
        assertEquals(1000, currentTime)
    }

    @Test fun streamedProgressBlockIsNeverShown() = runTest {
        lateinit var l: AgentLoop
        val previews = mutableListOf<String?>()
        fun preview() = (l.state.value as? TaskState.Running)?.preview
        val block = """<task_progress>{"criteria":["\u5df2\u4fdd\u5b58"],"complete":false}</task_progress>"""
        var calls = 0
        val model = object : StreamingChatModel {
            override val capabilities = Capabilities(toolCalls = true, vision = false, contextTokens = 128_000, reasoning = false)
            override suspend fun complete(system: String, messages: List<Message>, tools: List<ToolSpec>): ModelReply = error("\u5e94\u8d70\u6d41\u5f0f")
            override suspend fun completeStreaming(
                system: String, messages: List<Message>, tools: List<ToolSpec>, onText: (String) -> Unit,
            ): ModelReply {
                if (calls++ > 0) {
                    onText(DONE)
                    return finish()
                }
                onText("\u4fdd\u5b58"); previews += preview()
                onText("\u4fdd\u5b58<task_pro"); previews += preview()
                onText("\u4fdd\u5b58${block}\u7ee7\u7eed"); previews += preview()
                return reply(Part.Text("\u4fdd\u5b58${block}\u7ee7\u7eed"), call("phone_observe"))
            }
        }
        l = AgentLoop(model, toolDispatcher(FakeScreen()), "BASE", streamReplies = true)
        com.orbit.assistant.core.testing.assertAnswered(DONE, l.run("t"))
        assertEquals(listOf("\u4fdd\u5b58", "\u4fdd\u5b58", "\u4fdd\u5b58\u7ee7\u7eed"), previews)
    }

    @Test fun networkErrorRetriesAfterOneSecond() = runTest {
        val m = FakeModel(ModelError.Network(), finish())
        com.orbit.assistant.core.testing.assertAnswered(DONE, loop(m).run("t"))
        assertEquals(1000, currentTime)
    }

    @Test fun reportFailureEndsFailedWithMessage() = runTest {
        val r = loop(FakeModel(tools(call("end_not_done", """{"message":"\u6ca1\u6709\u5e93\u5b58"}""")))).run("t")
        assertEquals(TaskState.Failed("\u6ca1\u6709\u5e93\u5b58", FailKind.GaveUp), r)
    }

    @Test fun cancelEndsWithCancelled() = runTest {
        val l = loop(FakeModel(tools(call("hand_to_user", """{"reason":"other","message":"m"}"""))))
        val run = async { l.run("t") }
        advanceUntilIdle()
        l.cancel()
        assertEquals(TaskState.Cancelled, run.await())
        assertEquals(TaskState.Cancelled, l.state.value)
    }

    @Test fun cancelDuringModelCall() = runTest {
        val hang = object : ChatModel {
            override val capabilities = Capabilities(true, false, 1000, false)
            override suspend fun complete(system: String, messages: List<Message>, tools: List<ToolSpec>): ModelReply = awaitCancellation()
        }
        val l = loop(hang)
        val run = async { l.run("t") }
        advanceUntilIdle()
        l.cancel()
        assertEquals(TaskState.Cancelled, run.await())
    }

    @Test fun gateIsCalledBeforeWritingTools() = runTest {
        val s = FakeScreen()
        val open = CompletableDeferred<Unit>()
        var gates = 0
        val m = FakeModel(tools(call("phone_observe")), tools(call("phone_tap", """{"x":1,"y":1}""")), finish())
        val l = loop(m, s) { gates++; open.await() }
        val run = async { l.run("t") }
        advanceUntilIdle()
        // observe \u4e0d\u7ecf\u8fc7 gate;tap \u524d gate \u6302\u8d77,tap \u5c1a\u672a\u6267\u884c\u3002
        assertEquals(1, gates)
        assertTrue(s.calls.isEmpty())
        open.complete(Unit)
        com.orbit.assistant.core.testing.assertAnswered(DONE, run.await())
        assertEquals(1, s.calls.size)
        assertEquals(1, gates) // finish \u4e0d\u662f\u5199\u64cd\u4f5c
    }

    @Test fun gateReportsWaitingUnlockThenRunning() = gateReports(TaskState.Held(GateReason("waiting_unlock")), clearWithNull = true)

    @Test fun gateReportsPausedAndRunningIsRestoredWithoutNull() = gateReports(TaskState.Held(GateReason("paused", "\u624b\u673a\u88ab\u62ff\u8d70", resumable = true)), clearWithNull = false)

    /** \u6302\u8d77\u671f\u95f4\u5bf9\u5916\u662f gate \u62a5\u544a\u7684\u72b6\u6001;\u653e\u884c\u540e(\u65e0\u8bba\u662f\u5426\u4f20 null)\u6267\u884c\u5de5\u5177\u65f6\u5df2\u6062\u590d Running\u3002 */
    private fun gateReports(waiting: TaskState, clearWithNull: Boolean) = runTest {
        val open = CompletableDeferred<Unit>()
        var stateDuringTap: TaskState? = null
        lateinit var l: AgentLoop
        val screen = object : ScreenPort by FakeScreen() {
            override suspend fun tapXY(x: Int, y: Int): ActionResult {
                stateDuringTap = l.state.value
                return ActionResult.Ok()
            }
        }
        val m = FakeModel(reply(Part.Text("\u70b9\u4e00\u4e0b"), call("phone_tap", """{"x":1,"y":1}""")), finish())
        l = AgentLoop(m, toolDispatcher(screen), "B", gate = { setWaiting ->
            setWaiting(waiting)
            open.await()
            if (clearWithNull) setWaiting(null)
        })
        val run = async { l.run("t") }
        advanceUntilIdle()
        assertEquals(waiting, l.state.value)
        assertNull(stateDuringTap)
        open.complete(Unit)
        com.orbit.assistant.core.testing.assertAnswered(DONE, run.await())
        assertEquals(TaskState.Running(1, "\u70b9\u4e00\u4e0b", "phone_tap", narration = "\u70b9\u4e00\u4e0b"), stateDuringTap)
    }

    @Test fun repeatedTapWithProgressCanExceedOldStepLimit() = runTest {
        // \u753b\u9762\u6301\u7eed\u53d8\u5316\u65f6\uff0c\u76f8\u540c\u52a8\u4f5c\u53ef\u8d85\u8fc7\u65e7\u7684 60 \u6b65\u4e0a\u9650
        val s = FakeScreen().apply { result = ActionResult.Ok(changed = true) }
        val m = FakeModel(*(1..65).map { tools(call("phone_tap", """{"x":105,"y":106}""")) }.toTypedArray(), finish())
        loop(m, s, maxSteps = Int.MAX_VALUE).run("t")
        assertEquals(65, s.calls.size)
    }

    @Test fun typingTheSameQueryAgainSuggestsReportFailure() = runTest {
        val m = FakeModel(
            tools(call("phone_type_text", """{"text":"\u56de\u6eaf"}""")), tools(call("phone_type_text", """{"text":"\u65f6\u5149"}""")),
            tools(call("phone_type_text", """{"text":" \u56de\u6eaf ","ref":"@e2","snapshotId":"s9"}""")), finish(),
        )
        loop(m).run("t")
        assertNull(m.requests[1].withoutRuntime().last().results().single().json()["advice"])
        assertNull(m.requests[2].withoutRuntime().last().results().single().json()["advice"])
        val again = m.requests[3].withoutRuntime().last().results().single().json()
        assertTrue(again.s("advice"), "\u56de\u6eaf" in again.s("advice") && "end_not_done" in again.s("advice"))
    }

    @Test fun sameQueryInAnotherAppIsNotARepeat() = runTest {
        val pkgs = ArrayDeque(listOf("com.a", "com.b"))
        val s = object : ScreenPort by FakeScreen() {
            override suspend fun snapshot() = ScreenSnapshot("s${pkgs.size}", pkgs.removeFirst(), emptyList(), 1080, 2400)
        }
        val m = FakeModel(
            tools(call("phone_observe")), tools(call("phone_type_text", """{"text":"\u5929\u6c14"}""")),
            tools(call("phone_observe")), tools(call("phone_type_text", """{"text":"\u5929\u6c14"}""")), finish(),
        )
        AgentLoop(m, toolDispatcher(s), "BASE").run("t")
        assertNull(m.requests[4].withoutRuntime().last().results().single().json()["advice"])
    }

    @Test fun repeatedPasswordIsNeverEchoedInAdvice() = runTest {
        val s = FakeScreen().apply { result = ActionResult.Ok(secret = true) }
        val m = FakeModel(tools(call("phone_type_text", """{"text":"pw123456"}""")), tools(call("phone_type_text", """{"text":"pw123456"}""")), finish())
        loop(m, s).run("t")
        assertNull(m.requests[2].withoutRuntime().last().results().single().json()["advice"])
    }

    @Test fun progressCheckSuggestsGivingUpHonestlyHalfwayThrough() = runTest {
        // \u6bcf\u6b65\u4e0d\u540c\u7684\u7b49\u5f85,\u4e0d\u4f1a\u89e6\u53d1\u91cd\u590d\u4fdd\u62a4
        val m = FakeModel(*(1..20).map { tools(call("wait", """{"seconds":${1 + it / 10.0}}""")) }.toTypedArray())
        loop(m, maxSteps = 20).run("t")
        fun notes(i: Int) = m.requests[i].filter { it.role == Role.User }.flatMap { it.parts }.filterIsInstance<Part.Text>().map { it.text }
        // requests[i] \u662f\u7b2c i+1 \u6b65\u53d1\u51fa\u7684\u8bf7\u6c42:\u7528\u6389 10 \u6b65\u4e4b\u524d\u6ca1\u6709\u63d0\u9192,\u7528\u6389 10 \u6b65\u300115 \u6b65\u65f6\u5404\u51fa\u73b0\u4e00\u6b21
        assertTrue(notes(9).none { "end_not_done" in it })
        val half = notes(10).filter { "end_not_done" in it }
        assertEquals(1, half.size)
        assertTrue(half.single(), "10 of 20" in half.single())
        assertEquals(1, notes(14).count { "end_not_done" in it })
        assertEquals(2, notes(15).count { "end_not_done" in it })
    }

    @Test fun giveUpRemindersTellAnAnswerFromAFailure() = runTest {
        // \u8981\u7684\u7ed3\u679c\u7f3a\u4e86\u8981\u7528\u7684\u529f\u80fd\u3001\u6761\u76ee\u6216\u503c\u662f\u505a\u4e0d\u6210;\u53ea\u6709\u95ee\u300c\u6709\u6ca1\u6709\u300d\u7684\u9898,App \u7684\u641c\u7d22\u660e\u786e\u8bf4\u6ca1\u6709\u624d\u662f\u7b54\u6848,\u76f4\u63a5\u56de\u7b54\u5e76\u5f15\u7528\u8bfb\u5230\u7684\u539f\u6587
        fun separates(s: String) = "feature" in s && "end_not_done" in s && "yes/no question about whether something exists" in s && "definitive" in s
        val taps = mutableListOf<Any>()
        repeat(6) { taps += tools(call("phone_tap", """{"x":105,"y":106}""")) }
        taps += finish()
        val m = FakeModel(*taps.toTypedArray())
        loop(m, FakeScreen().apply { result = ActionResult.Ok(changed = true) }).run("t")
        assertNull(m.requests[6].withoutRuntime().last().results().single().json()["advice"])

        val typed = FakeModel(tools(call("phone_type_text", """{"text":"\u5f20\u4e09"}""")), tools(call("phone_type_text", """{"text":"\u5f20\u4e09"}""")), finish())
        loop(typed).run("t")
        assertNull(typed.requests[2].withoutRuntime().last().results().single().json()["advice"])

        val w = FakeModel(*(1..11).map { tools(call("wait", """{"seconds":${1 + it / 10.0}}""")) }.toTypedArray(), finish())
        loop(w, maxSteps = 20).run("t")
        val check = w.requests[10].filter { it.role == Role.User }.flatMap { it.parts }.filterIsInstance<Part.Text>().map { it.text }
            .single { "Progress check" in it }
        assertTrue(check, separates(check))
    }

    @Test fun unchangedElementListClosesOutWithoutNewData() = runTest {
        // \u76f8\u540c\u5143\u7d20\u8fde\u7eed\u8bfb\u5230\u4e09\u6b21\u540e\u5148\u8d70\u65e0\u65b0\u6570\u636e\u6536\u5c3e;\u6536\u5c3e\u4ecd\u53ea\u64cd\u4f5c\u3001\u4e0d\u7ed9\u7ed3\u679c\u65f6\u6309\u5b88\u536b\u505c\u6b62\u3002
        var i = 0
        val script = mutableListOf<Any>(tools(call("phone_observe")))
        repeat(12) {
            script += tools(call("phone_tap", """{"x":${(i++) * 80},"y":10}"""))
            script += tools(call("phone_observe"))
        }
        val r = loop(FakeModel(*script.toTypedArray())).run("t")
        assertTrue("$r", r is TaskState.Failed && "\u8fde\u7eed 3 \u6b21\u6ca1\u6709\u8bfb\u5230\u65b0\u6570\u636e" in r.reason)
    }

    @Test fun visibleButUnreadableTreeStopsAfterThreeNoEffectTaps() = runTest {
        val s = object : ScreenPort by FakeScreen() {
            private val empty = ScreenSnapshot("visible", "com.example", emptyList(), 1080, 2400)
            override suspend fun snapshot() = empty
            override suspend fun peek() = empty
        }
        val m = FakeModel(*(1..4).map { tools(call("phone_tap", """{"x":500,"y":500}""")) }.toTypedArray())
        val r = AgentLoop(m, toolDispatcher(s), "BASE", retry = FIXED_RETRY).run("t")
        assertTrue("$r", r is TaskState.Failed && r.kind == FailKind.Guard)
        assertTrue("$r", r is TaskState.Failed && "\u4e0d\u54cd\u5e94" in r.reason)
        assertEquals(3, m.requests.size)
    }

    @Test fun screenshotsFollowToolResultsWhenVisionOn() = runTest {
        val m = FakeModel(tools(call("phone_observe")), finish())
        loop(m, vision = true).run("t")
        val msgs = m.requests[1]
        assertEquals(Role.Tool, msgs[2].role)
        assertEquals(Role.User, msgs[3].role)
        assertTrue(msgs[3].parts.any { it is Part.Image })

        val noVision = FakeModel(tools(call("phone_observe")), finish())
        loop(noVision).run("t")
        assertEquals(3, noVision.requests[1].withoutRuntime().size)
    }

    @Test fun recalledScreenshotsAreSentAsImagesAndCountAsNew() = runTest {
        val recall = call("view_past_screens", """{"ids":[1]}""")
        val m = FakeModel(*Array(4) { tools(call("phone_observe")) }, tools(recall), finish())
        var reads = 0
        val changing = object : ScreenPort by FakeScreen() {
            override suspend fun snapshot(): ScreenSnapshot {
                reads++
                return ScreenSnapshot("snap$reads", "com.x", listOf(label("@e1", "\u7b2c $reads \u5c4f")), 1080, 2400)
            }
        }
        AgentLoop(m, toolDispatcher(changing, visionEnabled = true), "BASE", retry = FIXED_RETRY).run("t")
        val msgs = m.requests[5].withoutRuntime()
        val at = msgs.indexOfFirst { it.parts.any { p -> p is Part.ToolResult && p.callId == recall.id } }
        val after = msgs[at + 1]
        assertEquals(Role.User, after.role)
        assertEquals(1, after.parts.count { it is Part.Image })
        assertTrue(after.parts.any { it is Part.Text && "earlier" in it.text })
        // \u56de\u770b\u8865\u53d1\u7684\u90a3\u5f20\u662f\u6700\u65b0\u7684\u753b\u9762,\u7559\u7740;\u88c1\u526a\u7ebf\u8fd8\u6ca1\u524d\u79fb(5 \u6b21\u5f80\u8fd4),\u4e4b\u524d\u8bfb\u5c4f\u7684\u56fe\u4e5f\u90fd\u5728
        assertEquals(4, msgs.take(at).sumOf { msg -> msg.parts.count { it is Part.Image } })

        val text = FakeModel(tools(call("phone_observe")), tools(call("view_past_screens", """{"ids":[1]}""")), finish())
        loop(text).run("t")
        val last = text.requests[2]
        assertTrue(last.none { msg -> msg.parts.any { it is Part.Image } })
        assertTrue("elementsText" in last.withoutRuntime().last().results().single().content)
        // \u56de\u770b\u662f\u53ea\u8bfb\u7684\u8bca\u65ad\u7c7b\u5de5\u5177,\u4e0d\u7b97\u52a8\u4f5c
        assertTrue(verb("view_past_screens") in DIAGNOSTIC_VERBS)
    }

    @Test fun coffeeTaskConfirmsGoalsWithoutCountingClicksOrClosingOnFiveNotes() = runTest {
        val events = mutableListOf<RunEvent>()
        val sink = object : RunSink { override fun event(e: RunEvent) { events += e } }
        fun block(json: String) = "<task_progress>$json</task_progress>"
        fun step(seconds: Double, narration: String, json: String? = null) =
            reply(Part.Text(narration + json?.let(::block).orEmpty()), call("wait", """{"seconds":$seconds}"""))
        val address = """{"confirmed":[{"id":1,"evidence":"\u9ad8\u5fb7\u5730\u5740\u5361\u663e\u793a\u5929\u76ee\u91cc\u5730\u5740"}]}"""
        val m = FakeModel(
            reply(Part.Text(block("""{"criteria":["\u786e\u8ba4\u5730\u5740","\u786e\u8ba4\u5e97\u540d","\u6839\u636e\u4e94\u7bc7\u7b14\u8bb0\u7ed9\u51fa\u63a8\u8350"],"metric":{"name":"\u6b65\u9aa4\u5b8c\u6210","done":0,"total":3}}""")),
                call("phone_launch_app", """{"packageName":"com.x","reason":"\u67e5\u770b\u5730\u5740\u5361"}""")),
            step(0.2, "\u5730\u5740\u5df2\u6838\u5b9e", address),
            step(0.3, "\u6253\u5f00\u70b9\u8bc4"),
            step(0.4, "\u6253\u5f00\u5e97\u94fa\u9875", address), // \u91cd\u62a5\u5730\u5740\u4e0d\u4f1a\u5f53\u4f5c\u786e\u8ba4\u5e97\u540d
            reply(Part.Text(block("""{"confirmed":[{"id":2,"evidence":"\u5e97\u94fa\u9875\u6807\u9898\u4e3a\u5c71\u6c60\u5496\u5561"}]}""")), call("phone_observe")),
            step(0.6, "\u7b14\u8bb0\u5df2\u8bfb\u5b8c", """{"metric":{"name":"\u5df2\u8bfb\u7b14\u8bb0","done":5,"total":5},"complete":true}"""),
            finish(block("""{"confirmed":[{"id":3,"evidence":"\u6839\u636e\u4e94\u7bc7\u7b14\u8bb0\u7ed9\u51fa\u63a8\u8350\uff1a\u62ff\u94c1"}]}""") + "\u63a8\u8350\u62ff\u94c1"),
        )
        val end = AgentLoop(m, toolDispatcher(FakeScreen()), "BASE", sink = sink).run("\u627e\u5496\u5561\u9986\u5e76\u63a8\u8350\u5496\u5561")
        com.orbit.assistant.core.testing.assertAnswered("\u63a8\u8350\u62ff\u94c1", end)
        val updates = events.filterIsInstance<RunEvent.Criteria>()
        assertEquals(listOf(0, 1, 2, 2, 3), updates.map { it.confirmedIds?.size })
        assertEquals(listOf(false, false, false, false, true), updates.map { it.complete })
        assertEquals(7, m.requests.size)
        assertTrue(events.none { it is RunEvent.State && it.name == "task_progress_plan_reminder" })
        assertTrue("phone_observe" in m.offeredTools.last())
        fun runtime(i: Int) = m.requests[i].last().parts.filterIsInstance<Part.Text>().last().text
        assertTrue("2: " in runtime(4) && "1: " !in runtime(4))
        assertTrue("report its ID and evidence" in runtime(4))
        assertTrue("report its ID and evidence" !in runtime(5))
        assertTrue("3: " in runtime(6) && "2: " !in runtime(6))
    }

    @Test fun missingChecklistCanBeBackfilledOnTheNextCoffeeTaskReply() = runTest {
        val events = mutableListOf<RunEvent>()
        val sink = object : RunSink { override fun event(e: RunEvent) { events += e } }
        val screen = object : ScreenPort by FakeScreen() {
            override suspend fun listApps() = listOf("com.autonavi.minimap" to "\u9ad8\u5fb7\u5730\u56fe")
        }
        val m = FakeModel(
            tools(call("phone_list_apps")), // \u9996\u6b21\u8c03\u7528\u6ca1\u5efa\u6e05\u5355\uff0c\u4f46\u5de5\u5177\u7ed3\u679c\u5df2\u7ecf\u80fd\u786e\u8ba4\u7b2c\u4e00\u9879\u3002
            reply(Part.Text("""<task_progress>{"criteria":["\u786e\u8ba4\u6709\u9ad8\u5fb7\u5730\u56fe","\u786e\u8ba4\u5496\u5561\u5e97\u540d","\u7ed9\u51fa\u63a8\u8350"],"confirmed":[{"id":1,"evidence":"\u5df2\u5b89\u88c5\u5217\u8868\u6709\u9ad8\u5fb7\u5730\u56fe"}]}</task_progress>"""),
                call("wait", """{"seconds":0.2}""")),
            finish("\u9ad8\u5fb7\u5df2\u5b89\u88c5\uff0c\u5e97\u540d\u548c\u63a8\u8350\u5c1a\u672a\u6838\u5b9e\u3002"),
        )
        AgentLoop(m, toolDispatcher(screen), "BASE", sink = sink).run("\u786e\u8ba4\u9ad8\u5fb7\u5df2\u5b89\u88c5\uff0c\u518d\u627e\u5496\u5561\u9986\u5e76\u7ed9\u51fa\u63a8\u8350")
        val runtime = m.requests.map { request -> request.last().parts.filterIsInstance<Part.Text>().last().text }
        assertEquals(3, runtime.size)
        assertFalse("No goal checklist" in runtime[0])
        assertTrue("No goal checklist" in runtime[1] && "<task_progress>" in runtime[1])
        assertTrue("Pending goal IDs: 2:" in runtime[2] && "3:" in runtime[2])
        val reported = events.filterIsInstance<RunEvent.Criteria>().single()
        assertEquals(setOf(1), reported.confirmedIds)
        assertEquals(3, reported.criteria.size)
    }

    @Test fun ignoredChecklistReminderDoesNotRepeatOrInventProgress() = runTest {
        val events = mutableListOf<RunEvent>()
        val sink = object : RunSink { override fun event(e: RunEvent) { events += e } }
        val m = FakeModel(finish(""), tools(call("phone_list_apps")), tools(call("wait", """{"seconds":0.2}""")), finish())
        com.orbit.assistant.core.testing.assertAnswered(DONE, loop(m, sink = sink).run("\u67e5\u5e97"))
        val runtime = m.requests.map { it.last().parts.filterIsInstance<Part.Text>().last().text }
        assertEquals(listOf(false, false, true, false), runtime.map { "No goal checklist" in it })
        assertTrue(events.none { it is RunEvent.Criteria })
        assertEquals(1, events.filterIsInstance<RunEvent.State>().count { it.name == "task_progress_plan_reminder" })
    }

    @Test fun completedQuantityClosesOutInsteadOfRecheckingForever() = runTest {
        val events = mutableListOf<RunEvent>()
        val sink = object : RunSink { override fun event(e: RunEvent) { events += e } }
        val progress = """<task_progress>{"criteria":["\u4e24\u6761\u90fd\u5df2\u4fdd\u5b58"],"metric":{"name":"\u5df2\u4fdd\u5b58","done":2,"total":2},"complete":false}</task_progress>\u4fdd\u5b58\u6700\u540e\u4e00\u6761"""
        val m = FakeModel(
            reply(Part.Text(progress), call("phone_observe")),
            finish("""<task_progress>{"complete":true}</task_progress>$DONE"""),
            tools(call("phone_observe")), // \u65e7\u884c\u4e3a\u4f1a\u5728\u8fd9\u91cc\u7ee7\u7eed\u81ea\u8bc1\u6838\u5bf9
        )
        val end = AgentLoop(m, toolDispatcher(FakeScreen()), "BASE", sink = sink).run("\u4fdd\u5b58\u4e24\u6761")
        com.orbit.assistant.core.testing.assertAnswered(DONE, end)
        assertEquals(2, m.requests.size)
        assertEquals(listOf("end_not_done"), m.offeredTools.last())
        val criteria = events.filterIsInstance<RunEvent.Criteria>().last()
        assertTrue(criteria.complete)
        assertEquals(RunEvent.Progress("\u5df2\u4fdd\u5b58", 2, 2), criteria.progress)
        assertTrue(m.requests.last().flatMap { it.parts }.filterIsInstance<Part.Text>().none { "task_progress" in it.text })
    }

    @Test fun repeatedCollectionWithoutNewDataStopsAndSummarizes() = runTest {
        val events = mutableListOf<RunEvent>()
        val sink = object : RunSink { override fun event(e: RunEvent) { events += e } }
        val progress = """<task_progress>{"criteria":["\u6536\u96c6\u5168\u90e8\u8bb0\u5f55"],"metric":{"name":"\u5df2\u6536\u96c6","done":1,"boundary":"\u7b2c 1 \u6761"}}</task_progress>\u5f00\u59cb\u6536\u96c6"""
        val m = FakeModel(
            reply(Part.Text(progress), call("phone_observe")),
            tools(call("phone_observe")),
            tools(call("phone_observe")),
            tools(call("phone_observe")),
            finish(),
            tools(call("phone_scroll", """{"direction":"down"}""")), // \u505c\u6ede\u6536\u5c3e\u540e\u4e0d\u5f97\u518d\u6267\u884c
        )
        val end = AgentLoop(m, toolDispatcher(FakeScreen()), "BASE", sink = sink).run("\u6536\u96c6\u8bb0\u5f55")
        com.orbit.assistant.core.testing.assertAnswered(DONE, end)
        assertEquals(5, m.requests.size)
        assertEquals(listOf("end_not_done"), m.offeredTools.last())
        assertEquals(1, events.filterIsInstance<RunEvent.State>().count { it.name == "no_new_data" && it.detail == "3" })
        assertEquals("\u7b2c 1 \u6761", events.filterIsInstance<RunEvent.Criteria>().last().progress?.boundary)
        assertTrue(m.requests.last().flatMap { it.parts }.filterIsInstance<Part.Text>().any {
            "no new content" in it.text && "Latest confirmed progress: \u5df2\u6536\u96c6 · 1 · \u7b2c 1 \u6761" in it.text
        })
    }

    @Test fun runningStateCarriesStepAndNote() = runTest {
        val seen = mutableListOf<TaskState>()
        lateinit var l: AgentLoop
        val inner = FakeModel(reply(Part.Text("\u6253\u5f00\u8bbe\u7f6e"), call("phone_observe")), finish())
        val spy = object : ChatModel by inner {
            override suspend fun complete(system: String, messages: List<Message>, tools: List<ToolSpec>): ModelReply {
                seen += l.state.value
                return inner.complete(system, messages, tools)
            }
        }
        l = AgentLoop(spy, toolDispatcher(FakeScreen()), "B")
        l.run("t")
        assertEquals(TaskState.Running(1, ""), seen[0])
        assertEquals(TaskState.Running(2, "\u6253\u5f00\u8bbe\u7f6e"), seen[1])
    }

    private fun distinctWaits(n: Int, from: Int = 1) = (from until from + n).map { tools(call("wait", """{"seconds":${it / 10.0}}""")) }

    @Test fun contextTooLongRetriesOnceCompressed() = runTest {
        val events = mutableListOf<RunEvent>()
        val sink = object : RunSink { override fun event(e: RunEvent) { events += e } }
        val script = distinctWaits(10) + ModelError.ContextTooLong() + distinctWaits(1, from = 11) + finish()
        val m = FakeModel(*script.toTypedArray())
        val r = AgentLoop(m, toolDispatcher(FakeScreen()), "BASE", 60, sink = sink).run("t")
        com.orbit.assistant.core.testing.assertAnswered(DONE, r)
        // \u7b2c 11 \u6b21\u8c03\u7528\u62a5\u8d85\u957f,\u538b\u5f97\u66f4\u72e0\u540e\u91cd\u8bd5\u4e00\u6b21:\u7559\u6700\u8fd1 6 \u6b21\u5f80\u8fd4,\u4e4b\u524d\u7684 4 \u6b21\u6298\u6210\u6458\u8981
        assertEquals(13, m.requests.size)
        assertEquals(21, m.requests[10].withoutRuntime().size)
        val retried = m.requests[11].withoutRuntime()
        assertEquals(1 + 1 + 6 * 2, retried.size)
        val summary = retried[1].plainText()
        assertTrue(summary, summary.startsWith(ContextCompressor.HEADER) && "Step 4 wait(0.4) → applied" in summary && "Step 5 " !in summary)
        // \u4e4b\u540e\u53ea\u8ffd\u52a0:\u538b\u7f29\u7684\u7ed3\u679c\u539f\u6837\u5728\u524d,\u591a\u4e00\u6b21\u5f80\u8fd4\u63a5\u5728\u540e\u9762
        assertEquals(1 + 1 + 7 * 2, m.requests[12].withoutRuntime().size)
        assertEquals(retried, m.requests[12].withoutRuntime().take(retried.size))
        assertEquals(listOf(4), events.filterIsInstance<RunEvent.Compressed>().map { it.foldedSteps })

        // \u538b\u8fc7\u8fd8\u8d85\u957f\u5c31\u5931\u8d25,\u4e0d\u518d\u91cd\u8bd5
        val again = FakeModel(*distinctWaits(10).toTypedArray(), ModelError.ContextTooLong(), ModelError.ContextTooLong())
        val failed = loop(again).run("t")
        assertTrue(failed is TaskState.Failed && failed.kind == FailKind.Model)
        assertEquals(12, again.requests.size)
    }

    @Test fun secondContextTooLongAfterAggressiveCompactionRecompacts() = runTest {
        // \u72e0\u538b\u7f29\u4e4b\u540e\u53c8\u8dd1\u4e86\u51e0\u6b65\u518d\u6b21\u8d85\u957f:\u4ece\u5b8c\u6574\u5386\u53f2\u91cd\u65b0\u72e0\u538b\u4e00\u6b21\u518d\u53d1,\u4efb\u52a1\u7167\u5e38\u5b8c\u6210
        val script = distinctWaits(10) + ModelError.ContextTooLong() + distinctWaits(4, from = 11) + ModelError.ContextTooLong() +
            distinctWaits(1, from = 15) + finish()
        val m = FakeModel(*script.toTypedArray())
        val r = AgentLoop(m, toolDispatcher(FakeScreen()), "BASE", 60).run("t")
        com.orbit.assistant.core.testing.assertAnswered(DONE, r)
        val overflowed = m.requests[15].withoutRuntime()
        val retried = m.requests[16].withoutRuntime()
        assertTrue("${retried.size} < ${overflowed.size}", retried.size < overflowed.size)
        val summary = retried[1].plainText()
        assertTrue(summary, summary.startsWith(ContextCompressor.HEADER) && "Step 8 " in summary && "Step 9 " !in summary)
    }

    @Test fun contextTooLongWithNothingToFoldFailsWithoutResending() = runTest {
        val m = FakeModel(*distinctWaits(3).toTypedArray(), ModelError.ContextTooLong(), finish())
        val r = loop(m).run("t")
        assertTrue(r is TaskState.Failed && r.kind == FailKind.Model)
        assertEquals(4, m.requests.size)
    }

    @Test fun compressedEventOnlyWhenFoldingChanges() = runTest {
        val events = mutableListOf<RunEvent>()
        val sink = object : RunSink { override fun event(e: RunEvent) { events += e } }
        // \u4e0a\u4e0b\u6587\u5f88\u5c0f:\u57fa\u7840\u63d0\u793a\u8bcd\u548c\u5de5\u5177\u5b9a\u4e49\u5c31\u8d85\u51fa\u89e6\u53d1\u70b9,\u538b\u5230\u6700\u8f7b\u4e5f\u56de\u4e0d\u5230\u89e6\u53d1\u70b9\u4ee5\u4e0b,\u6bcf\u591a\u4e00\u6b21\u5f80\u8fd4\u5c31\u591a\u6298\u4e00\u6b65;
        // \u4e4b\u540e\u4e00\u8f6e\u56de\u4e86\u7a7a\u8bdd(\u88ab\u63d0\u9192\u4e00\u6b21),\u6298\u53e0\u6570\u4e0d\u53d8,\u4e0d\u518d\u8bb0\u4e8b\u4ef6
        val m = FakeModel(*distinctWaits(13).toTypedArray(), reply(Part.Text("")), finish(), contextTokens = 100)
        AgentLoop(m, toolDispatcher(FakeScreen()), "BASE", 60, sink = sink).run("t")
        assertEquals(15, m.requests.size)
        assertEquals((1..12).toList(), events.filterIsInstance<RunEvent.Compressed>().map { it.foldedSteps })
    }

    @Test fun longTaskStaysUnderBudget() = runTest {
        // \u6bcf\u6b21\u8bfb\u5c4f\u7ea6 6000 \u5b57;60 \u6b65,\u4e0a\u4e0b\u6587 32000 token:\u6bcf\u6b21\u53d1\u51fa\u7684\u6d88\u606f\u4f30\u7b97(\u4e58\u8fd8\u6ca1\u6821\u51c6\u65f6\u7684\u6bd4\u503c)\u4e0d\u8d85\u8fc7\u53ef\u7528\u7a97\u53e3
        var n = 0
        val screen = object : ScreenPort by FakeScreen() {
            override suspend fun snapshot(): ScreenSnapshot {
                n++
                val els = (1..40).map { UiElement("@e$it", "text", "\u7b2c${n}\u6b21\u8bfb\u5c4f\u7684\u7b2c${it}\u9879" + "\u5b57".repeat(140), 10, 10, listOf(0, 0, 9, 9), null, false, false, false) }
                return ScreenSnapshot("snap$n", "com.x", els, 1080, 2400)
            }
        }
        // \u4e24\u79cd\u8bfb\u5c4f\u4ea4\u66ff,\u907f\u514d\u89e6\u53d1\u91cd\u590d\u64cd\u4f5c\u4fdd\u62a4
        val script = (1..59).map { tools(call(if (it % 2 == 1) "phone_observe" else "phone_list_elements")) } + finish()
        val m = FakeModel(*script.toTypedArray(), contextTokens = 32_000)
        val l = AgentLoop(m, toolDispatcher(screen), "BASE", 60)
        com.orbit.assistant.core.testing.assertAnswered(DONE, l.run("\u957f\u4efb\u52a1"))
        assertEquals(60, m.requests.size)
        // \u8bfb\u4e00\u6b21\u5c4f\u9a8c\u8bc1\u89c2\u5bdf\u786e\u5b9e\u6709 ~6000 \u5b57:\u624b\u673a\u90a3\u7ec4\u5c55\u5f00\u540e\u8fd9\u4e00\u8bfb\u4f1a\u88ab\u538b\u7f29\u88c1\u6210\u5360\u4f4d,\u4e0d\u80fd\u770b\u53d1\u7ed9\u6a21\u578b\u7684\u90a3\u4efd
        val rawObservation = com.orbit.assistant.core.screen.uistate.ScreenJson.elements(screen.snapshot(), Int.MAX_VALUE).first
        assertTrue("observation should be about 6000+ chars, was ${rawObservation.toString().length}", rawObservation.toString().length >= 6000)
        val worst = m.requests.maxOf { TokenEstimate.of(it) }
        assertTrue("sent about $worst tokens", worst * ContextCompressor.UNCALIBRATED_SCALE <= ContextLimits.of(32_000).usable)
        // \u53ea\u88c1\u65e7\u8bfb\u5c4f\u5df2\u7ecf\u8d85\u51fa\u9884\u7b97(\u538b\u7f29\u5668\u53ea\u5728\u8d85\u51fa\u65f6\u624d\u6298\u53e0),\u6298\u53e0\u540e\u56de\u5230\u9884\u7b97\u5185
        assertTrue(m.requests.last().any { msg -> msg.plainText().startsWith(ContextCompressor.HEADER) })
    }

    @Test fun priorTurnsPrecedeTask() = runTest {
        val m = FakeModel(finish())
        AgentLoop(m, toolDispatcher(FakeScreen()), "BASE").run("\u518d\u67e5\u4e00\u6b21", listOf(Turn("\u67e5\u5929\u6c14", "\u6674", "succeeded")))
        val first = m.requests[0].withoutRuntime()
        assertEquals(2, first.size)
        assertEquals(Role.User, first[0].role)
        assertTrue("\u67e5\u5929\u6c14" in (first[0].parts.single() as Part.Text).text)
        assertEquals("\u518d\u67e5\u4e00\u6b21", (first[1].parts.single() as Part.Text).text)

        val none = FakeModel(finish())
        AgentLoop(none, toolDispatcher(FakeScreen()), "BASE").run("\u5355\u72ec\u7684\u4efb\u52a1")
        assertEquals(1, none.requests[0].withoutRuntime().size)
    }

    @Test fun loopIsAppendOnlyBelowTheThreshold() = runTest {
        val m = FakeModel(*Array(12) { tools(call("phone_observe")) }, finish())
        AgentLoop(m, toolDispatcher(FakeScreen()), "BASE").run("t")
        fun omitted(ms: List<Message>) = ms.flatMap { it.results() }.count { HistoryPruner.OMITTED in it.content }
        // \u6ca1\u8d8a\u8fc7\u538b\u7f29\u89e6\u53d1\u70b9:\u65e7\u8bfb\u5c4f\u4e00\u6b21\u4e5f\u4e0d\u88c1,\u6bcf\u6b21\u8bf7\u6c42\u90fd\u662f\u4e0b\u4e00\u6b21\u7684\u524d\u7f00
        assertTrue(m.requests.all { omitted(it) == 0 })
        m.requests.zipWithNext().forEach { (a, b) -> assertEquals(a, b.subList(0, a.size)) }
    }
}
