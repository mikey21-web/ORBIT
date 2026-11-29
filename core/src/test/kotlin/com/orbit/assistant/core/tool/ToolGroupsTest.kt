package com.orbit.assistant.core.tool

import com.orbit.assistant.core.agent.AgentLoop
import com.orbit.assistant.core.agent.SystemPrompt
import com.orbit.assistant.core.agent.Turn
import com.orbit.assistant.core.assembly.toolDispatcher
import com.orbit.assistant.core.cap.sandbox.FakeSandbox
import com.orbit.assistant.core.cap.sandbox.SandboxStatus
import com.orbit.assistant.core.cap.web.FakeWebPort
import com.orbit.assistant.core.model.Part
import com.orbit.assistant.core.model.ToolSpec
import com.orbit.assistant.core.prompt.Prompts
import com.orbit.assistant.core.run.Attendance
import com.orbit.assistant.core.run.RunId
import com.orbit.assistant.core.run.RunOrigin
import com.orbit.assistant.core.run.RunProvenance
import com.orbit.assistant.core.run.RunSpec
import com.orbit.assistant.core.testing.fakeModel
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * \u5de5\u5177\u5206\u4e24\u5c42:\u4e00\u76f4\u90fd\u5728\u7684\u901a\u7528\u5de5\u5177\u52a0\u5404\u7ec4\u7684\u5165\u53e3(\u77ed\u8bf4\u660e),\u7b2c\u4e00\u6b21\u7528\u5230\u4e00\u7ec4\u65f6\u5c55\u5f00\u6574\u7ec4(\u5168\u6587)\u5e76\u7559\u5230\u4efb\u52a1\u7ed3\u675f;
 * \u987a\u5e8f\u56fa\u5b9a,\u5c55\u5f00\u53ea\u6539\u4ece\u90a3\u4e00\u7ec4\u8d77\u7684\u90e8\u5206;\u5f00\u5c40\u6309\u4e0a\u4e00\u8f6e\u7528\u8fc7\u7684\u7ec4\u3001\u5e26\u7740\u7684\u5de5\u4f5c\u533a\u6587\u4ef6\u9884\u5148\u5c55\u5f00\u3002
 */
class ToolGroupsTest {
    private var seq = 0
    private fun call(name: String, args: String = "{}") = Part.ToolCall("g${++seq}", name, args)
    private fun all() = toolDispatcher(FakeScreen(), web = FakeWebPort(), sandbox = FakeSandbox(), workspace = { "w" })
    private fun names(specs: List<ToolSpec>) = specs.map { it.name }

    /** \u53ea\u804a\u5929\u65f6\u53d1\u7ed9\u6a21\u578b\u7684:\u901a\u7528\u5de5\u5177(\u63a5\u7ba1\u3001\u62a5\u969c\u788d\u3001\u56de\u770b\u753b\u9762\u4e0d\u5728\u5185)\u52a0\u5404\u80fd\u529b\u7684\u5165\u53e3\u3002 */
    private val chatOnly = listOf(
        "wait", "ask_user", "request_confirmation", "end_not_done",
        "phone_list_apps", "phone_launch_app", "phone_set_alarm", "phone_set_timer", "phone_add_calendar_event",
        "phone_calendar_bulk_insert", "web_navigate", "web_read_page", "run_command",
    )

    @Test fun chatOnlyGetsBaseAndEntries() {
        val d = all()
        assertEquals(chatOnly, names(d.offeredNow()))
        assertEquals(emptySet<String>(), d.expanded)
        // \u5165\u53e3\u6536\u7740\u65f6\u7528\u77ed\u8bf4\u660e,\u53c2\u6570\u548c\u5168\u6587\u4e00\u6837
        val now = d.offeredNow().associateBy { it.name }
        val full = d.definitions().associateBy { it.name }
        for (e in listOf("phone_launch_app", "phone_list_apps", "phone_set_alarm", "phone_set_timer", "phone_add_calendar_event", "phone_calendar_bulk_insert", "web_navigate", "web_read_page", "run_command")) {
            assertEquals(Prompts.entry(e), now.getValue(e).description)
            assertEquals(full.getValue(e).parametersJsonSchema, now.getValue(e).parametersJsonSchema)
            assertTrue(e, now.getValue(e).description.length < full.getValue(e).description.length)
        }
        // \u5168\u90e8\u5de5\u5177(\u6bcf\u7ec4\u90fd\u5c55\u5f00)\u4e00\u4e2a\u4e0d\u5c11
        assertTrue(names(d.definitions()).containsAll(listOf("phone_tap", "web_tap", "read_file", "hand_to_user", "handle_obstacle", "view_past_screens")))
    }

