package com.orbit.assistant.core.agent

import com.orbit.assistant.core.tool.execute
import com.orbit.assistant.core.safety.guard.OperationGuards
import com.orbit.assistant.core.safety.guard.GuardVerdict
import com.orbit.assistant.core.action.ActionExecutor
import com.orbit.assistant.core.action.ActionOutcome
import com.orbit.assistant.core.action.ActionRecorder
import com.orbit.assistant.core.action.Origin
import com.orbit.assistant.core.action.execution
import com.orbit.assistant.core.model.ModelReply
import com.orbit.assistant.core.model.Part
import com.orbit.assistant.core.model.Role
import com.orbit.assistant.core.model.StopReason
import com.orbit.assistant.core.run.record.RunEvent
import com.orbit.assistant.core.run.record.RunSink
import com.orbit.assistant.core.screen.uistate.UiElement
import com.orbit.assistant.core.tool.FakeScreen
import com.orbit.assistant.core.tool.ScriptWebPort
import com.orbit.assistant.core.tool.ToolDispatcher
import com.orbit.assistant.core.cap.web.FakeWebPort
import com.orbit.assistant.core.cap.web.ScriptRun
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import com.orbit.assistant.core.testing.WEB_SCRIPT_TOOL
import com.orbit.assistant.core.assembly.toolDispatcher

class ScriptStepsTest {
    private val events = mutableListOf<RunEvent>()
    private val sink = object : RunSink { override fun event(e: RunEvent) { events += e } }
    private var gates = 0

    private fun shop() = FakeWebPort().apply {
        elements = listOf(
            UiElement("@e1", "button", "\u641c\u7d22", 540, 120, listOf(0, 0, 999, 100), "#go", true, false, false),
            UiElement("@e2", "button", "\u63d0\u4ea4\u8ba2\u5355", 540, 600, listOf(0, 200, 999, 300), "#order", true, false, false),
        )
    }

    private suspend fun onWeb(web: FakeWebPort) = toolDispatcher(FakeScreen(), web = ScriptWebPort(web)).also {
        it.execute(Part.ToolCall("n", "web_navigate", """{"url":"https://shop.example.com/"}"""))
    }

    /** \u9875\u9762\u811a\u672c\u7684\u5b50\u6b65:\u7ecf\u6267\u884c\u5165\u53e3,\u6765\u6e90\u4e3a Script;\u5b88\u536b\u7ed3\u8bba\u6512\u4e0b\u6765\u4f9b\u65ad\u8a00\u3002 */
    private class Steps(val executor: ActionExecutor, val step: Int) {
        val verdicts = mutableListOf<GuardVerdict>()
        suspend fun run(call: Part.ToolCall) = executor.run(call, Origin.Script(step)).also { o ->
            verdicts += o.before
            if (o is ActionOutcome.Ran) verdicts += o.after
        }.execution()
    }

    private fun steps(d: ToolDispatcher, guards: OperationGuards = OperationGuards()) =
        Steps(ActionExecutor(d, guards, com.orbit.assistant.core.safety.gate.ConfirmationGate(), gate = { gates++ }, recorder = ActionRecorder(sink)), step = 4)

    @Test fun ordinaryActionRunsAndIsRecordedAsScriptStep() = runTest {
        val web = shop()
        val d = onWeb(web)
        val s = steps(d)
        val snap = s.run(Part.ToolCall("c1.1", "web_list_elements", "{}")).content
        val sid = snap["snapshotId"]!!.jsonPrimitive.content
        val tap = s.run(Part.ToolCall("c1.2", "web_tap", """{"ref":"@e1","snapshotId":"$sid"}""")).content
        assertEquals(JsonPrimitive(true), tap["ok"])
        assertEquals(1, gates) // \u53ea\u6709\u5199\u64cd\u4f5c\u8fc7\u9501\u5c4f\u5173\u5361
        assertTrue(web.calls.any { it.startsWith("tapRef @e1") })
        val results = events.filterIsInstance<RunEvent.ToolResult>()
        assertEquals(listOf("script", "script"), results.map { it.source })
        assertEquals(listOf("c1.1", "c1.2"), results.map { it.callId })
        assertEquals(listOf(4, 4), results.map { it.step })
    }

