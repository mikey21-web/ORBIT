package com.orbit.assistant.core.tool

import com.orbit.assistant.core.screen.observation.ObsKind
import com.orbit.assistant.core.model.Part
import com.orbit.assistant.core.screen.uistate.ActionResult
import com.orbit.assistant.core.screen.uistate.PressKeys
import com.orbit.assistant.core.screen.uistate.ScreenPort
import com.orbit.assistant.core.screen.uistate.ScreenSnapshot
import com.orbit.assistant.core.screen.uistate.UiElement
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import com.orbit.assistant.core.screen.uistate.Verification
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import com.orbit.assistant.core.assembly.toolDispatcher

class FakeScreen : ScreenPort {
    val calls = mutableListOf<String>()
    var result: ActionResult = ActionResult.Ok()
    var png: ByteArray? = byteArrayOf(1, 2, 3)
    var snapshots = 0
    private val el = UiElement("@e1", "button", "\u641c\u7d22", 540, 120, listOf(0, 0, 999, 100), "a:id/s", true, false, false)
    override suspend fun snapshot(): ScreenSnapshot {
        snapshots++
        return ScreenSnapshot("snap$snapshots", "com.x", listOf(el), 1080, 2400)
    }
    /** \u548c\u771f\u5b9e\u7aef\u53e3\u4e00\u6837:\u770b\u4e00\u773c\u4e0d\u767b\u8bb0\u7f16\u53f7,\u4e0d\u7b97\u4e00\u6b21\u8bfb\u5c4f\u3002 */
    override suspend fun peek() = ScreenSnapshot("peek", "com.x", listOf(el), 1080, 2400)
    override suspend fun screenshotPng() = png
    override suspend fun tapRef(ref: String, snapshotId: String): ActionResult { calls += "tapRef $ref $snapshotId"; return result }
    override suspend fun tapXY(x: Int, y: Int): ActionResult { calls += "tapXY $x $y"; return result }
    override suspend fun typeText(ref: String?, snapshotId: String?, text: String): ActionResult { calls += "type $ref $snapshotId $text"; return result }
    override suspend fun clearText(ref: String?, snapshotId: String?): ActionResult { calls += "clear $ref"; return result }
    override suspend fun scroll(ref: String?, snapshotId: String?, down: Boolean): ActionResult { calls += "scroll"; return result }
    val swipeMs = mutableListOf<Long>()
    override suspend fun swipe(x1: Int, y1: Int, x2: Int, y2: Int, durationMs: Long): ActionResult { calls += "swipe $x1 $y1 $x2 $y2"; swipeMs += durationMs; return result }
    override suspend fun back(): ActionResult { calls += "back"; return result }
    override suspend fun pressKey(keyCode: Int): ActionResult { calls += "key $keyCode"; return result }
    override suspend fun openApp(packageName: String, cold: Boolean): ActionResult { calls += "open $packageName $cold"; return result }
    override suspend fun waitStable(timeoutMs: Long) = true
    override suspend fun listApps() = listOf("com.x" to "X")
}

class ToolDispatcherTest {
    private fun call(name: String, args: String = "{}") = Part.ToolCall("c1", name, args)
    private fun JsonObject.s(k: String) = this[k]!!.jsonPrimitive.content

    @Test fun callReasonIsTheModelsNoteUnlessTheToolOwnsTheField() {
        val d = toolDispatcher(FakeScreen())
        fun args(json: String) = Json.parseToJsonElement(json).jsonObject
        assertEquals("\u6253\u5f00\u8bbe\u7f6e\u770b\u7535\u91cf", d.callReason("phone_launch_app", args("""{"packageName":"com.x","reason":" \u6253\u5f00\u8bbe\u7f6e\u770b\u7535\u91cf "}""")))
        assertNull(d.callReason("phone_observe", args("{}")))
        assertNull(d.callReason("phone_observe", args("""{"reason":"  "}""")))
        // \u63a5\u7ba1\u7684 reason \u662f\u539f\u56e0\u4ee3\u53f7,\u4e0d\u662f\u7528\u610f
        assertNull(d.callReason("hand_to_user", args("""{"reason":"captcha","message":"m"}""")))
    }

    @Test fun tapByRefCallsPort() = runTest {
        val s = FakeScreen(); val r = toolDispatcher(s).execute(call("phone_tap", """{"ref":"@e3","snapshotId":"abc"}"""))
        assertEquals(listOf("tapRef @e3 abc"), s.calls)
        assertTrue(r.content["ok"]!!.jsonPrimitive.boolean)
    }

    @Test fun tapNormalizedXYConvertsToPixels() = runTest {
        val s = FakeScreen(); toolDispatcher(s).execute(call("phone_tap", """{"x":500,"y":999}"""))
        assertEquals(1, s.snapshots) // \u6ca1\u6709\u5feb\u7167\u65f6\u5148\u53d6\u4e00\u6b21
        assertEquals(listOf("tapXY 540 2399"), s.calls)
    }

