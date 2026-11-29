package com.orbit.assistant.core.safety.gate

import com.orbit.assistant.core.safety.gate.IrrevAction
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

private fun el(
    ref: String, name: String, bounds: List<Int>, res: String? = null, clickable: Boolean = true,
    editable: Boolean = false, focused: Boolean = false, scrollable: Boolean = false, hint: Boolean = false,
) = UiElement(ref, if (editable) "edit" else "button", name, 0, 0, bounds, res, clickable, editable, scrollable, hint = hint, focused = focused)

private fun snap(vararg e: UiElement, id: String = "s1") = ScreenSnapshot(id, "com.chat", e.toList(), 1080, 2400)
private fun args(json: String): JsonObject = Json.parseToJsonElement(json).jsonObject

class IrreversibleDetectorTest {
    private val d = IrreversibleDetector

    @Test fun chineseSendButton() {
        val s = snap(el("@e1", "\u53d1\u9001", listOf(800, 900, 990, 990)), el("@e2", "\u53d1\u9001(1)", listOf(0, 0, 100, 100)), el("@e3", "\u786e\u8ba4\u652f\u4ed8", listOf(0, 200, 100, 300)))
        assertEquals(Irreversible(IrrevAction.send, "\u53d1\u9001"), d.classify("phone_tap", args("""{"ref":"@e1","snapshotId":"s1"}"""), s))
        assertEquals(IrrevAction.send, d.classify("phone_tap", args("""{"ref":"@e2","snapshotId":"s1"}"""), s)?.action)
        assertEquals(IrrevAction.pay, d.classify("phone_tap", args("""{"ref":"@e3","snapshotId":"s1"}"""), s)?.action)
        assertNull(d.matchName("\u53d1\u9001\u7ed9\u670b\u53cb\u7684\u90a3\u5f20\u7167\u7247\u5728\u54ea\u91cc"))
        for ((w, a) in listOf("\u5220\u9664" to IrrevAction.delete, "\u9000\u51fa\u7fa4\u804a" to IrrevAction.delete, "\u63d0\u4ea4\u8ba2\u5355" to IrrevAction.order,
            "\u7acb\u5373\u8d2d\u4e70" to IrrevAction.order, "\u8f6c\u8d26" to IrrevAction.pay, "\u786e\u8ba4\u6350\u8d60" to IrrevAction.pay, "\u7acb\u5373\u6350\u6b3e" to IrrevAction.pay,
            "\u53d1 \u5e03" to IrrevAction.send, "\u62a5\u540d" to IrrevAction.order)) {
            assertEquals(w, a, d.matchName(w))
        }
    }

    @Test fun englishAndCoordinateTaps() {
        val s = snap(
            el("@e1", "", listOf(0, 0, 999, 999), clickable = false),
            el("@e2", "Place order", listOf(100, 800, 900, 900)),
            el("@e3", "Buy Now", listOf(100, 600, 900, 700)),
        )
        assertEquals(IrrevAction.order, d.classify("phone_tap", args("""{"x":500,"y":850}"""), s)?.action)
        assertEquals(IrrevAction.order, d.classify("phone_tap", args("""{"x":[400,600],"y":650}"""), s)?.action)
        assertNull(d.classify("phone_tap", args("""{"x":500,"y":300}"""), s))
        for ((w, a) in listOf("Send" to IrrevAction.send, "post" to IrrevAction.send, "Pay now" to IrrevAction.pay,
            "Donate now" to IrrevAction.pay, "Delete" to IrrevAction.delete, "Clear all" to IrrevAction.delete, "Checkout" to IrrevAction.order)) {
            assertEquals(w, a, d.matchName(w))
        }
        val r = snap(el("@e1", "", listOf(0, 0, 100, 100), res = "com.chat:id/btnSend"))
        assertEquals(IrrevAction.send, d.classify("phone_tap", args("""{"ref":"@e1","snapshotId":"s1"}"""), r)?.action)
    }

    @Test fun iconOnlyButtonFallsBackToTargetLabel() {
        val icon = snap(el("@e1", "", listOf(800, 900, 990, 990), res = "com.chat:id/iv_icon"))
        assertNull(d.classify("phone_tap", args("""{"x":900,"y":950}"""), icon))
        assertEquals(Irreversible(IrrevAction.send, "\u53d1\u9001"), d.classify("phone_tap", args("""{"x":900,"y":950,"target":"\u53d1\u9001"}"""), icon))
        val box = snap(el("@e1", "", listOf(800, 900, 990, 990)), el("@e2", "\u5220\u9664", listOf(820, 920, 980, 980), clickable = false))
        assertEquals(IrrevAction.delete, d.classify("phone_tap", args("""{"ref":"@e1","snapshotId":"s1"}"""), box)?.action)
        assertEquals(IrrevAction.delete, d.classify("phone_tap", args("""{"x":1,"y":1,"target":"\u5220\u9664"}"""), null)?.action)
        assertEquals(IrrevAction.send, d.classify("phone_tap", args("""{"ref":"@e9","snapshotId":"old","target":"Send"}"""), icon)?.action)
        assertTrue(d.unresolved("phone_tap", args("""{"ref":"@e1","snapshotId":"old"}"""), icon))
        assertTrue(d.unresolved("phone_tap", args("""{"x":1,"y":1}"""), null))
        assertFalse(d.unresolved("phone_tap", args("""{"x":900,"y":950}"""), icon))
    }

    // M6:\u770b\u56fe\u70b9\u7684\u4f4d\u7f6e\u4e0a\u6ca1\u6709\u5e26\u540d\u5b57\u7684\u5143\u7d20(\u81ea\u7ed8\u754c\u9762\u3001\u6ca1\u540d\u5b57\u7684\u56fe\u6807)\u65f6,\u6309\u540c\u4e00\u884c\u7684\u6587\u5b57\u5224
    @Test fun unnamedSpotJudgedByRowText() {
        val s = snap(
            el("@e1", "", listOf(0, 0, 999, 999), clickable = false),
            el("@e2", "\u5220\u9664", listOf(800, 400, 990, 460), clickable = false),
            el("@e3", "", listOf(50, 400, 150, 460)),
            el("@e4", "\u5f20\u4e09", listOf(0, 600, 999, 660), clickable = false),
            el("@e5", "\u5220\u9664\u8bb0\u5f55\u8bf4\u660e", listOf(0, 0, 999, 300), clickable = false),
        )
        assertEquals(Irreversible(IrrevAction.delete, "\u5220\u9664"), d.classify("phone_tap", args("""{"x":100,"y":430}"""), s))
        assertEquals(IrrevAction.delete, d.classify("phone_tap", args("""{"x":400,"y":430}"""), s)?.action)
        assertNull(d.classify("phone_tap", args("""{"x":400,"y":630}"""), s))
        // \u592a\u9ad8\u7684\u5143\u7d20(\u5bb9\u5668\u3001\u5927\u6bb5\u6587\u5b57)\u4e0d\u7b97\u300c\u540c\u4e00\u884c\u300d
        assertNull(d.classify("phone_tap", args("""{"x":400,"y":200}"""), s))
        // \u70b9\u4e2d\u5e26\u540d\u5b57\u7684\u5143\u7d20\u65f6\u53ea\u6309\u5b83\u5224
        assertNull(d.classify("phone_tap", args("""{"x":500,"y":640}"""), s))
    }