    @Test fun irreversibleActionIsNotRun() = runTest {
        val web = shop()
        val d = onWeb(web)
        val s = steps(d)
        val sid = s.run(Part.ToolCall("c1.1", "web_list_elements", "{}")).content["snapshotId"]!!.jsonPrimitive.content
        val r = s.run(Part.ToolCall("c1.2", "web_tap", """{"ref":"@e2","snapshotId":"$sid"}""")).content
        assertEquals("confirmation_required", r["error"]!!.jsonPrimitive.content)
        assertEquals(JsonPrimitive(false), r["executed"])
        assertFalse(web.calls.any { it.startsWith("tapRef") })
        assertEquals(1, gates) // \u5148\u8fc7\u5173\u5361\u518d\u6309\u6b64\u523b\u7684\u5c4f\u5e55\u5224
        assertEquals("required", events.filterIsInstance<RunEvent.Confirmation>().single().decision)
        assertEquals(1, events.filterIsInstance<RunEvent.ToolResult>().size) // \u6ca1\u6267\u884c\u7684\u4e0d\u8bb0\u6210\u5de5\u5177\u7ed3\u679c
    }

    @Test fun startedActionFinishesAndIsRecordedEvenIfCancelled() = runTest {
        val web = shop()
        val slow = object : com.orbit.assistant.core.cap.web.WebPort by web {
            override suspend fun tapRef(ref: String, snapshotId: String): com.orbit.assistant.core.screen.uistate.ActionResult {
                kotlinx.coroutines.delay(5_000); return web.tapRef(ref, snapshotId)
            }
        }
        val d = toolDispatcher(FakeScreen(), web = slow)
        d.execute(Part.ToolCall("n", "web_navigate", """{"url":"https://shop.example.com/"}"""))
        val s = steps(d)
        val sid = s.run(Part.ToolCall("c1.1", "web_list_elements", "{}")).content["snapshotId"]!!.jsonPrimitive.content
        val job = launch { s.run(Part.ToolCall("c1.2", "web_tap", """{"ref":"@e1","snapshotId":"$sid"}""")) }
        kotlinx.coroutines.delay(1_000)
        job.cancel() // \u811a\u672c\u8d85\u65f6\u3001\u4efb\u52a1\u53d6\u6d88:\u52a8\u4f5c\u5df2\u7ecf\u5f00\u59cb
        job.join()
        assertTrue(web.calls.any { it.startsWith("tapRef @e1") })
        assertEquals(listOf("c1.1", "c1.2"), events.filterIsInstance<RunEvent.ToolResult>().map { it.callId })
    }

    @Test fun repeatedScriptActionsAreNotStoppedByTheirSignature() = runTest {
        val d = onWeb(shop())
        val g = OperationGuards()
        val s = steps(d, g)
        // \u540c\u4e00\u4e2a\u52a8\u4f5c\u53cd\u590d\u6267\u884c\u4e0d\u56e0\u7b7e\u540d\u76f8\u540c\u800c\u53eb\u505c
        var last: JsonObject? = null
        repeat(14) { last = s.run(Part.ToolCall("c1.$it", "web_tap", """{"x":500,"y":50}""")).content }
        assertTrue(last!!["error"]?.jsonPrimitive?.content != "guard_stopped")
    }

    @Test fun loopRunsScriptActionsThroughTheGate() = runTest {
        val web = shop()
        val port = ScriptWebPort(web) { b ->
            b.call("snapshot", JsonObject(emptyMap()))
            b.call("tap", buildJsonObject { put("ref", "@e1") })
            b.call("snapshot", JsonObject(emptyMap()))
            b.call("tap", buildJsonObject { put("ref", "@e2") })
            ScriptRun.Done("\"unreachable\"")
        }
        val model = FakeModel(
            ModelReply(listOf(Part.ToolCall("a", "web_navigate", """{"url":"https://shop.example.com/"}""")), StopReason.ToolUse, null),
            ModelReply(listOf(Part.ToolCall("b", WEB_SCRIPT_TOOL, """{"code":"await orbit.tap('@e2')"}""")), StopReason.ToolUse, null),
            com.orbit.assistant.core.testing.answerReply("ok"),
        )
        AgentLoop(model, toolDispatcher(FakeScreen(), web = port), "BASE", sink = sink).run("\u641c\u4e00\u4e0b\u518d\u53d1")
        assertEquals(1, web.calls.count { it.startsWith("tapRef") })
        val scripted = events.filterIsInstance<RunEvent.ToolResult>().filter { it.source == "script" }
        assertEquals(listOf("b.1", "b.2", "b.3"), scripted.map { it.callId })
        assertTrue(events.any { it is RunEvent.Confirmation })
        val result = model.requests[2].last { it.role == Role.Tool }.parts.filterIsInstance<Part.ToolResult>().single()
        val o = Json.parseToJsonElement(result.content).jsonObject
        assertEquals("confirmation_required", o["error"]!!.jsonPrimitive.content)
        // \u6574\u4e2a\u811a\u672c\u8c03\u7528\u672c\u8eab\u4e5f\u7167\u5e38\u8bb0\u4e00\u6761
        assertTrue(events.filterIsInstance<RunEvent.ToolResult>().any { it.tool == WEB_SCRIPT_TOOL && it.callId == "b" && it.source == "model" })
    }
}
