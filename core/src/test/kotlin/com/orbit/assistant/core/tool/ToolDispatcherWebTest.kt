package com.orbit.assistant.core.tool

import com.orbit.assistant.core.screen.observation.ObsKind
import com.orbit.assistant.core.agent.AgentLoop
import com.orbit.assistant.core.agent.BatchRunner
import com.orbit.assistant.core.agent.FakeModel
import com.orbit.assistant.core.safety.gate.ConfirmationGate
import com.orbit.assistant.core.model.ModelReply
import com.orbit.assistant.core.model.Part
import com.orbit.assistant.core.model.Role
import com.orbit.assistant.core.model.StopReason
import com.orbit.assistant.core.screen.uistate.ActionResult
import com.orbit.assistant.core.screen.uistate.UiElement
import com.orbit.assistant.core.cap.web.CapturedResponse
import com.orbit.assistant.core.cap.web.EvalJs
import com.orbit.assistant.core.cap.web.WaitOutcome
import com.orbit.assistant.core.cap.web.ExternalLink
import com.orbit.assistant.core.cap.web.FakeWebPort
import com.orbit.assistant.core.cap.web.PagePacing
import com.orbit.assistant.core.screen.uistate.IdleScroll
import com.orbit.assistant.core.screen.uistate.PlacePace
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import com.orbit.assistant.core.workspace.WorkspacePathCheck
import com.orbit.assistant.core.testing.BATCHABLE
import com.orbit.assistant.core.testing.verb
import com.orbit.assistant.core.assembly.toolDispatcher
import com.orbit.assistant.core.cap.web.WEB
import com.orbit.assistant.core.action.ActionExecutor
import com.orbit.assistant.core.action.ActionRecorder
import com.orbit.assistant.core.action.Origin
import com.orbit.assistant.core.action.execution
import com.orbit.assistant.core.safety.guard.OperationGuards
import com.orbit.assistant.core.run.record.RunEvent
import com.orbit.assistant.core.run.record.RunSink
import com.orbit.assistant.core.cap.phone.PHONE
import com.orbit.assistant.core.testing.WEB_TOOLS

class ToolDispatcherWebTest {
    private var n = 0
    private fun call(name: String, args: String = "{}") = Part.ToolCall("c${++n}", name, args)
    private fun JsonObject.s(k: String) = this[k]!!.jsonPrimitive.content
    private fun d(phone: FakeScreen = FakeScreen(), web: FakeWebPort = FakeWebPort(), ws: ((String) -> WorkspacePathCheck)? = { WorkspacePathCheck.Ok }) =
        toolDispatcher(phone, web = web, workspacePath = ws)
    private suspend fun ToolDispatcher.go(url: String = "https://shop.example.com/cart") = execute(call("web_navigate", """{"url":"$url"}""")).content

    @Test fun noWebPortNoBrowserTools() = runTest {
        val plain = toolDispatcher(FakeScreen())
        assertTrue(plain.definitions().none { it.name.startsWith("web_") })
        assertEquals("unknown_tool", plain.execute(call("web_navigate", """{"url":"https://example.com"}""")).content.s("error"))
        assertEquals("unknown_tool", plain.execute(call("web_observe")).content.s("error"))
        val o = plain.execute(call("phone_observe")).content
        assertFalse("surface" in o); assertEquals("com.x", o.s("currentApp"))
        // \u7f51\u9875\u7684\u6574\u5957\u5de5\u5177\u90fd\u5728(\u770b\u56fe\u7684\u51e0\u4e2a\u8981\u6709\u770b\u56fe\u6a21\u578b,\u7ad9\u70b9\u547d\u4ee4\u8981\u6709\u58f0\u660e\u4e86\u547d\u4ee4\u7684\u7ad9\u70b9\u77e5\u8bc6)
        val vision = setOf(Verb.Screenshot, Verb.Describe, Verb.FindVisually, Verb.SiteCommand)
        assertEquals(WEB_TOOLS.filter { verb(it) !in vision }.toSet(), d().definitions().map { it.name }.filter { it.startsWith("web_") }.toSet())
    }

    @Test fun siteModeSwitchesAndDegrades() = runTest {
        val web = FakeWebPort()
        val t = d(web = web)
        assertEquals("site_mode_unavailable", t.execute(call("web_site_mode", """{"mode":"mobile"}""")).content.s("error"))
        web.siteModeHost = "shop.example.com"
        val r = t.execute(call("web_site_mode", """{"mode":"mobile"}""")).content
        assertEquals("true", r.s("ok")); assertEquals("shop.example.com", r.s("site")); assertEquals("mobile", r.s("mode")); assertEquals("true", r.s("reloaded"))
        assertEquals("invalid_arguments", t.execute(call("web_site_mode", """{"mode":"tablet"}""")).content.s("error"))
        assertEquals(listOf("siteMode mobile"), web.calls)
    }

    @Test fun keepOpenMarksThePageAndSaysSo() = runTest {
        val web = FakeWebPort()
        val t = d(web = web)
        // \u6ca1\u6709\u7559\u9875\u7684\u90a3\u4e00\u4efd:\u62a5\u4e0d\u53ef\u7528,\u4e0d\u5047\u88c5\u7559\u4e0b\u4e86
        assertEquals("keep_open_unavailable", t.execute(call("web_keep_open", """{"reason":"\u63a5\u7740\u64ad\u653e"}""")).content.s("error"))
        web.keepAvailable = true
        val r = t.execute(call("web_keep_open", """{"reason":"\u63a5\u7740\u64ad\u653e"}""")).content
        assertEquals("true", r.s("ok")); assertEquals("true", r.s("keep")); assertEquals("shop.example.com", r.s("site")); assertEquals("2", r.s("hours"))
        assertFalse("replaces" in r)
        // \u5df2\u7ecf\u7559\u7740\u522b\u7684\u7f51\u7ad9\u7684\u4e00\u9875:\u8bf4\u660e\u90a3\u4e00\u9875\u4f1a\u88ab\u5173\u6389
        web.keptHost = "course.example.org"
        val replaced = t.execute(call("web_keep_open", """{"reason":"\u63a5\u7740\u64ad\u653e"}""")).content
        assertEquals("course.example.org", replaced.s("replaces"))
        assertTrue(replaced.s("hint")!!.contains("course.example.org"))
        // \u64a4\u9500
        val back = t.execute(call("web_keep_open", """{"reason":"\u4e0d\u7528\u4e86","keep":false}""")).content
        assertEquals("false", back.s("keep")); assertFalse("hours" in back)
        assertEquals(listOf("keepOpen true \u63a5\u7740\u64ad\u653e", "keepOpen true \u63a5\u7740\u64ad\u653e", "keepOpen false \u4e0d\u7528\u4e86"), web.calls)
        // \u7528\u6237\u81ea\u5df1\u7684\u9875\u9762\u4e0d\u7528\u7559;\u5d29\u4e86\u7684\u62a5 tab_crashed;\u7f3a\u7406\u7531\u662f\u53c2\u6570\u9519
        web.usersPage = true
        assertEquals("users_page", t.execute(call("web_keep_open", """{"reason":"x"}""")).content.s("error"))
        web.usersPage = false; web.crash = true
        assertEquals("tab_crashed", t.execute(call("web_keep_open", """{"reason":"x"}""")).content.s("error"))
        assertEquals("invalid_arguments", t.execute(call("web_keep_open", "{}")).content.s("error"))
    }

