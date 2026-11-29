package com.orbit.assistant.core.tool

import com.orbit.assistant.core.assembly.knownTools
import com.orbit.assistant.core.assembly.legacyNames
import com.orbit.assistant.core.assembly.toolDispatcher
import com.orbit.assistant.core.cap.web.FakeWebPort
import com.orbit.assistant.core.learn.knowledge.GuideCatalog
import com.orbit.assistant.core.learn.memory.MemoryContext
import com.orbit.assistant.core.learn.memory.MemoryItem
import com.orbit.assistant.core.learn.memory.MemoryKind
import com.orbit.assistant.core.learn.memory.MemorySource
import com.orbit.assistant.core.learn.memory.MemoryStatus
import com.orbit.assistant.core.model.Part
import com.orbit.assistant.core.learn.replay.Anchors
import com.orbit.assistant.core.learn.replay.Route
import com.orbit.assistant.core.learn.replay.RouteStep
import com.orbit.assistant.core.learn.replay.withCurrentToolNames
import com.orbit.assistant.core.learn.skills.InMemoryPersonalSkills
import com.orbit.assistant.core.learn.skills.PersonalSkill
import com.orbit.assistant.core.learn.skills.SkillStatus
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** \u6539\u540d\u524d\u7684\u4e1c\u897f\u8bfb\u8fdb\u6765\u65f6\u6309\u65e7\u540d\u5bf9\u7167\u8868\u6362\u6210\u73b0\u5728\u7684\u540d\u5b57;\u8c03\u7528\u65e7\u540d\u53ea\u63d0\u793a,\u4e0d\u66ff\u6a21\u578b\u6267\u884c\u3002 */
class LegacyNamesTest {
    @Test fun unknownLegacyCallNamesTheReplacementAndDoesNothing() = runTest {
        val screen = FakeScreen()
        val d = toolDispatcher(screen, web = FakeWebPort())
        val r = d.execute(Part.ToolCall("c", "tap", """{"x":1,"y":1}""")).content
        assertEquals("unknown_tool", r["error"]!!.jsonPrimitive.content)
        val m = r["message"]!!.jsonPrimitive.content
        assertTrue(m, "phone_tap or web_tap" in m && "renamed" in m)
        assertTrue(screen.calls.isEmpty())
        // \u53ea\u63d0\u4f9b\u4e86\u624b\u673a\u65f6\u53ea\u63d0\u624b\u673a\u90a3\u4e2a
        val phoneOnly = toolDispatcher(FakeScreen()).execute(Part.ToolCall("c", "browser_navigate", "{}")).content
        assertFalse(phoneOnly["message"]!!.jsonPrimitive.content.contains("renamed"))
        val launch = toolDispatcher(FakeScreen()).execute(Part.ToolCall("c", "launch_app", "{}")).content["message"]!!.jsonPrimitive.content
        assertTrue(launch, "phone_launch_app" in launch)
    }

    // \u53bb\u6389\u4e86\u7684 finish:\u5b58\u4e0b\u7684\u6280\u80fd\u3001\u505a\u6cd5\u91cc\u53eb\u5b83\u7684\u5730\u65b9\u6362\u6210\u73b0\u5728\u7684\u505a\u6cd5;\u6a21\u578b\u8c03\u5b83\u65f6\u8bf4\u6e05\u73b0\u5728\u600e\u4e48\u7ed3\u675f
    @Test fun retiredFinishIsRewrittenAndExplained() = runTest {
        val legacy = legacyNames()
        val zh = legacy.rewrite("\u67e5\u5b8c\u540e\u8c03\u7528 finish \u4ea4\u7ed3\u679c")
        assertFalse(zh, "finish" in zh)
        assertTrue(zh, "reply to the user with your answer as text" in zh)
        val en = legacy.rewrite("When done, call `finish` with the price. The page may finish loading slowly.")
        assertTrue(en, "When done, reply to the user with your answer as text" in en)
        // \u4e0d\u662f\u5728\u53eb\u5de5\u5177\u7684 finish(\u82f1\u6587\u91cc\u7684\u52a8\u8bcd)\u4e0d\u52a8
        assertTrue(en, "may finish loading" in en)
        val r = toolDispatcher(FakeScreen()).execute(Part.ToolCall("c", "finish", """{"answer":"x"}""")).content
        val m = r["message"]!!.jsonPrimitive.content
        assertTrue(m, "no tool 'finish'" in m && "without calling any tool" in m)
    }

