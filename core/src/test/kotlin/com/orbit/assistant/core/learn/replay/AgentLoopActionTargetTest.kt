package com.orbit.assistant.core.learn.replay

import com.orbit.assistant.core.agent.AgentLoop
import com.orbit.assistant.core.agent.FakeModel
import com.orbit.assistant.core.agent.SpeedFlags
import com.orbit.assistant.core.model.ModelReply
import com.orbit.assistant.core.model.Part
import com.orbit.assistant.core.model.StopReason
import com.orbit.assistant.core.run.record.RunEvent
import com.orbit.assistant.core.run.record.RunSink
import com.orbit.assistant.core.screen.uistate.ActionResult
import com.orbit.assistant.core.tool.FakeScreen
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import com.orbit.assistant.core.assembly.toolDispatcher

class AgentLoopActionTargetTest {
    private var seq = 0
    private fun call(name: String, args: String = "{}") = Part.ToolCall("a${++seq}", name, args)
    private fun reply(c: Part.ToolCall) = ModelReply(listOf(c), StopReason.ToolUse, null)

    private fun events(flags: SpeedFlags, result: ActionResult): List<RunEvent> {
        val screen = FakeScreen().also { it.result = result }
        val m = FakeModel(
            reply(call("phone_observe")),
            reply(call("phone_tap", """{"ref":"@e1","snapshotId":"snap1"}""")),
            com.orbit.assistant.core.testing.answerReply("\u597d\u4e86"),
        )
        val got = mutableListOf<RunEvent>()
        val sink = object : RunSink { override fun event(e: RunEvent) { got += e }; override fun media(mediaId: Int, png: ByteArray) {} }
        runBlocking { AgentLoop(m, toolDispatcher(screen), "BASE", sink = sink, confirmations = null, flags = flags).run("\u70b9\u641c\u7d22") }
        return got
    }

    @Test fun emitsActionTargetAfterWriteWhenReplayOn() {
        val t = events(SpeedFlags(replay = true), ActionResult.Ok(changed = true)).filterIsInstance<RunEvent.ActionTarget>().single()
        assertEquals("phone_tap", t.tool); assertEquals(2, t.step); assertTrue(t.effective)
        assertEquals(Selector("button", "\u641c\u7d22", "a:id/s", listOf(0, 0, 999, 100), 0, uniqueAtRecord = true), t.target)
        assertEquals("com.x", t.before.packageName)
        // \u548c\u540c\u4e00\u8c03\u7528\u7684\u5de5\u5177\u7ed3\u679c\u6309\u8c03\u7528 id \u914d\u5bf9
        val all = events(SpeedFlags(replay = true), ActionResult.Ok(changed = true))
        val at = all.filterIsInstance<RunEvent.ActionTarget>().single()
        assertTrue(at.callId != null)
        assertEquals(at.callId, all.filterIsInstance<RunEvent.ToolResult>().single { it.tool == "phone_tap" }.callId)
    }

    @Test fun ineffectiveWriteMarked() {
        assertFalse(events(SpeedFlags(replay = true), ActionResult.Ok(changed = false)).filterIsInstance<RunEvent.ActionTarget>().single().effective)
    }

    @Test fun nothingWhenReplayOff() {
        assertTrue(events(SpeedFlags.OFF, ActionResult.Ok(changed = true)).none { it is RunEvent.ActionTarget })
    }

    @Test fun batchSubStepsEmitActionTargetsAndFrames() {
        val m = FakeModel(
            reply(call("phone_observe")),
            reply(Part.ToolCall("b", "do_steps", """{"steps":[{"tool":"phone_tap","args":{"ref":"@e1","snapshotId":"p1"}},{"tool":"phone_back","args":{}},{"tool":"wait","args":{"seconds":0.2}}]}""")),
            com.orbit.assistant.core.testing.answerReply("\u597d\u4e86"),
        )
        val got = mutableListOf<RunEvent>()
        val shots = mutableListOf<Int>()
        val sink = object : RunSink { override fun event(e: RunEvent) { got += e }; override fun media(mediaId: Int, png: ByteArray) { shots += mediaId } }
        val screen = FakeScreen().also { it.result = ActionResult.Ok(changed = true) }
        runBlocking {
            AgentLoop(m, toolDispatcher(screen, recordFrames = true, inlineScreen = true), "BASE", sink = sink, confirmations = null,
                flags = SpeedFlags(replay = true, batchSteps = true, inlineScreen = true)).run("\u70b9\u641c\u7d22")
        }
        val targets = got.filterIsInstance<RunEvent.ActionTarget>().filter { it.source == "batch" }
        assertEquals(listOf("phone_tap", "phone_back"), targets.map { it.tool })
        assertEquals(listOf("b.1", "b.2"), targets.map { it.callId })
        assertEquals("\u641c\u7d22", targets[0].target!!.name)
        assertFalse(targets.any { it.incomplete })
        // \u754c\u9762\u53d8\u4e86\u7684\u5b50\u6b65\u5404\u5b58\u4e00\u5f20\u753b\u9762(wait \u6ca1\u6709\u5c4f\u5e55),\u5de5\u5177\u7ed3\u679c\u91cc\u5e26\u7f16\u53f7
        val subResults = got.filterIsInstance<RunEvent.ToolResult>().filter { it.source == "batch" }
        assertEquals(2, subResults.count { it.screenshotId != null })
        assertTrue(shots.containsAll(subResults.mapNotNull { it.screenshotId }))
        assertEquals(subResults.mapNotNull { it.screenshotId }, got.filterIsInstance<RunEvent.Media>().map { it.mediaId }.filter { it in subResults.mapNotNull { r -> r.screenshotId } })
    }
}
