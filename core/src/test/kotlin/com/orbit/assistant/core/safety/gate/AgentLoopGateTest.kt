package com.orbit.assistant.core.safety.gate

import com.orbit.assistant.core.action.ApprovalSettings
import com.orbit.assistant.core.agent.AgentLoop
import com.orbit.assistant.core.agent.FailKind
import com.orbit.assistant.core.agent.FakeModel
import com.orbit.assistant.core.agent.SpeedFlags
import com.orbit.assistant.core.agent.TaskState
import com.orbit.assistant.core.model.ModelReply
import com.orbit.assistant.core.model.Part
import com.orbit.assistant.core.model.Role
import com.orbit.assistant.core.model.StopReason
import com.orbit.assistant.core.run.record.RunEvent
import com.orbit.assistant.core.run.record.RunSink
import com.orbit.assistant.core.safety.gate.IrrevAction
import com.orbit.assistant.core.screen.uistate.ActionResult
import com.orbit.assistant.core.screen.uistate.ScreenPort
import com.orbit.assistant.core.screen.uistate.ScreenSnapshot
import com.orbit.assistant.core.screen.uistate.UiElement
import com.orbit.assistant.core.model.ChatModel
import com.orbit.assistant.core.model.Capabilities
import com.orbit.assistant.core.model.Message
import com.orbit.assistant.core.model.ToolSpec
import com.orbit.assistant.core.screen.vision.FRAME_A
import com.orbit.assistant.core.screen.vision.JvmTestImageOps
import com.orbit.assistant.core.screen.vision.VisionService
import com.orbit.assistant.core.screen.vision.says
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import com.orbit.assistant.core.assembly.toolDispatcher

/**
 * \u548c\u5f20\u4e09\u7684\u804a\u5929\u9875:\u6807\u9898\u3001\u8f93\u5165\u6846\u3001\u53f3\u4e0b\u89d2\u6309\u94ae,\u804a\u5929\u91cc\u6709\u4e00\u7b14\u8981\u4ed8\u7684\u300c\u8f6c\u8d26 ¥25\u300d:\u5c4f\u4e0a\u6709\u5e94\u4ed8\u91d1\u989d,\u8fd9\u91cc\u7684\u300c\u63d0\u4ea4\u8ba2\u5355\u300d\u5c31\u8981\u82b1\u94b1,\u8be2\u95ee\u65f6\u8981\u5148\u540c\u610f\u3002
 * \u6ca1\u6253\u5b57\u65f6\u6309\u94ae\u662f\u300c+\u300d,\u6253\u4e86\u5b57\u53d8\u6210\u300c\u63d0\u4ea4\u8ba2\u5355\u300d(\u5f88\u591a\u804a\u5929 App \u8fd9\u6837)\u3002
 * [snapshot] \u767b\u8bb0\u8bfb\u5c4f(\u7f16\u53f7 s1\u3001s2…),[peek] \u4e0d\u767b\u8bb0(\u7f16\u53f7 p1\u3001p2…)\u3002
 */