    @Test fun eachScreenHasItsOwnTools() = runTest {
        val phone = FakeScreen(); val web = FakeWebPort(); val t = d(phone, web)
        assertEquals(PHONE, t.surface)
        assertFalse("surface" in t.execute(call("phone_observe")).content)
        val r = t.go()
        assertEquals("true", r.s("ok")); assertEquals("t1", r.s("tabId")); assertEquals("200", r.s("httpStatus")); assertEquals("true", r.s("loaded"))
        assertFalse("surface" in r)
        assertEquals(WEB, t.surface)
        val o = t.execute(call("web_observe")).content
        assertFalse("surface" in o); assertTrue(o.s("snapshotId").startsWith("w"))
        t.execute(call("web_tap", """{"ref":"@e1","snapshotId":"${o.s("snapshotId")}"}"""))
        t.execute(call("web_back"))
        assertEquals(listOf("navigate https://shop.example.com/cart false", "snapshot", "tapRef @e1 wt1-1", "historyBack"), web.calls)
        // \u6253\u5f00\u7f51\u9875\u4e4b\u540e\u624b\u673a\u90a3\u4e00\u5957\u7167\u6837\u4f5c\u7528\u5728\u624b\u673a\u4e0a
        t.execute(call("phone_observe"))
        assertEquals(PHONE, t.surface)
        assertEquals(2, phone.snapshots); assertTrue(phone.calls.isEmpty())
        assertEquals(4, web.calls.size)
    }

    @Test fun webActionFailuresCarryCodesAndPortHint() = runTest {
        val web = FakeWebPort(); val t = d(web = web)
        t.go()
        val sid = t.execute(call("web_observe")).content.s("snapshotId")
        web.result = ActionResult.Failed("obscured", hint = "Covered by \u300c\u63a5\u53d7 Cookie\u300d.")
        val r = t.execute(call("web_tap", """{"ref":"@e1","snapshotId":"$sid"}""")).content
        assertEquals("obscured", r.s("error"))
        assertTrue(r.s("message"), r.s("message").contains("Covered by \u300c\u63a5\u53d7 Cookie\u300d."))
        assertTrue(r.s("message"), r.s("message").contains("covering"))
        for (code in listOf("offscreen", "key_not_allowed", "no_tab_open", "focus_moved")) {
            web.result = ActionResult.Failed(code)
            val f = t.execute(call("web_tap", """{"ref":"@e1","snapshotId":"$sid"}""")).content
            assertEquals(code, f.s("error"))
            assertFalse(f.s("message"), f.s("message").startsWith("The action failed"))
        }
    }

    @Test fun stableRefsKeepEachScreensNumbersApart() = runTest {
        val phone = FakeScreen(); val web = FakeWebPort()
        val t = toolDispatcher(phone, web = web, stableRefs = true)
        val p = t.execute(call("phone_observe")).content
        val phoneSid = p.s("snapshotId")
        assertEquals("p1", phoneSid)
        t.go()
        val w = t.execute(call("web_observe")).content
        val webSid = w.s("snapshotId")
        assertEquals("w1", webSid)
        // \u624b\u673a\u90a3\u4e00\u5c4f\u7684\u7f16\u53f7\u4ea4\u7ed9\u7f51\u9875\u7684\u5de5\u5177:\u4e0d\u4ea4\u7ed9\u7aef\u53e3,\u8bf4\u660e\u5b83\u5c5e\u4e8e\u624b\u673a\u3001\u8be5\u7528\u54ea\u4e2a\u5de5\u5177
        val r = t.execute(call("web_tap", """{"ref":"@e1","snapshotId":"$phoneSid"}""")).content
        assertEquals("wrong_surface", r.s("error"))
        assertTrue(r.s("message"), "phone_tap" in r.s("message") && "web_observe" in r.s("message"))
        assertTrue(web.calls.none { it.startsWith("tapRef") })
        // \u53cd\u8fc7\u6765\u4e5f\u4e00\u6837
        val back = t.execute(call("phone_tap", """{"ref":"@e1","snapshotId":"$webSid"}""")).content
        assertEquals("wrong_surface", back.s("error"))
        assertTrue(back.s("message"), "web_tap" in back.s("message") && "phone_observe" in back.s("message"))
        assertTrue(phone.calls.none { it.startsWith("tap") })
        // \u5404\u81ea\u7684\u7f16\u53f7\u7167\u5e38\u7ffb\u8bd1\u6210\u7aef\u53e3\u7f16\u53f7(\u7f16\u53f7\u7a7a\u95f4\u5404\u5f52\u5404\u7684,@e1 \u5728\u4e24\u5757\u5c4f\u4e0a\u53ef\u4ee5\u540c\u65f6\u6709)
        val webRefs = w["elements"]!!.jsonArray.map { it.jsonObject.s("ref") }.toSet()
        t.execute(call("web_tap", """{"ref":"${webRefs.first()}","snapshotId":"$webSid"}"""))
        assertTrue(web.calls.any { it.startsWith("tapRef @e") })
    }

    @Test fun pageReadsAndScriptResultsReachTheVerifier() = runTest {
        val web = FakeWebPort(); val t = d(web = web)
        t.go()
        web.page = web.page.copy(text = "\u7b2c\u4e8c\u6bb5\u6b63\u6587:\u8f66\u6b21 G7311")
        t.execute(call("web_read_page", """{"offset":5000}"""))
        web.eval = EvalJs.Ok("\"G7501\"", false)
        t.execute(call("web_evaluate_js", """{"script":"page.title"}"""))
        // \u597d\u51e0\u6b21\u8bfb\u5c4f\u4e4b\u540e\u4e5f\u8fd8\u5728:\u4e0d\u88ab\u8bfb\u5c4f\u6324\u6389
        repeat(5) { t.execute(call("web_observe")) }
        val seen = t.evidence().read(ObsKind.Read, ObsKind.Reply).joinToString("\n")
        assertTrue(seen, seen.contains("\u7b2c\u4e8c\u6bb5\u6b63\u6587:\u8f66\u6b21 G7311"))
        assertTrue(seen, seen.contains("\u4ece\u7b2c 5000 \u5b57\u8d77"))
        assertTrue(seen, seen.contains("G7501"))
    }

    @Test fun handedOverTabRefusesWebToolsAndDownloadsSayUnavailable() = runTest {
        val web = FakeWebPort(); val t = d(web = web)
        t.go()
        web.handedOver = true
        assertEquals("handed_over", t.execute(call("web_read_page")).content.s("error"))
        assertEquals("handed_over", t.execute(call("web_evaluate_js", """{"script":"1"}""")).content.s("error"))
        assertEquals("handed_over", t.execute(call("web_navigate", """{"url":"https://shop.example.com/"}""")).content.s("error"))
        assertEquals("handed_over", t.execute(call("web_tabs", """{"action":"switch","tabId":"t2"}""")).content.s("error"))
        web.handedOver = false
        web.downloadsAvailable = false
        assertEquals("downloads_unavailable", t.execute(call("web_downloads")).content.s("error"))
    }

    /** \u88c1\u5b9a:\u7f51\u9875\u6570\u636e\u811a\u672c\u53ea\u8bfb\u8fd0\u884c,\u8f7b\u91cf\u6a21\u578b\u4e5f\u53ef\u4ee5\u7528\u3002 */
    @Test fun evaluateJsStaysAllowedForTheLightModel() {
        assertFalse(com.orbit.assistant.core.agent.ModelRouter.mainOnly("web_evaluate_js", verb("web_evaluate_js")))
    }

    @Test fun browserToolsAreNotBatchable() {
        val (steps, problem) = BatchRunner.parse(
            """{"steps":[{"tool":"web_navigate","args":{"url":"https://example.com"}},{"tool":"web_tap","args":{"x":1,"y":1}}]}""",
            setOf("web_navigate", "web_tap"), BATCHABLE)
        assertNull(steps)
        assertTrue(problem!!, problem.contains("cannot be batched"))
    }