    // \u7aef\u53e3\u4e0d\u4f1a\u53cc\u51fb\u65f6\u5982\u5b9e\u62a5\u9519,\u4e0d\u9000\u6210\u5355\u51fb
    @Test fun doubleTapOnAPortThatCannotIsRecoverableError() = runTest {
        val s = FakeScreen(); val r = toolDispatcher(s).execute(call("phone_tap", """{"x":1,"y":1,"clicks":2}"""))
        assertEquals("double_tap_unsupported", r.content.s("error")); assertTrue(s.calls.isEmpty())
    }

    @Test fun badArgsReturnStructuredError() = runTest {
        val d = toolDispatcher(FakeScreen())
        for (a in listOf("""{"ref":"e3","snapshotId":"a"}""", """{"x":1}""", """{"x":1000,"y":1}""", """{"ref":"@e1"}""", """{"x":1,"y":1,"bogus":1}""", "[]", "{")) {
            val r = d.execute(call("phone_tap", a))
            assertEquals(a, "invalid_arguments", r.content.s("error"))
            assertFalse(r.content["ok"]!!.jsonPrimitive.boolean)
            assertTrue(r.content.containsKey("message")); assertTrue(r.content.containsKey("recoverable"))
        }
        val m = d.execute(call("phone_type_text", """{"text":""}""")).content.s("message")
        assertTrue("text" in m)
    }

    @Test fun unknownToolReturnsUnknownToolError() = runTest {
        assertEquals("unknown_tool", toolDispatcher(FakeScreen()).execute(call("phone_fly")).content.s("error"))
        assertEquals("unknown_tool", toolDispatcher(FakeScreen()).execute(call("phone_screenshot")).content.s("error")) // \u89c6\u89c9\u5173\u95ed
    }

    @Test fun staleNodeErrorIsSurfaced() = runTest {
        val s = FakeScreen().apply { result = ActionResult.Failed("ref_expired") }
        val r = toolDispatcher(s).execute(call("phone_tap", """{"ref":"@e1","snapshotId":"old"}"""))
        assertEquals("ref_expired", r.content.s("error")); assertTrue("Read the screen again" in r.content.s("message"))
    }

    @Test fun takeoverOutcome() = runTest {
        val r = toolDispatcher(FakeScreen()).execute(call("hand_to_user", """{"reason":"login","message":"\u8bf7\u767b\u5f55"}"""))
        assertEquals(Outcome.Takeover("login", "\u8bf7\u767b\u5f55"), r.outcome)
        val bad = toolDispatcher(FakeScreen()).execute(call("hand_to_user", """{"reason":"nope","message":"x"}"""))
        assertNull(bad.outcome); assertEquals("invalid_arguments", bad.content.s("error"))
    }

    @Test fun aliasesMapToM1Reasons() = runTest {
        val d = toolDispatcher(FakeScreen())
        for ((alias, reason) in TAKEOVER_REASON_ALIASES) {
            val r = d.execute(call("hand_to_user", """{"reason":"$alias","message":"m"}"""))
            assertEquals(alias, reason, (r.outcome as Outcome.Takeover).reason)
        }
        assertEquals(mapOf("password_required" to "login", "2fa" to "login", "manual_review" to "other", "risk_control" to "access_blocked"), TAKEOVER_REASON_ALIASES)
    }

    @Test fun takeoverCarriesPaymentFields() = runTest {
        val r = toolDispatcher(FakeScreen()).execute(call("hand_to_user",
            """{"reason":"payment","message":"\u8bf7\u4ed8\u6b3e","item":"\u5496\u5561\u8c46 ×1","amount":"¥89.00","address":"\u4e0a\u6d77"}"""))
        assertEquals(Outcome.Takeover("payment", "\u8bf7\u4ed8\u6b3e", item = "\u5496\u5561\u8c46 ×1", amount = "¥89.00", address = "\u4e0a\u6d77"), r.outcome)
    }

    @Test fun refusedPayDeclarationFillsPaymentTakeover() = runTest {
        // \u6a21\u578b\u5148\u6309 request_confirmation \u7533\u62a5\u4ed8\u6b3e\u88ab\u62d2,\u968f\u540e\u63a5\u7ba1\u65f6\u6ca1\u5199\u91d1\u989d:\u7528\u7533\u62a5\u91cc\u7684
        val d = toolDispatcher(FakeScreen())
        val refused = d.execute(call("request_confirmation", """{"action":"pay","target":"\u67d0\u5e97","content":"\u5496\u5561\u8c46 ×1","amount":"¥89.00","app":"com.x"}"""))
        assertEquals("payment_requires_takeover", refused.content.s("error"))
        val r = d.execute(call("hand_to_user", """{"reason":"payment","message":"\u8bf7\u4ed8\u6b3e"}"""))
        assertEquals(Outcome.Takeover("payment", "\u8bf7\u4ed8\u6b3e", item = "\u5496\u5561\u8c46 ×1", amount = "¥89.00"), r.outcome)
        // \u6a21\u578b\u81ea\u5df1\u5199\u4e86\u7684\u4e0d\u8986\u76d6;\u522b\u7684\u539f\u56e0\u4e0d\u586b
        assertEquals("¥10", (d.execute(call("hand_to_user", """{"reason":"payment","message":"m","amount":"¥10"}""")).outcome as Outcome.Takeover).amount)
        assertNull((d.execute(call("hand_to_user", """{"reason":"login","message":"m"}""")).outcome as Outcome.Takeover).amount)
    }