private class ChatScreen(var app: String = "com.chat") : ScreenPort {
    val taps = mutableListOf<String>()
    var reads = 0
    var peeks = 0
    var typed = ""
    var png: ByteArray? = null
    /** \u7b2c\u51e0\u6b21\u4e4b\u540e\u7684 peek \u8bfb\u4e0d\u5230\u5c4f\u3002 */
    var peekFailsAfter = Int.MAX_VALUE
    /** \u81ea\u7ed8\u754c\u9762:\u8bfb\u5c4f\u4e00\u4e2a\u5143\u7d20\u4e5f\u6ca1\u6709\u3002 */
    var blank = false
    /** \u66ff\u6362\u7b2c\u4e09\u4e2a\u6309\u94ae\u4e0a\u7684\u5b57(\u4f8b\u5982\u4ed8\u6b3e\u6309\u94ae)\u3002 */
    var button: String? = null
    private fun read(id: String) = ScreenSnapshot(id, app, if (blank) emptyList() else listOf(
        UiElement("@e1", "text", "\u5f20\u4e09", 500, 100, listOf(0, 0, 999, 80), null, false, false, false),
        UiElement("@e2", "edit", typed.ifEmpty { "\u53d1\u6d88\u606f" }, 400, 2300, listOf(0, 900, 790, 999), null, true, true, false, hint = typed.isEmpty()),
        UiElement("@e3", "button", button ?: if (typed.isEmpty()) "+" else "\u63d0\u4ea4\u8ba2\u5355", 950, 2300, listOf(800, 900, 990, 990), null, true, false, false),
        UiElement("@e4", "text", "\u8f6c\u8d26 ¥25", 500, 1000, listOf(0, 400, 600, 460), null, false, false, false),
    ), 1080, 2400)
    override suspend fun snapshot(): ScreenSnapshot = read("s${++reads}")
    override suspend fun peek(): ScreenSnapshot {
        if (peeks >= peekFailsAfter) throw IllegalStateException("screen unreadable")
        return read("p${++peeks}")
    }
    override suspend fun screenshotPng(): ByteArray? = png
    override suspend fun tapRef(ref: String, snapshotId: String): ActionResult { taps += ref; return ActionResult.Ok(changed = true) }
    override suspend fun tapXY(x: Int, y: Int): ActionResult { taps += "$x,$y"; return ActionResult.Ok(changed = true) }
    override suspend fun typeText(ref: String?, snapshotId: String?, text: String): ActionResult { typed = text; return ActionResult.Ok(changed = true) }
    override suspend fun clearText(ref: String?, snapshotId: String?) = ActionResult.Ok()
    override suspend fun scroll(ref: String?, snapshotId: String?, down: Boolean) = ActionResult.Ok()
    override suspend fun swipe(x1: Int, y1: Int, x2: Int, y2: Int, durationMs: Long) = ActionResult.Ok()
    override suspend fun back() = ActionResult.Ok()
    override suspend fun pressKey(keyCode: Int) = ActionResult.Ok()
    override suspend fun openApp(packageName: String, cold: Boolean) = ActionResult.Ok()
    override suspend fun waitStable(timeoutMs: Long) = true
    override suspend fun listApps() = listOf("com.chat" to "Chat")
}

private class ListSink : RunSink {
    val events = mutableListOf<RunEvent>()
    override fun event(e: RunEvent) { events += e }
}

private var seq = 0
private fun call(name: String, args: String = "{}") = Part.ToolCall("g${++seq}", name, args)
private fun tools(vararg c: Part.ToolCall) = ModelReply(c.toList(), StopReason.ToolUse, null)
private const val DONE = "\u53d1\u597d\u4e86"
private val OBSERVE get() = tools(call("phone_observe"))
private val FINISH get() = com.orbit.assistant.core.testing.answerReply("\u53d1\u597d\u4e86")
private val TYPE get() = tools(call("phone_type_text", """{"text":"\u660e\u5929\u89c1","ref":"@e2","snapshotId":"s1"}"""))
private fun tapSend(snapshot: String = "s1") = tools(call("phone_tap", """{"ref":"@e3","snapshotId":"$snapshot"}"""))
private fun ask(action: String = "order", target: String = " \u5f20\u4e09 ", content: String = "\u660e\u5929\u89c1") =
    tools(call("request_confirmation", """{"action":"$action","target":"$target","content":"$content","amount":"¥25","app":"com.chat"}"""))
private fun failure(msg: String) = tools(call("end_not_done", """{"message":"$msg"}"""))

/** \u7b2c [i] \u6b21\u8bf7\u6c42\u91cc\u6700\u540e\u4e00\u6761\u5de5\u5177\u7ed3\u679c\u3002 */
private fun FakeModel.result(i: Int): JsonObject =
    Json.parseToJsonElement(requests[i].last { it.role == Role.Tool }.parts.filterIsInstance<Part.ToolResult>().first().content).jsonObject

private fun JsonObject.s(k: String) = this[k]!!.jsonPrimitive.content