    @Test fun launchAppActsOnThePhone() = runTest {
        val phone = FakeScreen(); val t = d(phone)
        t.go()
        assertEquals("true", t.execute(call("phone_launch_app", """{"package":"com.x"}""")).content.s("ok"))
        assertEquals(PHONE, t.surface)
        assertEquals("com.x", t.execute(call("phone_observe")).content.s("currentApp"))
        assertEquals(listOf("open com.x false"), phone.calls)
    }

    @Test fun otherScreensSnapshotIsWrongSurfaceWithTheRightTool() = runTest {
        val phone = FakeScreen(); val web = FakeWebPort(); val t = d(phone, web)
        val phoneSid = t.execute(call("phone_observe")).content.s("snapshotId")
        t.go()
        val r = t.execute(call("web_tap", """{"ref":"@e1","snapshotId":"$phoneSid"}""")).content
        assertEquals("wrong_surface", r.s("error"))
        assertTrue(r.s("message"), r.s("message").contains("use phone_tap with that snapshot") && r.s("message").contains("call web_observe"))
        val webSid = t.execute(call("web_observe")).content.s("snapshotId")
        t.execute(call("phone_launch_app", """{"package":"com.x"}"""))
        val r2 = t.execute(call("phone_type_text", """{"text":"a","ref":"@e1","snapshotId":"$webSid"}""")).content
        assertEquals("wrong_surface", r2.s("error"))
        assertTrue(r2.s("message"), r2.s("message").contains("use web_type_text with that snapshot"))
        assertTrue(web.calls.none { it.startsWith("tapRef") || it.startsWith("type") })
        assertTrue(phone.calls.none { it.startsWith("tapRef") || it.startsWith("type") })
    }

    @Test fun webObserveHasSiteUrlTitleNoCurrentApp() = runTest {
        val t = d(); t.go()
        val o = t.execute(call("web_list_elements")).content
        assertFalse("currentApp" in o)
        assertEquals("shop.example.com", o.s("currentSite")); assertEquals("https://shop.example.com/cart", o.s("url"))
        assertEquals("\u8d2d\u7269\u8f66", o.s("title")); assertEquals("t1", o.s("tabId"))
        assertEquals("\u641c\u7d22", o["elements"]!!.jsonArray[0].jsonObject.s("name"))
    }

    @Test fun rejectsNonHttpUrls() = runTest {
        val web = FakeWebPort(); val t = d(web = web)
        for (u in listOf("file:///sdcard/a.html", "content://x/y", "javascript:alert(1)", "data:text/html,hi", "example.com")) {
            assertEquals(u, "invalid_arguments", t.go(u).s("error"))
        }
        for (u in listOf("intent://x#Intent;package=com.example.app;end", "weixin://dl/scan")) {
            assertEquals(u, "external_app_link", t.go(u).s("error"))
        }
        // \u5931\u8d25\u7684\u8c03\u7528\u4e0d\u6539\u6700\u8fd1\u64cd\u4f5c\u7684\u5c4f
        assertTrue(web.calls.isEmpty()); assertEquals(PHONE, t.surface)
    }

    @Test fun externalLinkSurfaced() = runTest {
        val web = FakeWebPort().apply { externalLink = ExternalLink("intent://pay#Intent;package=com.example.pay;end", "com.example.pay") }
        val t = d(web = web)
        val r = t.go("https://shop.example.com/pay")
        assertEquals("false", r.s("ok")); assertEquals("external_app_link", r.s("error"))
        assertEquals("com.example.pay", r.s("package")); assertEquals("true", r.s("recoverable"))
        assertEquals("This link wants to open an app. If the task needs that app, open it on the phone by this package.", r.s("message"))
        assertEquals(PHONE, t.surface)
        web.externalLink = null; web.crash = true
        assertEquals("tab_crashed", t.go().s("error"))
    }

    @Test fun readPageDefaultsAndCaps() = runTest {
        val web = FakeWebPort(); val t = d(web = web); t.go()
        val r = t.execute(call("web_read_page")).content
        assertEquals(com.orbit.assistant.core.screen.observation.Untrusted.wrap("\u6b63\u6587"), r.s("text")); assertEquals("\u4e0b\u4e00\u9875", r["links"]!!.jsonArray[0].jsonObject.s("text"))
        assertEquals("false", r.s("truncated"))
        t.execute(call("web_read_page", """{"maxChars":30000,"offset":12000}"""))
        assertEquals(listOf("readPage 12000 0", "readPage 30000 12000"), web.calls.filter { it.startsWith("readPage") })
        assertEquals("invalid_arguments", t.execute(call("web_read_page", """{"maxChars":30001}""")).content.s("error"))
        assertEquals("invalid_arguments", t.execute(call("web_read_page", """{"offset":-1}""")).content.s("error"))
    }

    @Test fun readPageReportsQualityAndReadsUrlsInTheBackground() = runTest {
        val web = FakeWebPort(); val t = d(web = web); t.go()
        web.quality = com.orbit.assistant.core.cap.web.ReadQuality(
            1234, 0.82, com.orbit.assistant.core.cap.web.ReadVerdict.NEEDS_SIGN_IN, "password field", published = "2026-01-02", folded = 2, dialogs = 1,
        )
        val r = t.execute(call("web_read_page", """{"url":"https://news.example.com/a","unfold":true}""")).content
        assertEquals("needs_sign_in", r.s("verdict")); assertEquals("true", r.s("unfold")); assertEquals("1234", r.s("chars")); assertEquals("0.82", r.s("textDensity"))
        assertEquals("2026-01-02", r.s("published")); assertEquals("2", r.s("folded")); assertEquals("1", r.s("openDialogs"))
        assertEquals("true", r.s("background")); assertEquals("https://news.example.com/a", r.s("url"))
        assertEquals(listOf("readUrl https://news.example.com/a unfold"), web.calls.filter { it.startsWith("readUrl") })
        // \u5f53\u524d\u6807\u7b7e\u6ca1\u88ab\u52a8\u8fc7:\u6ca1\u6709\u65b0\u7684\u5bfc\u822a
        assertEquals(1, web.calls.count { it.startsWith("navigate") })
        web.quality = web.quality!!.copy(verdict = com.orbit.assistant.core.cap.web.ReadVerdict.THIN)
        val thin = t.execute(call("web_read_page", """{"url":"https://news.example.com/b"}""")).content
        assertTrue(thin.s("hint").contains("web_navigate"))
        assertFalse(t.execute(call("web_read_page")).content.containsKey("hint"))
        web.readUrlError = "net::ERR_NAME_NOT_RESOLVED"
        assertEquals("page_not_loaded", t.execute(call("web_read_page", """{"url":"https://nowhere.example"}""")).content.s("error"))
        assertEquals("invalid_arguments", t.execute(call("web_read_page", """{"url":"ftp://x.example"}""")).content.s("error"))
    }

    @Test fun evalScriptCappedAt4000() = runTest {
        val web = FakeWebPort(); val t = d(web = web); t.go()
        val ok = t.execute(call("web_evaluate_js", """{"script":"${"x".repeat(4000)}"}""")).content
        assertEquals(com.orbit.assistant.core.screen.observation.Untrusted.wrap("42"), ok.s("result"))
        assertEquals("invalid_arguments", t.execute(call("web_evaluate_js", """{"script":"${"x".repeat(4001)}"}""")).content.s("error"))
        web.eval = EvalJs.Failed("devtools_unavailable", "no devtools")
        assertEquals("devtools_unavailable", t.execute(call("web_evaluate_js", """{"script":"document.title"}""")).content.s("error"))
        assertEquals("invalid_arguments", t.execute(call("web_evaluate_js", """{"script":"await import('x')"}""")).content.s("error"))
        web.eval = EvalJs.Ok("1", false, fresh = true)
        assertEquals("new", t.execute(call("web_evaluate_js", """{"script":"1","timeoutMs":3000}""")).content.s("state"))
        assertEquals(1, web.calls.count { it.startsWith("eval 4000") })
    }

