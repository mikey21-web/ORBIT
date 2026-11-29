package com.orbit.assistant.core.action

import com.orbit.assistant.core.tool.execute
import com.orbit.assistant.core.safety.guard.OperationGuards
import com.orbit.assistant.core.safety.gate.ConfirmationGate
import com.orbit.assistant.core.safety.gate.IrrevAction
import com.orbit.assistant.core.model.Part
import com.orbit.assistant.core.run.record.RunEvent
import com.orbit.assistant.core.run.record.RunSink
import com.orbit.assistant.core.screen.uistate.ScreenPort
import com.orbit.assistant.core.screen.uistate.ScreenSnapshot
import com.orbit.assistant.core.screen.uistate.UiElement
import com.orbit.assistant.core.tool.FakeScreen
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized
import com.orbit.assistant.core.assembly.toolDispatcher

/** \u4e00\u5c4f\u53ea\u6709\u4e00\u4e2a\u6309\u94ae(\u540d\u5b57\u7531\u7528\u4f8b\u7ed9)\u548c\u4e00\u4e2a\u666e\u901a\u6309\u94ae;\u8bb0\u4e0b\u771f\u7684\u70b9\u4e86\u4ec0\u4e48\u3002 */
private class OneButton(label: String) : ScreenPort by FakeScreen() {
    val taps = mutableListOf<String>()
    private val shown = listOf(
        UiElement("@e1", "button", label, 900, 2300, listOf(800, 940, 999, 999), null, true, false, false),
        UiElement("@e2", "button", "\u8fd4\u56de", 50, 50, listOf(0, 0, 100, 40), null, true, false, false),
    )
    override suspend fun snapshot() = ScreenSnapshot("s1", "com.chat", shown, 1080, 2400)
    override suspend fun peek() = snapshot()
    override suspend fun tapRef(ref: String, snapshotId: String) = com.orbit.assistant.core.screen.uistate.ActionResult.Ok(changed = true).also { taps += ref }
}

/**
 * \u540c\u4e00\u4e2a\u82b1\u94b1\u7684\u52a8\u4f5c,\u65e0\u8bba\u4ece\u54ea\u6761\u8def\u5f84\u6765(\u6a21\u578b\u5355\u6b65\u3001\u4e00\u6b21\u591a\u6b65\u3001\u9875\u9762\u811a\u672c\u3001\u7ecf\u9a8c\u56de\u653e),\u6267\u884c\u5165\u53e3\u7ed9\u51fa\u540c\u6837\u7684\u7ed3\u8bba\u3001
 * \u540c\u6837\u4e0d\u6267\u884c,\u8fd0\u884c\u8bb0\u5f55\u91cc\u7684\u786e\u8ba4\u4e8b\u4ef6\u4e5f\u4e00\u6837;\u4e0d\u82b1\u94b1\u7684\u52a8\u4f5c(\u53d1\u9001\u3001\u5220\u9664\u3001\u63d0\u4ea4\u548c\u666e\u901a\u70b9\u51fb)\u7167\u5e38\u6267\u884c,\u8bb0\u5f55\u5f62\u72b6\u53ea\u5dee\u6765\u6e90\u5b57\u6bb5\u3002
 */
@RunWith(Parameterized::class)
class ActionExecutorOriginsTest(private val label: String, private val action: IrrevAction, private val origin: Origin) {
    private val events = mutableListOf<RunEvent>()
    private val sink = object : RunSink { override fun event(e: RunEvent) { events += e } }

    private suspend fun setup(): Pair<OneButton, ActionExecutor> {
        val screen = OneButton(label)
        val tools = toolDispatcher(screen)
        tools.execute(Part.ToolCall("o", "phone_observe", "{}"))
        return screen to ActionExecutor(tools, OperationGuards(), ConfirmationGate(), gate = {}, recorder = ActionRecorder(sink))
    }

