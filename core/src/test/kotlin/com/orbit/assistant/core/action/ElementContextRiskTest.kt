package com.orbit.assistant.core.action

import com.orbit.assistant.core.safety.gate.IrreversibleDetector
import com.orbit.assistant.core.safety.gate.classify
import com.orbit.assistant.core.safety.gate.IrrevAction
import com.orbit.assistant.core.screen.uistate.ScreenSnapshot
import com.orbit.assistant.core.screen.uistate.UiElement
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** \u5143\u7d20\u505a\u7684\u662f\u4ec0\u4e48\u53ea\u6309\u5b83\u81ea\u5df1\u7684\u4e0a\u4e0b\u6587\u5224(\u540d\u5b57\u3001\u540c\u4e00\u884c),\u4e0d\u6309\u6574\u5c4f\u7684\u5b57\u3002 */
class ElementContextRiskTest {
    private fun screen(vararg e: UiElement) = ScreenSnapshot("s1", "com.any", e.toList(), 1080, 2400)

    @Test fun aSearchPlaceholderNextToASendButtonIsStillASendBox() {
        val field = UiElement("@e1", "EditText", "\u4f60\u597d", 400, 0, listOf(0, 2200, 799, 2300), null, true, true, false, focused = true, placeholder = "\u641c\u7d22\u6216\u63d0\u95ee")
        val send = UiElement("@e2", "Button", "\u53d1\u9001", 900, 0, listOf(800, 2200, 999, 2300), null, true, false, false)
        val enter = Json.parseToJsonElement("""{"text":"\u4f60\u597d","pressEnter":true}""").jsonObject
        assertEquals(IrrevAction.send, IrreversibleDetector.classify("phone_type_text", enter, screen(field, send))?.action)
        assertNull(IrreversibleDetector.classify("phone_type_text", enter, screen(field)))
    }
}
