package com.orbit.assistant.core.run.record

import com.orbit.assistant.core.agent.AgentLoop
import com.orbit.assistant.core.agent.SystemPrompt
import com.orbit.assistant.core.prompt.PromptVersion
import com.orbit.assistant.core.testing.fakeModel
import com.orbit.assistant.core.tool.FakeScreen
import com.orbit.assistant.core.tool.ToolDispatcher
import com.orbit.assistant.core.cap.web.FakeWebPort
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import com.orbit.assistant.core.assembly.toolDispatcher

/**
 * \u8fd0\u884c\u8bb0\u5f55\u91cc\u8bb0\u4e0b\u672c\u4efb\u52a1\u63d0\u793a\u8bcd\u7684\u7248\u672c:\u6bcf\u7ec4\u90fd\u5c55\u5f00\u65f6\u53d1\u7ed9\u6a21\u578b\u7684\u7cfb\u7edf\u63d0\u793a\u8bcd\u52a0\u5de5\u5177\u5b9a\u4e49\u7684\u6458\u8981,
 * \u548c\u8fd9\u6b21\u5b9e\u9645\u5c55\u5f00\u4e86\u54ea\u51e0\u7ec4\u65e0\u5173(\u53ea\u6709\u624b\u673a\u65f6,\u5c55\u5f00\u4e86\u624b\u673a\u4e00\u7ec4\u540e\u770b\u5230\u7684\u5c31\u662f\u5b83)\u3002
 */
class PromptVersionRecordTest {
    private suspend fun run(tools: ToolDispatcher): Pair<String, String> {
        val events = mutableListOf<RunEvent>()
        val m = fakeModel("main") { call("phone_observe"); answer("\u597d\u4e86") }
        AgentLoop(m, tools, SystemPrompt.identity(), sink = object : RunSink {
            override fun event(e: RunEvent) { events += e }
        }).run("t")
        val r = m.requests.last()
        return events.filterIsInstance<RunEvent.PromptVersion>().single().hash to PromptVersion.of(r.system, r.tools)
    }

    @Test fun recordsHashOfWhatTheModelSaw() = runTest {
        val (phone, expected) = run(toolDispatcher(FakeScreen()))
        assertEquals(expected, phone)
        val (web, _) = run(toolDispatcher(FakeScreen(), web = FakeWebPort()))
        assertNotEquals(phone, web)
    }
}