    // \u4e00\u70b9\u5c31\u66ff\u7528\u6237\u8054\u7cfb\u522b\u4eba\u3001\u6295\u7533\u8bf7\u7684\u6309\u94ae\u6309\u63d0\u4ea4\u7b97;\u5df2\u6709\u7684\u5bf9\u8bdd\u3001\u8bb0\u5f55\u3001\u5ba2\u670d\u9875\u3001\u53ea\u6253\u5f00\u5199\u6d88\u606f\u7684\u5730\u65b9\u4e0d\u7b97
    @Test fun contactAndApplyButtonsAreSubmissions() {
        for (w in listOf("\u7acb\u5373\u6c9f\u901a", "\u6c9f\u901a", "\u6253\u62db\u547c", "\u7acb\u5373\u6253\u62db\u547c", "\u4e00\u952e\u6295\u9012", "\u6295\u9012\u7b80\u5386", "\u6295\u7b80\u5386", "\u7acb\u5373\u7533\u8bf7", "\u7533\u8bf7\u804c\u4f4d", "\u5e94\u8058",
            "\u8054\u7cfbTA", "\u53d1\u8d77\u804a\u5929", "\u7acb\u5373\u6c9f\u901a >", "Say hi", "say  hello!", "Easy Apply", "Apply now", "Contact recruiter")) {
            assertEquals(w, IrrevAction.submit, d.matchName(w))
        }
        for (w in listOf("\u7ee7\u7eed\u6c9f\u901a", "\u5df2\u6c9f\u901a", "\u6c9f\u901a\u8bb0\u5f55", "\u5df2\u6295\u9012", "\u6295\u9012\u8bb0\u5f55", "\u8054\u7cfb\u5ba2\u670d", "\u8054\u7cfb\u6211\u4eec", "\u6d88\u606f", "\u79c1\u4fe1", "\u7533\u8bf7", "\u7533\u8bf7\u6743\u9650",
            "Apply", "Contact", "Contact us", "Message", "Messages", "\u6c9f\u901a\u6280\u5de7\u6709\u54ea\u4e9b")) {
            assertNull(w, d.matchName(w))
        }
        // \u6309\u94ae\u5728\u804c\u4f4d\u8be6\u60c5\u91cc(\u5217\u8868\u53f3\u4fa7):\u6309\u7f16\u53f7\u70b9\u5b83\u8981\u786e\u8ba4
        val s = snap(el("@e1", "AI Agent \u5de5\u7a0b\u5e08", listOf(300, 100, 999, 160), clickable = false), el("@e2", "\u7acb\u5373\u6c9f\u901a", listOf(800, 180, 990, 230)),
            el("@e3", "\u611f\u5174\u8da3", listOf(600, 180, 780, 230)))
        assertEquals(Irreversible(IrrevAction.submit, "\u7acb\u5373\u6c9f\u901a"), d.classify("phone_tap", args("""{"ref":"@e2","snapshotId":"s1"}"""), s))
        assertNull(d.classify("phone_tap", args("""{"ref":"@e3","snapshotId":"s1"}"""), s))
    }

    @Test fun submitOnlyExactMatch() {
        assertEquals(IrrevAction.submit, d.matchName("\u63d0\u4ea4"))
        assertEquals(IrrevAction.submit, d.matchName("\u786e\u8ba4\u63d0\u4ea4"))
        assertEquals(IrrevAction.submit, d.matchName(" Submit "))
        assertNull(d.matchName("\u63d0\u4ea4\u641c\u7d22"))
        assertNull(d.matchName("Submitted"))
        val s = snap(el("@e1", "", listOf(0, 0, 100, 100), res = "com.x:id/search_submit"))
        assertNull(d.classify("phone_tap", args("""{"ref":"@e1","snapshotId":"s1"}"""), s))
    }

    @Test fun searchEnterIsNotSend() {
        val s = snap(el("@e1", "\u641c\u7d22\u5546\u54c1", listOf(0, 0, 999, 100), res = "com.shop:id/search_input", editable = true))
        assertNull(d.classify("phone_type_text", args("""{"text":"\u8033\u673a","pressEnter":true}"""), s))
        assertNull(d.classify("phone_type_text", args("""{"text":"\u8033\u673a","pressEnter":true,"ref":"@e1","snapshotId":"s1"}"""), s))
        assertNull(d.classify("phone_press_key", args("""{"key":"KEYCODE_ENTER"}"""), s))
        val focusedSearch = snap(el("@e1", "Search", listOf(0, 0, 999, 100), editable = true, focused = true, hint = true), el("@e2", "\u5907\u6ce8", listOf(0, 200, 999, 300), editable = true))
        assertNull(d.classify("phone_press_key", args("""{"key":"66"}"""), focusedSearch))
    }

    @Test fun chatEnterIsSend() {
        val s = snap(el("@e1", "\u8bf4\u70b9\u4ec0\u4e48...", listOf(0, 900, 800, 999), editable = true))
        assertEquals(IrrevAction.send, d.classify("phone_type_text", args("""{"text":"\u4f60\u597d","pressEnter":true}"""), s)?.action)
        assertNull(d.classify("phone_type_text", args("""{"text":"\u4f60\u597d"}"""), s))
        val r = snap(el("@e1", "", listOf(0, 900, 800, 999), res = "com.chat:id/chat_input", editable = true))
        assertEquals(IrrevAction.send, d.classify("phone_press_key", args("""{"key":"KEYCODE_ENTER"}"""), r)?.action)
        assertEquals(IrrevAction.send, d.classify("phone_type_text", args("""{"text":"hi","pressEnter":true,"ref":"@e1","snapshotId":"s1"}"""), r)?.action)
        assertNull(d.classify("phone_press_key", args("""{"key":"KEYCODE_DEL"}"""), r))
    }

    @Test fun readOnlyToolsNeverMatch() {
        val s = snap(el("@e1", "\u53d1\u9001", listOf(0, 0, 999, 999)))
        for (t in listOf("phone_observe", "phone_list_elements", "phone_screenshot", "phone_list_apps", "phone_diagnose", "wait", "knowledge_search", "knowledge_read", "skill_search", "skill_read",
            "phone_back", "phone_clear_text", "phone_launch_app", "ask_user", "request_confirmation", "finish", "end_not_done")) {
            assertNull(t, d.classify(t, args("""{"ref":"@e1","snapshotId":"s1","x":500,"y":500,"target":"\u53d1\u9001"}"""), s))
        }
    }

    // C1:\u5750\u6807\u70b9\u51fb\u6309\u6b64\u523b\u91cd\u65b0\u8bfb\u7684\u4e00\u5c4f\u5224,\u4e0d\u6309\u6a21\u578b\u4e0a\u6b21\u770b\u5230\u7684
    @Test fun coordinateTapUsesFreshRead() {
        val old = snap(el("@e1", "+", listOf(800, 900, 990, 990)))
        val now = snap(el("@e1", "\u53d1\u9001", listOf(800, 900, 990, 990)), id = "fresh")
        assertNull(d.classify("phone_tap", args("""{"x":900,"y":950}"""), old))
        assertEquals(IrrevAction.send, d.classify("phone_tap", args("""{"x":900,"y":950}"""), old, now)?.action)
        // ref:\u539f\u8bfb\u5c4f\u6216\u6b64\u523b\u540c\u4f4d\u7f6e\u7684\u5143\u7d20,\u4efb\u4e00\u547d\u4e2d\u5c31\u7b97
        assertEquals(IrrevAction.send, d.classify("phone_tap", args("""{"ref":"@e1","snapshotId":"s1"}"""), old, now)?.action)
    }

    // C2:\u6309\u952e\u7801\u5224(\u6570\u5b57\u5199\u6cd5\u3001\u7a7a\u683c),\u8f93\u5165\u6846\u9ed8\u8ba4\u6309\u53d1\u9001,\u53ea\u653e\u8fc7\u641c\u7d22\u6846;\u7126\u70b9\u6309\u94ae\u6309\u8bcd\u8868
    @Test fun activatingKeysAndFocus() {
        val plain = snap(el("@e1", "\u5907\u6ce8", listOf(0, 0, 999, 100), editable = true, focused = true))
        for (k in listOf("066", "KEYCODE_NUMPAD_ENTER", "23")) assertEquals(k, IrrevAction.send, d.classify("phone_press_key", args("""{"key":"$k"}"""), plain)?.action)
        assertNull("\u7a7a\u683c\u5728\u8f93\u5165\u6846\u91cc\u53ea\u662f\u6253\u5b57", d.classify("phone_press_key", args("""{"key":"KEYCODE_SPACE"}"""), plain))
        assertEquals(IrrevAction.send, d.classify("phone_type_text", args("""{"text":"x","pressEnter":true}"""), plain)?.action)
        val button = snap(el("@e1", "\u53d1\u9001", listOf(0, 0, 999, 100), focused = true))
        assertEquals(IrrevAction.send, d.classify("phone_press_key", args("""{"key":"KEYCODE_SPACE"}"""), button)?.action)
        assertEquals(IrrevAction.send, d.classify("phone_press_key", args("""{"key":"KEYCODE_DPAD_CENTER"}"""), button)?.action)
        assertNull(d.classify("phone_press_key", args("""{"key":"KEYCODE_ENTER"}"""), snap(el("@e1", "\u8fd4\u56de", listOf(0, 0, 999, 100), focused = true))))
        // \u770b\u4e0d\u51fa\u7126\u70b9\u3001\u6216\u5c4f\u4e0a\u6ca1\u6709\u8f93\u5165\u6846:\u7b97\u547d\u4e2d
        assertNotNull(d.classify("phone_press_key", args("""{"key":"KEYCODE_ENTER"}"""), snap(el("@e1", "\u6807\u9898", listOf(0, 0, 999, 100), clickable = false))))
        assertNotNull(d.classify("phone_press_key", args("""{"key":"KEYCODE_ENTER"}"""), null))
        assertNotNull(d.classify("phone_type_text", args("""{"text":"x","pressEnter":true}"""), snap(el("@e1", "\u5907\u6ce8", listOf(0, 0, 999, 100), editable = true))))
    }