/** \u6bcf\u4e00\u6b65\u6309\u5230\u76ee\u524d\u4e3a\u6b62\u7684\u5bf9\u8bdd\u7b97\u51fa\u56de\u590d:@vN \u7684 snapshotId \u662f\u968f\u673a\u7684,\u8981\u4ece\u4e0a\u4e00\u6b21\u5de5\u5177\u7ed3\u679c\u91cc\u53d6\u3002 */
private class StepModel(vararg steps: (List<Message>) -> ModelReply) : ChatModel {
    override val capabilities = Capabilities(toolCalls = true, vision = false, contextTokens = 128_000, reasoning = false)
    private val steps = steps.toMutableList()
    val results = mutableListOf<JsonObject>()
    override suspend fun complete(system: String, messages: List<Message>, tools: List<ToolSpec>): ModelReply {
        messages.lastOrNull { it.role == Role.Tool }?.parts?.filterIsInstance<Part.ToolResult>()?.firstOrNull()
            ?.let { results += Json.parseToJsonElement(it.content).jsonObject }
        return steps.removeAt(0)(messages)
    }
}

private fun step(r: ModelReply): (List<Message>) -> ModelReply = { r }
private fun locate(target: String, text: String) = step(tools(call("phone_find_visually", """{"target":"$target","text":"$text"}""")))
private fun StepModel.tapLocated(): (List<Message>) -> ModelReply = {
    val r = results.last()
    tools(call("phone_tap", """{"ref":"${r.s("ref")}","snapshotId":"${r.s("snapshotId")}"}"""))
}

@OptIn(ExperimentalCoroutinesApi::class)
class AgentLoopGateTest {
    private fun loop(m: FakeModel, s: ChatScreen, sink: RunSink = RunSink.NONE, gate: ConfirmationGate? = ConfirmationGate(), maxSteps: Int = 60) =
        AgentLoop(m, toolDispatcher(s), "BASE", maxSteps = maxSteps, sink = sink, confirmations = gate)

    @Test fun blockedWithoutConfirmation() = runTest {
        val s = ChatScreen(); val sink = ListSink()
        val m = FakeModel(OBSERVE, TYPE, tapSend(), tools(call("phone_type_text", """{"text":"\u660e\u5929\u89c1","pressEnter":true}""")), failure("\u6ca1\u53d1"))
        assertEquals(TaskState.Failed("\u6ca1\u53d1", FailKind.GaveUp), loop(m, s, sink).run("\u7ed9\u5f20\u4e09\u53d1\u660e\u5929\u89c1"))
        assertTrue(s.taps.isEmpty())
        // \u6a21\u578b\u624b\u91cc\u7684\u8bfb\u5c4f(s1)\u4e0a\u6309\u94ae\u8fd8\u662f\u300c+\u300d,\u6b64\u523b\u5df2\u53d8\u6210\u300c\u63d0\u4ea4\u8ba2\u5355\u300d:\u6309\u6b64\u523b\u7684\u5224
        val r = m.result(3)
        assertEquals("false", r.s("ok")); assertEquals("confirmation_required", r.s("error"))
        assertEquals("order", r.s("action")); assertEquals("\u63d0\u4ea4\u8ba2\u5355", r.s("matched"))
        assertTrue(r.s("message").startsWith("This step spends money (order), so it was not run. First call request_confirmation"))
        assertTrue(r.s("message"), "uses it up whether it succeeds or not" in r.s("message"))
        // \u6253\u5b57\u540e\u56de\u8f66\u662f\u53d1\u9001:\u53d1\u6d88\u606f\u4e0d\u82b1\u94b1,\u5c4f\u4e0a\u6709\u91d1\u989d\u4e5f\u7167\u5e38\u505a
        assertEquals(null, m.result(4)["error"])
        assertTrue("request_confirmation" in m.offeredTools[0])
        assertEquals(listOf("required"), sink.events.filterIsInstance<RunEvent.Confirmation>().map { it.decision })
    }