    @Test fun refusedPayIsUsedOnceAndClearedOnAppChange() = runTest {
        val pay = call("request_confirmation", """{"action":"pay","target":"\u67d0\u5e97","content":"\u5496\u5561\u8c46 ×1","amount":"¥89.00","app":"com.x"}""")
        fun payTakeover() = call("hand_to_user", """{"reason":"payment","message":"\u8bf7\u4ed8\u6b3e"}""")
        // \u4e00\u6b21\u4ed8\u6b3e\u63a5\u7ba1\u7528\u6389\u4e4b\u540e,\u4e4b\u540e\u65e0\u5173\u7684\u4ed8\u6b3e\u63a5\u7ba1\u4e0d\u518d\u5e26\u4e0a
        val d = toolDispatcher(FakeScreen())
        d.execute(pay)
        assertEquals("¥89.00", (d.execute(payTakeover()).outcome as Outcome.Takeover).amount)
        assertNull((d.execute(payTakeover()).outcome as Outcome.Takeover).amount)
        // \u6253\u5f00\u522b\u7684 App \u540e\u4f5c\u5e9f
        val d2 = toolDispatcher(FakeScreen())
        d2.execute(pay)
        d2.execute(call("phone_launch_app", """{"package":"com.y"}"""))
        val t2 = d2.execute(payTakeover()).outcome as Outcome.Takeover
        assertNull(t2.amount); assertNull(t2.item)
        // \u88ab\u5207\u5230\u522b\u7684 App \u540e\u4f5c\u5e9f
        val s3 = FakeScreen()
        val d3 = toolDispatcher(s3)
        d3.execute(pay)
        s3.result = ActionResult.Ok(appSwitched = "com.z")
        d3.execute(call("phone_tap", """{"ref":"@e1","snapshotId":"x"}"""))
        assertNull((d3.execute(payTakeover()).outcome as Outcome.Takeover).amount)
    }

    @Test fun takeoverOutcomesSurviveLongActionLog() = runTest {
        val d = toolDispatcher(FakeScreen())
        d.execute(call("hand_to_user", """{"reason":"payment","message":"\u8bf7\u4ed8\u6b3e"}"""))
        d.noteTakeover("payment", HandBack(HandBackOutcome.skipped))
        repeat(40) { d.execute(call("phone_launch_app", """{"package":"com.a$it"}""")) }
        val e = d.evidence()
        assertTrue(e.actions.none { "hand_to_user" in it })
        assertEquals(1, e.takeovers.size)
        assertTrue(e.takeovers.single(), "hand_to_user(payment) \u63a5\u7ba1\u88ab\u8df3\u8fc7" in e.takeovers.single())
    }

    @Test fun argsTrimmed() = runTest {
        val r = toolDispatcher(FakeScreen()).execute(call("ask_user", """{"prompt":"  \u9009\u54ea\u4e2a?\n","options":[" \u540c\u4e8b\u5f20\u4f1f ","\u540c\u5b66\u5f20\u4f1f\t"]}"""))
        assertEquals(Outcome.Input("\u9009\u54ea\u4e2a?", listOf("\u540c\u4e8b\u5f20\u4f1f", "\u540c\u5b66\u5f20\u4f1f")), r.outcome)
        val d = toolDispatcher(FakeScreen())
        // \u53bb\u7a7a\u767d\u540e\u4e3a\u7a7a\u3001\u9009\u9879\u91cd\u590d\u5230\u4e0d\u8db3\u4e24\u4e2a:\u53c2\u6570\u4e0d\u5bf9
        assertEquals("invalid_arguments", d.execute(call("ask_user", """{"prompt":"  \n "}""")).content.s("error"))
        assertEquals("invalid_arguments", d.execute(call("ask_user", """{"prompt":"\u9009","options":["A"," "]}""")).content.s("error"))
        assertEquals("invalid_arguments", d.execute(call("ask_user", """{"prompt":"\u9009","options":["A"," A "]}""")).content.s("error"))
        assertEquals(listOf("A", "B"), (d.execute(call("ask_user", """{"prompt":"\u9009","options":["A","B"," A"]}""")).outcome as Outcome.Input).options)
    }

