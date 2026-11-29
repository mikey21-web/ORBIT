package com.orbit.assistant.core.action

import com.orbit.assistant.core.agent.AgentLoop
import com.orbit.assistant.core.agent.FakeModel
import com.orbit.assistant.core.agent.SpeedFlags
import com.orbit.assistant.core.agent.TaskState
import com.orbit.assistant.core.safety.gate.ConfirmationGate
import com.orbit.assistant.core.model.ChatModel
import com.orbit.assistant.core.model.Message
import com.orbit.assistant.core.model.ModelReply
import com.orbit.assistant.core.model.ToolSpec
import com.orbit.assistant.core.model.Part
import com.orbit.assistant.core.model.Role
import com.orbit.assistant.core.model.StopReason
import com.orbit.assistant.core.run.record.RunEvent
import com.orbit.assistant.core.run.record.RunSink
import com.orbit.assistant.core.screen.uistate.ActionResult
import com.orbit.assistant.core.screen.uistate.ScreenPort
import com.orbit.assistant.core.screen.uistate.ScreenSnapshot
import com.orbit.assistant.core.screen.uistate.UiElement
import com.orbit.assistant.core.screen.uistate.WebInfo
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import com.orbit.assistant.core.assembly.toolDispatcher

private fun el(ref: String, role: String, name: String, b: List<Int>, editable: Boolean = false, secret: Boolean = false) =
    UiElement(ref, role, name, 0, 0, b, null, !editable, editable, false, secret = secret)

/** \u548c [title] \u7684\u804a\u5929\u9875:\u6807\u9898\u3001\u8f93\u5165\u6846\u3001\u300c\u53d1\u9001\u300d,\u53e6\u6709\u300c\u5378\u8f7d\u300d\u6309\u94ae\u3001\u5bc6\u7801\u6846\u3001\u4e00\u4e2a\u666e\u901a\u6309\u94ae\u548c\u4e00\u884c\u300c\u5220\u9664\u300d\u3002 */
private fun chatPage(title: String = "\u5f20\u4e09") = listOf(
    el("@e1", "text", title, listOf(0, 0, 999, 80)),
    el("@e2", "edit", "\u660e\u5929\u89c1", listOf(0, 900, 790, 999), editable = true),
    el("@e3", "button", "\u53d1\u9001", listOf(800, 900, 990, 990)),
    el("@e4", "button", "\u5378\u8f7d", listOf(0, 300, 300, 360)),
    el("@e5", "edit", "", listOf(0, 400, 999, 460), editable = true, secret = true),
    el("@e6", "button", "\u8868\u60c5", listOf(400, 300, 600, 360)),
    el("@e7", "button", "\u5220\u9664", listOf(800, 500, 990, 560)),
)

/** \u7ed3\u7b97\u9875:\u5e97\u540d\u3001\u5408\u8ba1\u91d1\u989d\u548c\u300c\u63d0\u4ea4\u8ba2\u5355\u300d\u300c\u7acb\u5373\u652f\u4ed8\u300d\u3002 */
private val checkoutPage = listOf(
    el("@e1", "text", "\u8033\u673a\u5e97", listOf(0, 0, 999, 80)),
    el("@e2", "text", "\u5408\u8ba1 ¥25", listOf(0, 800, 600, 860)),
    el("@e3", "button", "\u63d0\u4ea4\u8ba2\u5355", listOf(600, 900, 990, 990)),
    el("@e4", "button", "\u7acb\u5373\u652f\u4ed8", listOf(0, 900, 590, 990)),
)

/** \u666e\u901a\u63d0\u4ea4\u9875:\u5f85\u9047\u662f\u533a\u95f4\u91d1\u989d,\u4e0d\u662f\u8fd9\u6b21\u64cd\u4f5c\u8981\u4ed8\u7684\u94b1\u3002 */
private val applicationPage = listOf(
    el("@e1", "text", "\u793a\u4f8b\u5bf9\u8c61", listOf(0, 0, 999, 80)),
    el("@e2", "text", "150-200\u5143/\u5929", listOf(0, 200, 999, 260)),
    el("@e3", "button", "\u7acb\u5373\u6c9f\u901a", listOf(600, 900, 990, 990)),
)

/** \u6350\u8d60\u6309\u94ae\u662f\u660e\u786e\u7684\u91d1\u989d\u52a8\u4f5c,\u9875\u9762\u662f\u5426\u6709\u5408\u8ba1\u90fd\u8981\u62e6\u3002 */
private val donationPage = listOf(
    el("@e1", "text", "\u516c\u76ca\u9879\u76ee", listOf(0, 0, 999, 80)),
    el("@e2", "text", "150-200\u5143", listOf(0, 200, 999, 260)),
    el("@e3", "button", "\u786e\u8ba4\u6350\u8d60", listOf(600, 900, 990, 990)),
)