    // C1:\u8bfb\u5c4f\u540e\u754c\u9762\u53d8\u4e86(\u300c+\u300d\u53d8\u300c\u63d0\u4ea4\u8ba2\u5355\u300d),\u4e0d\u5e26 target \u7684\u5750\u6807\u70b9\u51fb\u4e5f\u8981\u62e6
    @Test fun coordinateTapJudgedOnFreshScreen() = runTest {
        val s = ChatScreen()
        val m = FakeModel(OBSERVE, tools(call("phone_tap", """{"x":900,"y":950}""")), TYPE, tools(call("phone_tap", """{"x":900,"y":950}""")), failure("\u6ca1\u53d1"))
        loop(m, s).run("t")
        assertEquals("\u300c+\u300d\u7167\u5e38\u70b9", 1, s.taps.size)
        assertEquals("confirmation_required", m.result(4).s("error"))
        assertEquals(1, s.taps.size)
    }

    @Test fun allowedOnceAfterApproval() = runTest {
        val s = ChatScreen(); val sink = ListSink()
        val m = FakeModel(OBSERVE, TYPE, ask(), tapSend(), tapSend(), FINISH)
        val l = loop(m, s, sink)
        val run = async { l.run("\u7ed9\u5f20\u4e09\u53d1\u660e\u5929\u89c1") }
        advanceUntilIdle()
        assertEquals(TaskState.WaitingConfirmation(ConfirmationRequest(IrrevAction.order, "\u5f20\u4e09", "\u660e\u5929\u89c1", "¥25", "com.chat")), l.state.value)
        l.answerConfirmation(true)
        com.orbit.assistant.core.testing.assertAnswered(DONE, run.await())
        assertEquals("true", m.result(3).s("approved"))
        assertTrue("uses it up whether it succeeds or not" in m.result(3).s("message"))
        assertEquals(listOf("@e3"), s.taps)
        assertEquals("confirmation_required", m.result(5).s("error"))
        assertEquals(listOf(null, "approved", "required"), sink.events.filterIsInstance<RunEvent.Confirmation>().map { it.decision })
    }

    // C3:\u540c\u610f\u7ed1\u5b9a\u7533\u62a5\u5185\u5bb9,\u4e2d\u95f4\u70b9\u4e86\u522b\u5904\u5c31\u4f5c\u5e9f
    @Test fun approvalBoundToRequestAndNextAction() = runTest {
        val s = ChatScreen()
        val m = FakeModel(OBSERVE, TYPE, ask(target = "\u674e\u56db"), tapSend(), ask(), tools(call("phone_tap", """{"x":500,"y":40}""")), tapSend(), failure("\u6ca1\u53d1"))
        val l = loop(m, s)
        val run = async { l.run("t") }
        advanceUntilIdle(); l.answerConfirmation(true)
        advanceUntilIdle(); l.answerConfirmation(true)
        run.await()
        val r = m.result(4)
        assertEquals("confirmation_mismatch", r.s("error"))
        assertTrue(r.s("message"), "call request_confirmation again" in r.s("message"))
        // \u7b2c\u4e8c\u6b21\u540c\u610f\u540e\u5148\u70b9\u4e86\u6807\u9898(\u653e\u884c\u6267\u884c),\u540c\u610f\u4f5c\u5e9f,\u518d\u70b9\u53d1\u9001\u53c8\u8981\u786e\u8ba4
        assertEquals("confirmation_required", m.result(7).s("error"))
        assertEquals(1, s.taps.size)
    }

    @Test fun declinedReturnsErrorAndModelStops() = runTest {
        val s = ChatScreen()
        val m = FakeModel(OBSERVE, TYPE, ask(), tapSend(), ask(target = "\u5f20\u4e09"), failure("\u7528\u6237\u6ca1\u540c\u610f,\u6ca1\u6709\u53d1\u9001"))
        val l = loop(m, s)
        val run = async { l.run("\u7ed9\u5f20\u4e09\u53d1\u660e\u5929\u89c1") }
        advanceUntilIdle()
        l.answerConfirmation(false)
        assertEquals(TaskState.Failed("\u7528\u6237\u6ca1\u540c\u610f,\u6ca1\u6709\u53d1\u9001", FailKind.GaveUp), run.await())
        assertEquals("confirmation_declined", m.result(3).s("error"))
        assertEquals("The user did not approve. Do not try this action again; report where things stand, then end.", m.result(3).s("message"))
        assertEquals("confirmation_required", m.result(4).s("error"))
        // M2:\u540c\u4e00 App \u540c\u7c7b\u64cd\u4f5c\u4e0d\u518d\u95ee,\u76f4\u63a5\u62d2
        assertEquals("confirmation_declined", m.result(5).s("error"))
        assertTrue(s.taps.isEmpty())
    }