    @Test fun entryCallExpandsItsGroup() = runTest {
        val d = all()
        val r = d.execute(call("phone_launch_app", """{"package":"com.x"}""")).content
        assertTrue("phone" in r["moreTools"]!!.jsonPrimitive.content)
        assertEquals(setOf("phone"), d.expanded)
        val now = d.offeredNow()
        // \u6574\u7ec4\u548c\u6709\u5c4f\u65f6\u624d\u6709\u7684\u901a\u7528\u5de5\u5177\u90fd\u6765\u4e86,\u5165\u53e3\u6362\u56de\u5168\u6587
        assertTrue(names(now).containsAll(listOf("phone_observe", "phone_tap", "hand_to_user", "handle_obstacle", "view_past_screens")))
        assertEquals(d.definitions().single { it.name == "phone_launch_app" }, now.single { it.name == "phone_launch_app" })
        // \u7f51\u9875\u3001\u6c99\u7bb1\u8fd8\u6536\u7740
        assertFalse("web_tap" in names(now))
        assertEquals(Prompts.entry("web_navigate"), now.single { it.name == "web_navigate" }.description)
        // \u7b2c\u4e8c\u6b21\u8c03\u7528\u4e0d\u518d\u8bf4
        assertNull(d.execute(call("phone_launch_app", """{"package":"com.x"}""")).content["moreTools"])
        assertEquals(setOf("phone"), d.used)
    }

    @Test fun readersAloneDoNotExpand() = runTest {
        val d = all()
        d.execute(call("phone_list_apps"))
        // \u8bbe\u95f9\u949f\u3001\u8ba1\u65f6\u5668\u5355\u7528\u5c31\u591f:\u4e0d\u5c55\u5f00\u624b\u673a\u4e00\u7ec4
        d.execute(call("phone_set_alarm", """{"hour":9,"minute":40}"""))
        d.execute(call("phone_set_timer", """{"seconds":600}"""))
        d.execute(call("phone_calendar_bulk_insert", """{"events":[{"title":"t","start":"2026-11-02T14:30"}]}"""))
        d.execute(call("web_read_page", """{"url":"https://example.com"}"""))
        assertEquals(emptySet<String>(), d.expanded)
        assertEquals(emptySet<String>(), d.used)
        assertEquals(chatOnly, names(d.offeredNow()))
    }

    @Test fun collapsedToolCalledFromMemoryRunsAndExpands() = runTest {
        val d = all()
        // \u6a21\u578b\u6ca1\u770b\u5230 phone_observe(\u624b\u673a\u4e00\u7ec4\u6536\u7740),\u51ed\u8bb0\u5fc6\u8c03\u4e86:\u7167\u5e38\u6267\u884c,\u624b\u673a\u4e00\u7ec4\u5c55\u5f00
        val r = d.execute(call("phone_observe")).content
        assertEquals("true", r["ok"]!!.jsonPrimitive.content)
        assertTrue(r["moreTools"] != null)
        assertEquals(setOf("phone"), d.expanded)
        // \u53c2\u6570\u4e0d\u5bf9\u4e5f\u5c55\u5f00:\u4e0b\u4e00\u6b21\u770b\u5f97\u5230\u5168\u6587\u518d\u6539
        val w = d.execute(call("web_tap", """{"bogus":1}""")).content
        assertEquals("false", w["ok"]!!.jsonPrimitive.content)
        assertTrue(w["moreTools"] != null)
        assertEquals(setOf("phone", "web"), d.expanded)
    }