private class Chat(var app: String = "com.chat", var web: WebInfo? = null, var page: List<UiElement> = chatPage()) : ScreenPort {
    val taps = mutableListOf<String>()
    val typed = mutableListOf<String>()
    var opened = mutableListOf<String>()
    private var reads = 0
    private fun read(id: String) = ScreenSnapshot(id, app, page, 1080, 2400, web = web)
    override suspend fun snapshot(): ScreenSnapshot = read("s${++reads}")
    override suspend fun peek(): ScreenSnapshot = read("p$reads")
    override suspend fun screenshotPng(): ByteArray? = null
    override suspend fun tapRef(ref: String, snapshotId: String): ActionResult { taps += ref; return ActionResult.Ok(changed = true) }
    override suspend fun tapXY(x: Int, y: Int): ActionResult { taps += "$x,$y"; return ActionResult.Ok(changed = true) }
    override suspend fun typeText(ref: String?, snapshotId: String?, text: String): ActionResult { typed += text; return ActionResult.Ok(changed = true) }
    override suspend fun clearText(ref: String?, snapshotId: String?) = ActionResult.Ok()
    override suspend fun scroll(ref: String?, snapshotId: String?, down: Boolean) = ActionResult.Ok()
    override suspend fun swipe(x1: Int, y1: Int, x2: Int, y2: Int, durationMs: Long) = ActionResult.Ok()
    override suspend fun back() = ActionResult.Ok()
    override suspend fun pressKey(keyCode: Int) = ActionResult.Ok()
    override suspend fun openApp(packageName: String, cold: Boolean): ActionResult { opened += packageName; return ActionResult.Ok() }
    override suspend fun waitStable(timeoutMs: Long) = true
    override suspend fun listApps() = listOf("com.chat" to "Chat")
}

private class Events : RunSink {
    val all = mutableListOf<RunEvent>()
    override fun event(e: RunEvent) { all += e }
}

private var seq = 0
private fun call(name: String, args: String = "{}") = Part.ToolCall("m${++seq}", name, args)
private fun tools(vararg c: Part.ToolCall) = ModelReply(c.toList(), StopReason.ToolUse, null)
private val OBSERVE get() = tools(call("phone_observe"))
private val FINISH get() = com.orbit.assistant.core.testing.answerReply("\u597d\u4e86")
private fun tap(ref: String) = tools(call("phone_tap", """{"ref":"$ref","snapshotId":"s1"}"""))
private fun type(ref: String, text: String) = tools(call("phone_type_text", """{"text":"$text","ref":"$ref","snapshotId":"s1"}"""))
private val ASK_ORDER get() =
    tools(call("request_confirmation", """{"action":"order","target":"\u8033\u673a\u5e97","content":"\u4e00\u526f\u8033\u673a","amount":"¥25","app":"com.chat"}"""))
private val GIVE_UP get() = tools(call("end_not_done", """{"message":"\u6ca1\u505a"}"""))

private fun FakeModel.result(i: Int): JsonObject =
    Json.parseToJsonElement(requests[i].last { it.role == Role.Tool }.parts.filterIsInstance<Part.ToolResult>().first().content).jsonObject
private fun JsonObject.s(k: String) = this[k]!!.jsonPrimitive.content

private class Settable(var auto: Boolean = false) : ApprovalSettings {
    override fun autonomous() = auto
}

/** \u8be2\u95ee\u65f6\u53ea\u6709\u82b1\u94b1\u7684\u90a3\u4e00\u6b65\u5148\u95ee\u7528\u6237;\u522b\u7684(\u53d1\u9001\u3001\u5220\u9664\u3001\u5378\u8f7d\u3001\u5bc6\u7801\u6846\u3001\u4e00\u822c\u6539\u52a8)\u90fd\u76f4\u63a5\u505a\u3002 */
@OptIn(ExperimentalCoroutinesApi::class)
class PaymentOnlyAskTest {
    private fun loop(
        m: FakeModel, s: Chat, approvals: ApprovalSettings = Settable(), sink: RunSink = RunSink.NONE, timeout: Long? = null,
        flags: SpeedFlags = SpeedFlags.OFF, self: String? = null,
    ) = AgentLoop(m, toolDispatcher(s), "BASE", sink = sink, confirmations = ConfirmationGate(),
        approvals = approvals, confirmTimeoutMs = timeout, flags = flags, selfPackage = self)

    @Test fun sendsWithoutAskingAndAudits() = runTest {
        val s = Chat(); val sink = Events()
        val m = FakeModel(OBSERVE, tap("@e3"), FINISH)
        loop(m, s, sink = sink).run("t")
        assertEquals(listOf("@e3"), s.taps)
        val audit = sink.all.filterIsInstance<RunEvent.Approval>().single()
        assertEquals(listOf("model", "send", "External", "false", "allowed"),
            listOf(audit.source, audit.action, audit.risk, audit.payment.toString(), audit.decision))
        assertTrue(sink.all.none { it is RunEvent.Confirmation })
    }