    @Test fun blockDoesNotTripFailureCircuit() = runTest {
        val s = ChatScreen()
        val taps = listOf(800 to 900, 850 to 900, 900 to 900, 950 to 900, 800 to 950, 850 to 950)
            .map { (x, y) -> tools(call("phone_tap", """{"x":$x,"y":$y}""")) }
        val m = FakeModel(OBSERVE, TYPE, *taps.toTypedArray(), FINISH)
        com.orbit.assistant.core.testing.assertAnswered(DONE, loop(m, s).run("t"))
        assertTrue(s.taps.isEmpty())
        for (i in 3..8) {
            val res = m.result(i)
            assertEquals("confirmation_required", res.s("error"))
            assertFalse(res.toString(), "too_many_failures" in res.toString())
        }
    }

    @Test fun mismatchWhenDeclaredAppIsNotOnScreen() = runTest {
        val s = ChatScreen(app = "com.other")
        val m = FakeModel(OBSERVE, ask(), FINISH)
        com.orbit.assistant.core.testing.assertAnswered(DONE, loop(m, s).run("t"))
        assertEquals("confirmation_mismatch", m.result(2).s("error"))
        // M4:\u6838\u5bf9\u524d\u53f0\u7528 peek,\u4e0d\u767b\u8bb0\u7f16\u53f7
        assertEquals(1, s.reads)
    }

    // I1
    @Test fun paymentRequestIsRefused() = runTest {
        val s = ChatScreen()
        val m = FakeModel(OBSERVE, ask(action = "pay"), FINISH)
        val l = loop(m, s)
        com.orbit.assistant.core.testing.assertAnswered(DONE, l.run("t"))
        val r = m.result(2)
        assertEquals("payment_requires_takeover", r.s("error"))
        assertTrue(r.s("message"), "hand_to_user" in r.s("message"))
    }

    @Test fun payTapBlockedPointsToTakeoverOnly() = runTest {
        val s = ChatScreen().apply { button = "\u7acb\u5373\u652f\u4ed8" }
        val m = FakeModel(OBSERVE, tapSend(), FINISH)
        loop(m, s).run("t")
        assertTrue(s.taps.isEmpty())
        val r = m.result(2)
        assertEquals("confirmation_required", r.s("error")); assertEquals("pay", r.s("action"))
        val msg = r.s("message")
        // \u4ed8\u6b3e\u5355\u8bf4\u4e00\u6761\u8def:\u4e0d\u53eb\u5148\u7533\u8bf7\u786e\u8ba4\u518d\u8bf4\u4ed8\u6b3e\u4e0d\u7528\u5b83
        assertTrue(msg, "First call request_confirmation" !in msg)
        assertTrue(msg, "hand_to_user" in msg && "reason=payment" in msg)
        assertTrue(msg, "item" in msg && "amount" in msg && "address" in msg)
    }

    @Test fun cancelWhileWaitingConfirmation() = runTest {
        val m = FakeModel(OBSERVE, ask())
        val l = loop(m, ChatScreen())
        val run = async { l.run("t") }
        advanceUntilIdle()
        assertTrue(l.state.value is TaskState.WaitingConfirmation)
        l.cancel()
        assertEquals(TaskState.Cancelled, run.await())
        assertEquals(TaskState.Cancelled, l.state.value)
    }

    @Test fun waitingDoesNotUseSteps() = runTest {
        val s = ChatScreen()
        val l = loop(FakeModel(OBSERVE, TYPE, ask(), tapSend(), FINISH), s, maxSteps = 5)
        val run = async { l.run("t") }
        advanceUntilIdle()
        l.answerConfirmation(true)
        com.orbit.assistant.core.testing.assertAnswered(DONE, run.await())
        assertEquals(listOf("@e3"), s.taps)
    }