    @Test fun orderIsFixedAndExpandingOnlyChangesFromItsGroup() = runTest {
        val d = all()
        val collapsed = d.offeredNow()
        d.execute(call("web_navigate", """{"url":"https://example.com"}"""))
        val web = d.offeredNow()
        d.execute(call("phone_launch_app", """{"package":"com.x"}"""))
        val both = d.offeredNow()
        d.execute(call("run_command", """{"command":"ls"}"""))
        val everything = d.offeredNow()
        // \u4e00\u76f4\u90fd\u5728\u7684\u90a3\u51e0\u4e2a\u59cb\u7ec8\u5728\u6700\u524d\u9762\u3001\u9010\u5b57\u4e0d\u53d8
        val base = collapsed.takeWhile { it.name !in setOf("phone_list_apps", "phone_launch_app") }
        for (l in listOf(web, both, everything)) assertEquals(base, l.take(base.size))
        // \u5148\u5f00\u7f51\u9875\u518d\u5f00\u624b\u673a,\u548c\u53cd\u8fc7\u6765\u4e00\u6837:\u987a\u5e8f\u53ea\u770b\u7ec4,\u4e0d\u770b\u5c55\u5f00\u7684\u5148\u540e
        assertEquals(both, toolDispatcher(FakeScreen(), web = FakeWebPort(), sandbox = FakeSandbox(), workspace = { "w" }).also {
            it.expand("phone"); it.expand("web")
        }.offeredNow())
        // \u5c55\u5f00\u6c99\u7bb1(\u6392\u5728\u6700\u540e)\u53ea\u5728\u672b\u5c3e\u6539:\u524d\u9762\u7684\u624b\u673a\u3001\u7f51\u9875\u4e24\u7ec4\u9010\u5b57\u4e0d\u53d8
        val runCommandAt = both.indexOfFirst { it.name == "run_command" }
        assertEquals(both.take(runCommandAt), everything.take(runCommandAt))
        // \u6bcf\u7ec4\u90fd\u5c55\u5f00\u4e86:\u5c31\u662f\u5168\u90e8\u7684\u5de5\u5177(\u987a\u5e8f\u6309\u7ec4)
        assertEquals(d.definitions().map { it.name }.toSet(), names(everything).toSet())
        assertEquals(everything, d.offeredNow(all = true))
        // \u6709\u5c4f\u7684\u901a\u7528\u5de5\u5177\u4e00\u7ec4\u6392\u5728\u4e00\u76f4\u90fd\u5728\u7684\u540e\u9762\u3001\u624b\u673a\u4e00\u7ec4\u524d\u9762
        val i = names(everything)
        assertTrue(i.indexOf("end_not_done") < i.indexOf("hand_to_user") && i.indexOf("view_past_screens") < i.indexOf("phone_observe"))
    }

    @Test fun batchSpecGoesWithScreenGroups() {
        val d = all()
        val batch = ToolSpec("do_steps", "d", "{}")
        assertFalse("do_steps" in names(d.offeredNow(listOf(batch))))
        d.expand("sandbox")
        assertFalse("do_steps" in names(d.offeredNow(listOf(batch))))
        d.expand("web")
        val now = names(d.offeredNow(listOf(batch)))
        // \u6392\u5728\u6709\u5c4f\u7684\u901a\u7528\u5de5\u5177\u4e00\u7ec4\u7684\u672b\u5c3e,\u540e\u9762\u5c31\u662f\u624b\u673a\u4e00\u7ec4(\u6536\u7740,\u53ea\u6709\u5165\u53e3)
        assertEquals(now.indexOf("handle_obstacle") + 1, now.indexOf("do_steps"))
        assertEquals("phone_list_apps", now[now.indexOf("do_steps") + 1])
    }

    @Test fun preloadRules() {
        // \u4e0a\u4e00\u8f6e\u7528\u8fc7\u7684\u7ec4
        assertEquals(listOf("phone", "web"), all().preload("\u518d\u770b\u4e00\u4e0b", listOf("web", "phone")))
        // \u5e26\u7740\u5de5\u4f5c\u533a\u91cc\u7684\u6587\u4ef6(\u9644\u4ef6\u4e00\u884c\u5199\u7740 /workspace/ \u4e0b\u7684\u8def\u5f84)
        assertEquals(listOf("sandbox"), all().preload("\u603b\u7ed3\u4e00\u4e0b\n\u9644\u4ef6:/workspace/inbox/a.pdf(12 KB)", emptyList()))
        // \u4ece\u6d4f\u89c8\u5668\u9875\u4e0a\u5bf9\u7740\u4e00\u9875\u95ee\u7684:\u90a3\u4e00\u9875\u5df2\u662f\u5f53\u524d\u6807\u7b7e
        val page = com.orbit.assistant.core.agent.AttachedPage.compose(com.orbit.assistant.core.agent.AttachedPage.Page("https://shop.example.com/", "\u5e97"), "\u6311\u4e00\u4e2a")
        assertEquals(listOf("web"), all().preload(page, emptyList()))
        // \u8bbe\u5907\u4e0d\u652f\u6301\u6c99\u7bb1:\u4e0d\u5c55\u5f00
        val none = toolDispatcher(FakeScreen(), sandbox = FakeSandbox(SandboxStatus.Unsupported("x86")), workspace = { "w" })
        assertEquals(emptyList<String>(), none.preload("\u9644\u4ef6:/workspace/inbox/a.pdf", listOf("sandbox")))
        // \u672c\u4efb\u52a1\u6ca1\u6709\u7684\u7ec4\u4e0d\u5c55\u5f00;\u4ec0\u4e48\u90fd\u6ca1\u6709\u5c31\u90fd\u6536\u7740
        assertEquals(emptyList<String>(), toolDispatcher(FakeScreen()).preload("\u770b\u770b", listOf("web")))
        assertEquals(emptyList<String>(), all().preload("1+1 \u7b49\u4e8e\u51e0", emptyList()))
    }