    @Test fun siteCommandsAreOfferedOnlyForDeclaredSitesAndRunWithCheckedArgs() = runTest {
        val catalog = com.orbit.assistant.core.learn.knowledge.testCatalog(*com.orbit.assistant.core.learn.knowledge.SiteCommandsTest.files)
        val web = FakeWebPort().apply { tabList = listOf(com.orbit.assistant.core.cap.web.TabInfo("t1", "https://www.shop.test/list", "list", true)) }
        val t = toolDispatcher(FakeScreen(), web = web, skills = catalog)
        assertTrue(t.definitions().any { it.name == "web_run_site_command" })
        web.eval = EvalJs.Ok("""[{"title":"a"}]""", false)
        val r = t.execute(call("web_run_site_command", """{"name":"list_items","args":{"query":"a","limit":2}}""")).content
        assertEquals(r.toString(), "true", r.s("ok"))
        assertEquals("""{"query":"a","limit":2}""", web.evalArgs.toString())
        assertTrue(web.calls.last().startsWith("eval "))
        assertEquals("unknown_command", t.execute(call("web_run_site_command", """{"name":"nope"}""")).content.s("error"))
        assertEquals("invalid_arguments", t.execute(call("web_run_site_command", """{"name":"list_items","args":{"limit":2}}""")).content.s("error"))
        web.tabList = listOf(com.orbit.assistant.core.cap.web.TabInfo("t1", "https://other.test/", "x", true))
        assertEquals("unknown_command", t.execute(call("web_run_site_command", """{"name":"list_items","args":{"query":"a"}}""")).content.s("error"))
    }

    @Test fun tabsActionValidation() = runTest {
        val web = FakeWebPort(); val t = d(web = web)
        assertEquals("invalid_arguments", t.execute(call("web_tabs", """{"action":"open"}""")).content.s("error"))
        assertEquals("invalid_arguments", t.execute(call("web_tabs", """{"action":"switch"}""")).content.s("error"))
        assertEquals("invalid_arguments", t.execute(call("web_tabs", """{"action":"close"}""")).content.s("error"))
        assertEquals(2, t.execute(call("web_tabs", """{"action":"list"}""")).content["tabs"]!!.jsonArray.size)
        assertEquals("tab_not_found", t.execute(call("web_tabs", """{"action":"switch","tabId":"t9"}""")).content.s("error"))
        assertEquals("true", t.execute(call("web_tabs", """{"action":"switch","tabId":"t2"}""")).content.s("ok"))
        assertEquals(WEB, t.surface)
        assertEquals("t2", t.execute(call("web_tabs", """{"action":"close","tabId":"t2"}""")).content.s("closed"))
        assertEquals("tab_not_found", t.execute(call("web_tabs", """{"action":"close","tabId":"t9"}""")).content.s("error"))
    }

    @Test fun uploadPathOutsideWorkspaceRejected() = runTest {
        val web = FakeWebPort()
        val t = d(web = web, ws = { if (".." in it) WorkspacePathCheck.Outside else WorkspacePathCheck.Ok })
        t.go(); val sid = t.execute(call("web_observe")).content.s("snapshotId")
        for (p in listOf("/sdcard/a.jpg", "/workspace/../etc/passwd", "workspace/a.jpg")) {
            val r = t.execute(call("web_upload", """{"ref":"@e2","snapshotId":"$sid","paths":["/workspace/ok.jpg","$p"]}""")).content
            assertEquals(p, "path_outside_workspace", r.s("error"))
        }
        assertEquals("invalid_arguments", t.execute(call("web_upload", """{"ref":"@e2","snapshotId":"$sid","paths":[]}""")).content.s("error"))
        val eleven = (1..11).joinToString(",") { "\"/workspace/$it\"" }
        assertEquals("invalid_arguments", t.execute(call("web_upload", """{"ref":"@e2","snapshotId":"$sid","paths":[$eleven]}""")).content.s("error"))
        assertTrue(web.calls.none { it.startsWith("upload") })
        assertEquals("true", t.execute(call("web_upload", """{"ref":"@e2","snapshotId":"$sid","paths":["/workspace/ok.jpg"]}""")).content.s("ok"))
        assertEquals("upload @e2 /workspace/ok.jpg", web.calls.last())
    }

    @Test fun uploadMissingFileRejected() = runTest {
        val web = FakeWebPort()
        val t = d(web = web, ws = { if (it.endsWith("gone.pdf")) WorkspacePathCheck.NotFound else WorkspacePathCheck.Ok })
        t.go(); val sid = t.execute(call("web_observe")).content.s("snapshotId")
        val r = t.execute(call("web_upload", """{"ref":"@e2","snapshotId":"$sid","paths":["/workspace/gone.pdf"]}""")).content
        assertEquals("file_not_found", r.s("error"))
        assertTrue(web.calls.none { it.startsWith("upload") })
    }

    @Test fun webPressKeyLimitedAndDownloadsListed() = runTest {
        val web = FakeWebPort(); val t = d(web = web); t.go()
        assertEquals("true", t.execute(call("web_press_key", """{"key":"KEYCODE_TAB"}""")).content.s("ok"))
        assertEquals("invalid_arguments", t.execute(call("web_press_key", """{"key":"KEYCODE_MENU"}""")).content.s("error"))
        val dl = t.execute(call("web_downloads")).content["downloads"]!!.jsonArray.single().jsonObject
        assertEquals("/workspace/downloads/a.pdf", dl.s("file")); assertEquals("done", dl.s("status"))
        assertNull(dl["error"])
    }

    private fun reply(vararg c: Part.ToolCall) = ModelReply(c.toList(), StopReason.ToolUse, null)
    private fun FakeModel.result(i: Int): JsonObject =
        Json.parseToJsonElement(requests[i].last { it.role == Role.Tool }.parts.filterIsInstance<Part.ToolResult>().first().content).jsonObject

    @Test fun irreversibleDetectorSeesWebElements() = runTest {
        val web = FakeWebPort().apply {
            elements = listOf(UiElement("@e1", "button", "\u63d0\u4ea4\u8ba2\u5355", 900, 2300, listOf(700, 940, 990, 990), null, true, false, false))
        }
        val m = FakeModel(
            reply(call("web_navigate", """{"url":"https://shop.example.com/cart"}""")),
            reply(call("web_observe")),
            reply(call("web_tap", """{"ref":"@e1","snapshotId":"wt1-1"}""")),
            reply(call("end_not_done", """{"message":"\u6ca1\u4e0b\u5355"}""")),
        )
        AgentLoop(m, d(web = web), "BASE", confirmations = ConfirmationGate()).run("\u4e0b\u5355")
        val r = m.result(3)
        assertEquals("confirmation_required", r.s("error")); assertEquals("order", r.s("action"))
        assertTrue(web.calls.none { it.startsWith("tapRef") })
    }

