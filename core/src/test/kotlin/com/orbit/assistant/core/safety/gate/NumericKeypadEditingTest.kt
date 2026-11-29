package com.orbit.assistant.core.safety.gate

import com.orbit.assistant.core.action.ClassifiedRisk
import com.orbit.assistant.core.safety.gate.GateTarget
import com.orbit.assistant.core.safety.gate.IrrevAction
import com.orbit.assistant.core.tool.Verb
import com.orbit.assistant.core.screen.uistate.ScreenSnapshot
import com.orbit.assistant.core.screen.uistate.UiElement
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NumericKeypadEditingTest {
    private fun element(ref: String, name: String, x: Int, y: Int, width: Int = 178, height: Int = 75,
                        clickable: Boolean = true) = UiElement(
        ref, if (clickable) "button" else "view", name, x, y,
        listOf(x - width / 2, y - height / 2, x + width / 2, y + height / 2),
        resourceId = null,
        clickable = clickable,
        editable = false,
        scrollable = false,
    )

    private fun pricePad(extra: List<UiElement> = emptyList(), omit: String? = null): ScreenSnapshot {
        val keys = listOf(
            element("@decoration", "", 626, 223, 746, 67, false),
            element("@tip", "\u53ef\u4ee5\u8bbe\u300c\u7c89\u4e1d\u4ef7\u300d\u5566\uff01\u5feb\u53bb\u7ed9\u4f60\u7684\u7c89\u4e1d\u4e13\u5c5e\u4f18\u60e0\u5427\uff01", 491, 301, 895, 23, false),
            element("@price", "\u4ef7\u683c\u8bbe\u7f6e3.9", 500, 367, 910, 60, false),
            element("@auction", "\u53d1\u8d77\u7ade\u62cd", 864, 368, 183, 23),
            element("@fanPrice", "\u8bbe\u7f6e\u7c89\u4e1d\u4ef7", 197, 428, 306, 61, false),
            element("@original", "\u539f\u4ef7\u8bbe\u7f6e", 500, 491, 910, 60, false),
            element("@stock", "\u5e93\u5b58\u8bbe\u7f6e1", 500, 554, 910, 60, false),
            element("@fee", "\u9884\u4f30\u9c7c\u5c0f\u94fa\u8f6f\u4ef6\u670d\u52a1\u8d39 (1.6%)-¥0.06, \u9884\u4f30\u9c7c\u5c0f\u94fa\u8f6f\u4ef6\u670d\u52a1\u8d39 (1.6%)\n-¥0.06", 500, 611, 998, 50, false),
            element("@proceeds", "\u9884\u4f30\u5230\u624b\u4ef7(\u542b\u8fd0\u8d39) ¥3.84, \u9884\u4f30\u5230\u624b\u4ef7(\u542b\u8fd0\u8d39) ¥3.84", 500, 659, 998, 45, false),
            element("@1", "1", 125, 734), element("@2", "2", 375, 734), element("@3", "3", 625, 734),
            element("@4", "4", 125, 810), element("@5", "5", 375, 810), element("@6", "6", 625, 810),
            element("@7", "7", 125, 886), element("@8", "8", 375, 886), element("@9", "9", 625, 886),
            element("@dot", ".", 125, 962), element("@0", "0", 375, 962),
            element("@backspace", "\u5220\u9664", 875, 772),
            element("@hide", "\u6536\u8d77\u952e\u76d8", 625, 962),
            element("@done", "\u786e\u5b9a", 875, 924),
        ).filterNot { it.name == omit }
        return ScreenSnapshot("s1", "example.seller", keys + extra, 1080, 2400)
    }

    private fun tap(screen: ScreenSnapshot, ref: String, fresh: ScreenSnapshot? = null): Irreversible? {
        val args: JsonObject = Json.parseToJsonElement("""{"ref":"$ref","snapshotId":"s1"}""").jsonObject
        return IrreversibleDetector.classify(GateTarget.Tap, args, screen, fresh)
    }

    @Test fun decimalPriceKeypadBackspaceEditsText() {
        val screen = pricePad()
        val hit = tap(screen, "@backspace")
        assertNull(hit)
        assertFalse(ClassifiedRisk.assess(Verb.Tap, hit) { screen }.payment)
    }

    @Test fun decimalPriceKeypadDoneCommitsAnEditingField() {
        val screen = pricePad()
        val hit = tap(screen, "@done")
        assertNull(hit)
        assertFalse(ClassifiedRisk.assess(Verb.Tap, hit) { screen }.payment)
    }

    @Test fun incompleteOrAmbiguousKeypadDoesNotExemptDelete() {
        assertEquals(IrrevAction.delete, tap(pricePad(omit = "7"), "@backspace")?.action)
        val duplicate = element("@duplicate", "7", 140, 886)
        assertEquals(IrrevAction.delete, tap(pricePad(listOf(duplicate)), "@backspace")?.action)
    }

    @Test fun checkoutConfirmationRemainsGuardedEvenWithPriceEditorWords() {
        val screen = pricePad(listOf(element("@payment", "\u786e\u8ba4\u652f\u4ed8 ¥3.99", 500, 200, 900, 70)))
        val hit = tap(screen, "@done")
        assertNotNull(hit)
        assertTrue(ClassifiedRisk.assess(Verb.Tap, hit) { screen }.payment)
        assertEquals(IrrevAction.pay, tap(screen, "@payment")?.action)
    }

    @Test fun genericAmountKeypadConfirmationRemainsGuarded() {
        val screen = pricePad().let { it.copy(elements = it.elements.filterNot { e -> e.ref == "@stock" }) }
        val hit = tap(screen, "@done")
        assertNotNull(hit)
        // \u5356\u5bb6\u4ef7\u683c\u9875\u7684\u300c\u9884\u4f30\u670d\u52a1\u8d39/\u5230\u624b\u4ef7\u300d\u53ea\u662f\u9875\u9762\u5185\u5bb9,\u4e0d\u662f\u5e94\u4ed8\u91d1\u989d,\u4e0d\u6309\u4ed8\u6b3e\u5224;\u4f46\u4ecd\u6309\u4e0d\u53ef\u9006\u52a8\u4f5c\u62e6\u3002
        assertFalse(ClassifiedRisk.assess(Verb.Tap, hit) { screen }.payment)
    }

    @Test fun deletingAnObjectOutsideKeypadRemainsGuarded() {
        val screen = pricePad(listOf(element("@deleteItem", "\u5220\u9664\u5546\u54c1", 500, 100, 400, 70)))
        assertEquals(IrrevAction.delete, tap(screen, "@deleteItem")?.action)
        assertNotNull(tap(screen, "@done"))
    }

    @Test fun oversizedDeleteContainerIsNotAnEditingKey() {
        val screen = pricePad().let { old ->
            old.copy(elements = old.elements.map {
                if (it.ref == "@backspace") it.copy(bounds = listOf(0, 600, 999, 999)) else it
            })
        }
        assertEquals(IrrevAction.delete, tap(screen, "@backspace")?.action)
    }

    @Test fun aFreshDifferentTargetCannotReuseTheEditingExemption() {
        val before = pricePad()
        val after = before.copy(snapshotId = "s2", elements = before.elements.map {
            if (it.ref == "@backspace") it.copy(name = "\u5220\u9664\u8d26\u6237") else it
        })
        assertEquals(IrrevAction.delete, tap(before, "@backspace", after)?.action)
    }

    @Test fun submitOrderIsNeverAnEditingConfirmation() {
        val screen = pricePad().let { old ->
            old.copy(elements = old.elements.map { if (it.ref == "@done") it.copy(name = "\u63d0\u4ea4\u8ba2\u5355") else it })
        }
        assertEquals(IrrevAction.order, tap(screen, "@done")?.action)
    }

    @Test fun unstableOrProtectedScreensDoNotExemptDelete() {
        val screen = pricePad()
        assertEquals(IrrevAction.delete, tap(screen.copy(changedDuringRead = true), "@backspace")?.action)
        assertEquals(IrrevAction.delete, tap(screen.copy(protected = true), "@backspace")?.action)
    }

    @Test fun explicitPaymentResourcePreventsAnEditingExemption() {
        val screen = pricePad().let { old ->
            old.copy(elements = old.elements.map {
                if (it.ref == "@done") it.copy(resourceId = "example:id/pay") else it
            })
        }
        assertNotNull(tap(screen, "@done"))
    }

    @Test fun publicationIsNeverAnEditingConfirmation() {
        val screen = pricePad().let { old ->
            old.copy(elements = old.elements.map { if (it.ref == "@done") it.copy(name = "\u53d1\u5e03") else it })
        }
        assertEquals(IrrevAction.send, tap(screen, "@done")?.action)
    }
}