    @Test fun terminalOutcomes() = runTest {
        val d = toolDispatcher(FakeScreen())
        // \u529e\u5b8c\u4e0d\u7ecf\u5de5\u5177:\u6ca1\u6709 finish \u8fd9\u4e2a\u5de5\u5177\u4e86
        assertTrue(d.definitions().none { it.name == "finish" })
        assertEquals(Outcome.Input("\u54ea\u4e2a?"), d.execute(call("ask_user", """{"prompt":"\u54ea\u4e2a?"}""")).outcome)
        assertEquals(Outcome.Input("\u9009", listOf("a", "b")), d.execute(call("ask_user", """{"prompt":"\u9009","options":["a","b"]}""")).outcome)
        assertEquals("invalid_arguments", d.execute(call("ask_user", """{"prompt":"\u9009","options":["a"]}""")).content.s("error"))
        assertEquals(Outcome.Failure("\u5361\u4f4f"), d.execute(call("end_not_done", """{"message":"\u5361\u4f4f"}""")).outcome)
        val rf = d.execute(call("end_not_done", """{"message":"m","subtype":"blocked","recoverable":true}"""))
        assertEquals(Outcome.Failure("m", "blocked", true), rf.outcome)
        assertEquals("blocked", rf.content.s("subtype"))
        assertEquals("invalid_arguments", d.execute(call("end_not_done", """{"message":"m","subtype":"x"}""")).content.s("error"))
    }

    @Test fun pressKeyAllowsOnlyNavigationAndEditingKeys() = runTest {
        val s = FakeScreen(); val d = toolDispatcher(s)
        for (k in listOf("KEYCODE_DPAD_UP", "KEYCODE_DPAD_CENTER", "KEYCODE_ENTER", "KEYCODE_NUMPAD_ENTER", "KEYCODE_DEL",
            "KEYCODE_FORWARD_DEL", "KEYCODE_TAB", "KEYCODE_SPACE", "KEYCODE_ESCAPE", "KEYCODE_PAGE_DOWN",
            "KEYCODE_MOVE_HOME", "KEYCODE_MOVE_END", "KEYCODE_BACK", "KEYCODE_MENU", "66", "160", "4")) {
            assertTrue(k, d.execute(call("phone_press_key", """{"key":"$k"}""")).content["ok"]!!.jsonPrimitive.boolean)
        }
        assertEquals(listOf(19, 23, 66, 160, 67, 112, 61, 62, 111, 93, 122, 123, 4, 82, 66, 160, 4).map { "key $it" }, s.calls)
        s.calls.clear()
        for (k in listOf("KEYCODE_VOLUME_UP", "KEYCODE_VOLUME_DOWN", "KEYCODE_POWER", "KEYCODE_SLEEP", "KEYCODE_WAKEUP",
            "KEYCODE_APP_SWITCH", "KEYCODE_HOME", "KEYCODE_SEARCH", "KEYCODE_ASSIST", "KEYCODE_CAMERA",
            "KEYCODE_MEDIA_PLAY_PAUSE", "24", "25", "26", "223", "224", "3", "187", "-1", "99999")) {
            val r = d.execute(call("phone_press_key", """{"key":"$k"}"""))
            assertEquals(k, "invalid_arguments", r.content.s("error"))
        }
        assertTrue(s.calls.isEmpty())
        assertTrue(PressKeys.isAllowed(66)); assertFalse(PressKeys.isAllowed(26)); assertFalse(PressKeys.isAllowed(3))
    }

    @Test fun typeTextReportsAppSwitchAndSkipsEnter() = runTest {
        val s = FakeScreen().apply { result = ActionResult.Ok(verification = Verification.MATCH, appSwitched = "com.other") }
        val r = toolDispatcher(s).execute(call("phone_type_text", """{"text":"hi","pressEnter":true}"""))
        assertEquals("com.other", r.content.s("app_switched"))
        assertFalse(r.content["pressedEnter"]!!.jsonPrimitive.boolean)
        assertTrue(r.content.s("hint"), "com.other" in r.content.s("hint"))
        assertEquals(listOf("type null null hi"), s.calls)
    }

    @Test fun launchAppForwardsPortHint() = runTest {
        val s = FakeScreen().apply { result = ActionResult.Ok(hint = "coldIgnored: app has a task outside Orbit's screen") }
        val r = toolDispatcher(s).execute(call("phone_launch_app", """{"package":"com.x","cold":true}"""))
        assertTrue(r.content.s("hint"), "coldIgnored" in r.content.s("hint"))
    }

    @Test fun pressKeyDescriptionNamesTheAllowlist() {
        val spec = toolDispatcher(FakeScreen()).definitions().first { it.name == "phone_press_key" }
        assertTrue(spec.description, "KEYCODE_NUMPAD_ENTER" in spec.description)
        assertFalse(spec.description, "VOLUME" in spec.description)
    }

