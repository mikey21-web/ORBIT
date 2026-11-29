package com.orbit.assistant.core.learn.replay

import com.orbit.assistant.core.action.ActionExecutor
import com.orbit.assistant.core.action.ActionRecorder
import com.orbit.assistant.core.assembly.toolDispatcher
import com.orbit.assistant.core.safety.gate.ConfirmationGate
import com.orbit.assistant.core.safety.guard.OperationGuards
import com.orbit.assistant.core.run.Attendance
import com.orbit.assistant.core.run.RunOrigin
import com.orbit.assistant.core.run.RunProvenance
import com.orbit.assistant.core.tool.ToolDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * \u8fdc\u7a0b(MCP)\u3001\u5b9a\u65f6\u7b49\u975e Ui \u6765\u6e90\u7684\u8fd0\u884c\u4e5f\u7167\u5e38\u56de\u653e\u8def\u7ebf(TaskRun \u5bf9\u6240\u6709\u6765\u6e90\u90fd\u63a5\u4e86 routes)\u3002
 * \u8def\u7ebf\u91cc\u8bb0\u5f55\u8fc7\u7684\u4ed8\u6b3e\u6b65\u9aa4,\u5728\u8fd9\u4e9b\u8fd0\u884c\u91cc\u6b64\u523b\u4e00\u5f8b\u88ab\u62d2(#217 \u7684 approval_unavailable),
 * Replayer \u5e94\u628a\u5b83\u5f53\u4f5c\u5bf9\u4e0d\u4e0a\u4ea4\u8fd8\u6a21\u578b,\u800c\u4e0d\u662f\u548c AgentLoop \u4fee\u6389\u7684\u90a3\u6b21\u4e00\u6837\u76f4\u63a5\u629b
 * "unexpected refusal" \u5d29\u6389\u6574\u4e2a\u4efb\u52a1(RouteReplay \u7684\u5951\u7ea6:\u8def\u7ebf\u51fa\u95ee\u9898\u90fd\u4e0d\u5f71\u54cd\u4efb\u52a1)\u3002
 */
class ReplayerDeniedApprovalTest {
    @Test fun deniedPaymentStepHandsBackToTheModelInsteadOfCrashing() = runTest {
        val shop = listOf(
            ui("@e1", "text", "\u8ba2\u5355\u786e\u8ba4", listOf(0, 0, 999, 60), clickable = false),
            ui("@e2", "button", "\u786e\u8ba4\u652f\u4ed8", listOf(300, 800, 700, 900), rid = "n:id/pay"),
        )
        val s = PagedScreen(mapOf("shop" to shop), start = "shop").apply { pkg = "com.shop" }
        val step = RouteStep("phone_tap", "{}",
            Selector("button", "\u786e\u8ba4\u652f\u4ed8", "n:id/pay", listOf(300, 800, 700, 900), 0, true),
            Anchors("com.shop", listOf("\u8ba2\u5355\u786e\u8ba4", "\u786e\u8ba4\u652f\u4ed8")),
            Anchors("com.shop", listOf("\u5df2\u652f\u4ed8")))
        val route = Route("r-pay", "\u4e70{1}", 1, listOf("com.shop"), emptyMap(), listOf(step), lastUsedMs = 0)
        val sink = Events()
        val d: ToolDispatcher = toolDispatcher(s).also { it.captureTargets = true }
        // \u56de\u653e\u6cbf\u7528\u8fd9\u6b21\u8fd0\u884c\u7684 provenance:\u8fdc\u7a0b\u6765\u6e90\u4ed8\u6b3e\u4e00\u5f8b\u62d2\u7edd(\u89c1 ApprovalPolicy)
        val executor = ActionExecutor(d, OperationGuards(), ConfirmationGate(), {}, ActionRecorder(sink),
            provenance = RunProvenance(RunOrigin.Mcp, Attendance.Unattended))
        val out = Replayer(d, executor, gate = {}, sink = sink).run(RouteChoice(route, listOf("\u77ff\u6cc9\u6c34")))
        assertTrue("denied payment step should hand back to the model, got $out", out is ReplayOutcome.Diverged)
        assertTrue("the denied tap must not run", s.taps.isEmpty())
    }

    /** \u5bf9\u7167:\u540c\u6837\u7684\u8def\u7ebf\u5728 Ui/\u5728\u573a\u8fd0\u884c\u91cc\u8d70\u65e2\u6709 confirmation_required \u8def\u5f84,\u7167\u5e38\u4ea4\u8fd8\u6a21\u578b\u3001\u4e0d\u5d29\u3002 */
    @Test fun confirmationRequiredStepStillStopsForConfirmation() = runTest {
        val shop = listOf(
            ui("@e1", "text", "\u8ba2\u5355\u786e\u8ba4", listOf(0, 0, 999, 60), clickable = false),
            ui("@e2", "button", "\u786e\u8ba4\u652f\u4ed8", listOf(300, 800, 700, 900), rid = "n:id/pay"),
        )
        val s = PagedScreen(mapOf("shop" to shop), start = "shop").apply { pkg = "com.shop" }
        val step = RouteStep("phone_tap", "{}",
            Selector("button", "\u786e\u8ba4\u652f\u4ed8", "n:id/pay", listOf(300, 800, 700, 900), 0, true),
            Anchors("com.shop", listOf("\u8ba2\u5355\u786e\u8ba4", "\u786e\u8ba4\u652f\u4ed8")),
            Anchors("com.shop", listOf("\u5df2\u652f\u4ed8")))
        val route = Route("r-pay", "\u4e70{1}", 1, listOf("com.shop"), emptyMap(), listOf(step), lastUsedMs = 0)
        val sink = Events()
        val d: ToolDispatcher = toolDispatcher(s).also { it.captureTargets = true }
        val executor = ActionExecutor(d, OperationGuards(), ConfirmationGate(), {}, ActionRecorder(sink))
        val out = Replayer(d, executor, gate = {}, sink = sink).run(RouteChoice(route, listOf("\u77ff\u6cc9\u6c34")))
        assertTrue("UI replay should stop for confirmation, got $out", out is ReplayOutcome.StoppedForConfirmation)
        assertTrue(s.taps.isEmpty())
    }
}
