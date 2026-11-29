package com.orbit.assistant.core.screen.uistate

import com.orbit.assistant.core.assembly.toolDispatcher
import com.orbit.assistant.core.model.Part
import com.orbit.assistant.core.prompt.Feedback
import com.orbit.assistant.core.tool.FakeScreen
import com.orbit.assistant.core.screen.vision.JvmTestImageOps
import com.orbit.assistant.core.screen.vision.VisionService
import com.orbit.assistant.core.screen.vision.says
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** \u6811\u4e0d\u591f\u7528\u3001\u5c4f\u4e0a\u6587\u5b57\u4e5f\u8bfb\u4e0d\u5230\u65f6,\u8bfb\u5c4f\u7ed3\u679c\u8981\u8bf4\u4e3a\u4ec0\u4e48(ocr),\u63d0\u793a\u8981\u6307\u5411\u770b\u56fe\u627e\u3002 */
class OcrStatusTest {
    private class Screen(
        val ocr: suspend () -> List<VisibleTextLine>?,
        val changing: Boolean = false,
        val unreadableApp: String? = null,
    ) : ScreenPort by FakeScreen() {
        // \u4e00\u4e2a\u6ca1\u540d\u5b57\u7684\u8282\u70b9:App \u81ea\u5df1\u753b\u754c\u9762
        override suspend fun snapshot() = ScreenSnapshot("p1", "com.example", emptyList(), 1080, 2400,
            changedDuringRead = changing, unreadableApp = unreadableApp)
        override suspend fun peek() = snapshot()
        override suspend fun readVisibleText() = ocr()
        override suspend fun screenshotPng(): ByteArray = JvmTestImageOps.encode(108, 240) { _, _ -> 128 }
    }

    private fun JsonObject.s(k: String) = this[k]?.jsonPrimitive?.content

    private suspend fun observe(screen: ScreenPort, vision: Boolean = false) =
        toolDispatcher(screen, vision = if (vision) VisionService(says(), JvmTestImageOps) else null)
            .executeRead(Part.ToolCall("o", "phone_observe", "{}")).content

    @Test fun emptyOcrIsReportedWithFindVisuallyAdvice() = runTest {
        val r = observe(Screen({ emptyList() }), vision = true)
        assertEquals("unusable", r.s("treeQuality"))
        assertEquals("empty", r.s("ocr"))
        assertEquals(Feedback.format("tree_poor.no_text.visual", "ocr" to "empty"), r.s("hint"))
        // \u6ca1\u914d\u770b\u56fe\u6a21\u578b\u65f6\u4e0d\u63d0\u770b\u56fe\u5de5\u5177
        val plain = observe(Screen({ emptyList() }))
        assertEquals(Feedback.format("tree_poor.no_text", "ocr" to "empty"), plain.s("hint"))
    }

    @Test fun unreadableWindowStillLeadsToVisualFallback() = runTest {
        val r = observe(Screen({ emptyList() }, unreadableApp = "com.example"), vision = true)
        assertEquals("false", r.s("readable"))
        assertEquals("unusable", r.s("treeQuality"))
        val visual = Feedback.format("tree_poor.no_text.visual", "ocr" to "empty")
        assertEquals(Feedback.format("unreadable_window.fallback", "app" to "com.example", "fallback" to visual), r.s("hint"))
        assertTrue(r.s("hint")!!.contains("do not launch it again"))
        assertFalse(r.s("hint")!!.contains("press back"))
    }

    @Test fun eachReasonForNoTextIsNamed() = runTest {
        assertEquals("unavailable", observe(Screen({ null })).s("ocr"))
        assertEquals("failed", observe(Screen({ throw IllegalStateException("recognizer") })).s("ocr"))
        assertEquals("illegible", observe(Screen({ listOf(VisibleTextLine("・・・", listOf(0, 0, 100, 40))) })).s("ocr"))
        assertEquals("timeout", observe(Screen({ delay(60_000); emptyList() })).s("ocr"))
    }

    @Test fun textIsReadEvenWhenTheTreeChangedDuringTheRead() = runTest {
        val r = observe(Screen({ listOf(VisibleTextLine("\u660e\u5929\u89c1", listOf(200, 150, 500, 190))) }, changing = true))
        assertEquals(listOf("\u660e\u5929\u89c1"), r["visibleText"]!!.jsonArray.map { (it as JsonObject).s("text") })
        assertFalse("ocr" in r)
        assertTrue(r.s("hint")!!.startsWith(Feedback["tree_poor"]))
    }
}