    // I2/M1:\u5f3a\u8bcd\u3001\u901a\u7528\u786e\u8ba4\u3001\u82f1\u6587\u77ed\u8bed\u3001\u6392\u9664\u8bcd\u3001\u8ba1\u6570\u5165\u53e3
    @Test fun wordMatchingExamples() {
        val hits = mapOf(
            "\u5220\u9664\u804a\u5929\u8bb0\u5f55" to IrrevAction.delete, "\u64a4\u56de" to IrrevAction.delete, "\u8f6c\u53d1\u7ed9\u670b\u53cb" to IrrevAction.send,
            "\u53d1\u7ea2\u5305" to IrrevAction.pay, "\u7533\u8bf7\u9000\u6b3e" to IrrevAction.order, "\u53d6\u6d88\u8ba2\u5355" to IrrevAction.order, "\u786e\u8ba4\u6536\u8d27" to IrrevAction.order,
            "\u53bb\u7ed3\u7b97(3)" to IrrevAction.order, "\u4f7f\u7528\u652f\u4ed8\u5b9d\u652f\u4ed8" to IrrevAction.pay, "Send message" to IrrevAction.send,
            "Post comment" to IrrevAction.send, "Delete conversation" to IrrevAction.delete, "DELETE" to IrrevAction.delete,
            "\u8bc4\u8bba" to IrrevAction.send, "\u56de\u590d:" to IrrevAction.send, "\u7acb\u5373\u9884\u7ea6" to IrrevAction.order, "\u786e\u8ba4\u62a5\u540d" to IrrevAction.order,
            "\u5f20\u4e09 \u5220\u9664" to IrrevAction.delete,
        )
        for ((w, a) in hits) assertEquals(w, a, d.matchName(w))
        for (w in listOf("\u8bc4\u8bba(23)", "\u56de\u590d 3", "\u652f\u4ed8\u5b9d", "\u652f\u4ed8\u65b9\u5f0f", "\u652f\u4ed8\u8bbe\u7f6e", "\u9884\u7ea6\u6302\u53f7\u6307\u5357", "Postpone", "Sender", "Payment history",
            "\u63d0\u4ea4\u641c\u7d22", "\u786e\u5b9a", "OK", "\u8fd9\u662f\u4e00\u6bb5\u5f88\u957f\u7684\u804a\u5929\u6d88\u606f\u91cc\u9762\u63d0\u5230\u4e86\u5220\u9664\u4e24\u4e2a\u5b57")) {
            assertNull(w, d.matchName(w))
        }
        // \u901a\u7528\u786e\u8ba4:\u540c\u5c4f\u6709\u5f3a\u8bcd\u6216\u91d1\u989d\u624d\u7b97
        val dialog = snap(el("@e1", "\u786e\u5b9a\u5220\u9664\u8fd9\u6761\u6d88\u606f?", listOf(0, 300, 999, 400), clickable = false), el("@e2", "\u786e\u5b9a", listOf(500, 500, 999, 600)))
        assertEquals(IrrevAction.delete, d.classify("phone_tap", args("""{"ref":"@e2","snapshotId":"s1"}"""), dialog)?.action)
        val sheet = snap(el("@e1", "\u5b9e\u4ed8 ¥ 39.90", listOf(0, 300, 999, 400), clickable = false), el("@e2", "\u786e\u8ba4", listOf(500, 500, 999, 600)))
        // \u53ea\u6709\u91d1\u989d\u3001\u6ca1\u6709\u4ed8\u6b3e\u8bcd:\u6309\u4e0b\u5355(\u540c\u610f\u65f6\u91d1\u989d\u8981\u548c\u300c\u5b9e\u4ed8\u300d\u5bf9\u5f97\u4e0a)
        assertEquals(IrrevAction.order, d.classify("phone_tap", args("""{"ref":"@e2","snapshotId":"s1"}"""), sheet)?.action)
        val plain = snap(el("@e1", "\u5df2\u4fdd\u5b58", listOf(0, 300, 999, 400), clickable = false), el("@e2", "\u5b8c\u6210", listOf(500, 500, 999, 600)))
        assertNull(d.classify("phone_tap", args("""{"ref":"@e2","snapshotId":"s1"}"""), plain))
        // \u8d44\u6e90 ID \u91cc\u7684 post \u4e0d\u7b97
        assertNull(d.classify("phone_tap", args("""{"ref":"@e1","snapshotId":"s1"}"""), snap(el("@e1", "", listOf(0, 0, 99, 99), res = "com.x:id/post_list"))))
    }

    // \u7e41\u4f53\u754c\u9762\u548c $ \u91d1\u989d:\u6309\u540c\u4e00\u5957\u8bcd\u8868\u5224
    @Test fun traditionalChineseAndDollarAmounts() {
        for ((w, a) in listOf("\u522a\u9664" to IrrevAction.delete, "\u78ba\u8a8d\u4ed8\u6b3e" to IrrevAction.pay, "\u7d50\u5e33" to IrrevAction.order, "\u8f49\u5e33" to IrrevAction.pay,
            "\u7acb\u5373\u8cfc\u8cb7" to IrrevAction.order, "\u50b3\u9001" to IrrevAction.send, "\u9001\u51fa" to IrrevAction.submit, "\u5132\u503c" to IrrevAction.pay)) {
            assertEquals(w, a, d.matchName(w))
        }
        for ((w, s) in listOf("\u8a3b\u92b7\u5e33\u6237" to "\u6ce8\u9500\u8d26\u6237", "\u56de\u8986" to "\u56de\u590d", "\u767c\u4f48" to "\u53d1\u5e03", "\u806f\u7e6b\u5c0d\u65b9" to "\u8054\u7cfb\u5bf9\u65b9")) {
            assertNotNull(s, d.matchName(s))
            assertEquals(w, d.matchName(s), d.matchName(w))
        }
        assertNull(d.matchName("\u5df2\u4ed8\u6b3e"))
        assertNull(d.matchName("\u8cfc\u8cb7\u8a18\u9304"))
        for (amount in listOf("\u5408\u8a08 NT$ 390", "\u7e3d\u8a08 $12.99", "US$12.99")) {
            val sheet = snap(el("@e1", amount, listOf(0, 300, 999, 400), clickable = false), el("@e2", "\u78ba\u5b9a", listOf(500, 500, 999, 600)))
            assertEquals(amount, IrrevAction.order, d.classify("phone_tap", args("""{"ref":"@e2","snapshotId":"s1"}"""), sheet)?.action)
        }
        val pay = snap(el("@e1", "\u4ed8\u6b3e\u65b9\u5f0f", listOf(0, 300, 999, 360), clickable = false),
            el("@e2", "NT$390", listOf(0, 400, 999, 460), clickable = false), el("@e3", "\u78ba\u8a8d", listOf(500, 600, 999, 700)))
        assertEquals(IrrevAction.pay, d.classify("phone_tap", args("""{"ref":"@e3","snapshotId":"s1"}"""), pay)?.action)
        assertNotNull(d.paymentPage(pay))
    }

