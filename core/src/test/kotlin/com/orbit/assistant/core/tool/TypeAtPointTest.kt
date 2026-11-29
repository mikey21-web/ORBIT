package com.orbit.assistant.core.tool

import com.orbit.assistant.core.assembly.toolDispatcher
import com.orbit.assistant.core.safety.gate.IrreversibleDetector
import com.orbit.assistant.core.model.Part
import com.orbit.assistant.core.prompt.Feedback
import com.orbit.assistant.core.safety.gate.GateTarget
import com.orbit.assistant.core.screen.uistate.ActionResult
import com.orbit.assistant.core.screen.uistate.ScreenPort
import com.orbit.assistant.core.screen.uistate.UnseenField
import com.orbit.assistant.core.screen.uistate.Verification
import com.orbit.assistant.core.screen.vision.JvmTestImageOps
import com.orbit.assistant.core.screen.vision.LocScreen
import com.orbit.assistant.core.screen.vision.VisionService
import com.orbit.assistant.core.screen.vision.says
import com.orbit.assistant.core.screen.vision.uiEl
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** \u5f80\u4e00\u70b9\u4e0a\u6253\u5b57\u3001\u6e05\u7a7a:\u6811\u91cc\u7684\u7f16\u53f7\u7167\u65e7,\u5750\u6807\u548c\u770b\u56fe\u627e\u5230\u7684 @vN \u5148\u70b9\u518d\u7c98\u8d34,\u7c98\u8d34\u7684\u6838\u5bf9\u5c31\u662f\u70b9\u6ca1\u70b9\u4e2d\u7684\u51ed\u636e\u3002 */
class TypeAtPointTest {
    private class PointScreen(
        private val inner: LocScreen = LocScreen(listOf(uiEl("@e1", "WLAN", listOf(0, 100, 999, 160)))),
        var typed: ActionResult = ActionResult.Ok(changed = true, verification = Verification.MATCH),
    ) : ScreenPort by inner {
        val calls = mutableListOf<String>()
        override suspend fun typeText(ref: String?, snapshotId: String?, text: String): ActionResult { calls += "type $ref $text"; return typed }
        override suspend fun typeAt(x: Int, y: Int, text: String): ActionResult { calls += "typeAt $x,$y $text"; return typed }
        override suspend fun clearAt(x: Int, y: Int): ActionResult { calls += "clearAt $x,$y"; return ActionResult.Ok(changed = true) }
        override suspend fun pressKey(keyCode: Int): ActionResult { calls += "key $keyCode"; return ActionResult.Ok() }
    }

    private var seq = 0
    private fun call(name: String, args: String) = Part.ToolCall("t${++seq}", name, args)
    private fun JsonObject.s(k: String) = this[k]!!.jsonPrimitive.content
    private fun d(s: PointScreen) = toolDispatcher(s, vision = VisionService(says(), JvmTestImageOps))

    @Test fun treeRefTypesDirectlyAsBefore() = runTest {
        val s = PointScreen()
        val d = d(s)
        val snap = d.execute(call("phone_observe", "{}")).content.s("snapshotId")
        val r = d.execute(call("phone_type_text", """{"text":"\u4f60\u597d","ref":"@e1","snapshotId":"$snap"}""")).content
        assertEquals(r.toString(), "true", r.s("ok"))
        assertEquals(listOf("type @e1 \u4f60\u597d"), s.calls)
    }

    @Test fun coordinatesTapThenPasteAndMatchIsOk() = runTest {
        val s = PointScreen()
        val r = d(s).execute(call("phone_type_text", """{"text":"\u660e\u5929\u89c1","x":500,"y":900,"pressEnter":true}""")).content
        assertEquals(r.toString(), "true", r.s("ok"))
        // 0–999 \u6362\u6210\u50cf\u7d20,\u53ea\u70b9\u4e00\u6b21\u3001\u6253\u4e00\u6b21;\u6838\u5bf9\u4e00\u81f4\u624d\u6309\u56de\u8f66
        assertEquals(listOf("typeAt 540,2161 \u660e\u5929\u89c1", "key 66"), s.calls)
        assertEquals("match", r.s("verification"))
    }

