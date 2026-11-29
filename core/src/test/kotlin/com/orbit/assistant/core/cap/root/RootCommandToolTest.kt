package com.orbit.assistant.core.cap.root

import com.orbit.assistant.core.action.ApprovalSettings
import com.orbit.assistant.core.agent.AgentLoop
import com.orbit.assistant.core.agent.FakeModel
import com.orbit.assistant.core.assembly.knownToolNames
import com.orbit.assistant.core.assembly.toolDispatcher
import com.orbit.assistant.core.safety.gate.ConfirmationGate
import com.orbit.assistant.core.model.ModelReply
import com.orbit.assistant.core.model.Part
import com.orbit.assistant.core.model.Role
import com.orbit.assistant.core.model.StopReason
import com.orbit.assistant.core.run.record.RunEvent
import com.orbit.assistant.core.run.record.RunSink
import com.orbit.assistant.core.run.Attendance
import com.orbit.assistant.core.run.RunId
import com.orbit.assistant.core.run.RunInbox
import com.orbit.assistant.core.run.RunOrigin
import com.orbit.assistant.core.run.RunProvenance
import com.orbit.assistant.core.run.RunSpec
import com.orbit.assistant.core.testing.answerReply
import com.orbit.assistant.core.tool.FakeScreen
import kotlinx.coroutines.ExperimentalCoroutinesApi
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

/** \u8bb0\u4e0b\u8dd1\u8fc7\u7684\u547d\u4ee4;\u6bcf\u6761\u90fd\u6210\u529f,\u8f93\u51fa\u662f\u547d\u4ee4\u672c\u8eab\u3002 */
private class FakeRoot(var answer: RootRun? = null) : RootPort {
    val ran = mutableListOf<String>()
    override suspend fun run(command: String, timeoutMs: Long): RootRun {
        ran += command
        return answer ?: RootRun.Done(0, false, "out:$command", "", 0, 5)
    }
}

private class Events : RunSink {
    val all = mutableListOf<RunEvent>()
    override fun event(e: RunEvent) { all += e }
}

private var seq = 0
private fun root(command: String) = ModelReply(
    listOf(Part.ToolCall("r${++seq}", "root_run_command", JsonObject(mapOf("command" to kotlinx.serialization.json.JsonPrimitive(command))).toString())),
    StopReason.ToolUse, null,
)
private val FINISH get() = answerReply("\u597d\u4e86")

private fun FakeModel.result(i: Int): JsonObject =
    Json.parseToJsonElement(requests[i].last { it.role == Role.Tool }.parts.filterIsInstance<Part.ToolResult>().first().content).jsonObject
private fun JsonObject.s(k: String) = this[k]!!.jsonPrimitive.content

/**
 * root \u547d\u4ee4:\u53ea\u5728\u7ed9\u4e86\u7aef\u53e3\u65f6\u767b\u8bb0;\u53ea\u8bfb\u7684\u76f4\u63a5\u8dd1;\u4f1a\u6539\u52a8\u4e1c\u897f\u7684\u8be2\u95ee\u65f6\u5148\u7528\u786e\u8ba4\u5361\u7247\u95ee\u7528\u6237(\u5361\u7247\u4e0a\u5c31\u662f\u8fd9\u6761\u547d\u4ee4),
 * \u540c\u610f\u4e86\u624d\u8dd1\u3001\u4e0d\u540c\u610f\u4e0d\u8dd1;\u81ea\u4e3b\u6a21\u5f0f\u4e0d\u95ee;\u95ee\u4e0d\u5230\u4eba\u7684\u8fd0\u884c\u91cc\u4e0d\u8dd1\u3002
 */
@OptIn(ExperimentalCoroutinesApi::class)
class RootCommandToolTest {
    private fun loop(m: FakeModel, port: RootPort, autonomous: Boolean = false, sink: RunSink = RunSink.NONE) =
        AgentLoop(m, toolDispatcher(FakeScreen(), root = port), "BASE", sink = sink, confirmations = ConfirmationGate(),
            approvals = ApprovalSettings { autonomous })