    @Test fun approvalDoesNotCarryToNextTask() = runTest {
        val s = ChatScreen()
        // \u540c\u610f\u4e86\u5374\u6ca1\u53d1\u5c31\u8981\u4ea4\u56de\u7b54:\u5148\u88ab\u63d0\u9192\u4e00\u6b21,\u7b2c\u4e8c\u6b21\u7167\u5e38\u6536\u4e0b
        val m = FakeModel(OBSERVE, TYPE, ask(), FINISH, FINISH, OBSERVE, tapSend("s2"), FINISH)
        val l = loop(m, s)
        val first = async { l.run("t1") }
        advanceUntilIdle()
        l.answerConfirmation(true)
        com.orbit.assistant.core.testing.assertAnswered(DONE, first.await())
        com.orbit.assistant.core.testing.assertAnswered(DONE, l.run("t2"))
        assertTrue(s.taps.isEmpty())
        assertEquals("confirmation_required", m.result(7).s("error"))
    }

    @Test fun withoutGateNothingIsBlocked() = runTest {
        val s = ChatScreen()
        val m = FakeModel(OBSERVE, TYPE, tapSend(), ask(), FINISH)
        com.orbit.assistant.core.testing.assertAnswered(DONE, loop(m, s, gate = null).run("t"))
        assertEquals(listOf("@e3"), s.taps)
        assertFalse("request_confirmation" in m.offeredTools[0])
        // M5
        assertEquals("unknown_tool", m.result(4).s("error"))
    }

    // M3
    @Test fun unresolvedTapIsLoggedWithWhere() = runTest {
        val sink = ListSink()
        loop(FakeModel(OBSERVE, tools(call("phone_tap", """{"x":500,"y":500}""")), tools(call("phone_tap", """{"ref":"@e3","snapshotId":"gone"}""")), FINISH), ChatScreen(), sink).run("t")
        val logs = sink.events.filterIsInstance<RunEvent.State>().filter { it.name == "gate_unresolved" }.map { it.detail }
        assertEquals(2, logs.size)
        assertEquals("phone_tap x=500,y=500 freshRead=true", logs[0])
        assertEquals("phone_tap ref=@e3 snapshotId=gone age=unknown", logs[1])
    }

    private fun visionLoop(m: ChatModel, s: ChatScreen, vararg vision: Any, approvals: ApprovalSettings = ApprovalSettings.ASK) = AgentLoop(
        m, toolDispatcher(s, vision = VisionService(says(*vision), JvmTestImageOps)), "BASE", confirmations = ConfirmationGate(),
        approvals = approvals,
    )

    private fun lookFor(target: String) = step(tools(call("phone_find_visually", """{"target":"$target"}""")))

    // \u81ea\u7ed8\u754c\u9762\u4e0a(\u8bfb\u5c4f\u6ca1\u6709\u5143\u7d20)\u770b\u56fe\u627e\u5230\u7684\u70b9:\u89c6\u89c9\u6a21\u578b\u770b\u5230\u300c\u53d1\u9001\u300d,\u4e0d\u82b1\u94b1,\u76f4\u63a5\u70b9
    @Test fun locatedSendOnBlankScreenRunsWithoutAsking() = runTest {
        val s = ChatScreen().apply { png = FRAME_A; blank = true }
        lateinit var m: StepModel
        m = StepModel(lookFor("\u53f3\u4e0b\u89d2\u7684\u56fe\u6807"), { m.tapLocated()(it) }, step(failure("\u505c")))
        visionLoop(m, s, """{"bbox_2d":[800,900,990,990],"seen":"\u53d1\u9001"}""", "\u662f").run("t")
        assertEquals("vision", m.results[0].s("source"))
        assertEquals(1, s.taps.size)
    }

    // \u8bfb\u5c4f\u6ca1\u6709\u6587\u5b57\u3001\u89c6\u89c9\u6a21\u578b\u4e5f\u6ca1\u7ed9\u6240\u89c1\u6587\u5b57:\u770b\u4e0d\u51fa\u8981\u82b1\u94b1,\u7167\u6837\u70b9
    @Test fun locatedTapWithNothingToJudgeRunsWithoutAsking() = runTest {
        val s = ChatScreen().apply { png = FRAME_A; blank = true }
        lateinit var m: StepModel
        m = StepModel(lookFor("\u53f3\u4e0b\u89d2\u7684\u56fe\u6807"), { m.tapLocated()(it) }, step(failure("\u505c")))
        visionLoop(m, s, """{"bbox_2d":[800,900,990,990]}""", "\u662f").run("t")
        assertEquals(1, s.taps.size)
    }