    @Test fun mismatchAtThePointIsAnErrorAndNotRetried() = runTest {
        val s = PointScreen(typed = UnseenField.typed("\u660e\u5929\u89c1", emptyList(), emptyList(), changed = false, keyboardUp = false, atPoint = true))
        val r = d(s).execute(call("phone_type_text", """{"text":"\u660e\u5929\u89c1","x":500,"y":900,"pressEnter":true}""")).content
        assertEquals("false", r.s("ok"))
        assertEquals(UnseenField.POINT_NOT_TYPED, r.s("error"))
        assertTrue(r.s("message"), Feedback["type.point_not_typed"] in r.s("message"))
        assertEquals(listOf("typeAt 540,2161 \u660e\u5929\u89c1"), s.calls)
    }

    @Test fun unverifiedPasteDoesNotPressEnter() = runTest {
        val s = PointScreen(typed = ActionResult.Ok(changed = true, verification = Verification.UNKNOWN))
        val r = d(s).execute(call("phone_type_text", """{"text":"\u660e\u5929\u89c1","x":500,"y":900,"pressEnter":true}""")).content
        assertEquals("true", r.s("ok")); assertEquals("true", r.s("enterSkipped"))
        assertFalse(s.calls.any { it.startsWith("key") })
    }

    @Test fun hiddenEditorStopsBeforeEnterAndExplainsRecovery() = runTest {
        val screen = PointScreen(typed = ActionResult.Failed("editor_not_visible"))
        val result = d(screen).execute(call("phone_type_text", """{"text":"Draft","x":500,"y":900,"pressEnter":true}""")).content
        assertEquals("false", result.s("ok"))
        assertEquals("editor_not_visible", result.s("error"))
        assertTrue("hand_to_user" in result.s("message"))
        assertEquals(listOf("typeAt 540,2161 Draft"), screen.calls)
    }

    @Test fun visionRefTypesAtTheFoundPoint() = runTest {
        val s = PointScreen()
        val d = d(s)
        val found = d.execute(call("phone_find_visually", """{"target":"WLAN","text":"WLAN"}""")).content
        val r = d.execute(call("phone_type_text", """{"text":"hi","ref":"${found.s("ref")}","snapshotId":"${found.s("snapshotId")}"}""")).content
        assertEquals(r.toString(), "true", r.s("ok"))
        assertEquals(listOf("typeAt 540,312 hi"), s.calls)
        assertEquals("WLAN", r.s("located"))
        // \u6e05\u7a7a\u540c\u6837\u63a5\u53d7\u4e00\u70b9
        val c = d.execute(call("phone_clear_text", """{"x":10,"y":20}""")).content
        assertEquals("true", c.s("ok"))
        assertEquals("clearAt 11,48", s.calls.last())
    }

    @Test fun staleVisionRefIsNotTyped() = runTest {
        val s = PointScreen()
        val r = d(s).execute(call("phone_type_text", """{"text":"hi","ref":"@v9","snapshotId":"loc_x"}""")).content
        assertEquals("ref_expired", r.s("error"))
        assertTrue(s.calls.isEmpty())
    }

    @Test fun refAndPointTogetherAreRejected() = runTest {
        val r = d(PointScreen()).execute(call("phone_type_text", """{"text":"hi","ref":"@e1","snapshotId":"s","x":1,"y":2}""")).content
        assertEquals("invalid_arguments", r.s("error"))
    }

    @Test fun pointTypingJudgesTheTapToo() {
        fun args(s: String) = Json.parseToJsonElement(s).jsonObject
        assertTrue(IrreversibleDetector.needsCheck(GateTarget.Enter, args("""{"text":"hi","x":500,"y":900}""")))
        assertTrue(IrreversibleDetector.needsCheck(GateTarget.Enter, args("""{"text":"hi","ref":"@v1","snapshotId":"loc_1"}""")))
        assertFalse(IrreversibleDetector.needsCheck(GateTarget.Enter, args("""{"text":"hi","ref":"@e1","snapshotId":"s1"}""")))
        // \u90a3\u4e00\u70b9\u4e0a\u662f\u53d1\u9001\u6309\u94ae:\u70b9\u5b83\u5c31\u6309\u53d1\u9001\u5224
        val send = com.orbit.assistant.core.screen.uistate.ScreenSnapshot("s1", "com.example.chat",
            listOf(uiEl("@e1", "\u53d1\u9001", listOf(800, 880, 999, 940)).copy(clickable = true)), 1080, 2400)
        assertTrue(IrreversibleDetector.classify(GateTarget.Enter, args("""{"text":"hi","x":900,"y":910}"""), send, send) != null)
        assertTrue(IrreversibleDetector.classify(GateTarget.Enter, args("""{"text":"hi","x":100,"y":100}"""), send, send) == null)
    }
}