    // \u53bb\u6389\u4e86\u7684 phone_ask_app_ai:\u65e7\u8bb0\u5f55\u3001\u65e7\u6280\u80fd\u91cc\u53eb\u5b83\u7684\u5730\u65b9\u6362\u6210\u73b0\u5728\u7684\u505a\u6cd5,\u6a21\u578b\u8c03\u5b83\u65f6\u8bf4\u6e05\u5df2\u7ecf\u6ca1\u6709
    @Test fun retiredAskAppAiIsRewrittenAndExplained() = runTest {
        val zh = legacyNames().rewrite("\u5148 `phone_ask_app_ai` \u95ee\u4e00\u4e0b")
        assertFalse(zh, "phone_ask_app_ai" in zh)
        assertTrue(zh, "read the app's own screens yourself" in zh)
        val m = toolDispatcher(FakeScreen()).execute(Part.ToolCall("c", "phone_ask_app_ai", "{}")).content["message"]!!.jsonPrimitive.content
        assertTrue(m, "no tool 'phone_ask_app_ai'" in m)
    }

    @Test fun storedRoutesGetTheRoutableName() {
        val none = Anchors(null, emptyList())
        val r = Route("r", "t", 0, listOf("com.a"), emptyMap(), listOf(
            RouteStep("launch_app", "{}", null, none, none), RouteStep("tap", "{}", null, none, none), RouteStep("phone_back", "{}", null, none, none),
        ), lastUsedMs = 1)
        assertEquals(listOf("phone_launch_app", "phone_tap", "phone_back"), r.withCurrentToolNames(legacyNames(), knownTools()).steps.map { it.tool })
    }

    @Test fun personalSkillsAndProceduresAreRewrittenWhenLoaded() {
        val md = "---\nname: notes\ndescription: d\n---\n## \u6b65\u9aa4\n1. \u7528 `launch_app` \u6253\u5f00,`tap` \u65b0\u5efa"
        val catalog = GuideCatalog.withPersonal(GuideCatalog.loadBundled(), InMemoryPersonalSkills(PersonalSkill("notes", md, SkillStatus.active, null, null, 0, emptyList())), legacyNames()::rewrite)
        val text = catalog.fullText(catalog.items.first { it.name == "notes" })!!
        assertTrue(text, "`phone_launch_app`" in text && "`phone_tap` / `web_tap`" in text)
        val item = MemoryItem("m1", MemoryKind.procedure, "\u6253\u5f00\u5907\u5fd8\u5f55\u5148 launch_app \u518d\u641c\u7d22", listOf("\u5907\u5fd8\u5f55"), MemorySource("manual", atMs = 0), MemoryStatus.active, pinned = true, createdAt = 0, updatedAt = 0)
        val block = MemoryContext.build(listOf(item), "\u6253\u5f00\u5907\u5fd8\u5f55", null, legacyNames()::rewrite)
        assertTrue(block.message.orEmpty(), "phone_launch_app" in block.message.orEmpty())
    }