    @Test fun browserWritingToolsPassGate() = runTest {
        val gated = mutableListOf<Int>()
        var step = 0
        val sid = "wt1-1"
        val calls = listOf(
            call("web_navigate", """{"url":"https://shop.example.com/cart"}"""),
            call("web_observe"),
            call("web_read_page"),
            call("web_evaluate_js", """{"script":"1"}"""),
            call("web_downloads"),
            call("web_tabs", """{"action":"list"}"""),
            call("web_upload", """{"ref":"@e2","snapshotId":"$sid","paths":["/workspace/a.jpg"]}"""),
        )
        val m = FakeModel(*(calls.map { reply(it) } + reply(call("end_not_done", """{"message":"\u505c"}"""))).toTypedArray())
        val loop = AgentLoop(m, d(), "BASE", gate = { gated += step }, confirmations = ConfirmationGate(),
            sink = object : com.orbit.assistant.core.run.record.RunSink {
                override fun event(e: com.orbit.assistant.core.run.record.RunEvent) {
                    if (e is com.orbit.assistant.core.run.record.RunEvent.ToolResult) step++
                }
            })
        loop.run("t")
        // \u7b2c 0 \u6b65 navigate\u3001\u7b2c 5 \u6b65 tabs\u3001\u7b2c 6 \u6b65 upload \u8fc7\u5173\u5361;\u8bfb\u9875\u3001\u6267\u884c\u811a\u672c\u3001\u4e0b\u8f7d\u5217\u8868\u4e0d\u8fc7
        assertEquals(listOf(0, 5, 6), gated)
        for (name in listOf("web_navigate", "web_tabs", "web_upload")) assertTrue(name, isWritingTool(name, JsonObject(emptyMap())))
        for (name in listOf("web_read_page", "web_evaluate_js", "web_downloads")) assertFalse(name, isWritingTool(name, JsonObject(emptyMap())))
    }

    private suspend fun ToolDispatcher.webSid(): String { go(); return execute(call("web_observe")).content.s("snapshotId") }
    private fun upload(sid: String, ref: String, vararg paths: String) =
        call("web_upload", """{"ref":"$ref","snapshotId":"$sid","paths":[${paths.joinToString(",") { "\"$it\"" }}]}""")

    @Test fun uploadNeedsFileControl() = runTest {
        val web = FakeWebPort(); val t = d(web = web); val sid = t.webSid()
        val r = t.execute(upload(sid, "@e1", "/workspace/a.jpg")).content
        assertEquals("invalid_arguments", r.s("error")); assertTrue(r.s("message"), "file control" in r.s("message"))
        assertEquals("true", t.execute(upload(sid, "@e2", "/workspace/a.jpg")).content.s("ok"))
    }

    @Test fun workspaceCheckFailsClosedAndRejectsDotSegments() = runTest {
        val web = FakeWebPort()
        val closed = d(web = web, ws = null); val sid = closed.webSid()
        assertEquals("path_outside_workspace", closed.execute(upload(sid, "@e2", "/workspace/a.jpg")).content.s("error"))
        val t = d(web = web); val sid2 = t.webSid()
        for (p in listOf("/workspace/./a.jpg", "/workspace//a.jpg", "/workspace/inbox/../a.jpg", "/workspace/a/..", "/workspace/")) {
            assertEquals(p, "path_outside_workspace", t.execute(upload(sid2, "@e2", p)).content.s("error"))
        }
        assertTrue(web.calls.none { it.startsWith("upload") })
    }

    @Test fun confirmationAppIsSiteHostOnWeb() = runTest {
        val t = d(); t.go()
        fun ask(app: String) = call("request_confirmation", """{"action":"submit","target":"\u8868\u5355","content":"\u63d0\u4ea4","amount":"¥25","app":"$app"}""")
        val ok = t.execute(ask("shop.example.com"))
        val o = ok.outcome as Outcome.Confirm
        assertEquals("shop.example.com", o.request.app); assertEquals("shop.example.com", o.foregroundApp)
        assertEquals("shop.example.com", (t.execute(ask("www.Shop.Example.com")).outcome as Outcome.Confirm).request.app)
        assertEquals("xn--fsqu00a.xn--fiqs8s", (t.execute(ask("\u4f8b\u5b50.\u4e2d\u56fd")).outcome as Outcome.Confirm).request.app)
        for (bad in listOf("https://shop.example.com", "shop.example.com/x", "localhost", "a b.com")) {
            assertEquals(bad, "invalid_arguments", t.execute(ask(bad)).content.s("error"))
        }
        // \u624b\u673a\u4e0a\u7167\u65e7\u8981\u5305\u540d
        val phone = d()
        assertEquals("invalid_arguments", phone.execute(ask("1bad.pkg")).content.s("error"))
        assertEquals("com.x", (phone.execute(ask("com.x")).outcome as Outcome.Confirm).request.app)
    }

    @Test fun checkScreenOnWebHasCurrentSite() = runTest {
        val t = d(); t.go()
        val r = t.execute(call("web_diagnose")).content
        assertEquals("shop.example.com", r.s("currentSite")); assertFalse("currentApp" in r)
        assertEquals("com.x", d().execute(call("phone_diagnose")).content.s("currentApp"))
    }

    @Test fun tabSwitchAndCloseDropCoordinateSnapshot() = runTest {
        val web = FakeWebPort(); val t = d(web = web); t.webSid()
        t.execute(call("web_tabs", """{"action":"switch","tabId":"t2"}"""))
        t.execute(call("web_tap", """{"x":500,"y":500,"target":"\u4e2d\u95f4"}"""))
        assertEquals("\u6362\u4e86\u6807\u7b7e\u540e\u5750\u6807\u70b9\u51fb\u5148\u91cd\u8bfb\u4e00\u5c4f", 2, web.reads)
        t.execute(call("web_tabs", """{"action":"close","tabId":"t1"}"""))
        t.execute(call("web_tap", """{"x":500,"y":500,"target":"\u4e2d\u95f4"}"""))
        assertEquals(3, web.reads)
    }

    @Test fun evidenceOnWebAddsPageTextWithoutScrolling() = runTest {
        val web = FakeWebPort(); val t = d(web = web)
        assertFalse("\u7f51\u9875\u6b63\u6587" in t.evidence().freshText)
        t.go()
        val ev = t.evidence()
        assertTrue(ev.freshText, ev.freshText.startsWith("\u5f53\u524d\u7f51\u9875:https://shop.example.com/cart"))
        assertTrue(ev.freshText, ev.freshText.endsWith("\u7f51\u9875\u6b63\u6587(\u5f00\u5934):\n\u6b63\u6587"))
        assertEquals(listOf("readPage 3000 0 noscroll"), web.calls.filter { it.startsWith("readPage") })
    }

    /** \u5de5\u5177\u7ed3\u679c\u91cc\u5c4f\u5e55\u6587\u5b57\u4ee5\u5916\u7684\u4e8b\u5b9e(\u7f51\u9875\u6807\u9898\u3001\u7f51\u5740\u3001HTTP \u72b6\u6001,\u6253\u5f00\u7684 App \u548c\u540d\u5b57)\u8fdb\u8bc1\u636e;\u7ed9\u5e72\u6d3b\u6a21\u578b\u7684\u63d0\u793a\u4e0d\u8fdb\u3002 */
    @Test fun toolResultFactsReachTheEvidence() = runTest {
        val web = FakeWebPort().apply { title = "Example Domain"; url = "https://example.com/" }
        val phone = FakeScreen()
        val t = d(phone = phone, web = web)
        t.execute(call("web_navigate", """{"url":"https://example.com/"}"""))
        val apps = t.execute(call("phone_list_apps")).content["apps"]!!.jsonArray
        val pkg = apps.first().jsonObject.s("package")
        val label = apps.first().jsonObject.s("label")
        t.execute(call("phone_launch_app", """{"package":"$pkg"}"""))
        val ev = t.evidence()
        assertTrue(ev.read(ObsKind.Fact).toString(), ev.read(ObsKind.Fact).any { "\u7f51\u9875\u6807\u9898\u300cExample Domain\u300d" in it && "https://example.com/" in it })
        assertTrue(ev.read(ObsKind.Fact).toString(), ev.read(ObsKind.Fact).any { "phone_launch_app \u6253\u5f00\u4e86 $pkg" in it && label in it })
        assertTrue(ev.sources(ev.ledger.all).any { "Example Domain" in it })
    }

