package com.orbit.assistant.core.action

import com.orbit.assistant.core.safety.gate.IrrevAction
import com.orbit.assistant.core.safety.gate.Irreversible
import com.orbit.assistant.core.screen.uistate.ScreenSnapshot
import com.orbit.assistant.core.screen.uistate.UiElement
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Test
import com.orbit.assistant.core.testing.verb

class ClassifiedRiskTest {
    private fun el(ref: String, role: String, name: String, b: List<Int>, editable: Boolean = false, secret: Boolean = false, focused: Boolean = false) =
        UiElement(ref, role, name, 0, 0, b, null, !editable, editable, false, focused = focused, secret = secret)
    private val screen = ScreenSnapshot("s1", "com.any", listOf(
        el("@e1", "Switch", "\u9690\u79c1\u4fdd\u62a4", listOf(0, 0, 999, 100)),
        el("@e2", "TextView", "\u9690\u79c1\u653f\u7b56", listOf(0, 100, 999, 200)),
        el("@e3", "Button", "\u4fee\u6539\u5bc6\u7801", listOf(0, 200, 999, 300)),
        el("@e4", "EditText", "", listOf(0, 300, 999, 400), editable = true, secret = true, focused = true),
        el("@e5", "Button", "Uninstall", listOf(0, 400, 999, 500)),
        el("@e6", "Button", "\u597d\u7684", listOf(0, 500, 999, 600)),
    ), 1080, 2400)
    private val shop = screen.copy(elements = screen.elements + el("@e7", "TextView", "\u5408\u8ba1 ¥25", listOf(0, 600, 999, 700)))

    private fun assess(tool: String, hit: Irreversible? = null, on: ScreenSnapshot? = screen) = ClassifiedRisk.assess(verb(tool), hit) { on }

    @Test fun levelsFollowTheClassifier() {
        assertEquals(Risk(ActionRisk.Read), assess("phone_back"))
        assertEquals(Risk(ActionRisk.Read), assess("phone_scroll"))
        assertEquals(Risk(ActionRisk.Change), assess("phone_tap"))
        assertEquals(Risk(ActionRisk.External), assess("phone_tap", Irreversible(IrrevAction.send, "\u53d1\u9001")))
        assertEquals(Risk(ActionRisk.External), assess("phone_tap", Irreversible(IrrevAction.submit, "\u63d0\u4ea4")))
        assertEquals(Risk(ActionRisk.Irreversible), assess("phone_tap", Irreversible(IrrevAction.delete, "\u5220\u9664")))
        assertEquals(Risk(ActionRisk.Unknown), assess("phone_tap", Irreversible(IrrevAction.other, "\u5176\u4ed6")))
    }

    @Test fun onlySpendingMoneyIsPayment() {
        // \u4ed8\u6b3e\u3001\u4e0b\u5355\u5c31\u662f\u82b1\u94b1
        assertEquals(Risk(ActionRisk.Irreversible, payment = true), assess("phone_tap", Irreversible(IrrevAction.pay, "\u4ed8\u6b3e")))
        assertEquals(Risk(ActionRisk.Irreversible, payment = true), assess("phone_tap", Irreversible(IrrevAction.order, "\u63d0\u4ea4\u8ba2\u5355")))
        // \u5c4f\u4e0a\u6709\u91d1\u989d\u65f6\u4e0d\u53ef\u9006\u7684\u52a8\u4f5c(\u5220\u9664)\u6309\u82b1\u94b1\u7b97;\u53d1\u9001\u3001\u63d0\u4ea4\u653e\u5f00,\u4e0d\u518d\u6309\u82b1\u94b1
        assertEquals(Risk(ActionRisk.External), assess("phone_tap", Irreversible(IrrevAction.submit, "\u63d0\u4ea4"), on = shop))
        // \u8d26\u53f7\u3001\u5bc6\u7801\u3001\u5b89\u5168\u8bbe\u7f6e\u3001\u5bc6\u7801\u6846\u3001\u770b\u4e0d\u6e05\u7684\u90fd\u4e0d\u662f\u82b1\u94b1
        for (tool in listOf("phone_tap", "phone_type_text")) assertEquals(false, assess(tool).payment)
        assertEquals(false, assess("phone_tap", Irreversible(IrrevAction.delete, "\u6ce8\u9500\u8d26\u53f7")).payment)
        assertEquals(false, assess("phone_tap", Irreversible(IrrevAction.send, "\u53d1\u9001")).payment)
        // \u91d1\u989d\u5728\u8f93\u5165\u6846\u91cc(\u81ea\u5df1\u6253\u7684\u5b57)\u4e0d\u7b97;\u6ca1\u547d\u4e2d\u4e0d\u53ef\u9006\u5224\u5b9a\u7684\u4e00\u822c\u6539\u52a8\u4e0d\u770b\u91d1\u989d
        val typed = screen.copy(elements = screen.elements + el("@e7", "EditText", "¥25", listOf(0, 600, 999, 700), editable = true))
        assertEquals(false, assess("phone_tap", Irreversible(IrrevAction.submit, "\u63d0\u4ea4"), on = typed).payment)
        assertEquals(Risk(ActionRisk.Change), assess("phone_tap", on = shop))
    }