    // \u7b2c\u4e8c\u6b21\u6539\u540d:\u6574\u4e2a\u6362\u4e86\u540d\u5b57\u7684\u65e7\u540d\u8c03\u7528\u65f6\u63d0\u793a\u65b0\u540d,\u6587\u5b57\u91cc\u7684\u6362\u6210\u65b0\u540d
    @Test fun movedNamesAreHintedAndRewritten() = runTest {
        val d = toolDispatcher(FakeScreen(), web = FakeWebPort())
        fun hint(name: String) = d.legacy.replacements(name)
        assertEquals(listOf("end_not_done"), hint("report_failure"))
        assertEquals(listOf("hand_to_user"), hint("user_takeover"))
        assertEquals(listOf("ask_user"), hint("request_input"))
        assertEquals(listOf("handle_obstacle"), hint("report_barrier"))
        assertEquals(listOf("view_past_screens"), hint("recall_screenshot"))
        assertEquals(listOf("run_bundled_script"), hint("run_script"))
        assertEquals(listOf("phone_list_elements"), hint("phone_dump_elements"))
        assertEquals(listOf("web_diagnose"), hint("web_check_screen"))
        // \u6700\u65e9\u90a3\u4ee3\u51e0\u5757\u5c4f\u5171\u7528\u7684\u540d\u5b57\u76f4\u63a5\u5bf9\u5230\u73b0\u5728\u7684
        assertEquals(setOf("phone_find_visually", "web_find_visually"), hint("locate_on_screen").toSet())
        assertEquals(setOf("phone_describe", "web_describe"), hint("screen_description").toSet())
        val m = d.execute(Part.ToolCall("c", "report_failure", """{"message":"x"}""")).content["message"]!!.jsonPrimitive.content
        assertTrue(m, "end_not_done" in m && "renamed" in m)
        val text = legacyNames().rewrite("\u5148 phone_dump_elements,\u4e0d\u884c\u5c31\u8c03\u7528 `user_takeover`,\u518d phone_check_screen")
        assertEquals("\u5148 phone_list_elements,\u4e0d\u884c\u5c31\u8c03\u7528 `hand_to_user`,\u518d phone_diagnose", text)
    }

    // \u62c6\u6210\u77e5\u8bc6\u3001\u6280\u80fd\u4e24\u4e2a\u7684\u65e7\u540d:\u6309 kind \u6216\u540d\u5b57\u524d\u7f00\u6311\u51fa\u5bf9\u5e94\u7684\u90a3\u4e2a,\u770b\u4e0d\u51fa\u6765\u65f6\u4e24\u4e2a\u90fd\u63d0
    @Test fun splitNamesPickByKind() = runTest {
        val d = toolDispatcher(FakeScreen(), skills = GuideCatalog.loadBundled())
        suspend fun message(name: String, args: String) = d.execute(Part.ToolCall("c", name, args)).content["message"]!!.jsonPrimitive.content
        val app = message("find_skills", """{"query":"\u5916\u5356","kind":"app"}""")
        assertTrue(app, "knowledge_search" in app && "skill_search" !in app)
        val skill = message("find_skills", """{"query":"\u6587\u6863","kind":"skill"}""")
        assertTrue(skill, "skill_search" in skill && "knowledge_search" !in skill)
        val either = message("find_skills", """{"query":"\u5916\u5356"}""")
        assertTrue(either, "knowledge_search or skill_search" in either)
        val site = message("skill_view", """{"name":"site:jd.com"}""")
        assertTrue(site, "knowledge_read" in site && "skill_read" !in site)
        val personal = message("skill_view", """{"name":"personal:my-trip"}""")
        assertTrue(personal, "skill_read" in personal && "knowledge_read" !in personal)
        val bare = message("skill_view", """{"name":"meituan"}""")
        assertTrue(bare, "knowledge_read or skill_read" in bare)
        // \u5b58\u4e0b\u7684\u6587\u5b57\u91cc\u770b\u4e0d\u51fa\u662f\u54ea\u4e2a,\u4e24\u4e2a\u90fd\u5199\u4e0a
        assertEquals("\u7528 `knowledge_read` / `skill_read` \u770b\u5168\u6587", legacyNames().rewrite("\u7528 `skill_view` \u770b\u5168\u6587"))
    }

    // \u6539\u540d\u524d\u8bb0\u4e0b\u7684\u8fd0\u884c\u8bb0\u5f55:\u65e7\u540d\u8ba4\u6210\u73b0\u5728\u7684\u5de5\u5177
    @Test fun recordedOldNamesResolve() {
        val tools = com.orbit.assistant.core.assembly.recordedTools()
        assertEquals(Verb.EndNotDone, tools.verb("report_failure"))
        assertEquals(Verb.ListElements, tools.verb("phone_dump_elements"))
        assertEquals(Verb.ListElements, tools.verb("dump_elements"))
        assertEquals(Verb.HandToUser, tools.verb("user_takeover"))
    }
}
