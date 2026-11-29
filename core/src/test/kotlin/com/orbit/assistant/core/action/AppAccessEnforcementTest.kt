package com.orbit.assistant.core.action

import com.orbit.assistant.core.device.access.*
import com.orbit.assistant.core.agent.AgentLoop
import com.orbit.assistant.core.agent.TaskState
import com.orbit.assistant.core.assembly.toolDispatcher
import com.orbit.assistant.core.safety.guard.OperationGuards
import com.orbit.assistant.core.model.Capabilities
import com.orbit.assistant.core.model.ChatModel
import com.orbit.assistant.core.model.Message
import com.orbit.assistant.core.model.ModelReply
import com.orbit.assistant.core.model.Part
import com.orbit.assistant.core.model.StopReason
import com.orbit.assistant.core.model.ToolSpec
import com.orbit.assistant.core.testing.answerReply
import com.orbit.assistant.core.tool.FakeScreen
import com.orbit.assistant.core.screen.uistate.*
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class AppAccessEnforcementTest {
    @Test fun blockedScreenIsRefusedBeforeReadButShellStillRuns() = runTest {
        var reads = 0
        var commands = 0
        val screen = object : ScreenPort by FakeScreen() {
            override val appAccess = AppAccessPolicy { AppAccessState(blocked = setOf("bank")) }
            override suspend fun checkAppAccess() { throw AppAccessDenied("app_blocked", "bank") }
            override suspend fun snapshot(): ScreenSnapshot { reads++; error("must not read") }
            override suspend fun systemCommand(command: String): SystemCommandResult { commands++; return SystemCommandResult(0, "shell output") }
        }
        val executor = ActionExecutor(toolDispatcher(screen), OperationGuards(), null, gate = {}, recorder = ActionRecorder(com.orbit.assistant.core.run.record.RunSink.NONE), autonomous = true)
        val blocked = executor.run(Part.ToolCall("read", "phone_observe", "{}"), Origin.Model(1))
        assertTrue(blocked is ActionOutcome.Refused)
        assertEquals("app_blocked", (blocked as ActionOutcome.Refused).code)
        assertEquals(0, reads)
        val shell = executor.run(Part.ToolCall("shell", "phone_system_command", """{"command":"id"}"""), Origin.Model(2))
        assertTrue("$shell", shell is ActionOutcome.Ran)
        assertEquals(1, commands)
        assertEquals(0, reads)
    }

    @Test fun allowedLaunchCanLeaveBlockedAppWithoutReadingIt() = runTest {
        var pkg = "bank"
        var blockedReads = 0
        val fake = FakeScreen()
        val native = object : ScreenPort by fake {
            override suspend fun openApp(packageName: String, cold: Boolean): ActionResult {
                pkg = packageName
                return ActionResult.Ok()
            }
            override suspend fun snapshot(): ScreenSnapshot {
                if (pkg == "bank") { blockedReads++; error("must not read blocked app") }
                return fake.snapshot().copy(packageName = pkg)
            }
        }
        val screen = AppAccessScreenPort(native, AppAccessPolicy { AppAccessState(blocked = setOf("bank")) },
            packages = { listOf(pkg) })
        val executor = ActionExecutor(toolDispatcher(screen), OperationGuards(), null, gate = {},
            recorder = ActionRecorder(com.orbit.assistant.core.run.record.RunSink.NONE), autonomous = true)
        val outcome = executor.run(Part.ToolCall("launch", "phone_launch_app", """{"package":"com.allowed"}"""), Origin.Model(1))
        assertTrue("$outcome", outcome is ActionOutcome.Ran)
        assertEquals("com.allowed", pkg)
        assertEquals(0, blockedReads)
    }

    @Test fun actionThatEntersBlockedAppReturnsRefusal() = runTest {
        var pkg = "allowed"
        val native = object : ScreenPort by FakeScreen() {
            override suspend fun tapXY(x: Int, y: Int): ActionResult {
                pkg = "bank"
                return ActionResult.Ok()
            }
        }
        val screen = AppAccessScreenPort(native, AppAccessPolicy { AppAccessState(blocked = setOf("bank")) },
            packages = { listOf(pkg) })
        val executor = ActionExecutor(toolDispatcher(screen), OperationGuards(), null, gate = {},
            recorder = ActionRecorder(com.orbit.assistant.core.run.record.RunSink.NONE), autonomous = true)
        val outcome = executor.run(Part.ToolCall("tap", "phone_tap", """{"x":100,"y":100}"""), Origin.Model(1))
        assertTrue("$outcome", outcome is ActionOutcome.Refused)
        assertEquals("app_blocked", (outcome as ActionOutcome.Refused).code)
    }

    /** \u5355\u6b65\u88ab\u5e94\u7528\u6743\u9650\u6321\u4f4f\u65f6,\u7ed3\u679c\u8981\u4ea4\u7ed9\u6a21\u578b\u7ee7\u7eed\u5224\u65ad,\u4e0d\u80fd\u628a\u6574\u6b21\u4efb\u52a1\u5f53\u6210\u5f02\u5e38\u7ed3\u675f\u3002 */
    @Test fun blockedToolResultReachesModelInsteadOfFailingTask() = runTest {
        var reads = 0
        val screen = object : ScreenPort by FakeScreen() {
            override val appAccess = AppAccessPolicy { AppAccessState(blocked = setOf("bank")) }
            override suspend fun checkAppAccess() { throw AppAccessDenied("app_blocked", "bank") }
            override suspend fun snapshot(): ScreenSnapshot { reads++; error("must not read") }
        }
        var calls = 0
        var toolResult: String? = null
        val model = object : ChatModel {
            override val capabilities = Capabilities(toolCalls = true, vision = false, contextTokens = 128_000, reasoning = false)
            override suspend fun complete(system: String, messages: List<Message>, tools: List<ToolSpec>): ModelReply {
                calls++
                if (calls == 1) {
                    return ModelReply(listOf(Part.ToolCall("c1", "phone_observe", "{}")), StopReason.ToolUse, null)
                }
                toolResult = messages.asReversed().flatMap { it.parts }.filterIsInstance<Part.ToolResult>()
                    .firstOrNull { it.callId == "c1" }?.content
                return answerReply("\u8fd9\u4e2a\u5e94\u7528\u5df2\u88ab\u4f60\u7981\u7528\uff0c\u65e0\u6cd5\u81ea\u52a8\u8bfb\u53d6\u3002")
            }
        }
        val end = AgentLoop(model, toolDispatcher(screen), "BASE", 10).run("\u770b\u770b\u94f6\u884c App")
        assertTrue("$end", end is TaskState.Succeeded)
        assertEquals(0, reads)
        assertEquals(2, calls)
        assertEquals(true, toolResult?.contains("\"error\":\"app_blocked\""))
        assertEquals(true, toolResult?.contains("disabled by the user"))
    }
}