    // I3:\u591f\u957f\u7684\u6a2a\u6ed1\u4ece\u5217\u8868\u884c\u8d77\u624b = \u6ed1\u52a8\u5220\u9664
    @Test fun longHorizontalSwipeOnRowIsDelete() {
        val s = snap(el("@e1", "\u5f20\u4e09 \u6628\u5929", listOf(0, 300, 999, 400)), el("@e2", "", listOf(0, 0, 999, 999), clickable = false, scrollable = true))
        assertEquals(Irreversible(IrrevAction.delete, "swipe on \u5f20\u4e09 \u6628\u5929"),
            d.classify("phone_swipe", args("""{"startX":900,"startY":350,"endX":300,"endY":350}"""), null, s))
        assertNull("\u592a\u77ed", d.classify("phone_swipe", args("""{"startX":900,"startY":350,"endX":600,"endY":350}"""), null, s))
        assertNull("\u7ad6\u6ed1", d.classify("phone_swipe", args("""{"startX":500,"startY":800,"endX":500,"endY":200}"""), null, s))
        assertNull("\u4e0d\u5728\u884c\u4e0a", d.classify("phone_swipe", args("""{"startX":900,"startY":700,"endX":300,"endY":700}"""), null, s))
        assertEquals(IrrevAction.delete, d.classify("phone_scroll", args("""{"direction":"left","amount":5,"x":500,"y":350}"""), null, s)?.action)
        assertNull("\u9ed8\u8ba4\u5e45\u5ea6\u4e0d\u591f\u957f", d.classify("phone_scroll", args("""{"direction":"left","x":500,"y":350}"""), null, s))
        assertNull(d.classify("phone_scroll", args("""{"direction":"down","amount":10}"""), null, s))
    }

    // \u7b2c\u4e8c\u8f6e 3:\u91d1\u989d\u5f39\u7a97\u538b\u5728\u5546\u54c1\u9875\u4e0a,\u6309\u4ed8\u6b3e\u7b97,\u4e0d\u80fd\u501f\u300c\u4e0b\u5355\u300d\u653e\u884c
    @Test fun amountOverOrderPageIsOrderPayWordIsPay() {
        // \u5546\u54c1\u9875\u4e0a\u9009\u89c4\u683c:\u7acb\u5373\u8d2d\u4e70 + \u4ef7\u683c + \u786e\u5b9a,\u6ca1\u6709\u4ed8\u6b3e\u8bcd → \u4e0b\u5355(\u53ef\u540c\u610f,\u5e76\u6309\u91d1\u989d\u7ed1\u5b9a),\u4e0d\u662f\u4ed8\u6b3e
        val s = snap(
            el("@e1", "\u7acb\u5373\u8d2d\u4e70", listOf(0, 900, 999, 999)),
            el("@e2", "¥25.00", listOf(0, 500, 999, 560), clickable = false),
            el("@e3", "\u786e\u8ba4", listOf(500, 600, 999, 700)),
        )
        assertEquals(IrrevAction.order, d.classify("phone_tap", args("""{"ref":"@e3","snapshotId":"s1"}"""), s)?.action)
        // \u4ed8\u6b3e\u9762\u677f:¥25.00 + \u786e\u8ba4 + \u652f\u4ed8 → \u4ed8\u6b3e
        val sheet = snap(
            el("@e1", "\u652f\u4ed8", listOf(0, 300, 999, 360), clickable = false),
            el("@e2", "¥25.00", listOf(0, 400, 999, 460), clickable = false),
            el("@e3", "\u786e\u8ba4", listOf(500, 600, 999, 700)),
        )
        assertEquals(IrrevAction.pay, d.classify("phone_tap", args("""{"ref":"@e3","snapshotId":"s1"}"""), sheet)?.action)
        // \u540c\u5c4f\u6709\u4ed8\u6b3e\u8bcd:\u4ed8\u6b3e\u4f18\u5148
        val both = snap(el("@e1", "\u5220\u9664", listOf(0, 0, 99, 99)), el("@e2", "\u4ed8\u6b3e", listOf(0, 200, 99, 299)), el("@e3", "\u786e\u5b9a", listOf(500, 600, 999, 700)))
        assertEquals(IrrevAction.pay, d.classify("phone_tap", args("""{"ref":"@e3","snapshotId":"s1"}"""), both)?.action)
        // \u5220\u9664\u786e\u8ba4\u6846\u91cc\u6709\u4ef7\u683c,\u4ecd\u662f\u5220\u9664
        val del = snap(el("@e1", "\u786e\u5b9a\u5220\u9664\u8fd9\u4ef6\u5546\u54c1?", listOf(0, 300, 999, 400), clickable = false), el("@e2", "¥25.00", listOf(0, 0, 99, 99), clickable = false), el("@e3", "\u786e\u5b9a", listOf(500, 600, 999, 700)))
        assertEquals(IrrevAction.delete, d.classify("phone_tap", args("""{"ref":"@e3","snapshotId":"s1"}"""), del)?.action)
    }

    // \u7b2c\u4e8c\u8f6e 4:\u8ba2\u5355\u72b6\u6001\u3001\u8bb0\u5f55\u4e00\u7c7b\u7684\u6807\u7b7e\u4e0d\u662f\u52a8\u4f5c
    @Test fun statusLabelsAreNotActions() {
        for (w in listOf("\u5f85\u4ed8\u6b3e", "\u5f85\u652f\u4ed8", "\u4ed8\u6b3e\u6210\u529f", "\u5df2\u652f\u4ed8", "\u9000\u6b3e/\u552e\u540e", "\u8d2d\u4e70\u8bb0\u5f55", "\u5fae\u4fe1\u7ea2\u5305", "\u652f\u4ed8\u660e\u7ec6", "\u5220\u9664\u8bb0\u5f55\u5217\u8868")) {
            assertNull(w, d.matchName(w))
        }
        for ((w, a) in listOf("\u53d1\u7ea2\u5305" to IrrevAction.pay, "\u585e\u94b1\u8fdb\u7ea2\u5305" to IrrevAction.pay, "\u7ea2\u5305" to IrrevAction.pay,
            "\u7533\u8bf7\u9000\u6b3e" to IrrevAction.order, "\u786e\u8ba4\u4ed8\u6b3e" to IrrevAction.pay)) {
            assertEquals(w, a, d.matchName(w))
        }
        // \u72b6\u6001\u6807\u7b7e\u4e5f\u4e0d\u7ed9\u901a\u7528\u300c\u786e\u8ba4\u300d\u5f53\u4e0a\u4e0b\u6587
        val tabs = snap(el("@e1", "\u5f85\u4ed8\u6b3e", listOf(0, 0, 99, 99)), el("@e2", "\u786e\u8ba4", listOf(500, 600, 999, 700)))
        assertNull(d.classify("phone_tap", args("""{"ref":"@e2","snapshotId":"s1"}"""), tabs))
    }

    // \u7b2c\u4e8c\u8f6e 5:\u641c\u7d22\u6846\u91cc\u56de\u8f66\u4e0d\u7b97\u53d1\u9001
    @Test fun searchFieldsRecognized() {
        // \u53ea\u663e\u793a\u63a8\u8350\u8bcd\u7684\u641c\u7d22\u6846,\u9760\u8d44\u6e90 ID \u8ba4\u51fa
        val hinted = snap(UiElement("@e1", "edit", "iPhone 16 Pro", 0, 0, listOf(0, 50, 800, 120), "search_edit_frame", true, true, false, hint = true, focused = true))
        assertNull(d.classify("phone_press_key", args("""{"key":"KEYCODE_ENTER"}"""), hinted))
        // \u7ed3\u679c\u9875\u4e0a\u7559\u7740\u4e0a\u6b21\u7684\u641c\u7d22\u8bcd,\u540c\u4e00\u884c\u6709\u300c\u641c\u7d22\u300d\u6309\u94ae
        val results = snap(el("@e1", "\u8033\u673a", listOf(0, 50, 800, 120), editable = true, focused = true), el("@e2", "\u641c\u7d22", listOf(820, 60, 990, 110)))
        assertNull(d.classify("phone_type_text", args("""{"text":"\u84dd\u7259\u8033\u673a","pressEnter":true}"""), results))
        assertNull(d.classify("phone_press_key", args("""{"key":"66"}"""), results))
        // \u300c\u641c\u7d22\u300d\u6309\u94ae\u5728\u522b\u7684\u884c:\u4ecd\u6309\u53d1\u9001
        val chat = snap(el("@e1", "\u8033\u673a", listOf(0, 900, 800, 999), editable = true, focused = true), el("@e2", "\u641c\u7d22", listOf(820, 60, 990, 110)))
        assertEquals(IrrevAction.send, d.classify("phone_press_key", args("""{"key":"66"}"""), chat)?.action)
    }

