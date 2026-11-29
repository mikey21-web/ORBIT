package com.orbit.assistant.cap.phone.a11y

import android.view.Display
import android.view.KeyEvent
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.orbit.assistant.cap.phone.a11y.DeviceSupport.TEST_PACKAGE
import com.orbit.assistant.cap.phone.shell.AsciiTextKeys
import com.orbit.assistant.core.assembly.toolDispatcher
import com.orbit.assistant.core.screen.uistate.UiElement
import com.orbit.assistant.shell.IOrbitShell
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class UnseenTextKeysDeviceTest {
    @Test
    fun typesLiteralAsciiInTwoHiddenEditorsAfterRejectedPaste() = runBlocking {
        withEditor(failPasteAfter = null) { shell, id, screen ->
            val title = screen.focusEditor("Title")
            val task = shell.topTaskId(id)
            assertEquals(AsciiTextKeys.NOT_SENT, shell.injectAsciiText(Display.DEFAULT_DISPLAY, task, TEST_PACKAGE, "Wrong"))
            assertEquals(AsciiTextKeys.NOT_SENT, shell.injectAsciiText(id, task + 1, TEST_PACKAGE, "Wrong"))
            assertEquals(AsciiTextKeys.NOT_SENT, shell.injectAsciiText(id, task, TEST_PACKAGE, "Partial\u4e2d\u6587"))
            assertEquals(AsciiTextKeys.NOT_SENT, shell.injectAsciiText(id, task, TEST_PACKAGE, "Wrong\n"))

            val tools = toolDispatcher(screen)
            val first = "A'z %s & 2"
            val firstResult = tools.typeAtTestPoint(title, first, pressEnter = true)
            assertKeyDispatch(firstResult, screen.peek().elements)
            assertEquals(firstResult.toString(), "true", firstResult["enterSkipped"]?.jsonPrimitive?.content)
            screen.awaitEditor("Title: $first")
            val description = screen.focusEditor("Description")
            val second = "SecondValue"
            val secondResult = tools.typeAtTestPoint(description, second)
            assertKeyDispatch(secondResult, screen.peek().elements)
            screen.awaitEditor("Description: $second")
            screen.awaitEditor("Title: $first")
            assertFalse(screen.keyboardUp())
        }
    }

    @Test
    fun doesNotReplayWhenRejectedPasteAlreadyChangedTheField() = runBlocking {
        withEditor(failPasteAfter = "Prefix") { _, _, screen ->
            val title = screen.focusEditor("Title")
            val result = toolDispatcher(screen).typeAtTestPoint(title, "PrefixAndRest", pressEnter = true)
            assertEquals(result.toString(), "unknown", result["verification"]?.jsonPrimitive?.content)
            assertEquals(result.toString(), "true", result["enterSkipped"]?.jsonPrimitive?.content)
            assertTrue(result.toString(), result["hint"]?.jsonPrimitive?.content?.contains("The paste shortcut") == true)
            screen.awaitEditor("Title: Prefix")
        }
    }

    private suspend fun withEditor(
        failPasteAfter: String?, check: suspend (IOrbitShell, Int, AndroidScreen) -> Unit,
    ) {
        val shell = DeviceSupport.shell()
        val agent = DeviceSupport.newAgent()
        val id = agent.display.displayId
        try {
            val rejectingPaste = object : IOrbitShell by shell {
                override fun injectCtrlKey(displayId: Int, keyCode: Int): Int {
                    // \u8fd9\u4e2a\u5939\u5177\u53ea\u6a21\u62df V \u7684\u7ed3\u679c;A \u56fa\u5b9a\u4e3a\u5df2\u6295\u9012,\u907f\u514d\u771f\u5b9e\u6309\u952e\u7684\u5076\u53d1\u7ed3\u679c\u6539\u53d8\u88ab\u6d4b\u5206\u652f\u3002
                    if (keyCode == KeyEvent.KEYCODE_A) return AsciiTextKeys.DISPATCHED
                    if (keyCode != KeyEvent.KEYCODE_V) return shell.injectCtrlKey(displayId, keyCode)
                    if (failPasteAfter != null) {
                        assertEquals(AsciiTextKeys.DISPATCHED,
                            shell.injectAsciiText(id, shell.topTaskId(id), TEST_PACKAGE, failPasteAfter))
                        return AsciiTextKeys.UNCONFIRMED
                    }
                    return AsciiTextKeys.NOT_SENT
                }
            }
            val screen = AndroidScreen(DeviceSupport.service(), rejectingPaste, DeviceSupport.ready(agent.display))
            agent.startEditor(KeyOnlyEditorTestActivity::class.java)
            check(shell, id, screen)
        } finally {
            agent.release()
        }
    }

    private suspend fun AndroidScreen.focusEditor(label: String): UiElement {
        val field = awaitEditor(label)
        // \u9884\u5907\u52a8\u4f5c\u53ea\u805a\u7126\u3001\u4e0d\u8f93\u5165\u6587\u5b57;\u70b9\u51fb\u5076\u53d1\u4e22\u5931\u65f6\u53ef\u4ee5\u5b89\u5168\u5730\u91cd\u8bd5,\u6b63\u6587\u8def\u5f84\u4ecd\u53ea\u6267\u884c\u4e00\u6b21\u3002
        repeat(3) {
            // ScreenPort \u76f4\u63a5\u7528\u50cf\u7d20\u4e2d\u5fc3;bounds \u7684 0–999 \u5750\u6807\u53ea\u6709\u5de5\u5177\u5165\u53e3\u624d\u8f6c\u6362\u3002
            tapXY(field.centerX, field.centerY)
            val focused = withTimeoutOrNull(1_500) {
                var match: UiElement? = null
                while (match == null) {
                    match = peek().elements.firstOrNull { it.name == label && it.focused }
                    if (match == null) delay(100)
                }
                match
            }
            if (focused != null) return focused
        }
        error("Editor '$label' did not take focus; current elements: ${peek().elements}")
    }

    private suspend fun AndroidScreen.awaitEditor(label: String): UiElement {
        val found = withTimeoutOrNull(8_000) {
            var match: UiElement? = null
            while (match == null) {
                match = peek().elements.firstOrNull { it.name == label }
                if (match == null) delay(100)
            }
            match
        }
        return checkNotNull(found) { "Editor '$label' not found; current elements: ${peek().elements}" }
            .also { assertFalse(it.editable) }
    }

    private fun assertKeyDispatch(result: JsonObject, elements: List<UiElement>) {
        assertEquals("$result with $elements", "true", result["ok"]?.jsonPrimitive?.content)
        assertEquals(result.toString(), "unknown", result["verification"]?.jsonPrimitive?.content)
        assertTrue(result.toString(), result["hint"]?.jsonPrimitive?.content?.contains("Sent keyboard events") == true)
    }
}