    @Test fun observeAttachesImageOnlyWithVision() = runTest {
        val off = toolDispatcher(FakeScreen()).execute(call("phone_observe"))
        assertNull(off.image)
        assertEquals("com.x", off.content.s("currentApp")); assertEquals("snap1", off.content.s("snapshotId"))
        assertEquals(1080, off.content["viewport"]!!.jsonObject["width"]!!.jsonPrimitive.int)
        assertEquals(1, off.content["elements"]!!.jsonArray.size)
        assertFalse(off.content["truncated"]!!.jsonPrimitive.boolean)
        val on = toolDispatcher(FakeScreen(), visionEnabled = true).execute(call("phone_observe"))
        assertArrayEquals(byteArrayOf(1, 2, 3), on.image)
        assertNull(toolDispatcher(FakeScreen()).execute(call("phone_list_elements")).image)
    }

    @Test fun definitionsFollowVision() {
        val off = toolDispatcher(FakeScreen()).definitions().map { it.name }
        assertFalse("phone_screenshot" in off); assertTrue("phone_observe" in off)
        assertTrue("phone_screenshot" in toolDispatcher(FakeScreen(), true).definitions().map { it.name })
        toolDispatcher(FakeScreen()).definitions().forEach { assertTrue(it.name, it.parametersJsonSchema.startsWith("{")) }
    }

    @Test fun typeTextPressEnterAndLaunchApp() = runTest {
        val s = FakeScreen(); val d = toolDispatcher(s)
        d.execute(call("phone_type_text", """{"text":"hi","pressEnter":true}"""))
        d.execute(call("phone_launch_app", """{"package":"com.x","cold":true}"""))
        d.execute(call("phone_press_key", """{"key":"KEYCODE_ENTER"}"""))
        assertEquals(listOf("type null null hi", "key 66", "open com.x true", "key 66"), s.calls)
    }

    @Test fun notEditableExplainsWhatToDo() = runTest {
        val s = FakeScreen().apply { result = ActionResult.Failed("not_editable") }
        val r = toolDispatcher(s).execute(call("phone_type_text", """{"text":"hi","ref":"@e1","snapshotId":"a"}"""))
        assertEquals("not_editable", r.content.s("error"))
        assertTrue(r.content.s("message"), "actual input field" in r.content.s("message"))
    }

    @Test fun typeTextCarriesPortHintWhenVerified() = runTest {
        val s = FakeScreen().apply { result = ActionResult.Ok(verification = Verification.MATCH, hint = "\u5148\u70b9\u5f00\u4e86\u771f\u6b63\u7684\u8f93\u5165\u6846") }
        val r = toolDispatcher(s).execute(call("phone_type_text", """{"text":"hi"}"""))
        assertEquals("match", r.content.s("verification"))
        assertTrue("\u5148\u70b9\u5f00\u4e86\u771f\u6b63\u7684\u8f93\u5165\u6846" in r.content.s("hint"))
    }

    @Test fun typeTextCarriesPortHintWhenUnverified() = runTest {
        val s = FakeScreen().apply { result = ActionResult.Ok(verification = Verification.UNKNOWN, hint = "\u8fd9\u4e2a\u8f93\u5165\u6846\u9700\u8981\u7c98\u8d34") }
        val r = toolDispatcher(s).execute(call("phone_type_text", """{"text":"hi","pressEnter":true}"""))
        assertEquals("unknown", r.content.s("verification"))
        assertTrue(r.content.s("hint")!!, "\u8fd9\u4e2a\u8f93\u5165\u6846\u9700\u8981\u7c98\u8d34" in r.content.s("hint")!!)
        assertEquals(listOf("type null null hi"), s.calls) // \u6838\u5b9e\u4e0d\u4e86\u5c31\u4e0d\u6309\u56de\u8f66
    }

    @Test fun scrollPrefersAccessibilityAndSwipeUsesNormalizedCoordinates() = runTest {
        val s = FakeScreen(); val d = toolDispatcher(s)
        d.execute(call("phone_scroll", """{"direction":"down"}"""))
        d.execute(call("phone_scroll", """{"direction":"down","amount":4}"""))
        d.execute(call("phone_swipe", """{"startX":0,"startY":999,"endX":999,"endY":0}"""))
        assertEquals("scroll", s.calls[0])
        assertEquals("swipe 540 1681 540 720", s.calls[1])
        assertEquals("swipe 0 2399 1079 0", s.calls[2])
    }

    @Test fun swipeHonorsDuration() = runTest {
        val s = FakeScreen(); val d = toolDispatcher(s)
        d.execute(call("phone_swipe", """{"startX":500,"startY":800,"endX":500,"endY":200,"durationMs":1200}"""))
        d.execute(call("phone_swipe", """{"startX":500,"startY":800,"endX":500,"endY":200}"""))
        d.execute(call("phone_scroll", """{"direction":"down"}"""))
        assertEquals(listOf(1200L, 400L), s.swipeMs)
        val bad = d.execute(call("phone_swipe", """{"startX":500,"startY":800,"endX":500,"endY":200,"durationMs":9000}"""))
        assertFalse(bad.content["ok"]!!.jsonPrimitive.boolean)
        assertEquals(2, s.swipeMs.size)
    }

