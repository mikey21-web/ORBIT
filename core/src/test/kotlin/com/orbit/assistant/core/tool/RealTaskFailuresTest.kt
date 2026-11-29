package com.orbit.assistant.core.tool

import com.orbit.assistant.core.assembly.toolDispatcher
import com.orbit.assistant.core.cap.web.DownloadInfo
import com.orbit.assistant.core.cap.web.FakeWebPort
import com.orbit.assistant.core.cap.web.NavResult
import com.orbit.assistant.core.cap.web.WebPort
import com.orbit.assistant.core.safety.gate.IrreversibleDetector
import com.orbit.assistant.core.safety.gate.classify
import com.orbit.assistant.core.model.Part
import com.orbit.assistant.core.safety.gate.IrrevAction
import com.orbit.assistant.core.screen.uistate.ScreenPort
import com.orbit.assistant.core.screen.uistate.ScreenSnapshot
import com.orbit.assistant.core.screen.uistate.UiElement
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** \u771f\u673a\u4efb\u52a1\u91cc\u51e0\u7c7b\u5931\u8d25\u7684\u901a\u7528\u4fee\u6cd5:\u8bfb\u4e0d\u5230\u7a97\u53e3\u4e0d\u7b49\u4e8e\u6ca1\u6253\u5f00\u3001\u7f51\u9875\u6253\u4e0d\u5f00\u7167\u5b9e\u62a5\u3001\u641c\u7d22\u6846\u91cc\u56de\u8f66\u4e0d\u7b97\u53d1\u9001\u3002 */
class RealTaskFailuresTest {
    private var n = 0
    private fun call(name: String, args: String = "{}") = Part.ToolCall("c${++n}", name, args)
    private fun JsonObject.s(k: String) = this[k]!!.jsonPrimitive.content

    /** \u6253\u5f00\u4e86 App\u3001\u7a97\u53e3\u5374\u8bfb\u4e0d\u5230(\u5b89\u5168\u7a97\u53e3\u3001\u542f\u52a8\u753b\u9762):\u8bfb\u5c4f\u53ea\u6709\u5305\u540d,\u6ca1\u6709\u5143\u7d20\u3002 */
    private class UnreadableScreen(private val inner: FakeScreen = FakeScreen(), var unreadable: String? = "com.bank") : ScreenPort by inner {
        override suspend fun snapshot() = ScreenSnapshot("p${++reads}", null, emptyList(), 1080, 2400, unreadableApp = unreadable)
        override suspend fun peek() = snapshot()
        var reads = 0
    }

    @Test fun openButUnreadableWindowIsNotNothingOpen() = runTest {
        val d = toolDispatcher(UnreadableScreen())
        val o = d.execute(call("phone_observe")).content
        assertEquals("com.bank", o.s("currentApp"))
        assertEquals("false", o.s("readable"))
        val hint = o.s("hint")
        assertTrue(hint, "do not launch it again" in hint && "hand_to_user" in hint)
        assertFalse("back once" in hint)
        // \u542f\u52a8\u540e\u5230\u4e86\u524d\u53f0\u5374\u8bfb\u4e0d\u5230:\u7167\u5b9e\u8bf4,\u4e0d\u53eb\u4eba\u518d\u542f\u52a8
        val l = d.execute(call("phone_launch_app", """{"package":"com.bank"}""")).content
        assertEquals("true", l.s("ok")); assertEquals("false", l.s("readable"))
        assertTrue(l.s("hint"), "do not launch it again" in l.s("hint"))
        val c = d.execute(call("phone_diagnose")).content
        assertEquals("com.bank", c.s("currentApp"))
        assertTrue(c.s("hint"), "do not launch it again" in c.s("hint"))
    }

    @Test fun nothingLaunchedStillSaysStartWithLaunch() = runTest {
        val empty = object : ScreenPort by FakeScreen() {
            override suspend fun snapshot() = ScreenSnapshot("p1", null, emptyList(), 1080, 2400, hasWindow = false)
            override suspend fun peek() = snapshot()
        }
        val o = toolDispatcher(empty).execute(call("phone_observe")).content
        assertTrue(o.s("hint"), "phone_launch_app" in o.s("hint"))
        assertFalse("readable" in o)
    }

    @Test fun appThatNeverReachesTheForegroundIsAFailure() = runTest {
        val screen = FakeScreen().apply { result = com.orbit.assistant.core.screen.uistate.ActionResult.Failed("app_not_in_front", hint = "In the foreground now: com.launcher.") }
        val r = toolDispatcher(screen).execute(call("phone_launch_app", """{"package":"com.x"}""")).content
        assertEquals("false", r.s("ok")); assertEquals("app_not_in_front", r.s("error"))
        assertTrue(r.s("message"), "did not come to the foreground" in r.s("message") && "com.launcher" in r.s("message"))
    }

    private class NavWeb(val inner: FakeWebPort = FakeWebPort(), var shape: (NavResult) -> NavResult) : WebPort by inner {
        override suspend fun navigate(url: String, newTab: Boolean) = shape(inner.navigate(url, newTab))
    }

    @Test fun navigationErrorsAreNotReportedAsSuccess() = runTest {
        val web = NavWeb { it.copy(loaded = false, httpStatus = null, netError = "net::ERR_NAME_NOT_RESOLVED") }
        val r = toolDispatcher(FakeScreen(), web = web).execute(call("web_navigate", """{"url":"https://nope.example.com/"}""")).content
        assertEquals("false", r.s("ok")); assertEquals("navigation_failed", r.s("error"))
        assertEquals("net::ERR_NAME_NOT_RESOLVED", r.s("netError"))
        assertTrue(r.s("message"), "net::ERR_NAME_NOT_RESOLVED" in r.s("message"))
    }

