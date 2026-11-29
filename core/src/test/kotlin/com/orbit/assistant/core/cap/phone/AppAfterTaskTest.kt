package com.orbit.assistant.core.cap.phone

import com.orbit.assistant.core.assembly.toolDispatcher
import com.orbit.assistant.core.model.Part
import com.orbit.assistant.core.tool.FakeScreen
import com.orbit.assistant.core.tool.execute
import com.orbit.assistant.core.screen.uistate.AfterTaskMarks
import com.orbit.assistant.core.screen.uistate.ScreenPort
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AppAfterTaskTest {
    private class MarkingScreen : ScreenPort by FakeScreen() {
        override val afterTask = AfterTaskMarks()
    }

    private fun call(args: String) = Part.ToolCall("c", "phone_app_after_task", args)
    private fun JsonObject.s(k: String) = this[k]?.jsonPrimitive?.content

    @Test fun marksAreRecordedPerCopyAndTheLastOneWins() = runTest {
        val screen = MarkingScreen()
        val d = toolDispatcher(screen)
        val first = d.execute(call("""{"package":"com.example.music","action":"keep","reason":"\u7528\u6237\u8981\u63a5\u7740\u542c"}""")).content
        assertEquals("true", first.s("ok"))
        assertNull(first.s("replaces"))
        d.execute(call("""{"package":"com.example.chat","action":"close","reason":"\u4e34\u65f6\u767b\u5f55","user":10}"""))
        val again = d.execute(call("""{"package":"com.example.music","action":"close","reason":"\u7528\u6237\u8bf4\u505a\u5b8c\u5c31\u5173"}""")).content
        assertEquals("keep", again.s("replaces"))
        assertEquals(listOf("com.example.chat@10", "com.example.music"), screen.afterTask.closeKeys())
        assertEquals(emptyList<String>(), screen.afterTask.keepKeys())
    }

    @Test fun badArgumentsAreRefused() = runTest {
        val d = toolDispatcher(MarkingScreen())
        assertEquals("invalid_arguments", d.execute(call("""{"package":"com.example.music","action":"pause","reason":"x"}""")).content.s("error"))
        assertEquals("invalid_arguments", d.execute(call("""{"package":"not a package","action":"keep","reason":"x"}""")).content.s("error"))
        assertEquals("invalid_arguments", d.execute(call("""{"package":"com.example.music","action":"keep"}""")).content.s("error"))
    }

    @Test fun screensWithoutAnEndOfTaskStepSaySo() = runTest {
        val r = toolDispatcher(FakeScreen()).execute(call("""{"package":"com.example.music","action":"keep","reason":"x"}""")).content
        assertEquals(AppAfterTask.AFTER_TASK_UNAVAILABLE, r.s("error"))
    }
}