    @Test fun failedPortResultBecomesStructuredError() = runTest {
        val s = FakeScreen().apply { result = ActionResult.Failed("no_focus") }
        val r = toolDispatcher(s).execute(call("phone_back"))
        assertEquals("no_focus", r.content.s("error")); assertTrue(r.content["recoverable"]!!.jsonPrimitive.boolean)
        assertNotNull(r.content["message"])
    }

    @Test fun schemaReasonHandling() {
        val specs = toolDispatcher(FakeScreen()).definitions().associateBy { it.name }
        val tk = Json.parseToJsonElement(specs["hand_to_user"]!!.parametersJsonSchema).jsonObject
        val r = tk["properties"]!!.jsonObject["reason"]!!.jsonObject
        assertEquals(TAKEOVER_REASONS, r["enum"]!!.jsonArray.map { it.jsonPrimitive.content })
        assertTrue(tk["required"]!!.jsonArray.any { it.jsonPrimitive.content == "reason" })
        val back = Json.parseToJsonElement(specs["phone_back"]!!.parametersJsonSchema).jsonObject
        assertTrue(back["properties"]!!.jsonObject.containsKey("reason"))
        assertEquals(0, back["required"]!!.jsonArray.size)
    }

    @Test fun listAppsReturnsEachPackageOnceAndOmitsFalseFlags() = runTest {
        val c = toolDispatcher(FakeScreen()).execute(call("phone_list_apps")).content
        assertNull("\u5305\u540d\u53ea\u5728 apps \u91cc\u51fa\u73b0,\u4e0d\u518d\u53e6\u5e26\u4e00\u4efd\u5b8c\u6574 packages \u6570\u7ec4", c["packages"])
        val app = c["apps"]!!.jsonArray.single().jsonObject
        assertEquals("com.x", app["package"]!!.jsonPrimitive.content)
        assertEquals("X", app["label"]!!.jsonPrimitive.content)
        assertFalse("blocked" in app)
        assertFalse("screenShareAllowed" in app)

        val restricted = object : ScreenPort by FakeScreen() {
            override val appAccess = com.orbit.assistant.core.device.access.AppAccessPolicy {
                com.orbit.assistant.core.device.access.AppAccessState(blocked = setOf("com.x"), shareAllowed = setOf("com.x"))
            }
        }
        val marked = toolDispatcher(restricted).execute(call("phone_list_apps")).content["apps"]!!.jsonArray.single().jsonObject
        assertEquals(true, marked["blocked"]!!.jsonPrimitive.boolean)
        assertEquals(true, marked["screenShareAllowed"]!!.jsonPrimitive.boolean)
    }

    @Test fun unknownToolNamesTool() = runTest {
        assertEquals("zzz", toolDispatcher(FakeScreen()).execute(call("zzz")).content.s("tool"))
    }

    @Test fun portExceptionBecomesOperationFailed() = runTest {
        val s = object : ScreenPort by FakeScreen() { override suspend fun back(): ActionResult = throw IllegalStateException("boom") }
        assertEquals("operation_failed", toolDispatcher(s).execute(call("phone_back")).content.s("error"))
    }

    @Test fun waitClearTextScrollXYAndScreenshot() = runTest {
        val s = FakeScreen(); val d = toolDispatcher(s, visionEnabled = true)
        assertEquals("0.5", d.execute(call("wait", """{"seconds":0.5}""")).content.s("waitedSeconds"))
        assertEquals("invalid_arguments", d.execute(call("wait", """{"seconds":99}""")).content.s("error"))
        d.execute(call("phone_clear_text", """{"ref":"@e2","snapshotId":"q"}"""))
        d.execute(call("phone_scroll", """{"direction":"right","amount":2,"x":500,"y":500}"""))
        assertEquals("invalid_arguments", d.execute(call("phone_scroll", """{"direction":"up","x":5}""")).content.s("error"))
        assertEquals("clear @e2", s.calls[0])
        // right, dist 200: x 600 -> 400 (px 648 -> 432), y 500 -> 1201
        assertEquals("swipe 648 1201 432 1201", s.calls[1])
        val shot = d.execute(call("phone_screenshot"))
        assertArrayEquals(byteArrayOf(1, 2, 3), shot.image)
        assertTrue(shot.content["ok"]!!.jsonPrimitive.boolean)
        s.png = null
        assertEquals("screenshot_unavailable", d.execute(call("phone_screenshot")).content.s("error"))
    }

    private val lookupTools = listOf("knowledge_search", "knowledge_read", "skill_search", "skill_read")

    @Test fun lookupToolsListedOnlyWithCatalogAndAreReadOnly() = runTest {
        assertFalse(toolDispatcher(FakeScreen()).definitions().any { it.name in lookupTools })
        val d = toolDispatcher(FakeScreen(), skills = com.orbit.assistant.core.learn.knowledge.GuideCatalog.loadBundled())
        assertTrue(d.definitions().map { it.name }.containsAll(lookupTools))
        for (t in lookupTools) assertFalse(t, isWritingTool(t, JsonObject(emptyMap())))
    }