    // \u6a21\u578b\u770b\u5230\u7684\u6bcf\u4e00\u9879\u90fd\u8981\u80fd\u88ab\u6838\u67e5\u5668\u5bf9\u7167:\u6ca1\u6709\u53ef\u8bfb\u5143\u7d20\u7684\u7f51\u9875,\u8bfb\u5c4f\u91cc\u7684\u7f51\u5740\u548c\u6807\u9898\u7167\u6837\u662f\u6750\u6599;\u8bfb\u7f51\u9875\u7ed9\u7684\u94fe\u63a5\u548c\u56fe\u7247\u8bf4\u660e\u4e5f\u662f
    @Test fun everyFieldOfAPageReadReachesTheEvidence() = runTest {
        val web = FakeWebPort().apply { title = "\u53ea\u6709\u6807\u9898\u7684\u9875"; elements = emptyList() }
        web.page = web.page.copy(text = "", links = listOf("\u67e5\u770b\u8bf4\u660e" to "https://shop.example.com/help"), images = listOf("\u5546\u54c1\u4e3b\u56fe" to "https://img.example.com/1.jpg"))
        val t = d(web = web)
        t.go()
        t.execute(call("web_observe"))
        t.execute(call("web_read_page"))
        val ev = t.evidence()
        assertTrue(ev.freshText, ev.freshText.lines().contains("\u7f51\u9875\u6807\u9898:\u53ea\u6709\u6807\u9898\u7684\u9875"))
        assertTrue(ev.read(ObsKind.Read, ObsKind.Reply).toString(), ev.read(ObsKind.Read, ObsKind.Reply).any { it.lines().contains("\u7f51\u9875\u6807\u9898:\u53ea\u6709\u6807\u9898\u7684\u9875") })
        val seen = ev.sources(ev.ledger.all).joinToString("\n")
        assertTrue(seen, "\u67e5\u770b\u8bf4\u660e" in seen && "https://shop.example.com/help" in seen)
        assertTrue(seen, "\u5546\u54c1\u4e3b\u56fe" in seen)
    }

    @Test fun webScreenTextCarriesThePageTitle() = runTest {
        val web = FakeWebPort().apply { title = "Example Domain" }
        val t = d(web = web)
        t.go()
        assertTrue(t.evidence().freshText.lines().contains("\u7f51\u9875\u6807\u9898:Example Domain"))
    }

    @Test fun uploadGoesThroughIrreversibleCheck() = runTest {
        val web = FakeWebPort().apply {
            elements = listOf(UiElement("@e1", "file", "\u63d0\u4ea4\u8ba2\u5355", 900, 2300, listOf(700, 940, 990, 990), null, true, false, false))
        }
        val m = FakeModel(
            reply(call("web_navigate", """{"url":"https://shop.example.com/cart"}""")),
            reply(call("web_observe")),
            reply(upload("wt1-1", "@e1", "/workspace/a.jpg")),
            reply(call("end_not_done", """{"message":"\u505c"}""")),
        )
        AgentLoop(m, d(web = web), "BASE", confirmations = ConfirmationGate()).run("\u4f20")
        assertEquals("confirmation_required", m.result(3).s("error"))
        assertTrue(web.calls.none { it.startsWith("upload") })
    }

    /** \u6253\u5f00\u7f51\u5740\u3001\u6362\u6807\u7b7e\u8fdb\u52a8\u4f5c\u6e05\u5355(\u6838\u67e5\u5668\u770b\u5f97\u5230\u53bb\u8fc7\u54ea);\u7f51\u9875\u4e0a\u52a8\u4f5c\u81ea\u5e26\u7684 screen \u62a5\u7684\u662f\u7ad9\u70b9,\u4e0d\u662f App\u3002 */
    @Test fun browserActionsAreLogged() = runTest {
        val t = d()
        t.go("https://shop.example.com/cart")
        t.execute(call("web_tabs", """{"action":"list"}"""))
        val actions = t.evidence().actions
        assertTrue(actions.toString(), actions.any { "web_navigate(https://shop.example.com/cart)" in it })
        assertTrue(actions.toString(), actions.any { "web_tabs(list)" in it })
    }

    private fun resp(id: String, body: String? = null, note: String? = null) = CapturedResponse(
        id, "https://api.example.com/items?token=Bearer abcdefghijkl", "GET", "Fetch", 200, "application/json", 40, false,
        CapturedResponse.State.DONE, null, 0, body = body, bodyNote = note,
    )

    @Test fun captureWithoutDevtoolsIsUnavailable() = runTest {
        val t = d()
        t.go()
        assertEquals("devtools_unavailable", t.execute(call("web_capture")).content.s("error"))
        assertEquals("devtools_unavailable", t.execute(call("web_capture", """{"id":"1"}""")).content.s("error"))
        assertEquals("devtools_unavailable", t.execute(call("web_wait_for", """{"condition":"network_idle"}""")).content.s("error"))
        // \u6587\u5b57\u3001\u5730\u5740\u6761\u4ef6\u4e0d\u9700\u8981 DevTools
        assertEquals("true", t.execute(call("web_wait_for", """{"condition":"text_present","value":"\u5df2\u52a0\u5165"}""")).content.s("met"))
    }

    @Test fun captureListsAndGetsRedactedBody() = runTest {
        val web = FakeWebPort().apply {
            devtools = true
            captured = listOf(resp("1", note = "not_finished"), resp("2", body = "{\"key\":\"sk-abcdefghijklmnopqrstuv\",\"n\":${"1".repeat(30)}}"))
        }
        val t = d(web = web)
        t.go()
        val list = t.execute(call("web_capture", """{"urlContains":"items","method":"GET","sinceLastAction":true}""")).content
        assertEquals(2, list["responses"]!!.jsonArray.size)
        assertFalse("body" in list["responses"]!!.jsonArray[0].jsonObject)
        assertFalse(list.toString(), list.toString().contains("abcdefghijkl"))
        assertTrue(web.calls.contains("captures items GET true"))
        val one = t.execute(call("web_capture", """{"id":"2","maxChars":20}""")).content
        val body = one.s("body")
        assertTrue(body, body.startsWith("<untrusted>\n{\"key\":\"***\""))
        assertTrue(body, body.contains("[truncated:"))
        assertEquals("true", one.s("truncated"))
        assertEquals("not_finished", t.execute(call("web_capture", """{"id":"1"}""")).content.s("bodyNote"))
        assertEquals("capture_not_found", t.execute(call("web_capture", """{"id":"9"}""")).content.s("error"))
    }

    @Test fun waitValidatesAndReportsOutcome() = runTest {
        val web = FakeWebPort().apply { devtools = true; waitOutcome = WaitOutcome(false, 3000, "https://shop.example.com/done") }
        val t = d(web = web)
        t.go()
        assertEquals("invalid_arguments", t.execute(call("web_wait_for", """{"condition":"text_present"}""")).content.s("error"))
        assertEquals("invalid_arguments", t.execute(call("web_wait_for", """{"condition":"network_idle","seconds":20}""")).content.s("error"))
        assertEquals("invalid_arguments", t.execute(call("web_wait_for", """{"condition":"element"}""")).content.s("error"))
        val r = t.execute(call("web_wait_for", """{"condition":"url_contains","value":"done","seconds":3}""")).content
        assertEquals("false", r.s("met")); assertEquals("3000", r.s("waitedMs"))
        assertTrue(web.calls.contains("wait url_contains done 3000"))
    }