    // \u88c1\u5b9a:\u81ea\u7ed8\u754c\u9762\u4e0a\u590d\u770b\u786e\u8ba4\u8fc7\u7684\u6240\u89c1\u6587\u5b57\u5c31\u662f\u5224\u5b9a\u4f9d\u636e;\u6ca1\u6709\u4e0d\u53ef\u9006\u7684\u8bcd\u5c31\u653e\u884c(\u7559\u75d5)
    @Test fun locatedTapWithHarmlessSeenIsAllowed() = runTest {
        val s = ChatScreen().apply { png = FRAME_A; blank = true }
        val sink = ListSink()
        lateinit var m: StepModel
        m = StepModel(lookFor("\u5f00\u59cb\u6309\u94ae"), { m.tapLocated()(it) }, step(FINISH))
        val l = AgentLoop(m, toolDispatcher(s, vision = VisionService(says("""{"bbox_2d":[300,400,700,500],"seen":"\u5f00\u59cb\u6e38\u620f"}""", "\u662f"), JvmTestImageOps)),
            "BASE", sink = sink, confirmations = ConfirmationGate())
        com.orbit.assistant.core.testing.assertAnswered(DONE, l.run("t"))
        assertEquals(1, s.taps.size)
        assertEquals(1, sink.events.filterIsInstance<RunEvent.State>().count { it.name == "gate_unresolved" })
    }

    // \u590d\u5ba1 2:\u770b\u8fc7 phone_describe \u4e4b\u540e\u7684\u5750\u6807\u70b9\u51fb\u6309\u770b\u56fe\u5f97\u6765\u7684\u70b9\u5bf9\u5f85
    @Test fun coordinateTapAfterDescriptionIsVisionSourced() = runTest {
        val s = ChatScreen().apply { png = FRAME_A; blank = true }
        val desc = tools(call("phone_describe", """{"task":"\u70b9\u53f3\u4e0b\u89d2","reason":"\u8bfb\u5c4f\u662f\u7a7a\u7684"}"""))
        val m = FakeModel(desc, tools(call("phone_tap", """{"x":900,"y":950}""")), tools(call("phone_tap", """{"x":900,"y":950,"target":"\u53f3\u4e0b\u89d2\u56fe\u6807"}""")), failure("\u505c"))
        visionLoop(m, s, "[\u5c4f\u5e55] \u81ea\u7ed8\u9875\u9762").run("t")
        val noTarget = m.result(2)
        assertEquals("invalid_arguments", noTarget.s("error")); assertTrue("target" in noTarget.s("message"))
        // \u770b\u4e0d\u51fa\u8981\u82b1\u94b1:\u7167\u6837\u70b9
        assertEquals(1, s.taps.size)
    }

    @Test fun coordinateTapAfterDescriptionOnNamedElementIsAllowed() = runTest {
        val s = ChatScreen().apply { png = FRAME_A }
        val desc = tools(call("phone_describe", """{"task":"\u770b\u804a\u5929\u5bf9\u8c61","reason":"\u786e\u8ba4"}"""))
        val m = FakeModel(OBSERVE, desc, tools(call("phone_tap", """{"x":500,"y":40,"target":"\u6807\u9898 \u5f20\u4e09"}""")), FINISH)
        com.orbit.assistant.core.testing.assertAnswered(DONE, visionLoop(m, s, "[\u5c4f\u5e55] \u804a\u5929\u9875").run("t"))
        assertEquals(1, s.taps.size)
    }