    @Test fun cleartextUpgradeAndDownloadsAreSaid() = runTest {
        val up = NavWeb { it.copy(upgradedFrom = "http://shop.example.com/") }
        val u = toolDispatcher(FakeScreen(), web = up).execute(call("web_navigate", """{"url":"http://shop.example.com/"}""")).content
        assertEquals("true", u.s("ok")); assertEquals("true", u.s("upgradedToHttps")); assertEquals("http://shop.example.com/", u.s("requestedUrl"))
        val dl = NavWeb { it.copy(loaded = false, download = DownloadInfo("/workspace/downloads/a.pdf", 0, "application/pdf", "running", null)) }
        val d = toolDispatcher(FakeScreen(), web = dl).execute(call("web_navigate", """{"url":"https://shop.example.com/a.pdf"}""")).content
        assertEquals("true", d.s("ok")); assertEquals("false", d.s("loaded"))
        val info = d["download"]!!.jsonObject
        assertEquals("/workspace/downloads/a.pdf", info.s("file")); assertEquals("running", info.s("status"))
        assertTrue(d.s("hint"), "downloaded instead of opened" in d.s("hint") && "status=done" in d.s("hint"))
    }

    private fun el(name: String, role: String = "EditText", hint: Boolean = false, placeholder: String? = null, search: Boolean = false) =
        UiElement("@e1", role, name, 540, 50, listOf(0, 0, 999, 100), null, true, true, false, hint = hint, focused = true, placeholder = placeholder, searchField = search)
    private fun snap(vararg e: UiElement) = ScreenSnapshot("p1", "com.app", e.toList(), 1080, 2400)
    private fun args(json: String) = Json.parseToJsonElement(json).jsonObject
    private val enter = args("""{"text":"\u8033\u673a","pressEnter":true}""")

    @Test fun enterInASearchFieldIsReversibleByElementSemantics() {
        // \u6253\u4e86\u5b57\u4e4b\u540e\u540d\u5b57\u5c31\u662f\u6253\u7684\u5b57:\u9760\u63a7\u4ef6\u81ea\u5df1\u7684\u63d0\u793a\u8bed\u3001\u89d2\u8272\u6216\u8bed\u4e49\u8ba4\u51fa\u641c\u7d22\u6846
        assertNull(IrreversibleDetector.classify("phone_type_text", enter, snap(el("\u8033\u673a", placeholder = "\u641c\u7d22\u5546\u54c1"))))
        assertNull(IrreversibleDetector.classify("phone_type_text", enter, snap(el("\u8033\u673a", role = "SearchView\$SearchAutoComplete"))))
        assertNull(IrreversibleDetector.classify("web_type_text", enter, snap(el("\u8033\u673a", role = "searchbox"))))
        assertNull(IrreversibleDetector.classify("web_type_text", enter, snap(el("\u8033\u673a", role = "textbox", search = true))))
        // \u522b\u7684\u8f93\u5165\u6846\u91cc\u56de\u8f66\u7167\u65e7\u6309\u53d1\u9001
        assertEquals(IrrevAction.send, IrreversibleDetector.classify("phone_type_text", enter, snap(el("\u8033\u673a", placeholder = "\u8bf4\u70b9\u4ec0\u4e48")))?.action)
        assertEquals(IrrevAction.send, IrreversibleDetector.classify("phone_type_text", enter, snap(el("\u5e2e\u6211\u641c\u7d22\u4e00\u4e0b")))?.action)
    }

    /** \u7528\u9519\u4e86\u5c4f\u7684\u7f16\u53f7\u3001\u88ab\u62d2\u7684\u8c03\u7528\u4e0d\u6539\u300c\u6700\u8fd1\u64cd\u4f5c\u7684\u5c4f\u300d:\u4e4b\u540e\u4e0d\u70b9\u540d\u5c4f\u5e55\u7684\u786e\u8ba4\u3001\u63a5\u7ba1\u7167\u65e7\u8bf4\u7684\u662f\u539f\u6765\u90a3\u5757\u3002 */
    @Test fun misaimedCallsDoNotMoveTheRememberedScreen() = runTest {
        val d = toolDispatcher(FakeScreen(), web = FakeWebPort())
        val ex = com.orbit.assistant.core.action.ActionExecutor(d, com.orbit.assistant.core.safety.guard.OperationGuards(), null, gate = {},
            recorder = com.orbit.assistant.core.action.ActionRecorder(com.orbit.assistant.core.run.record.RunSink.NONE))
        d.execute(call("web_navigate", """{"url":"https://shop.example.com/"}"""))
        val webSid = d.execute(call("web_observe")).content.s("snapshotId")
        d.execute(call("phone_observe"))
        assertEquals("phone", d.surface)
        // \u4ea4\u7ed9\u53e6\u4e00\u5757\u5c4f\u7684\u5de5\u5177:\u88ab\u62d2,\u4e0d\u6539
        val wrong = ex.run(call("web_tap", """{"ref":"@e1","snapshotId":"${d.execute(call("phone_observe")).content.s("snapshotId")}"}"""), com.orbit.assistant.core.action.Origin.Model(2))
        assertTrue(wrong.toString(), "wrong_surface" in wrong.toString())
        assertEquals("phone", d.surface)
        assertTrue(webSid.startsWith("w"))
    }
}