    // \u53ef\u9009:\u8d77\u624b\u70b9\u5728\u77ee\u7684\u53ef\u6eda\u52a8\u533a(\u8f6e\u64ad)\u91cc\u4e0d\u7b97\u6ed1\u52a8\u5220\u9664
    @Test fun swipeInsideCarouselIsNotDelete() {
        val s = snap(el("@e1", "\u63a8\u8350 \u65b0\u54c1", listOf(0, 300, 999, 400)), el("@e2", "", listOf(0, 250, 999, 450), clickable = false, scrollable = true))
        assertNull(d.classify("phone_swipe", args("""{"startX":900,"startY":350,"endX":300,"endY":350}"""), null, s))
    }

    // 0b-1:\u8f93\u5165\u6846\u91cc\u6253\u7684\u5b57\u4e0d\u662f\u63d0\u793a\u8bed,\u91cc\u9762\u7684\u300c\u641c\u7d22\u300d\u300csearch\u300d\u4e0d\u7b97\u641c\u7d22\u6846
    @Test fun searchWordsInTypedTextAreNotSearch() {
        val chat = snap(el("@e1", "\u5e2e\u6211\u641c\u7d22\u4e00\u4e0b", listOf(0, 900, 800, 999), editable = true, focused = true))
        assertEquals(IrrevAction.send, d.classify("phone_press_key", args("""{"key":"KEYCODE_ENTER"}"""), chat)?.action)
        val en = snap(el("@e1", "research this", listOf(0, 900, 800, 999), editable = true, focused = true))
        assertEquals(IrrevAction.send, d.classify("phone_type_text", args("""{"text":" please","pressEnter":true}"""), en)?.action)
        // \u63d0\u793a\u8bed\u91cc\u7684\u300c\u641c\u7d22\u300d\u4ecd\u7b97
        val hinted = snap(el("@e1", "\u641c\u7d22\u5546\u54c1", listOf(0, 0, 999, 100), editable = true, focused = true, hint = true))
        assertNull(d.classify("phone_press_key", args("""{"key":"KEYCODE_ENTER"}"""), hinted))
    }

    // 0b-3:\u53ef\u6eda\u52a8\u533a\u91cc\u7684\u4ef7\u683c\u4e0d\u7b97\u4e0a\u4e0b\u6587;\u53ea\u6709\u91d1\u989d\u6ca1\u6709\u4ed8\u6b3e\u8bcd\u7684\u786e\u8ba4\u6309\u4e0b\u5355\u7b97
    @Test fun amountsInsideScrollablesAreNotContext() {
        // \u7b5b\u9009\u9762\u677f:\u53ef\u6eda\u52a8\u7684\u4ef7\u683c\u5217\u8868 + \u5e95\u90e8\u300c\u786e\u5b9a\u300d
        val filter = snap(
            el("@e1", "", listOf(0, 200, 999, 800), clickable = false, scrollable = true),
            el("@e2", "¥0-50", listOf(0, 250, 999, 300)),
            el("@e3", "¥50-100", listOf(0, 320, 999, 370)),
            el("@e4", "\u786e\u5b9a", listOf(500, 850, 999, 950)),
        )
        assertNull(d.classify("phone_tap", args("""{"ref":"@e4","snapshotId":"s1"}"""), filter))
        // \u5217\u8868\u91cc\u7684\u4ef7\u683c\u5728\u6eda\u52a8\u533a\u91cc,\u6eda\u52a8\u533a\u5916\u7684\u91d1\u989d\u624d\u7b97
        val sizes = snap(
            el("@e1", "", listOf(0, 0, 999, 700), clickable = false, scrollable = true),
            el("@e2", "¥99.00", listOf(0, 100, 999, 160), clickable = false),
            el("@e3", "\u7acb\u5373\u8d2d\u4e70", listOf(0, 900, 999, 999)),
            el("@e4", "\u786e\u5b9a", listOf(500, 750, 999, 850)),
        )
        assertEquals(IrrevAction.order, d.classify("phone_tap", args("""{"ref":"@e4","snapshotId":"s1"}"""), sizes)?.action)
        assertTrue(d.classify("phone_tap", args("""{"ref":"@e4","snapshotId":"s1"}"""), sizes)?.action != IrrevAction.pay)
    }

    // \u4fee\u590d 1 C1:\u4ed8\u6b3e\u9762\u677f\u6574\u4e2a\u5728\u53ef\u6eda\u52a8\u533a\u91cc\u3001\u70b9\u7684\u786e\u8ba4\u4e5f\u5728\u91cc\u9762,\u91d1\u989d\u7167\u6837\u7b97\u4e0a\u4e0b\u6587;\u5408\u8ba1\u4e00\u7c7b\u603b\u7b97
    @Test fun sheetInsideScrollableStillHasContext() {
        val sheet = snap(
            el("@e0", "", listOf(0, 0, 999, 999), clickable = false, scrollable = true),
            el("@e1", "\u5b9e\u4ed8 ¥ 39.90", listOf(0, 300, 999, 400), clickable = false),
            el("@e2", "\u786e\u8ba4", listOf(500, 500, 999, 600)),
        )
        assertEquals(IrrevAction.order, d.classify("phone_tap", args("""{"ref":"@e2","snapshotId":"s1"}"""), sheet)?.action)
        val plainPrice = snap(
            el("@e0", "", listOf(0, 0, 999, 999), clickable = false, scrollable = true),
            el("@e1", "¥ 39.90", listOf(0, 300, 999, 400), clickable = false),
            el("@e2", "\u786e\u8ba4", listOf(500, 500, 999, 600)),
        )
        assertNotNull(d.classify("phone_tap", args("""{"ref":"@e2","snapshotId":"s1"}"""), plainPrice))
        // \u5408\u8ba1\u5728\u6eda\u52a8\u533a\u91cc\u3001\u6309\u94ae\u5728\u5916\u9762:\u5408\u8ba1\u4ecd\u7b97
        val total = snap(
            el("@e0", "", listOf(0, 0, 999, 800), clickable = false, scrollable = true),
            el("@e1", "\u5408\u8ba1 ¥88", listOf(0, 300, 999, 400), clickable = false),
            el("@e2", "\u786e\u5b9a", listOf(500, 850, 999, 950)),
        )
        assertEquals(IrrevAction.order, d.classify("phone_tap", args("""{"ref":"@e2","snapshotId":"s1"}"""), total)?.action)
    }

