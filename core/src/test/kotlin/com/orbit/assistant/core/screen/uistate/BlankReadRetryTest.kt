package com.orbit.assistant.core.screen.uistate

import com.orbit.assistant.core.assembly.toolDispatcher
import com.orbit.assistant.core.model.Part
import com.orbit.assistant.core.tool.FakeScreen
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * \u4e00\u6b21\u5c31\u8bfb\u5230\u7a7a\u6811\u65f6\u8981\u518d\u8bfb\u4e00\u6b21(\u7a97\u53e3\u521a\u5207\u8d70\u3001\u6b63\u5728\u91cd\u7ed8\u3001\u65e0\u969c\u788d\u8fd8\u6ca1\u5410\u51fa\u8282\u70b9\u90fd\u4f1a\u8ba9\u8fd9\u4e00\u5c4f\u6682\u65f6\u662f\u7a7a\u7684);
 * \u4e24\u6b21\u90fd\u7a7a\u624d\u5224\u4e0d\u53ef\u7528,\u514d\u5f97\u77ac\u65f6\u8bfb\u4e0d\u5230\u5c31\u628a\u6574\u5c4f\u5224\u6b7b\u3001\u628a\u6a21\u578b\u8d76\u53bb\u6574\u9875 OCR\u3002
 */
class BlankReadRetryTest {
    /** [blankFirst] \u4e3a\u771f:\u7b2c\u4e00\u6b21\u8bfb\u662f\u7a7a\u6811,\u4e4b\u540e\u6b63\u5e38;[blankAlways] \u4e3a\u771f:\u4e00\u76f4\u662f\u7a7a\u6811;[unreadable] \u975e\u7a7a:\u7a97\u53e3\u8bfb\u4e0d\u5230\u3002 */
    private class FlickerScreen(private val blankFirst: Boolean, private val blankAlways: Boolean = false, private val unreadable: String? = null) : ScreenPort by FakeScreen() {
        var snapshots = 0
        override suspend fun snapshot(): ScreenSnapshot {
            val n = ++snapshots
            val empty = blankAlways || (blankFirst && n == 1)
            val els = if (empty) emptyList() else (1..8).map { i ->
                UiElement("@e$i", "TextView", "\u7b2c${i}\u884c", 0, 0, listOf(50, 100 + i * 60, 950, 150 + i * 60), null, true, false, false)
            }
            return ScreenSnapshot("s$n", "com.example", els, 1080, 2400, unreadableApp = unreadable)
        }
        override suspend fun peek() = snapshot()
    }

    private fun JsonObject.s(k: String) = this[k]?.jsonPrimitive?.content

    @Test fun blankReadIsRetriedOnceAndThenTrusted() = runTest {
        val s = FlickerScreen(blankFirst = true)
        val r = toolDispatcher(s).executeRead(Part.ToolCall("o", "phone_observe", "{}"))
        assertEquals(2, s.snapshots)
        // \u7b2c\u4e8c\u6b21\u8bfb\u5230\u7684\u90a3\u4e00\u5c4f\u662f\u6309 ref \u80fd\u529e\u4e8b\u7684:\u4e0d\u5199 treeQuality,\u4e5f\u4e0d\u8ba9\u6a21\u578b\u6539\u8d70 OCR
        assertNull(r.content.s("treeQuality"))
        assertNull(r.content.s("imageReason"))
    }

    @Test fun stillBlankAfterRetryIsUnusable() = runTest {
        val s = FlickerScreen(blankFirst = true, blankAlways = true)
        val r = toolDispatcher(s).executeRead(Part.ToolCall("o", "phone_observe", "{}"))
        assertEquals(2, s.snapshots)
        assertEquals("unusable", r.content.s("treeQuality"))
    }

    @Test fun readableFirstReadIsNotReadTwice() = runTest {
        val s = FlickerScreen(blankFirst = false)
        toolDispatcher(s).executeRead(Part.ToolCall("o", "phone_observe", "{}"))
        assertEquals(1, s.snapshots)
    }

    /** \u7a97\u53e3\u8bfb\u4e0d\u5230\u662f\u6301\u7eed\u7684(\u670d\u52a1/\u6743\u9650\u5c42\u9762),\u4e0d\u662f\u8282\u70b9\u8fd8\u6ca1\u5410\u51fa\u6765:\u4e0d\u91cd\u8bd5,\u4e00\u6b21\u5c31\u6309\u539f\u5224\u636e\u5224\u4e0d\u53ef\u7528\u3002 */
    @Test fun unreadableWindowIsNotRetried() = runTest {
        val s = FlickerScreen(blankFirst = true, unreadable = "com.example.slow")
        val r = toolDispatcher(s).executeRead(Part.ToolCall("o", "phone_observe", "{}"))
        assertEquals(1, s.snapshots)
        assertEquals("unusable", r.content.s("treeQuality"))
    }
}
