package com.orbit.assistant.core.action

import com.orbit.assistant.core.safety.gate.ConfirmationGate
import com.orbit.assistant.core.safety.guard.OperationGuards
import com.orbit.assistant.core.model.Part
import com.orbit.assistant.core.run.record.RunSink
import com.orbit.assistant.core.screen.uistate.UiElement
import com.orbit.assistant.core.tool.FakeScreen
import com.orbit.assistant.core.cap.web.SCRIPT_MAX_READS
import com.orbit.assistant.core.tool.ScriptWebPort
import com.orbit.assistant.core.tool.execute
import com.orbit.assistant.core.cap.web.FakeWebPort
import com.orbit.assistant.core.cap.web.ScriptRun
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import com.orbit.assistant.core.testing.WEB_SCRIPT_TOOL
import com.orbit.assistant.core.assembly.toolDispatcher

/** \u9875\u9762\u811a\u672c\u8f6e\u8be2\u4e00\u4e2a\u4e0d\u53d8\u7684\u9875\u9762:\u8bfb\u53ea\u5728\u8fd9\u6b21\u811a\u672c\u8c03\u7528\u91cc\u8ba1\u6570,\u6700\u591a\u63d0\u9192,\u4e0d\u53eb\u505c\u4efb\u52a1,\u4e5f\u4e0d\u5e26\u5230\u4e4b\u540e\u6a21\u578b\u7684\u8bfb\u4e0a\u3002 */
class ScriptReadsTest {
    @Test fun pollingAnUnchangedPageNeitherStopsTheTaskNorLeaks() = runTest {
        val web = FakeWebPort().apply { elements = listOf(UiElement("@e1", "button", "\u641c\u7d22", 540, 120, listOf(0, 0, 999, 100), "#go", true, false, false)) }
        val port = ScriptWebPort(web) { b ->
            repeat(SCRIPT_MAX_READS) { b.call("snapshot", JsonObject(emptyMap())) }
            ScriptRun.Done("\"done\"")
        }
        val tools = toolDispatcher(FakeScreen(), web = port)
        tools.execute(Part.ToolCall("n", "web_navigate", """{"url":"https://shop.example.com/"}"""))
        val guards = OperationGuards()
        val executor = ActionExecutor(tools, guards, ConfirmationGate(), gate = {}, recorder = ActionRecorder(RunSink.NONE))

        val script = executor.run(Part.ToolCall("s", WEB_SCRIPT_TOOL, """{"code":"poll"}"""), Origin.Model(1))
        assertTrue("$script", script is ActionOutcome.Ran)
        assertNull(guards.stop)
        val reads = (script as ActionOutcome.Ran).after.filter { it.code == "read_loop" }
        assertTrue("\u811a\u672c\u91cc\u7684\u91cd\u8bfb\u8981\u63d0\u9192", reads.isNotEmpty())
        // \u8bfb\u7684\u91cd\u590d(read_loop\u3001repeating_action)\u90fd\u53ea\u63d0\u9192
        assertTrue(script.verdicts.all { it.severity == com.orbit.assistant.core.safety.guard.Severity.Warn })

        // \u4e4b\u540e\u6a21\u578b\u81ea\u5df1\u8bfb\u540c\u4e00\u9875:\u6309\u4efb\u52a1\u7684\u8ba1\u6570\u4ece\u5934\u7b97,\u5934\u51e0\u6b21\u4e0d\u63d0\u9192
        val later = (2..5).map { executor.run(Part.ToolCall("m$it", "phone_list_elements", "{}"), Origin.Model(it)) as ActionOutcome.Ran }
        assertEquals(emptyList<String>(), later.flatMap { o -> o.verdicts.map { it.code } }.filter { it == "read_loop" })
        assertNull(guards.stop)
    }
}