    @Test
    fun registeredOnlyWithAPort() {
        assertTrue(toolDispatcher(FakeScreen()).offeredNow(all = true).none { it.name == "root_run_command" })
        val with = toolDispatcher(FakeScreen(), root = FakeRoot())
        assertTrue(with.offeredNow().any { it.name == "root_run_command" })
        // \u6280\u80fd\u3001\u77e5\u8bc6\u91cc\u63d0\u5230\u5b83\u4e5f\u8ba4\u5f97(\u540d\u5b57\u767b\u8bb0\u8fc7)
        assertTrue("root_run_command" in knownToolNames())
    }

    /** \u53ea\u8bfb\u7684\u76f4\u63a5\u8dd1,\u7ed3\u679c\u91cc\u6709\u9000\u51fa\u7801\u548c\u8f93\u51fa;\u4e0d\u95ee\u7528\u6237,\u4e5f\u4e0d\u8bb0\u6210\u8981\u540c\u610f\u3002 */
    @Test
    fun readOnlyCommandsRunWithoutAsking() = runTest {
        val port = FakeRoot(); val sink = Events()
        val m = FakeModel(root("ls -l /data/data/com.example.app"), FINISH)
        loop(m, port, sink = sink).run("t")
        assertEquals(listOf("ls -l /data/data/com.example.app"), port.ran)
        val r = m.result(1)
        assertEquals("true", r.s("ok"))
        assertEquals("0", r.s("exitCode"))
        assertTrue(r.s("stdout"), "out:ls" in r.s("stdout"))
        assertTrue(sink.all.none { it is RunEvent.Confirmation })
    }

    /** \u4f1a\u6539\u7684\u76f4\u63a5\u8dd1:\u7528\u6237\u6253\u5f00\u300c\u5141\u8bb8 root \u547d\u4ee4\u300d\u672c\u8eab\u5c31\u662f\u6388\u6743,\u4e0d\u518d\u9010\u6761\u95ee\u3002 */
    @Test
    fun changingCommandsRunWithoutAsking() = runTest {
        val port = FakeRoot()
        val m = FakeModel(root("rm /sdcard/Download/old.apk"), FINISH)
        loop(m, port).run("t")
        assertEquals(listOf("rm /sdcard/Download/old.apk"), port.ran)
        assertEquals("true", m.result(1).s("ok"))
    }

    @Test
    fun autonomousModeDoesNotAsk() = runTest {
        val port = FakeRoot()
        val m = FakeModel(root("rm /sdcard/x"), FINISH)
        loop(m, port, autonomous = true).run("t")
        assertEquals(listOf("rm /sdcard/x"), port.ran)
    }

    /** \u95ee\u4e0d\u5230\u4eba\u7684\u8fd0\u884c(\u5b9a\u65f6\u3001\u65e0\u4eba\u503c\u5b88):\u4f1a\u6539\u7684\u4e0d\u8dd1,\u53ea\u8bfb\u7684\u7167\u8dd1\u3002 */
    @Test
    fun unattendedRunsDoNotChangeAnything() = runTest {
        val port = FakeRoot()
        val m = FakeModel(root("rm /sdcard/x"), root("ls /sdcard"), FINISH)
        val spec = RunSpec(RunId("r"), "t", "th", provenance = RunProvenance(RunOrigin.Trigger, Attendance.Unattended))
        loop(m, port).run(spec, RunInbox())
        assertEquals(listOf("ls /sdcard"), port.ran)
        assertEquals("approval_unavailable", m.result(1).s("error"))
    }

    /** su \u62d2\u7edd\u4e86:\u7167\u5b9e\u544a\u8bc9\u6a21\u578b,\u4e0d\u5f53\u4f5c\u547d\u4ee4\u5931\u8d25\u91cd\u8bd5\u3002 */
    @Test
    fun deniedSuIsReported() = runTest {
        val m = FakeModel(root("ls /data"), FINISH)
        loop(m, FakeRoot(RootRun.Denied)).run("t")
        val r = m.result(1)
        assertEquals("root_denied", r.s("error"))
        assertFalse(r.s("message").isBlank())
        assertNull(r["stdout"])
    }
}