    @Test fun loopPreloadsFromPreviousTurnAndRecordsUsedGroups() = runTest {
        val m = fakeModel("main") { call("phone_launch_app", "package" to "com.x"); answer("\u597d\u4e86") }
        val loop = AgentLoop(m, all(), SystemPrompt.identity())
        loop.run("\u6253\u5f00\u770b\u770b")
        assertEquals(setOf("phone"), loop.usedGroups)
        // \u4e0b\u4e00\u8f6e\u5e26\u7740\u300c\u4e0a\u4e00\u8f6e\u7528\u8fc7\u624b\u673a\u300d:\u5f00\u5c40\u7b2c\u4e00\u6b21\u8bf7\u6c42\u5c31\u6709\u6574\u7ec4\u624b\u673a\u5de5\u5177\u548c\u624b\u673a\u4e00\u6bb5
        val m2 = fakeModel("main") { answer("\u597d") }
        AgentLoop(m2, all(), SystemPrompt.identity()).run("\u518d\u770b\u4e00\u4e0b", listOf(Turn("\u6253\u5f00\u770b\u770b", "\u597d\u4e86", "succeeded", groups = loop.usedGroups.toList())))
        val first = m2.requests.first()
        assertTrue("phone_tap" in first.tools.map { it.name })
        assertFalse("web_tap" in first.tools.map { it.name })
        assertTrue(SystemPrompt.read("phone").lineSequence().first() in first.system)
    }

    @Test fun childAndScheduledRunsUseTheSameLayers() = runTest {
        // \u5b50\u4efb\u52a1\u53ea\u6709\u7f51\u9875\u548c(\u53ea\u8bfb\u7684)\u6c99\u7bb1:\u7f51\u9875\u4e00\u6837\u53ea\u7ed9\u5165\u53e3,\u7528\u5230\u624d\u5c55\u5f00;\u53ea\u8bfb\u7684\u6c99\u7bb1\u6ca1\u6709\u5165\u53e3(\u8dd1\u547d\u4ee4\u4e0d\u7ed9),\u90a3\u4e00\u7ec4\u4e00\u5f00\u59cb\u5c31\u5c55\u5f00
        val child = toolDispatcher(FakeScreen(), web = FakeWebPort(), sandbox = FakeSandbox(), workspace = { "w" },
            runSpec = RunSpec(RunId("c"), "\u67e5", "t", provenance = RunProvenance(RunOrigin.Child, Attendance.Unattended)))
        val start = names(child.offeredNow())
        assertEquals(listOf("web_navigate", "web_read_page"), start.filter { it.startsWith("web_") || it.startsWith("phone_") })
        assertTrue("read_file" in start && "search_files" in start && "run_command" !in start)
        assertEquals(setOf("sandbox"), child.expanded)
        child.execute(call("web_navigate", """{"url":"https://example.com"}"""))
        assertEquals(setOf("sandbox", "web"), child.expanded)
        assertTrue("web_observe" in names(child.offeredNow()))
        // \u5b9a\u65f6\u89e6\u53d1\u7684\u4efb\u52a1(\u6ca1\u4eba\u5728\u573a):\u63a5\u7ba1\u4e0d\u7ed9,\u5176\u4f59\u540c\u6837\u5206\u5c42
        val scheduled = toolDispatcher(FakeScreen(), web = FakeWebPort(), runSpec = RunSpec(RunId("s"), "\u67e5", "t",
            provenance = RunProvenance(RunOrigin.Trigger, Attendance.Unattended)))
        assertFalse("phone_observe" in names(scheduled.offeredNow()))
        scheduled.execute(call("phone_launch_app", """{"package":"com.x"}"""))
        val now = names(scheduled.offeredNow())
        assertTrue("phone_observe" in now && "handle_obstacle" in now && "hand_to_user" !in now)
    }
}