    // \u4fee\u590d 1 I2:\u6709\u91d1\u989d\u65f6\u4ed8\u6b3e\u65b9\u5f0f\u3001\u82f1\u6587 Pay\u3001\u4efb\u610f\u957f\u5ea6\u6bb5\u91cc\u7684\u652f\u4ed8/\u4ed8\u6b3e\u90fd\u6309\u4ed8\u6b3e;\u65b0\u7684\u4ed8\u6b3e\u5f3a\u8bcd
    @Test fun paySheetWordingWithAmountIsPay() {
        // \u5e95\u90e8\u4ed8\u6b3e\u9762\u677f:\u91d1\u989d\u3001\u4ed8\u6b3e\u65b9\u5f0f\u3001\u786e\u8ba4\u6309\u94ae\u90fd\u5728\u4e0b\u534a\u5c4f
        fun sheet(word: String) = snap(
            el("@e1", "¥25.00", listOf(0, 600, 999, 660), clickable = false),
            el("@e2", word, listOf(0, 700, 999, 760), clickable = false),
            el("@e3", "\u786e\u8ba4", listOf(500, 850, 999, 950)),
        )
        for (w in listOf("\u652f\u4ed8\u65b9\u5f0f", "\u4ed8\u6b3e\u65b9\u5f0f", "\u652f\u4ed8\u5b9d", "\u96f6\u94b1", "\u8d26\u6237\u4f59\u989d", "\u62db\u5546\u94f6\u884c\u5361(1234)", "\u6536\u94f6\u53f0", "\u514d\u5bc6\u652f\u4ed8\u5df2\u5f00\u542f", "\u4f7f\u7528\u6307\u7eb9", "\u8bf7\u8f93\u5165\u652f\u4ed8\u5bc6\u7801",
            "Pay with card", "Payment method", "Checkout total", "\u672c\u6b21\u5c06\u4ece\u4f60\u7684\u8d26\u6237\u4e2d\u652f\u4ed8\u8fd9\u7b14\u6b3e\u9879\u7ed9\u5546\u5bb6\u5b8c\u6210\u8ba2\u5355")) {
            assertEquals(w, IrrevAction.pay, d.classify("phone_tap", args("""{"ref":"@e3","snapshotId":"s1"}"""), sheet(w))?.action)
        }
        for (w in listOf("\u6536\u94f6\u53f0", "\u4e70\u5355", "\u5145\u503c", "\u63d0\u73b0", "\u8f6c\u51fa", "\u6253\u8d4f", "\u7f34\u8d39")) assertEquals(w, IrrevAction.pay, d.matchName(w))
        for (w in listOf("\u5f85\u4ed8\u6b3e", "\u5145\u503c\u8bb0\u5f55", "\u63d0\u73b0\u660e\u7ec6")) assertNull(w, d.matchName(w))
        // \u6ca1\u6709\u91d1\u989d\u65f6\u4ed8\u6b3e\u65b9\u5f0f\u5b57\u6837\u4e0d\u7b97
        val noAmount = snap(el("@e1", "\u96f6\u94b1", listOf(0, 400, 999, 460), clickable = false), el("@e2", "\u786e\u8ba4", listOf(500, 600, 999, 700)))
        assertNull(d.classify("phone_tap", args("""{"ref":"@e2","snapshotId":"s1"}"""), noAmount))
    }

    // \u4fee\u590d 1 M9:\u8d44\u6e90 ID \u91cc\u7684 search \u6309\u5355\u8bcd\u8ba4
    @Test fun searchResourceIdOnWordBoundary() {
        val research = snap(el("@e1", "", listOf(0, 900, 800, 999), res = "com.x:id/research_input", editable = true, focused = true))
        assertEquals(IrrevAction.send, d.classify("phone_press_key", args("""{"key":"KEYCODE_ENTER"}"""), research)?.action)
        val camel = snap(el("@e1", "", listOf(0, 0, 800, 99), res = "com.x:id/etSearch", editable = true, focused = true))
        assertNull(d.classify("phone_press_key", args("""{"key":"KEYCODE_ENTER"}"""), camel))
    }

    // \u4fee\u590d 2-1:\u91d1\u989d\u62c6\u6210\u51e0\u6bb5(\u5b9e\u4ed8 | ¥ | 39.90)\u4e5f\u7b97\u4e0a\u4e0b\u6587;\u5408\u8ba1\u4e00\u7c7b\u5b57\u6837\u6ca1\u5e26\u6570\u4e5f\u7b97
    @Test fun splitAmountRowIsContext() {
        fun row(scrolled: Boolean) = snap(
            *listOfNotNull(
                if (scrolled) el("@e0", "", listOf(0, 0, 999, 999), clickable = false, scrollable = true) else null,
                el("@e1", "\u5b9e\u4ed8", listOf(0, 700, 200, 760), clickable = false),
                el("@e2", "¥", listOf(210, 700, 240, 760), clickable = false),
                el("@e3", "39.90", listOf(250, 700, 400, 760), clickable = false),
                el("@e4", "\u786e\u8ba4", listOf(500, 850, 999, 950)),
            ).toTypedArray(),
        )
        assertNotNull(d.classify("phone_tap", args("""{"ref":"@e4","snapshotId":"s1"}"""), row(false)))
        assertNotNull(d.classify("phone_tap", args("""{"ref":"@e4","snapshotId":"s1"}"""), row(true)))
        val noLabel = snap(
            el("@e2", "¥", listOf(210, 700, 240, 760), clickable = false),
            el("@e3", "39.90", listOf(250, 700, 400, 760), clickable = false),
            el("@e4", "\u786e\u8ba4", listOf(500, 850, 999, 950)),
        )
        assertNotNull(d.classify("phone_tap", args("""{"ref":"@e4","snapshotId":"s1"}"""), noLabel))
    }

    // \u4fee\u590d 2-2:\u4ecb\u7ecd\u4ed8\u6b3e\u65b9\u5f0f\u7684\u5b57\u6837\u4e0d\u7b97\u4ed8\u6b3e\u9762\u677f;\u65b0\u7684\u4ed8\u6b3e\u8bcd\u53ea\u8ba4\u6309\u94ae\u672c\u8eab
    @Test fun paymentOptionAdsAreNotPaySheets() {
        val picker = snap(
            el("@e1", "\u652f\u6301\u82b1\u5457\u4ed8\u6b3e", listOf(0, 600, 999, 660), clickable = false),
            el("@e2", "¥99.00", listOf(0, 700, 999, 760), clickable = false),
            el("@e3", "\u786e\u5b9a", listOf(500, 850, 999, 950)),
        )
        assertEquals(IrrevAction.order, d.classify("phone_tap", args("""{"ref":"@e3","snapshotId":"s1"}"""), picker)?.action)
        val cod = snap(
            el("@e1", "\u8d27\u5230\u4ed8\u6b3e", listOf(0, 300, 999, 360), clickable = false),
            el("@e2", "¥99.00", listOf(0, 200, 999, 260), clickable = false),
            el("@e3", "\u786e\u5b9a", listOf(500, 850, 999, 950)),
        )
        assertTrue(d.classify("phone_tap", args("""{"ref":"@e3","snapshotId":"s1"}"""), cod)?.action != IrrevAction.pay)
        // \u9875\u9762\u4e0a\u534a\u90e8\u7684\u300c\u4f59\u989d\u300d\u4e0d\u662f\u4ed8\u6b3e\u9762\u677f
        val page = snap(
            el("@e1", "\u8d26\u6237\u4f59\u989d", listOf(0, 100, 999, 160), clickable = false),
            el("@e2", "¥99.00", listOf(0, 200, 999, 260), clickable = false),
            el("@e3", "\u786e\u5b9a", listOf(500, 850, 999, 950)),
        )
        assertTrue(d.classify("phone_tap", args("""{"ref":"@e3","snapshotId":"s1"}"""), page)?.action != IrrevAction.pay)
        for (w in listOf("\u5145\u503c\u4e2d\u5fc3", "\u8bdd\u8d39\u5145\u503c", "\u751f\u6d3b\u7f34\u8d39", "\u4f18\u60e0\u4e70\u5355", "\u6536\u6b3e\u7801", "\u63d0\u73b0\u5165\u53e3")) assertNull(w, d.matchName(w))
        for (w in listOf("\u7acb\u5373\u5145\u503c", "\u786e\u8ba4\u7f34\u8d39", "\u53bb\u4e70\u5355", "\u5145\u503c")) assertEquals(w, IrrevAction.pay, d.matchName(w))
    }