    @Test fun unsettledActionIsNoted() = runTest {
        val web = FakeWebPort().apply { result = ActionResult.Ok(changed = true, settled = false) }
        val t = d(web = web)
        t.go()
        val sid = t.execute(call("web_observe")).content.s("snapshotId")
        val r = t.execute(call("web_tap", """{"ref":"@e1","snapshotId":"$sid"}""")).content
        assertEquals("false", r.s("settled"))
        assertTrue(r.s("hint"), r.s("hint").contains("still loading"))
        web.result = ActionResult.Ok(changed = true, settled = true)
        assertFalse("settled" in t.execute(call("web_tap", """{"ref":"@e1","snapshotId":"$sid"}""")).content)
    }

    /** \u51ed\u636e\u5b57\u6bb5\u3001JWT\u3001\u5e26\u51ed\u636e\u7684\u67e5\u8be2\u53c2\u6570:\u4ea4\u7ed9\u6a21\u578b\u7684\u7ed3\u679c\u548c\u6838\u67e5\u8bc1\u636e\u91cc\u90fd\u770b\u4e0d\u5230\u3002 */
    @Test fun captureSecretsNeverLeaveTheLedger() = runTest {
        val jwt = "eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiIxMjM0NTY3ODkwIn0.dozjgNryP4J3jVmNHl0w5N_XgL0n3I9PlFUP0THsR8U"
        val web = FakeWebPort().apply {
            devtools = true
            captured = listOf(resp("1", body = """{"access_token":"tok-plain-1","user":{"password":"hunter2","name":"Ann"},"x":"$jwt"}""")
                .copy(url = "https://api.example.com/me?session_id=s-plain-2&page=1"))
        }
        val t = d(web = web)
        t.go()
        val out = t.execute(call("web_capture", """{"id":"1"}""")).content.toString() +
            t.execute(call("web_capture")).content.toString() + t.evidence().read(ObsKind.Read, ObsKind.Reply).joinToString()
        for (secret in listOf("tok-plain-1", "hunter2", jwt, "s-plain-2")) assertFalse(secret, out.contains(secret))
        assertTrue(out, out.contains("Ann") && out.contains("page=1"))
    }

    @Test fun captureFlagsRiskControlResponse() = runTest {
        val web = FakeWebPort().apply { devtools = true; captured = listOf(resp("1", body = """{"code":37,"message":"\u60a8\u7684\u8bbf\u95ee\u884c\u4e3a\u5f02\u5e38"}""")) }
        val t = d(web = web)
        t.go()
        val r = t.execute(call("web_capture", """{"id":"1"}""")).content
        assertEquals("\u60a8\u7684\u8bbf\u95ee\u884c\u4e3a\u5f02\u5e38", r.s("riskControl"))
        assertTrue(r.s("hint"), r.s("hint").contains("access_blocked"))
        web.captured = listOf(resp("2", body = """{"code":0,"message":"Success"}"""))
        assertFalse("riskControl" in t.execute(call("web_capture", """{"id":"2"}""")).content)
    }

    @Test fun pageDwellBeforeChangingPageOnSameSite() = runTest {
        val web = FakeWebPort()
        val t = toolDispatcher(FakeScreen(), web = web, workspacePath = { WorkspacePathCheck.Ok },
            webPacing = { PagePacing.human(kotlin.random.Random(1)) })
        // \u7b2c\u4e00\u9875\u3001\u7b2c\u4e8c\u9875\u7684\u6253\u5f00\u90fd\u4e0d\u7b49(\u7b2c\u4e00\u9875\u4e0d\u505c\u7559)
        assertEquals(0, t.execute(call("web_navigate", """{"url":"https://shop.example.com/list"}""")).waitMs)
        assertEquals(0, t.execute(call("web_navigate", """{"url":"https://shop.example.com/list?page=2"}""")).waitMs)
        val sid = t.execute(call("web_observe")).content.s("snapshotId")
        // \u7b2c\u4e8c\u9875\u6ca1\u770b\u591f\u5c31\u70b9:\u5148\u8865\u8db3\u505c\u7559,\u8bb0\u6210\u8fd9\u6b21\u8c03\u7528\u7684\u7b49\u5f85
        val tap = t.execute(call("web_tap", """{"ref":"@e1","snapshotId":"$sid"}"""))
        assertTrue("${tap.waitMs}", tap.waitMs in 1..PagePacing.Limits().firstDwellMs.last)
        // \u505c\u591f\u4e86:\u540c\u4e00\u9875\u4e0a\u7684\u4e0b\u4e00\u4e2a\u52a8\u4f5c\u4e0d\u7b49;\u6253\u5b57\u4ece\u4e0d\u7b49
        assertEquals(0, t.execute(call("web_tap", """{"ref":"@e1","snapshotId":"$sid"}""")).waitMs)
        // \u522b\u7684\u7f51\u7ad9\u4e0d\u7b49
        assertEquals(0, t.execute(call("web_navigate", """{"url":"https://news.example.org/"}""")).waitMs)
    }

    @Test fun pageLimitStopsPageChangesUntilTheUserAnswers() = runTest {
        val web = FakeWebPort()
        val t = toolDispatcher(FakeScreen(), web = web, workspacePath = { WorkspacePathCheck.Ok },
            webPacing = { PagePacing.human(kotlin.random.Random(1), limits = PagePacing.Limits(pageCap = 2)) })
        assertEquals(JsonPrimitive(true), t.go("https://shop.example.com/a")["ok"])
        assertEquals(JsonPrimitive(true), t.go("https://shop.example.com/b")["ok"])
        // \u8fd9\u4e2a\u7f51\u7ad9\u672c\u4efb\u52a1\u91cc\u5df2\u7ecf\u4e24\u9875:\u6253\u5f00\u3001\u70b9\u90fd\u4e0d\u505a,\u8bf4\u660e\u4e3a\u4ec0\u4e48\u505c
        val nav = t.go("https://shop.example.com/c")
        assertEquals("page_limit", nav.s("error"))
        assertTrue(nav.s("message"), nav.s("message").contains("ask_user") && nav.s("message").contains("shop.example.com"))
        assertFalse(web.calls.any { it.startsWith("navigate https://shop.example.com/c") })
        val sid = t.execute(call("web_observe")).content.s("snapshotId")
        assertEquals("page_limit", t.execute(call("web_tap", """{"ref":"@e1","snapshotId":"$sid"}""")).content.s("error"))
        assertFalse(web.calls.any { it.startsWith("tapRef") })
        // \u8bfb\u8fd9\u4e00\u9875\u3001\u53bb\u522b\u7684\u7f51\u7ad9\u7167\u5e38
        assertEquals(JsonPrimitive(true), t.go("https://news.example.org/")["ok"])
        // \u7528\u6237\u7b54\u8fc7\u8bdd:\u63a5\u7740\u770b
        t.noteUserAnswer("\u8fd8\u8981\u63a5\u7740\u770b\u5417?", "\u7ee7\u7eed")
        assertEquals(JsonPrimitive(true), t.go("https://shop.example.com/c")["ok"])
    }