    @Test fun deletingUninstallingTypingPasswordsAndPlainTapsAllRunWithoutAsking() = runTest {
        val s = Chat()
        val m = FakeModel(OBSERVE, tap("@e7"), tap("@e4"), type("@e5", "x"), tap("@e6"), FINISH)
        loop(m, s).run("t")
        assertEquals(listOf("@e7", "@e4", "@e6"), s.taps)
        assertEquals(listOf("x"), s.typed)
    }

    @Test fun placingAnOrderAsksFirst() = runTest {
        val s = Chat(page = checkoutPage); val sink = Events()
        val m = FakeModel(OBSERVE, tap("@e3"), GIVE_UP)
        loop(m, s, sink = sink).run("t")
        assertTrue(s.taps.isEmpty())
        val r = m.result(2)
        assertEquals("confirmation_required", r.s("error"))
        assertTrue(r.s("message"), "request_confirmation" in r.s("message"))
        val audit = sink.all.filterIsInstance<RunEvent.Approval>().single()
        assertEquals(listOf("true", "required"), listOf(audit.payment.toString(), audit.decision))
    }

    @Test fun salaryRangeDoesNotCauseAConfirmationLoop() = runTest {
        val s = Chat(page = applicationPage); val sink = Events()
        val m = FakeModel(OBSERVE, tap("@e3"), FINISH)
        loop(m, s, sink = sink).run("t")
        assertEquals(listOf("@e3"), s.taps)
        assertEquals("true", m.result(2).s("ok"))
        assertTrue(sink.all.none { it is RunEvent.Confirmation })
    }

    @Test fun browsingFinancialJobTitlesDoesNotRequirePaymentConfirmation() = runTest {
        for (title in listOf("\u8de8\u5883\u652f\u4ed8\u4ea7\u54c1\u7ecf\u7406", "\u4ed8\u6b3e\u4e13\u5458", "\u8f6c\u8d26\u4f1a\u8ba1", "\u7ed3\u7b97\u4f1a\u8ba1")) {
            val s = Chat(app = "com.example.jobs", page = applicationPage.map {
                if (it.ref == "@e1") it.copy(name = title, role = "link") else it
            })
            val sink = Events()
            val m = FakeModel(OBSERVE, tap("@e1"), FINISH)
            loop(m, s, sink = sink).run("\u67e5\u770b\u5c97\u4f4d\u8be6\u60c5")
            assertEquals(title, listOf("@e1"), s.taps)
            assertEquals("true", m.result(2).s("ok"))
            assertTrue(sink.all.none { it is RunEvent.Confirmation })
        }
    }

    @Test fun financialJobTitleAndSalaryDoNotTurnContactIntoPayment() = runTest {
        val s = Chat(page = applicationPage.map {
            if (it.ref == "@e1") it.copy(name = "\u8de8\u5883\u652f\u4ed8\u4ea7\u54c1\u7ecf\u7406") else it
        })
        val m = FakeModel(OBSERVE, tap("@e3"), FINISH)
        loop(m, s).run("t")
        assertEquals(listOf("@e3"), s.taps)
        assertEquals("true", m.result(2).s("ok"))
    }

    @Test fun donationStillRequiresUserTakeover() = runTest {
        val s = Chat(page = donationPage)
        val m = FakeModel(OBSERVE, tap("@e3"), GIVE_UP)
        loop(m, s).run("t")
        assertTrue(s.taps.isEmpty())
        assertEquals("confirmation_required", m.result(2).s("error"))
        assertTrue(m.result(2).s("message"), "hand_to_user" in m.result(2).s("message"))
    }

    @Test fun payingIsHandedToTheUser() = runTest {
        val s = Chat(page = checkoutPage)
        val m = FakeModel(OBSERVE, tap("@e4"), GIVE_UP)
        loop(m, s).run("t")
        assertTrue(s.taps.isEmpty())
        val r = m.result(2)
        assertEquals("confirmation_required", r.s("error"))
        assertTrue(r.s("message"), "hand_to_user" in r.s("message"))
    }

    @Test fun anApprovedOrderRunsOnceOnlyAndTheCardHasOneChoice() = runTest {
        val s = Chat(page = checkoutPage)
        val m = FakeModel(OBSERVE, ASK_ORDER, tap("@e3"), tap("@e3"), GIVE_UP)
        val l = loop(m, s)
        val run = async { l.run("t") }
        advanceUntilIdle()
        assertTrue(l.state.value is TaskState.WaitingConfirmation)
        l.answerConfirmation(ConfirmChoice.Once)
        run.await()
        assertEquals(listOf("@e3"), s.taps)
        assertEquals("confirmation_required", m.result(4).s("error"))
    }

