package com.orbit.assistant.core.safety.gate

import com.orbit.assistant.core.safety.gate.GateTarget
import com.orbit.assistant.core.safety.gate.IrrevAction
import com.orbit.assistant.core.screen.uistate.ScreenSnapshot
import com.orbit.assistant.core.screen.uistate.UiElement
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class FinancialJobTitleTest {
    private val detector = IrreversibleDetector
    private fun element(name: String, ref: String = "@e1", clickable: Boolean = true) =
        UiElement(ref, "button", name, 0, 0, listOf(100, 200, 900, 300), null, clickable, false, false)
    private fun screen(vararg elements: UiElement, id: String = "s1") =
        ScreenSnapshot(id, "com.example.jobs", elements.toList(), 1080, 2400)
    private fun args(value: String) = Json.parseToJsonElement(value).jsonObject

    @Test fun financialJobTitlesAreNotPaymentActions() {
        for (title in listOf(
            "\u8de8\u5883\u652f\u4ed8\u4ea7\u54c1\u7ecf\u7406", "\u652f\u4ed8\u4ea7\u54c1\u7ecf\u7406", "\u652f\u4ed8\u5de5\u7a0b\u5e08", "\u652f\u4ed8\u8fd0\u8425", "\u652f\u4ed8\u67b6\u6784\u5e08",
            "\u4ed8\u6b3e\u4e13\u5458", "\u8f6c\u8d26\u4f1a\u8ba1", "\u7ed3\u7b97\u4f1a\u8ba1", "\u652f\u4ed8\u7814\u53d1\u5de5\u7a0b\u5e08", "\u652f\u4ed8\u8fd0\u8425\u7ecf\u7406",
            "\u652f\u4ed8\u4ea7\u54c1\u7ecf\u7406 \u5317\u4eac", "\u652f\u4ed8\u4ea7\u54c1\u7ecf\u7406\uff08\u8de8\u5883\uff09", "\u652f\u4ed8\u4ea7\u54c1\u7ecf\u7406 20–40K·15\u85aa",
        )) {
            assertNull(title, detector.matchName(title))
        }
    }

    @Test fun jobTitleClicksWorkForReferencesCoordinatesAndFallbackLabels() {
        val title = "\u8de8\u5883\u652f\u4ed8\u4ea7\u54c1\u7ecf\u7406"
        val s = screen(element(title))
        for (call in listOf(
            """{"ref":"@e1","snapshotId":"s1"}""",
            """{"x":500,"y":250}""",
            """{"x":500,"y":250,"target":"$title","text":"$title","seen":"$title"}""",
        )) assertNull(call, detector.classify(GateTarget.Tap, args(call), s, s))
        for (key in listOf("target", "text", "seen")) {
            assertNull(key, detector.classify(GateTarget.Tap, args("""{"x":500,"y":250,"$key":"$title"}"""), null))
        }
        val card = screen(element(""), element(title, "@e2", clickable = false))
        assertNull(detector.classify(GateTarget.Tap, args("""{"ref":"@e1","snapshotId":"s1"}"""), card))
    }

    @Test fun jobTitleDoesNotSupplyPaymentContext() {
        val title = element("\u8de8\u5883\u652f\u4ed8\u4ea7\u54c1\u7ecf\u7406", clickable = false)
        val salary = element("150-200\u5143/\u5929", "@e2", clickable = false).copy(bounds = listOf(100, 400, 900, 450))
        val s = screen(title, salary)
        assertNull(detector.paymentPage(s))
        assertFalse(detector.hasPayableAmount(s))
        assertNull(detector.matchName("\u786e\u5b9a", screen(title)))
    }

    @Test fun explicitActionsAndOtherOccurrencesStillMatch() {
        for (label in listOf(
            "\u652f\u4ed8", "\u786e\u8ba4\u652f\u4ed8", "\u7acb\u5373\u4ed8\u6b3e", "\u8f6c\u8d26\u7ed9\u4f1a\u8ba1", "\u4ed8\u6b3e\u7ed9\u7ecf\u7406", "\u4f7f\u7528\u652f\u4ed8\u5b9d\u652f\u4ed8", "\u652f\u4ed8 \u5de5\u7a0b\u5e08",
            "\u786e\u8ba4\u652f\u4ed8\u4ea7\u54c1\u7ecf\u7406", "\u786e\u8ba4 \u652f\u4ed8\u4ea7\u54c1\u7ecf\u7406", "\u7acb\u5373\u4ed8\u6b3e\u4e13\u5458", "\u8bf7\u652f\u4ed8\u5de5\u7a0b\u5e08", "\u8bf7\u5148\u652f\u4ed8\u5de5\u7a0b\u5e08",
            "\u73b0\u5728\u5c31\u652f\u4ed8\u5de5\u7a0b\u5e08", "\u652f\u4ed8\u5de5\u7a0b\u5e08 ¥100", "\u4ed8\u6b3e\u4f1a\u8ba1\uff08\uffe5100\uff09",
            "\u652f\u4ed8\u4ea7\u54c1\u7ecf\u7406\u670d\u52a1\u8d39", "\u652f\u4ed8\u5de5\u7a0b\u5e08\u5de5\u8d44", "\u652f\u4ed8\u4ea7\u54c1\u7ecf\u7406 \u4ed8\u6b3e", "\u652f\u4ed8\u5de5\u7a0b\u5e08\u652f\u4ed8",
        )) assertEquals(label, IrrevAction.pay, detector.matchName(label))
        assertEquals(IrrevAction.delete, detector.matchName("\u5220\u9664\u652f\u4ed8\u4ea7\u54c1\u7ecf\u7406"))
        assertEquals(IrrevAction.order, detector.matchName("\u8d2d\u4e70\u4ea7\u54c1\u7ecf\u7406\u8bfe\u7a0b"))
        assertEquals(IrrevAction.order, detector.matchName("\u63d0\u4ea4\u8ba2\u5355"))
        assertEquals(IrrevAction.order, detector.matchName("\u7ed3\u7b97\u4f1a\u8ba1 100\u5143"))
        assertEquals(IrrevAction.submit, detector.matchName("\u7acb\u5373\u6c9f\u901a"))
    }

    @Test fun jobTitleCannotHidePaymentResourceOrFreshPaymentButton() {
        val old = screen(element("\u8de8\u5883\u652f\u4ed8\u4ea7\u54c1\u7ecf\u7406"))
        val tap = args("""{"ref":"@e1","snapshotId":"s1"}""")
        val now = screen(element("\u7acb\u5373\u652f\u4ed8"), id = "fresh")
        assertEquals(IrrevAction.pay, detector.classify(GateTarget.Tap, tap, old, now)?.action)
        val resource = screen(element("\u8de8\u5883\u652f\u4ed8\u4ea7\u54c1\u7ecf\u7406").copy(resourceId = "com.example:id/btn_pay"))
        assertEquals(IrrevAction.pay, detector.classify(GateTarget.Tap, tap, resource)?.action)
        val checkout = screen(element("\u8de8\u5883\u652f\u4ed8\u4ea7\u54c1\u7ecf\u7406"),
            element("\u786e\u8ba4\u652f\u4ed8", "@e2").copy(bounds = listOf(100, 800, 900, 900)))
        assertEquals(IrrevAction.pay, detector.classify(GateTarget.Tap,
            args("""{"ref":"@e2","snapshotId":"s1"}"""), checkout)?.action)
        assertEquals(IrrevAction.pay, detector.matchName("\u786e\u5b9a", checkout))
    }

    @Test fun occupationFollowedByPaymentDetailsIsStillAPayment() {
        for (label in listOf("\u652f\u4ed8\u5de5\u7a0b\u5e08 \u5de5\u8d44", "\u652f\u4ed8\u4ea7\u54c1\u7ecf\u7406\uff08\u670d\u52a1\u8d39\uff09", "\u4ed8\u6b3e\u4e13\u5458-\u8d39\u7528", "\u8f6c\u8d26\u4f1a\u8ba1 \u62a5\u916c")) {
            assertEquals(label, IrrevAction.pay, detector.matchName(label))
        }
        assertEquals(IrrevAction.order, detector.matchName("\u7ed3\u7b97\u4f1a\u8ba1 \u5de5\u8d44"))
    }
}