    // \u9875\u6570\u4e0a\u9650\u53ea\u7ba1\u6d4f\u89c8:\u5728\u8fd9\u4e2a\u7f51\u7ad9\u4e0a\u505a\u4e86\u5bf9\u5916\u52a8\u4f5c(\u300c\u7acb\u5373\u6c9f\u901a\u300d)\u4e4b\u540e,\u6210\u6279\u5f80\u4e0b\u505a\u4e0d\u518d\u88ab\u5b83\u6253\u65ad,\u505c\u7559\u7167\u65e7;\u522b\u7684\u7f51\u7ad9\u7167\u7b97
    @Test fun pageLimitIsLiftedOnASiteAfterAnOutwardAction() = runTest {
        val web = FakeWebPort().apply {
            elements = listOf(
                UiElement("@e1", "button", "\u7acb\u5373\u6c9f\u901a", 900, 300, listOf(800, 100, 999, 160), null, true, false, false),
                UiElement("@e2", "link", "\u4e0b\u4e00\u4e2a\u804c\u4f4d", 540, 1300, listOf(0, 1200, 999, 1400), null, true, false, false),
            )
        }
        val t = toolDispatcher(FakeScreen(), web = web, workspacePath = { WorkspacePathCheck.Ok },
            webPacing = { PagePacing.human(kotlin.random.Random(1), limits = PagePacing.Limits(pageCap = 2)) })
        val sink = object : RunSink { override fun event(e: RunEvent) {} }
        val executor = ActionExecutor(t, OperationGuards(), null, gate = {}, recorder = ActionRecorder(sink), autonomous = true)
        suspend fun run(name: String, args: String) = executor.run(Part.ToolCall("c", name, args), Origin.Model(1)).execution()
        t.go("https://jobs.example.com/a")
        t.go("https://jobs.example.com/b")
        var sid = t.execute(call("web_observe")).content.s("snapshotId")
        // \u53ea\u662f\u6d4f\u89c8:\u5230\u4e86\u4e0a\u9650\u7167\u6837\u4e0d\u505a
        assertEquals("page_limit", run("web_tap", """{"ref":"@e2","snapshotId":"$sid"}""").content.s("error"))
        // \u5bf9\u5916\u52a8\u4f5c\u672c\u8eab\u4e0d\u62e6
        assertEquals(JsonPrimitive(true), run("web_tap", """{"ref":"@e1","snapshotId":"$sid"}""").content["ok"])
        assertTrue(web.calls.any { it.startsWith("tapRef @e1") })
        // \u4e4b\u540e\u5728\u8fd9\u4e2a\u7f51\u7ad9\u4e0a\u6362\u9875\u7167\u5e38,\u6362\u6765\u7684\u9875\u7167\u6837\u505c\u7559
        assertEquals(JsonPrimitive(true), run("web_navigate", """{"url":"https://jobs.example.com/c"}""").content["ok"])
        sid = t.execute(call("web_observe")).content.s("snapshotId")
        val next = run("web_tap", """{"ref":"@e2","snapshotId":"$sid"}""")
        assertEquals(JsonPrimitive(true), next.content["ok"])
        assertTrue("${next.waitMs}", next.waitMs > 0)
        // \u7528\u6237\u7b54\u8fc7\u8bdd\u4e5f\u4e0d\u518d\u8bbe
        t.noteUserAnswer("\u63a5\u7740\u5417?", "\u7ee7\u7eed")
        for (i in 1..3) assertEquals(JsonPrimitive(true), run("web_navigate", """{"url":"https://jobs.example.com/d$i"}""").content["ok"])
        // \u522b\u7684\u7f51\u7ad9\u7167\u7b97
        t.go("https://shop.example.org/1")
        t.go("https://shop.example.org/2")
        assertEquals("page_limit", t.go("https://shop.example.org/3").s("error"))
    }

    @Test fun carefulSitesDwellLongerAndIdleScrollsAreRecorded() = runTest {
        val web = FakeWebPort()
        val t = toolDispatcher(FakeScreen(), web = web, workspacePath = { WorkspacePathCheck.Ok },
            webPacing = { PagePacing.human(kotlin.random.Random(1)) },
            webPlacePace = { if (it == "jobs.example.com") PlacePace.CAREFUL else PlacePace.NORMAL },
            webIdleScroll = { IdleScroll(kotlin.random.Random(2)) })
        t.go("https://jobs.example.com/list")
        t.go("https://jobs.example.com/list?page=2")
        val sid = t.execute(call("web_observe")).content.s("snapshotId")
        val tap = t.execute(call("web_tap", """{"ref":"@e1","snapshotId":"$sid"}"""))
        assertTrue("${tap.waitMs}", tap.waitMs in PagePacing.Limits.CAREFUL.firstDwellMs)
        // \u505c\u7559\u91cc\u8f7b\u8f7b\u6eda\u8fc7:\u53ea\u8fdb\u8fd0\u884c\u8bb0\u5f55,\u4e0d\u7ed9\u6a21\u578b
        val idle = web.calls.count { it.startsWith("idle ") }
        assertTrue("$idle", idle in 1..3)
        assertEquals(JsonPrimitive(idle), tap.record["idleScrolls"])
        assertFalse("idleScrolls" in tap.content)
    }

    @Test fun coordinateTapsDoNotIdleScroll() = runTest {
        val web = FakeWebPort()
        val t = toolDispatcher(FakeScreen(), web = web, workspacePath = { WorkspacePathCheck.Ok },
            webPacing = { PagePacing.human(kotlin.random.Random(1)) }, webIdleScroll = { IdleScroll(kotlin.random.Random(2)) })
        t.go("https://shop.example.com/list")
        t.go("https://shop.example.com/list?page=2")
        t.execute(call("web_observe"))
        val tap = t.execute(call("web_tap", """{"x":500,"y":500}"""))
        assertTrue("${tap.waitMs}", tap.waitMs > 0)
        assertTrue(web.calls.none { it.startsWith("idle ") })
    }

    @Test fun idleScrollIsNotCountedAsTheActionsEffect() = runTest {
        val web = FakeWebPort()
        val t = toolDispatcher(FakeScreen(), web = web, workspacePath = { WorkspacePathCheck.Ok },
            webPacing = { PagePacing.human(kotlin.random.Random(1)) }, webIdleScroll = { IdleScroll(kotlin.random.Random(2)) })
        t.go("https://shop.example.com/list")
        t.go("https://shop.example.com/list?page=2")
        val sid = t.execute(call("web_observe")).content.s("snapshotId")
        // \u505c\u7559\u91cc\u6eda\u52a8\u8ba9\u5143\u7d20\u5f80\u4e0a\u632a;\u70b9\u672c\u8eab\u4ec0\u4e48\u4e5f\u6ca1\u6539(\u7aef\u53e3\u4e0d\u62a5\u53d8\u6ca1\u53d8)
        web.onIdle = { web.elements = web.elements.map { it.copy(centerY = it.centerY - 40, bounds = listOf(it.bounds[0], it.bounds[1] - 40, it.bounds[2], it.bounds[3] - 40)) } }
        web.result = com.orbit.assistant.core.screen.uistate.ActionResult.Ok()
        val tap = t.execute(call("web_tap", """{"ref":"@e1","snapshotId":"$sid"}"""))
        assertTrue(web.calls.any { it.startsWith("idle ") })
        // \u52a8\u4f5c\u524d\u7684\u6837\u5b50\u5728\u6eda\u5b8c\u4e4b\u540e\u91cd\u770b\u8fc7:\u70b9\u6ca1\u6539\u4ec0\u4e48\u5c31\u7167\u5b9e\u8bf4\u6ca1\u6548\u679c;\u6a21\u578b\u624b\u91cc\u90a3\u5c4f\u7684\u4f4d\u7f6e\u5df2\u4e0d\u51c6,\u6807\u6210\u8fc7\u65f6
        assertEquals(tap.content.toString(), "no_effect", tap.content["effect"]!!.jsonObject.s("kind"))
        assertEquals(JsonPrimitive(true), tap.content["interfaceStale"])
    }
}