    // M6:phone_find_visually \u627e\u5230\u7684 @vN \u4e5f\u6309\u90a3\u4e00\u70b9\u4e0a\u7684\u5143\u7d20\u5224
    @Test fun locatedTapIsGated() = runTest {
        val s = ChatScreen().apply { png = FRAME_A }
        lateinit var m: StepModel
        m = StepModel(step(OBSERVE), step(TYPE), locate("\u63d0\u4ea4\u8ba2\u5355\u6309\u94ae", "\u63d0\u4ea4\u8ba2\u5355"), { m.tapLocated()(it) }, step(failure("\u6ca1\u53d1")))
        assertEquals(TaskState.Failed("\u6ca1\u53d1", FailKind.GaveUp), visionLoop(m, s).run("\u7ed9\u5f20\u4e09\u53d1\u660e\u5929\u89c1"))
        assertEquals("@v1", m.results[2].s("ref"))
        assertEquals("confirmation_required", m.results[3].s("error"))
        assertEquals("order", m.results[3].s("action"))
        assertTrue(s.taps.isEmpty())
    }

    @Test fun harmlessLocatedTapIsAllowed() = runTest {
        val s = ChatScreen().apply { png = FRAME_A }
        lateinit var m: StepModel
        m = StepModel(step(OBSERVE), locate("\u804a\u5929\u6807\u9898", "\u5f20\u4e09"), { m.tapLocated()(it) }, step(FINISH))
        com.orbit.assistant.core.testing.assertAnswered(DONE, visionLoop(m, s).run("t"))
        assertEquals(listOf("540,96"), s.taps)
    }

    // \u90a3\u4e00\u70b9\u6b64\u523b\u8bfb\u4e0d\u5230\u5c4f:\u770b\u4e0d\u51fa\u8981\u82b1\u94b1,\u7167\u6837\u70b9
    @Test fun locatedTapRunsWhenScreenUnreadable() = runTest {
        val s = ChatScreen().apply { png = FRAME_A; peekFailsAfter = 1 }
        lateinit var m: StepModel
        m = StepModel(step(OBSERVE), locate("\u804a\u5929\u6807\u9898", "\u5f20\u4e09"), { m.tapLocated()(it) }, step(FINISH))
        visionLoop(m, s).run("t")
        assertEquals(1, s.taps.size)
    }

    // \u7533\u62a5\u5fc5\u987b\u5e26\u91d1\u989d(\u53ea\u6709\u82b1\u94b1\u8981\u540c\u610f)
    @Test fun requestNeedsAmount() = runTest {
        val noAmount = tools(call("request_confirmation", """{"action":"order","target":"\u8033\u673a","content":"\u4e70\u4e00\u526f\u8033\u673a","app":"com.chat"}"""))
        val m = FakeModel(OBSERVE, noAmount, FINISH)
        loop(m, ChatScreen()).run("t")
        val r = m.result(2)
        assertEquals("invalid_arguments", r.s("error"))
        assertTrue(r.s("message"), "amount" in r.s("message"))
    }

    // \u6709\u540c\u610f\u5728\u624b\u65f6\u4e0d\u6536 do_steps:\u5148\u5355\u72ec\u505a\u5df2\u540c\u610f\u7684\u90a3\u4e00\u6b65,\u540c\u610f\u4e0d\u4f1a\u88ab\u6279\u91cc\u7684\u6b65\u7528\u6389
    @Test fun approvalRejectsDoStepsUpFront() = runTest {
        val s = ChatScreen()
        val batch = tools(call("do_steps", """{"steps":[{"tool":"phone_tap","args":{"ref":"@e3","snapshotId":"s1"}},{"tool":"phone_back","args":{}}]}"""))
        val m = FakeModel(OBSERVE, TYPE, ask(), batch, tapSend(), FINISH)
        val l = AgentLoop(m, toolDispatcher(s), "BASE", confirmations = ConfirmationGate(), flags = SpeedFlags(batchSteps = true))
        val run = async { l.run("\u7ed9\u5f20\u4e09\u53d1\u660e\u5929\u89c1") }
        advanceUntilIdle()
        l.answerConfirmation(true)
        com.orbit.assistant.core.testing.assertAnswered(DONE, run.await())
        assertEquals("approved_step_first", m.result(4).s("error"))
        assertTrue(m.result(4).s("message").startsWith("Do the approved step on its own first"))
        assertEquals(listOf("@e3"), s.taps)
    }
}