    @Test fun arbitraryAmountsDoNotTurnOrdinaryActionsIntoPayments() {
        val salary = screen.copy(elements = screen.elements + listOf(
            el("@e7", "TextView", "150-200\u5143/\u5929", listOf(0, 600, 999, 660)),
            el("@e8", "Button", "\u63d0\u4ea4", listOf(0, 700, 999, 760)),
        ))
        // \u91d1\u989d\u53ea\u662f\u9875\u9762\u5185\u5bb9,\u4e0d\u662f\u8fd9\u4e00\u6b65\u8981\u4ed8\u7684\u94b1;\u533a\u95f4\u4e5f\u4e0d\u80fd\u628a\u63d0\u4ea4\u3001\u8054\u7cfb\u6216\u5220\u9664\u5347\u7ea7\u6210\u4ed8\u6b3e
        assertEquals(Risk(ActionRisk.External), assess("phone_tap", Irreversible(IrrevAction.submit, "\u63d0\u4ea4"), on = salary))
        assertEquals(Risk(ActionRisk.External), assess("phone_tap", Irreversible(IrrevAction.submit, "\u7acb\u5373\u6c9f\u901a"), on = salary))
        assertEquals(Risk(ActionRisk.Irreversible), assess("phone_tap", Irreversible(IrrevAction.delete, "\u5220\u9664"), on = salary))
        // \u63d0\u4ea4\u653e\u5f00\u3001\u4e0d\u518d\u770b\u91d1\u989d;\u5408\u8ba1\u3001\u4ed8\u6b3e\u9762\u677f\u4ecd\u628a\u5220\u9664\u5347\u7ea7\u6210\u4ed8\u6b3e;\u660e\u786e\u4e0b\u5355\u3001\u4ed8\u6b3e\u4e0d\u4f9d\u8d56\u9875\u9762\u91d1\u989d
        assertEquals(false, assess("phone_tap", Irreversible(IrrevAction.submit, "\u63d0\u4ea4"), on = shop).payment)
        val unreadableTotal = screen.copy(elements = screen.elements + el("@e9", "TextView", "\u5408\u8ba1", listOf(0, 600, 999, 660)))
        assertEquals(false, assess("phone_tap", Irreversible(IrrevAction.submit, "\u63d0\u4ea4"), on = unreadableTotal).payment)
        val paySheet = salary.copy(elements = salary.elements + el("@e9", "TextView", "\u4ed8\u6b3e\u65b9\u5f0f", listOf(0, 800, 999, 860)))
        assertEquals(false, assess("phone_tap", Irreversible(IrrevAction.submit, "\u63d0\u4ea4"), on = paySheet).payment)
        assertEquals(true, assess("phone_tap", Irreversible(IrrevAction.order, "\u63d0\u4ea4\u8ba2\u5355"), on = salary).payment)
        assertEquals(true, assess("phone_tap", Irreversible(IrrevAction.pay, "\u786e\u8ba4\u8f6c\u8d26"), on = salary).payment)
    }

    @Test fun coordinateTapsUseTheSmallestElementThere() {
        assertEquals("\u4fee\u6539\u5bc6\u7801", ClassifiedRisk.target(verb("phone_tap"), buildJsonObject { put("x", 500); put("y", 250) }, screen)?.name)
    }
}
