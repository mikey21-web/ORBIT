package com.orbit.assistant.core.screen.uistate

import com.orbit.assistant.core.assembly.toolDispatcher
import com.orbit.assistant.core.model.Part
import com.orbit.assistant.core.tool.FakeScreen
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VisibleTextTest {
    @Test fun keepsOnlyVisibleTextMissingFromTreeAndNeverReturnsPasswordField() {
        val screen = ScreenSnapshot("p1", "com.example", listOf(
            UiElement("@e1", "TextView", "\u641c\u7d22", 500, 80, listOf(450, 50, 550, 100), null, true, false, false),
            UiElement("@e2", "EditText", "", 500, 900, listOf(100, 850, 900, 950), null, false, true, false, secret = true),
        ), 1080, 2400)
        val lines = VisibleText.missing(screen, listOf(
            VisibleTextLine("\u641c\u7d22", listOf(460, 60, 540, 95)),
            VisibleTextLine("\u660e\u5929\u6539\u5230\u4e0b\u5348", listOf(150, 400, 720, 450)),
            VisibleTextLine("\u660e\u5929\u6539\u5230\u4e0b\u5348", listOf(152, 402, 718, 448)),
            VisibleTextLine("123456", listOf(200, 875, 600, 925)),
        ))
        assertEquals(listOf("\u660e\u5929\u6539\u5230\u4e0b\u5348"), lines.map { it.text })
    }

    @Test fun phoneObservationShowsOcrOnlyTextWithoutSendingAnImage() = runTest {
        val screen = object : ScreenPort by FakeScreen() {
            override suspend fun snapshot() = ScreenSnapshot("p1", "com.example", listOf(
                UiElement("@e1", "TextView", "\u7fa4\u804a", 500, 80, listOf(400, 40, 600, 110), null, false, false, false),
            ), 1080, 2400)
            override suspend fun readVisibleText() = listOf(
                VisibleTextLine("\u7fa4\u804a", listOf(420, 55, 580, 100)),
                VisibleTextLine("\u660e\u5929\u6539\u5230\u4e0b\u5348", listOf(150, 400, 720, 450)),
            )
        }
        val result = toolDispatcher(screen).executeRead(Part.ToolCall("o", "phone_observe", "{}"))
        val shown = result.content["visibleText"].toString()
        assertTrue(shown, "\u660e\u5929\u6539\u5230\u4e0b\u5348" in shown)
        assertTrue(shown, "\u7fa4\u804a" !in shown)
        assertEquals(null, result.image)
    }
}