    @Test fun paymentIsRefusedTheSameWay() = runTest {
        val (screen, executor) = setup()
        val out = executor.run(Part.ToolCall("c1", "phone_tap", """{"ref":"@e1","snapshotId":"s1"}"""), origin)
        out as ActionOutcome.Refused
        assertEquals("confirmation_required", out.code)
        assertEquals(action, out.hit?.action)
        assertEquals(label, out.hit?.matched)
        assertTrue("\u6ca1\u6709\u6267\u884c", screen.taps.isEmpty())
        val confirmations = events.filterIsInstance<RunEvent.Confirmation>().map { it.copy(atMs = 0) }
        assertEquals(listOf(RunEvent.Confirmation(0, action.name, label, null, null, "required")), confirmations)
        // \u6ca1\u6267\u884c\u7684\u52a8\u4f5c\u4e0d\u8bb0\u6210\u6267\u884c\u7ed3\u679c;\u6a21\u578b\u5355\u6b65\u7684\u62e6\u4e0b\u8bf4\u660e\u672c\u8eab\u5c31\u662f\u4ea4\u7ed9\u6a21\u578b\u7684\u7ed3\u679c,\u7167\u5e38\u8bb0\u4e00\u6761
        val results = events.filterIsInstance<RunEvent.ToolResult>()
        assertTrue(results.all { it.changed == null && it.callId == "c1" && "confirmation_required" in it.resultJson })
        assertEquals(if (origin.policy.recordsRefusal) 1 else 0, results.size)
    }

    @Test fun ordinaryActionRunsAndIsRecordedTheSameWay() = runTest {
        val (screen, executor) = setup()
        val out = executor.run(Part.ToolCall("c2", "phone_tap", """{"ref":"@e2","snapshotId":"s1"}"""), origin)
        assertTrue("$out", out is ActionOutcome.Ran)
        assertEquals(listOf("@e2"), screen.taps)
        val r = events.filterIsInstance<RunEvent.ToolResult>().single()
        assertEquals(listOf(origin.step, "phone_tap", "c2", origin.policy.source, true), listOf(r.step, r.tool, r.callId, r.source, r.changed))
        assertTrue(events.none { it is RunEvent.Confirmation })
    }

    @Test fun outwardActionsThatSpendNoMoneyRunWithoutAsking() = runTest {
        for (free in listOf("\u53d1\u9001", "\u5220\u9664", "\u63d0\u4ea4")) {
            val screen = OneButton(free)
            val tools = toolDispatcher(screen)
            tools.execute(Part.ToolCall("o", "phone_observe", "{}"))
            val executor = ActionExecutor(tools, OperationGuards(), ConfirmationGate(), gate = {}, recorder = ActionRecorder(sink))
            val out = executor.run(Part.ToolCall("c4", "phone_tap", """{"ref":"@e1","snapshotId":"s1"}"""), origin)
            assertTrue("$free $out", out is ActionOutcome.Ran)
            assertEquals(listOf("@e1"), screen.taps)
        }
        assertTrue(events.none { it is RunEvent.Confirmation })
    }

    @Test fun autonomousActionRunsWithoutApproval() = runTest {
        val screen = OneButton(label)
        val tools = toolDispatcher(screen)
        tools.execute(Part.ToolCall("o", "phone_observe", "{}"))
        val executor = ActionExecutor(tools, OperationGuards(), null, gate = {}, recorder = ActionRecorder(sink), autonomous = true)
        val out = executor.run(Part.ToolCall("c3", "phone_tap", """{"ref":"@e1","snapshotId":"s1"}"""), origin)
        assertTrue("$out", out is ActionOutcome.Ran)
        assertEquals(listOf("@e1"), screen.taps)
        assertTrue(events.none { it is RunEvent.Confirmation || it is RunEvent.Approval })
    }

    companion object {
        private val ORIGINS = listOf(Origin.Model(3), Origin.Batch(3), Origin.Script(3), Origin.Replay)
        private val ACTIONS = listOf("\u786e\u8ba4\u652f\u4ed8" to IrrevAction.pay, "\u63d0\u4ea4\u8ba2\u5355" to IrrevAction.order)

        @JvmStatic
        @Parameterized.Parameters(name = "{0} via {2}")
        fun cases(): List<Array<Any>> = ACTIONS.flatMap { (l, a) -> ORIGINS.map { arrayOf(l, a, it) } }
    }
}