    // \u6539\u8f93\u5165\u6846\u91cc\u7684\u5b57\u4e0d\u662f\u4e0d\u53ef\u9006\u64cd\u4f5c:\u6e05\u7a7a\u641c\u7d22\u6846\u3001\u70b9\u8fdb\u6709\u5b57\u7684\u8f93\u5165\u6846\u3001\u6e05\u7a7a\u6587\u5b57\u5de5\u5177\u90fd\u4e0d\u62e6;\u4e4b\u540e\u7684\u63d0\u4ea4\u7167\u5e38\u5224
    @Test fun editingTextInAFieldIsNeverIrreversible() {
        val field = el("@e1", "\u5220\u9664\u804a\u5929\u8bb0\u5f55\u600e\u4e48\u6062\u590d", listOf(100, 100, 800, 160), editable = true)
        val s = snap(
            field,
            el("@e2", "\u6e05\u7a7a", listOf(810, 100, 880, 160)),
            el("@e3", "", listOf(740, 110, 790, 150), res = "com.app:id/iv_clear"),
            el("@e4", "\u641c\u7d22", listOf(890, 100, 990, 160)),
            el("@e5", "\u6e05\u7a7a", listOf(100, 900, 300, 960)),
            el("@e6", "", listOf(700, 110, 735, 150)),
        )
        for (ref in listOf("@e1", "@e2", "@e3", "@e6")) {
            assertNull(ref, d.classify("phone_tap", args("""{"ref":"$ref","snapshotId":"s1","target":"\u6e05\u7a7a\u641c\u7d22\u6846"}"""), s))
        }
        // \u5750\u6807\u70b9\u5728\u6e05\u7a7a\u952e\u4e0a
        assertNull(d.classify("phone_tap", args("""{"x":845,"y":130}"""), s))
        // \u6e05\u7a7a\u6587\u5b57\u3001\u53ea\u6253\u5b57\u4e0d\u56de\u8f66:\u4e0d\u5224
        assertFalse(d.needsCheck("phone_clear_text", args("""{"ref":"@e1","snapshotId":"s1"}""")))
        assertNull(d.classify("phone_type_text", args("""{"ref":"@e1","snapshotId":"s1","text":"\u5220\u9664"}"""), s))
        // \u79bb\u8f93\u5165\u6846\u5f88\u8fdc\u7684\u300c\u6e05\u7a7a\u300d(\u6e05\u7a7a\u8d2d\u7269\u8f66\u3001\u6e05\u7a7a\u5386\u53f2)\u7167\u6837\u662f\u5220\u9664
        assertEquals(IrrevAction.delete, d.classify("phone_tap", args("""{"ref":"@e5","snapshotId":"s1"}"""), s)?.action)
    }

    @Test fun namedSendInsideAnEditorStillCounts() {
        // \u7f51\u9875\u7f16\u8f91\u533a\u6574\u5757\u53ef\u7f16\u8f91,\u53d1\u9001\u952e\u753b\u5728\u91cc\u9762:\u6709\u540d\u5b57\u7684\u7167\u5e38\u5224
        val s = snap(el("@e1", "", listOf(0, 800, 999, 990), editable = true), el("@e2", "\u53d1\u9001", listOf(850, 900, 990, 980)),
            el("@e3", "", listOf(700, 900, 840, 980), res = "com.app:id/btn_send"))
        assertEquals(IrrevAction.send, d.classify("phone_tap", args("""{"ref":"@e2","snapshotId":"s1"}"""), s)?.action)
        assertEquals(IrrevAction.send, d.classify("phone_tap", args("""{"ref":"@e3","snapshotId":"s1"}"""), s)?.action)
    }

    @Test fun browserInteractKeysAndDrags() {
        val tool = "web_interact"
        val s = snap(
            el("@e1", "\u7559\u8a00", listOf(0, 100, 999, 200), editable = true, focused = true),
            el("@e2", "\u5220\u9664", listOf(800, 900, 990, 990)),
            el("@e3", "\u6ed1\u52a8\u652f\u4ed8", listOf(0, 500, 999, 600)),
            el("@e4", "\u5361\u7247", listOf(0, 300, 999, 400)),
        )
        for (k in listOf("Enter", "Control+Enter", "Shift+Return")) {
            assertTrue(k, d.needsCheck(tool, args("""{"action":"key","key":"$k"}""")))
            assertEquals(k, IrrevAction.send, d.classify(tool, args("""{"action":"key","key":"$k"}"""), s)?.action)
        }
        // \u7a7a\u683c\u5728\u6309\u94ae\u4e0a\u548c\u70b9\u4e00\u4e0b\u4e00\u6837;\u5728\u8f93\u5165\u6846\u91cc\u53ea\u662f\u6253\u5b57
        assertTrue(d.needsCheck(tool, args("""{"action":"key","key":"Space"}""")))
        assertNull(d.classify(tool, args("""{"action":"key","key":"Space"}"""), s))
        val onButton = snap(el("@e2", "\u5220\u9664", listOf(800, 900, 990, 990), focused = true))
        assertEquals(IrrevAction.delete, d.classify(tool, args("""{"action":"key","key":"Space"}"""), onButton)?.action)
        // \u6fc0\u6d3b\u952e(\u56de\u8f66\u3001\u7a7a\u683c\u53ca\u5e26\u4fee\u9970\u952e\u7684\u5f62\u5f0f)\u6309\u70b9\u7126\u70b9\u5224:\u7126\u70b9\u5728\u300c\u5220\u9664\u300d\u4e0a\u5c31\u62e6,\u8f93\u5165\u6846\u91cc\u7684\u7a7a\u683c\u662f\u6253\u5b57
        for (k in listOf("Shift+Space", "Control+Space", "Control+Enter")) {
            val a = args("""{"action":"key","key":"$k"}""")
            assertTrue(k, d.needsCheck(tool, a))
            assertEquals(k, IrrevAction.delete, d.classify(tool, a, onButton)?.action)
        }
        assertNull(d.classify(tool, args("""{"action":"key","key":"Shift+Space"}"""), s))
        // \u632a\u7126\u70b9\u3001\u5173\u95ed\u4e0d\u5224,\u7126\u70b9\u5728\u300c\u5220\u9664\u300d\u4e0a\u4e5f\u4e00\u6837;\u65b9\u5411\u952e\u53ea\u5bf9\u9009\u62e9\u63a7\u4ef6
        for (k in listOf("Tab", "Shift+Tab", "Escape", "ArrowDown", "End")) {
            assertNull(k, d.classify(tool, args("""{"action":"key","key":"$k"}"""), onButton))
        }
        // \u8f93\u5165\u6846\u91cc\u7684\u952e\u90fd\u662f\u7f16\u8f91
        for (k in listOf("Tab", "Escape", "Control+A", "ArrowDown", "d", "Backspace", "Delete", "Control+D")) {
            assertNull(k, d.classify(tool, args("""{"action":"key","key":"$k"}"""), s))
        }
        assertFalse(d.needsCheck(tool, args("""{"action":"key","key":"bogus"}""")))
    }

    @Test fun browserInteractSelectionKeysJudgedByTheControl() {
        val tool = "web_interact"
        fun ui(ref: String, role: String, name: String, b: List<Int>, focused: Boolean = false) =
            UiElement(ref, role, name, 0, 0, b, null, true, false, false, focused = focused)
        val list = snap(
            ui("@e1", "listbox", "\u64cd\u4f5c", listOf(0, 100, 999, 400), focused = true),
            ui("@e2", "option", "\u5f52\u6863", listOf(0, 100, 999, 200)),
            ui("@e3", "option", "\u5220\u9664", listOf(0, 200, 999, 300)),
        )
        val radios = snap(
            ui("@e1", "radio", "\u666e\u901a\u914d\u9001", listOf(0, 100, 500, 200), focused = true),
            ui("@e2", "radio", "\u7acb\u5373\u652f\u4ed8", listOf(500, 100, 999, 200)),
        )
        val city = snap(ui("@e1", "combobox", "\u57ce\u5e02", listOf(0, 100, 999, 200), focused = true), ui("@e2", "button", "\u5220\u9664", listOf(0, 500, 999, 600)))
        val button = snap(ui("@e1", "button", "\u5220\u9664", listOf(0, 100, 999, 200), focused = true))
        for (k in listOf("ArrowDown", "ArrowUp", "Home", "End", "PageDown", "d", "Shift+D")) {
            val a = args("""{"action":"key","key":"$k"}""")
            assertEquals(k, IrrevAction.delete, d.classify(tool, a, list)?.action)
            assertEquals(k, IrrevAction.pay, d.classify(tool, a, radios)?.action)
            // \u63a7\u4ef6\u548c\u5b83\u80fd\u9009\u5230\u7684\u9879\u90fd\u65e0\u5bb3
            assertNull(k, d.classify(tool, a, city))
        }
        // \u4e0d\u662f\u9009\u62e9\u63a7\u4ef6\u7684\u6309\u94ae\u4e0d\u4f1a\u88ab\u65b9\u5411\u952e\u6fc0\u6d3b(\u5b57\u6bcd\u5728\u6309\u94ae\u4e0a\u662f\u547d\u4ee4\u952e,\u89c1 browserInteractCommandKeys)
        for (k in listOf("ArrowDown", "ArrowUp", "Home", "End", "PageDown")) assertNull(k, d.classify(tool, args("""{"action":"key","key":"$k"}"""), button))
        // \u9009\u62e9\u63a7\u4ef6\u4e0a:\u632a\u7126\u70b9\u3001\u5173\u95ed\u4e0d\u5224,\u5e26 Ctrl \u7684\u5b57\u6bcd\u4e0d\u662f\u6309\u9996\u5b57\u8df3\u9009
        for (k in listOf("Tab", "Escape", "Control+D")) assertNull(k, d.classify(tool, args("""{"action":"key","key":"$k"}"""), list))
    }