    @Test fun confirmationIsOnlyForSpendingMoney() = runTest {
        // \u5199\u4e0d\u51fa\u91d1\u989d\u7684\u7533\u8bf7(\u53d1\u6d88\u606f)\u4e0d\u4ea4\u7ed9\u7528\u6237,\u76f4\u63a5\u544a\u8bc9\u6a21\u578b\u53bb\u505a
        val s = Chat()
        val send = tools(call("request_confirmation", """{"action":"send","target":"\u5f20\u4e09","content":"\u660e\u5929\u89c1","app":"com.chat"}"""))
        val m = FakeModel(OBSERVE, send, tap("@e3"), FINISH)
        val l = loop(m, s)
        l.run("t")
        val r = m.result(2)
        assertEquals("false", r.s("ok"))
        assertTrue(r.toString(), "amount" in r.toString())
        assertEquals(listOf("@e3"), s.taps)
    }

    @Test fun switchingToAutonomousMidRunStopsAskingEvenForPaymentFromTheNextStep() = runTest {
        val s = Chat(page = checkoutPage)
        val approvals = Settable()
        val m = FakeModel(OBSERVE, tap("@e3"), tap("@e3"), FINISH)
        // \u7b2c\u4e00\u6b21\u70b9\u63d0\u4ea4\u8ba2\u5355\u65f6\u8fd8\u5728\u8be2\u95ee:\u88ab\u62e6\u4e0b;\u6a21\u578b\u518d\u70b9\u4e4b\u524d\u7528\u6237\u6362\u6210\u4e86\u81ea\u4e3b
        val flipping = object : ChatModel by m {
            override suspend fun complete(system: String, messages: List<Message>, tools: List<ToolSpec>): ModelReply {
                if (m.requests.size == 2) approvals.auto = true
                return m.complete(system, messages, tools)
            }
        }
        AgentLoop(flipping, toolDispatcher(s), "BASE", confirmations = ConfirmationGate(), approvals = approvals).run("t")
        assertEquals("confirmation_required", m.result(2).s("error"))
        assertEquals(listOf("@e3"), s.taps)
    }

    @Test fun batchStepsSendButStopAtPayment() = runTest {
        val s = Chat()
        val send = tools(call("do_steps", """{"steps":[{"tool":"phone_tap","args":{"ref":"@e3","snapshotId":"s1"}}]}"""))
        loop(FakeModel(OBSERVE, send, FINISH), s, flags = SpeedFlags(batchSteps = true)).run("t")
        assertEquals(listOf("@e3"), s.taps)
        val shop = Chat(page = checkoutPage)
        val order = tools(call("do_steps", """{"steps":[{"tool":"phone_tap","args":{"ref":"@e3","snapshotId":"s1"}}]}"""))
        val m = FakeModel(OBSERVE, order, GIVE_UP)
        loop(m, shop, flags = SpeedFlags(batchSteps = true)).run("t")
        assertTrue(shop.taps.isEmpty())
        assertEquals("confirmation_required", m.result(2).s("error"))
    }

    @Test fun unansweredConfirmationIsDeclinedAfterTheTimeout() = runTest {
        val s = Chat(page = checkoutPage); val sink = Events()
        val m = FakeModel(OBSERVE, ASK_ORDER, GIVE_UP)
        loop(m, s, sink = sink, timeout = 60_000).run("t")
        assertEquals("confirmation_declined", m.result(2).s("error"))
        assertEquals(listOf(null, "timed_out"), sink.all.filterIsInstance<RunEvent.Confirmation>().map { it.decision })
    }

    @Test fun orbitNeverOperatesItself() = runTest {
        // \u5c4f\u4e0a\u662f Orbit \u81ea\u5df1:\u4e0d\u70b9
        val s = Chat(app = "com.orbit")
        val m = FakeModel(OBSERVE, tap("@e6"), GIVE_UP)
        loop(m, s, self = "com.orbit").run("t")
        assertTrue(s.taps.isEmpty())
        assertEquals("own_app", m.result(2).s("error"))
        // \u4ece\u522b\u7684 App \u6253\u5f00 Orbit\u3001\u6253\u5f00\u5b83\u7684\u5e94\u7528\u8be6\u60c5:\u4e0d\u505a
        s.app = "com.chat"
        val m2 = FakeModel(OBSERVE, tools(call("phone_launch_app", """{"package":"com.orbit"}""")), tools(call("phone_open_link", """{"uri":"package:com.orbit"}""")), GIVE_UP)
        loop(m2, s, self = "com.orbit").run("t")
        assertTrue(s.opened.isEmpty())
        assertEquals("own_app", m2.result(2).s("error"))
        assertEquals("own_app", m2.result(3).s("error"))
    }
}