    // \u77e5\u8bc6\u548c\u6280\u80fd\u5404\u67e5\u5404\u7684\u3001\u5404\u8bfb\u5404\u7684;\u8bfb\u9519\u4e86\u7ec4\u7684\u540d\u5b57\u65f6\u8bf4\u6e05\u8be5\u7528\u54ea\u4e2a\u5de5\u5177
    @Test fun knowledgeAndSkillLookupsThroughDispatcher() = runTest {
        val d = toolDispatcher(FakeScreen(), skills = com.orbit.assistant.core.learn.knowledge.GuideCatalog.loadBundled())
        val found = d.execute(call("knowledge_search", """{"query":"\u95f2\u9c7c"}""")).content
        val matches = found["matches"]!!.jsonArray
        assertTrue(matches.size in 1..10)
        assertEquals(setOf("name", "display", "kind", "description"), matches[0].jsonObject.keys)
        assertTrue(matches.all { it.jsonObject.s("kind") in setOf("app", "site") })
        val sites = d.execute(call("knowledge_search", """{"query":"\u77e5\u4e4e","kind":"site"}""")).content["matches"]!!.jsonArray
        assertTrue(sites.isNotEmpty() && sites.all { it.jsonObject.s("kind") == "site" })
        assertEquals("invalid_arguments", d.execute(call("knowledge_search", """{"query":"x","kind":"skill"}""")).content.s("error"))
        val skills = d.execute(call("skill_search", """{"query":"\u6587\u6863"}""")).content["matches"]!!.jsonArray
        assertTrue(skills.isNotEmpty() && skills.all { it.jsonObject.s("kind") in setOf("skill", "personal") })
        val view = d.execute(call("knowledge_read", """{"name":"app:xianyu"}""")).content
        assertTrue(view["ok"]!!.jsonPrimitive.boolean)
        assertTrue(view.s("content").contains("com.taobao.idlefish"))
        assertTrue(d.execute(call("skill_read", """{"name":"documents"}""")).content["ok"]!!.jsonPrimitive.boolean)
        val wrongGroup = d.execute(call("skill_read", """{"name":"app:xianyu"}""")).content
        assertEquals("skill_not_found", wrongGroup.s("error"))
        assertTrue(wrongGroup.s("message"), "knowledge_read" in wrongGroup.s("message"))
        val skillAsKnowledge = d.execute(call("knowledge_read", """{"name":"documents"}""")).content
        assertEquals("knowledge_not_found", skillAsKnowledge.s("error"))
        assertTrue(skillAsKnowledge.s("message"), "skill_read" in skillAsKnowledge.s("message"))
        assertEquals("knowledge_not_found", d.execute(call("knowledge_read", """{"name":"nope"}""")).content.s("error"))
        assertEquals("skill_not_found", d.execute(call("skill_read", """{"name":"nope"}""")).content.s("error"))
        assertEquals("invalid_arguments", d.execute(call("knowledge_read", """{"name":"x","file":"y"}""")).content.s("error"))
        assertEquals("invalid_arguments", d.execute(call("skill_search", """{"query":" "}""")).content.s("error"))
    }

    @Test fun evidenceHasFreshReadRecentReadsAndActions() = runTest {
        val s = FakeScreen()
        val d = toolDispatcher(s)
        repeat(4) { d.execute(call("phone_observe")) }
        s.result = ActionResult.Ok(changed = true)
        d.execute(call("phone_tap", """{"ref":"@e1","snapshotId":"snap4"}"""))
        d.execute(call("phone_type_text", """{"text":"\u5929\u6c14"}"""))
        s.result = ActionResult.Ok(secret = true)
        d.execute(call("phone_type_text", """{"text":"pw123456"}"""))
        s.result = ActionResult.Ok(changed = false)
        d.execute(call("phone_back"))
        val before = s.snapshots
        val e = d.evidence()
        assertEquals(before + 1, s.snapshots) // \u6b64\u523b\u91cd\u65b0\u8bfb\u4e86\u4e00\u5c4f
        assertEquals("\u5f53\u524d App:com.x\n\u641c\u7d22", e.freshText)
        assertEquals(e.read(ObsKind.Read).distinct(), e.read(ObsKind.Read)) // \u540c\u6837\u7684\u8bfb\u5c4f\u53ea\u8bb0\u4e00\u6b21
        assertNull(e.freshImage)
        // \u5bc6\u7801\u6846\u4e0d\u5199\u539f\u6587
        assertEquals(listOf("\u7b2c5\u6b65 phone_tap(\u641c\u7d22) \u751f\u6548", "\u7b2c6\u6b65 phone_type_text(\u300c\u5929\u6c14\u300d) \u751f\u6548", "\u7b2c7\u6b65 phone_type_text() \u753b\u9762\u6ca1\u53d8\u5316", "\u7b2c8\u6b65 phone_back() \u753b\u9762\u6ca1\u53d8\u5316"), e.actions)
        assertNotNull(d.evidence(withImage = true).freshImage)
    }