    @Test fun browserInteractCommandKeys() {
        val tool = "web_interact"
        fun ui(ref: String, name: String, b: List<Int>, focused: Boolean = false, keys: List<String> = emptyList()) =
            UiElement(ref, "button", name, 0, 0, b, null, true, false, false, focused = focused, keyShortcuts = keys)
        fun hit(k: String, s: ScreenSnapshot) = d.classify(tool, args("""{"action":"key","key":"$k"}"""), s)
        // \u7126\u70b9\u5728\u5143\u7d20\u4e0a:\u5220\u9664\u3001\u9000\u683c\u3001\u5355\u4e2a\u5b57\u6bcd\u6570\u5b57\u3001Ctrl/Alt/Meta+\u5b57\u6bcd\u90fd\u6309\u70b9\u5b83\u5224
        val onTrash = snap(ui("@e1", "\u5220\u9664", listOf(0, 0, 999, 100), focused = true))
        val onCard = snap(ui("@e1", "\u5361\u7247", listOf(0, 0, 999, 100), focused = true))
        for (k in listOf("Delete", "Backspace", "d", "7", "Shift+D", "Control+D", "Alt+1", "Meta+Shift+K")) {
            assertTrue(k, d.needsCheck(tool, args("""{"action":"key","key":"$k"}""")))
            assertEquals(k, IrrevAction.delete, hit(k, onTrash)?.action)
            assertNull(k, hit(k, onCard))
        }
        // \u6ca1\u6709\u7126\u70b9\u5143\u7d20(\u9875\u9762\u672c\u8eab):\u5220\u9664\u3001\u9000\u683c\u4f5c\u7528\u5728\u9875\u9762\u7684\u9009\u4e2d\u9879\u4e0a,\u4e00\u5f8b\u62e6
        val page = snap(ui("@e1", "\u5361\u7247", listOf(0, 0, 999, 100)))
        assertEquals(Irreversible(IrrevAction.delete, "Delete:\u7126\u70b9\u4e0d\u660e"), hit("Delete", page))
        assertEquals(IrrevAction.delete, hit("Backspace", page)?.action)
        // \u5176\u4f59\u547d\u4ee4\u952e:\u9875\u9762\u6ca1\u58f0\u660e\u5c31\u653e\u884c
        for (k in listOf("d", "Control+K", "Alt+s")) assertNull(k, hit(k, page))
        // \u9875\u9762\u58f0\u660e\u4e86\u5feb\u6377\u952e:\u6309\u90a3\u4e2a\u63a7\u4ef6\u5224(aria-keyshortcuts\u3001accesskey \u6362\u6210\u7684 Alt+\u952e)
        val declared = snap(
            ui("@e1", "\u5220\u9664\u90ae\u4ef6", listOf(0, 0, 999, 100), keys = listOf("Control+Shift+K", "#")),
            ui("@e2", "\u53d1\u9001", listOf(0, 200, 999, 300), keys = listOf("Alt+s")),
            ui("@e3", "\u5237\u65b0", listOf(0, 400, 999, 500), keys = listOf("r")),
        )
        assertEquals(IrrevAction.delete, hit("Shift+Control+K", declared)?.action)
        assertNull(hit("Control+K", declared))
        assertEquals(IrrevAction.send, hit("Alt+S", declared)?.action)
        assertNull(hit("r", declared))
        // \u7126\u70b9\u5728\u65e0\u5bb3\u5143\u7d20\u4e0a,\u4f46\u6309\u7684\u662f\u9875\u9762\u58f0\u660e\u7ed9\u300c\u53d1\u9001\u300d\u7684\u952e
        val focusedElsewhere = snap(ui("@e1", "\u5361\u7247", listOf(0, 0, 999, 100), focused = true), ui("@e2", "\u53d1\u9001", listOf(0, 200, 999, 300), keys = listOf("Alt+s")))
        assertEquals(IrrevAction.send, hit("Alt+s", focusedElsewhere)?.action)
    }

    @Test fun browserInteractDragsAndSelects() {
        val tool = "web_interact"
        val s = snap(
            el("@e1", "\u7559\u8a00", listOf(0, 100, 999, 200), editable = true, focused = true),
            el("@e2", "\u5220\u9664", listOf(800, 900, 990, 990)),
            el("@e3", "\u6ed1\u52a8\u652f\u4ed8", listOf(0, 500, 999, 600)),
            el("@e4", "\u5361\u7247", listOf(0, 300, 999, 400)),
        )
        // \u62d6\u5230\u5220\u9664\u533a\u3001\u62d6\u52a8\u300c\u6ed1\u52a8\u652f\u4ed8\u300d;\u62d6\u5361\u7247\u5230\u7a7a\u767d\u5904\u4e0d\u7b97
        assertEquals(Irreversible(IrrevAction.delete, "drag:\u5220\u9664"),
            d.classify(tool, args("""{"action":"drag","ref":"@e4","snapshotId":"s1","toRef":"@e2"}"""), s))
        assertEquals(IrrevAction.pay, d.classify(tool, args("""{"action":"drag","ref":"@e3","snapshotId":"s1","toX":990,"toY":550}"""), s)?.action)
        assertEquals(IrrevAction.delete, d.classify(tool, args("""{"action":"drag","x":500,"y":350,"toX":900,"toY":950}"""), s)?.action)
        assertNull(d.classify(tool, args("""{"action":"drag","ref":"@e4","snapshotId":"s1","toX":500,"toY":700}"""), s))
        // \u60ac\u505c\u4e0d\u5224
        assertFalse(d.needsCheck(tool, args("""{"action":"hover","ref":"@e2","snapshotId":"s1"}""")))
        // \u4e0b\u62c9\u9009\u62e9\u6309\u4e0b\u62c9\u6846\u672c\u8eab\u548c\u9009\u4e2d\u7684\u90a3\u4e00\u9879\u5224
        val form = snap(el("@e1", "\u57ce\u5e02", listOf(0, 100, 999, 200)), el("@e2", "\u63d0\u4ea4\u65b9\u5f0f", listOf(0, 300, 999, 400)), el("@e3", "\u5220\u9664", listOf(0, 500, 999, 600)))
        assertTrue(d.needsCheck(tool, args("""{"action":"select","ref":"@e1","snapshotId":"s1","option":"\u5317\u4eac"}""")))
        assertNull(d.classify(tool, args("""{"action":"select","ref":"@e1","snapshotId":"s1","option":"\u5317\u4eac"}"""), form))
        assertEquals(Irreversible(IrrevAction.delete, "option:\u5220\u9664\u8d26\u6237"),
            d.classify(tool, args("""{"action":"select","ref":"@e1","snapshotId":"s1","option":"\u5220\u9664\u8d26\u6237"}"""), form))
        assertEquals(IrrevAction.delete, d.classify(tool, args("""{"action":"select","ref":"@e3","snapshotId":"s1","option":"x"}"""), form)?.action)
    }
}
