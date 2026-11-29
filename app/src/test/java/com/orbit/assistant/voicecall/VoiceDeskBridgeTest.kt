package com.orbit.assistant.voicecall

import com.orbit.assistant.frontdesk.AnyWords
import com.orbit.assistant.calls.VolcRealtimeProtocol
import com.orbit.assistant.core.agent.FailKind
import com.orbit.assistant.core.agent.TaskState
import com.orbit.assistant.core.frontdesk.DeskEvent
import com.orbit.assistant.core.frontdesk.DeskLedger
import com.orbit.assistant.core.frontdesk.DeskReport
import com.orbit.assistant.core.frontdesk.DeskSurface
import com.orbit.assistant.core.frontdesk.DeskToolExecutor
import com.orbit.assistant.core.frontdesk.DeskTools
import com.orbit.assistant.core.frontdesk.FrontDesk
import com.orbit.assistant.core.frontdesk.ReportPolicy
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class VoiceDeskBridgeTest {
    private class Rig(scope: CoroutineScope, clock: () -> Long) {
        val port = FakeDeskPort()
        val sink = FakeDeskSink()
        val realtime = FakeDeskRealtime()
        var live: FakeDeskRealtime? = realtime
        val ledger = DeskLedger()
        val desk = FrontDesk("p", scope, port, ledger, ReportPolicy(clock), sink)
        val executor = DeskToolExecutor(port, ledger, AnyWords, clock, "p") { desk.track(it.taskId, it.title) }
        val bridge = VoiceDeskBridge(desk, executor, { live }, { report -> "${report.title}:${report.event::class.simpleName}" })
        val attachment = bridge.attach()
    }

    private fun TestScope.rig() = Rig(backgroundScope) { currentTime }

    private fun dispatch(words: String, note: String? = null) = buildJsonObject {
        put("words", words)
        put("title", words.take(8))
        note?.let { put("note", it) }
    }

    private fun JsonObject.status() = getValue("status").jsonPrimitive.content

    @Test fun dispatchReturnsImmediately() = runTest {
        val r = rig()
        r.bridge.onFunctionCall("c1", DeskTools.DISPATCH, dispatch("\u5e2e\u6211\u8ba2\u660e\u665a\u7684\u65e5\u6599"))
        // \u5de5\u5177\u7ed3\u679c\u5728\u6d3e\u5355\u8fd4\u56de\u540e\u9a6c\u4e0a\u56de\u7ed9\u4f1a\u8bdd,\u4efb\u52a1\u8fd8\u5728\u8dd1\u3002
        val (callId, result) = r.realtime.toolResults.single()
        assertEquals("c1", callId)
        assertEquals("started", result.status())
        assertEquals("t1", result.getValue("task_id").jsonPrimitive.content)
        assertTrue(r.port.states.getValue("t1").value is TaskState.Running)
    }

    @Test fun twoTasksCanRunTogether() = runTest {
        val r = rig()
        r.bridge.onFunctionCall("c1", DeskTools.DISPATCH, dispatch("\u5e2e\u6211\u8ba2\u660e\u665a\u7684\u65e5\u6599"))
        r.bridge.onFunctionCall("c2", DeskTools.DISPATCH, dispatch("\u518d\u67e5\u4e00\u4e0b\u660e\u5929\u7684\u5929\u6c14"))
        assertEquals(listOf("started", "started"), r.realtime.toolResults.map { it.second.status() })
        assertEquals(2, r.port.dispatched.size)
    }

    @Test fun needsAnswerIsSpokenAndAnswerRelayed() = runTest {
        val r = rig()
        r.bridge.onFunctionCall("c1", DeskTools.DISPATCH, dispatch("\u5e2e\u6211\u8ba2\u660e\u665a\u7684\u65e5\u6599"))
        runCurrent()
        val before = r.realtime.notices.size
        r.port.states.getValue("t1").value = TaskState.WaitingInput("\u8981\u51e0\u70b9?")
        runCurrent()
        assertEquals(listOf("\u5e2e\u6211\u8ba2\u660e\u665a\u7684\u65e5\u6599:NeedsAnswer"), r.realtime.notices.drop(before))
        r.bridge.onFunctionCall("c2", DeskTools.ANSWER, buildJsonObject { put("task_id", "t1"); put("words", "\u4e03\u70b9") })
        assertEquals(listOf("t1" to "\u4e03\u70b9"), r.port.answers)
        assertEquals("ok", r.realtime.toolResults.last().second.status())
    }

    @Test fun terminalSpokenOnce() = runTest {
        val r = rig()
        r.bridge.onFunctionCall("c1", DeskTools.DISPATCH, dispatch("\u5e2e\u6211\u8ba2\u660e\u665a\u7684\u65e5\u6599"))
        runCurrent()
        val flow = r.port.states.getValue("t1")
        flow.value = TaskState.Succeeded("\u8ba2\u597d\u4e86\u4e03\u70b9")
        runCurrent()
        flow.value = TaskState.Succeeded("\u8ba2\u597d\u4e86\u4e03\u70b9", verified = false)
        runCurrent()
        assertEquals(1, r.realtime.notices.count { it.endsWith("Succeeded") })
        assertTrue(r.sink.recorded.isEmpty())
    }

    @Test fun hangupFallsBackToSink() = runTest {
        val r = rig()
        r.bridge.onFunctionCall("c1", DeskTools.DISPATCH, dispatch("\u5e2e\u6211\u8ba2\u660e\u665a\u7684\u65e5\u6599"))
        runCurrent()
        val spoken = r.realtime.notices.size
        r.live = null // \u6302\u65ad\u4e86:\u4f1a\u8bdd\u5df2\u7ecf\u4e0d\u5728
        r.port.states.getValue("t1").value = TaskState.Failed("\u6ca1\u4f4d\u5b50\u4e86", FailKind.Model)
        runCurrent()
        assertEquals(spoken, r.realtime.notices.size)
        val (conversation, report) = r.sink.recorded.single()
        assertEquals("p", conversation)
        assertTrue(report.event is DeskEvent.Failed)
    }

    @Test fun realtimeDispatchNoteIsTruncatedWordsNever() = runTest {
        val r = rig()
        r.bridge.onFunctionCall("c1", DeskTools.DISPATCH, dispatch("\u5e2e\u6211\u8ba2\u660e\u665a\u7684\u65e5\u6599", note = "\u5907".repeat(300)))
        assertEquals(VolcRealtimeProtocol.MAX_FUNCTION_ARGUMENT_CHARS, r.port.dispatched.single().second.length)

        val long = "\u5b57".repeat(VolcRealtimeProtocol.MAX_UTTERANCE_CHARS + 1)
        r.bridge.onFunctionCall("c2", DeskTools.DISPATCH, dispatch(long))
        assertEquals(1, r.port.dispatched.size)
        assertEquals(
            buildJsonObject { put("status", "rejected"); put("reason", "words_too_long") },
            r.realtime.toolResults.last().second,
        )
    }

    @Test fun detachedBridgeLeavesReportsToTheSink() = runTest {
        val r = rig()
        r.bridge.onFunctionCall("c1", DeskTools.DISPATCH, dispatch("\u5e2e\u6211\u8ba2\u660e\u665a\u7684\u65e5\u6599"))
        runCurrent()
        r.attachment.close()
        r.port.states.getValue("t1").value = TaskState.Succeeded("\u8ba2\u597d\u4e86")
        runCurrent()
        assertEquals(DeskReport(DeskEvent.Succeeded("t1", "\u8ba2\u597d\u4e86"), "\u5e2e\u6211\u8ba2\u660e\u665a\u7684\u65e5\u6599".take(8)), r.sink.recorded.single().second)
    }

    @Test fun noticeCutOffGoesToTheSinkNotSpokenAgain() = runTest {
        val r = rig()
        r.realtime.endsAtOnce = false
        r.bridge.onFunctionCall("c1", DeskTools.DISPATCH, dispatch("\u5e2e\u6211\u8ba2\u660e\u665a\u7684\u65e5\u6599"))
        runCurrent()
        // \u5f00\u5de5\u90a3\u6761\u8bf4\u5b8c
        r.realtime.endNotice(spoken = true)
        runCurrent()
        val before = r.realtime.notices.size
        r.port.states.getValue("t1").value = TaskState.WaitingInput("\u8981\u51e0\u70b9?")
        runCurrent()
        r.port.states.getValue("t1").value = TaskState.Succeeded("\u8ba2\u597d\u4e86\u4e03\u70b9")
        runCurrent()
        // \u540c\u4e00\u65f6\u523b\u53ea\u8bf4\u4e00\u6761:\u8981\u95ee\u7684\u90a3\u6761\u6ca1\u8bf4\u5b8c,\u529e\u597d\u4e86\u90a3\u6761\u4e0d\u4ea4\u51fa\u53bb
        assertEquals(before + 1, r.realtime.notices.size)
        r.realtime.endNotice(spoken = false)
        runCurrent()
        // \u88ab\u6253\u65ad\u7684\u90a3\u6761\u5199\u56de\u4f1a\u8bdd,\u4e0d\u518d\u5ff5;\u4e0b\u4e00\u6761\u7167\u5e38\u4ea4\u7ed9\u901a\u8bdd
        assertTrue(r.sink.recorded.single().second.event is DeskEvent.NeedsAnswer)
        assertEquals(before + 2, r.realtime.notices.size)
        r.realtime.endNotice(spoken = true)
        runCurrent()
        assertEquals(1, r.sink.recorded.size)
    }

    // \u901a\u8bdd\u7ed3\u675f(\u9875\u9762\u85cf\u7740\u4e5f\u4e00\u6837):\u901a\u8bdd\u677e\u5f00\u524d\u53f0,\u804a\u5929\u9875\u63a5\u56de\u6765,\u4e4b\u540e\u7684\u6c47\u62a5\u7ed9\u804a\u5929\u9875\u8bf4,\u4e0d\u843d\u5230\u515c\u5e95\u3002
    // \u5931\u8d25\u65f6\u4e5f\u677e\u5f00;\u7528\u6237\u91cd\u8bd5\u8fde\u4e0a\u540e\u518d\u63a5\u56de\u901a\u8bdd\u3002
    @Test fun anEndedCallReleasesTheDeskForTheChat() = runTest {
        val r = rig()
        r.attachment.close()
        val state = MutableStateFlow<VoiceCallState>(VoiceCallState.Connecting)
        val live = backgroundScope.launch(start = CoroutineStart.UNDISPATCHED) { r.bridge.attachWhileLive(state) }
        assertSame(r.bridge, r.desk.attached.value)
        state.value = VoiceCallState.Failed(VoiceCallError.Disconnected, 1)
        runCurrent()
        assertNull(r.desk.attached.value)
        state.value = VoiceCallState.Active(0)
        runCurrent()
        assertSame(r.bridge, r.desk.attached.value)

        state.value = VoiceCallState.Ended(EndReason.Notification)
        runCurrent()
        assertTrue(live.isCompleted)
        assertNull(r.desk.attached.value)
        val chat = mutableListOf<String>()
        r.desk.attach(object : DeskSurface {
            override suspend fun deliver(report: DeskReport): Boolean { chat += report.event.taskId; return true }
        })
        r.executor.execute(DeskTools.DISPATCH, dispatch("\u5e2e\u6211\u8ba2\u660e\u665a\u7684\u65e5\u6599"))
        runCurrent()
        r.port.states.getValue("t1").value = TaskState.Succeeded("\u8ba2\u597d\u4e86")
        runCurrent()
        assertEquals(listOf("t1", "t1"), chat)
        assertTrue(r.sink.recorded.isEmpty())
    }
}