    @Test fun evidenceSurvivesScreenshotFailure() = runTest {
        val s = object : ScreenPort by FakeScreen() {
            override suspend fun screenshotPng(): ByteArray? = throw IllegalStateException("capture failed")
        }
        val e = toolDispatcher(s).evidence(withImage = true)
        assertNull(e.freshImage)
        assertEquals("\u5f53\u524d App:com.x\n\u641c\u7d22", e.freshText)
    }

    /** \u8fd8\u6ca1\u6709\u865a\u62df\u5c4f\u65f6\u7684\u7aef\u53e3:\u8bfb\u5c4f\u662f\u7a7a\u5c4f,\u5199\u64cd\u4f5c\u5931\u8d25 no_app_open\u3002 */
    private class NoDisplayScreen(private val inner: FakeScreen = FakeScreen()) : ScreenPort by inner {
        override suspend fun snapshot() = ScreenSnapshot("empty", null, emptyList(), 1080, 2400, hasWindow = false)
        override suspend fun screenshotPng(): ByteArray? = null
        override suspend fun tapXY(x: Int, y: Int): ActionResult = ActionResult.Failed("no_app_open")
        override suspend fun back(): ActionResult = ActionResult.Failed("no_app_open")
    }

    @Test fun beforeLaunchObserveShowsEmptyScreenHintAndWritesSayLaunchFirst() = runTest {
        val d = toolDispatcher(NoDisplayScreen())
        val o = d.execute(call("phone_observe")).content
        assertTrue(o["ok"]!!.jsonPrimitive.boolean)
        assertTrue(o.s("hint"), "Start with phone_launch_app" in o.s("hint"))
        for (r in listOf(d.execute(call("phone_tap", """{"x":500,"y":500}""")), d.execute(call("phone_back")))) {
            assertEquals("no_app_open", r.content.s("error"))
            assertTrue(r.content.s("message"), "Open an app or a page first" in r.content.s("message"))
        }
    }

    @Test fun evidenceKnowsWhetherAnAppWasOpened() = runTest {
        val s = FakeScreen()
        val d = toolDispatcher(s)
        assertFalse(d.evidence().appOpened)
        s.result = ActionResult.Failed("app_not_found")
        d.execute(call("phone_launch_app", """{"package":"com.x"}"""))
        assertFalse(d.evidence().appOpened)
        s.result = ActionResult.Ok()
        d.execute(call("phone_launch_app", """{"package":"com.x"}"""))
        assertTrue(d.evidence().appOpened)
    }

    private suspend fun barrier(kind: String, reason: String? = null) =
        toolDispatcher(FakeScreen())
            .execute(call("handle_obstacle", buildJsonObject { put("kind", kind); reason?.let { put("reason", it) } }.toString())).content

    @Test fun obstacleHintsPerKind() = runTest {
        val expect = mapOf(
            "popup" to listOf("own close control", "Do not call hand_to_user"),
            "login" to listOf("hand_to_user with reason login"),
            "captcha" to listOf("hand_to_user with reason captcha"),
            "access_blocked" to listOf("Do not retry", "hand_to_user with reason access_blocked", "subtype blocked"),
            "payment" to listOf("complete it directly"),
        )
        for ((k, words) in expect) {
            val r = barrier(k)
            assertTrue(k, r["ok"]!!.jsonPrimitive.boolean)
            assertEquals(k, r.s("kind"))
            for (w in words) assertTrue("$k: ${r.s("hint")}", w in r.s("hint"))
        }
        assertEquals(5, expect.keys.map { barrier(it).s("hint") }.toSet().size)
    }

    @Test fun unknownKindIsBadArgs() = runTest {
        for (k in listOf("slider", "LOGIN")) {
            val r = barrier(k)
            assertEquals(k, "invalid_arguments", r.s("error"))
            assertTrue(r.s("message"), "popup|login|captcha|access_blocked|payment" in r.s("message"))
        }
        assertEquals("invalid_arguments", barrier("").s("error"))
        val tooLong = barrier("login", reason = "x".repeat(301))
        assertEquals("invalid_arguments", tooLong.s("error"))
    }

    @Test fun loginAndCaptchaHintsUnchangedInMeaning() = runTest {
        // M1 \u7684\u4e24\u79cd:\u90fd\u662f\u53eb hand_to_user(\u5e26\u540c\u540d reason)\u3001\u4ea4\u56de\u540e\u91cd\u65b0\u8bfb\u5c4f;\u5e26 reason \u53c2\u6570\u4e0d\u5f71\u54cd\u7ed3\u679c
        for (k in listOf("login", "captcha")) {
            val h = barrier(k, reason = "\u9875\u9762\u8981\u6c42\u767b\u5f55\u540e\u67e5\u770b").s("hint")
            assertTrue(h, "hand_to_user with reason $k" in h && "observe again" in h)
        }
        assertTrue("Do not try to solve" in barrier("captcha").s("hint"))
    }
}
