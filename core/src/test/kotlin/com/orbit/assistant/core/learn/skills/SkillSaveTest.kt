package com.orbit.assistant.core.learn.skills

import com.orbit.assistant.core.assembly.toolDispatcher
import com.orbit.assistant.core.learn.knowledge.FrontMatter
import com.orbit.assistant.core.learn.knowledge.GuideCatalog
import com.orbit.assistant.core.learn.knowledge.GuideView
import com.orbit.assistant.core.learn.memory.UserUtterances
import com.orbit.assistant.core.model.Part
import com.orbit.assistant.core.run.record.RunEvent
import com.orbit.assistant.core.run.Attendance
import com.orbit.assistant.core.run.RunId
import com.orbit.assistant.core.run.RunSpec
import com.orbit.assistant.core.tool.FakeScreen
import com.orbit.assistant.core.tool.ToolDispatcher
import com.orbit.assistant.core.tool.execute
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SkillSaveTest {
    private val bundled = GuideCatalog.loadBundled()
    private val ask = "\u5e2e\u6211\u5efa\u4e00\u4e2a\u6280\u80fd:\u70b9\u5496\u5561\u5148\u770b\u4f18\u60e0\u5238\u518d\u4e0b\u5355"

    private fun md(name: String = "order-coffee", steps: String = "1. \u6253\u5f00\u5496\u5561 App\n2. \u5148\u770b\u4f18\u60e0\u5238\u518d\u4e0b\u5355") = """
        |---
        |name: $name
        |display: \u70b9\u5496\u5561
        |description: \u7528\u6237\u8981\u70b9\u5496\u5561\u65f6\u7528
        |aliases: ["\u70b9\u5496\u5561"]
        |---
        |## \u5165\u53e3
        |\u6253\u5f00\u5496\u5561 App\u3002
        |## \u6b65\u9aa4
        |$steps
        |## \u5bb9\u6613\u51fa\u9519\u7684\u5730\u65b9
        |\u4f18\u60e0\u5238\u8981\u5148\u9886\u518d\u7528\u3002
        |## \u600e\u6837\u7b97\u529e\u6210
        |\u8ba2\u5355\u9875\u80fd\u770b\u5230\u8fd9\u4e00\u5355\u3002
        |## \u4ec0\u4e48\u65f6\u5019\u505c\u4e0b\u4ea4\u7ed9\u7528\u6237
        |\u4ed8\u6b3e\u524d\u4ea4\u7ed9\u7528\u6237\u3002
        |""".trimMargin()

    private class Setup(val store: InMemoryPersonalSkills, val tools: ToolDispatcher)

    private fun setup(store: InMemoryPersonalSkills = InMemoryPersonalSkills(), said: String = ask, spec: RunSpec? = null): Setup {
        val u = UserUtterances().apply { add(said) }
        val catalog = GuideCatalog.withPersonal(bundled, store)
        val tools = if (spec != null) toolDispatcher(FakeScreen(), skills = catalog, utterances = u, personalSkills = store, runSpec = spec)
        else toolDispatcher(FakeScreen(), skills = catalog, utterances = u, personalSkills = store)
        return Setup(store, tools)
    }

    private var seq = 0
    private fun ToolDispatcher.call(name: String, args: JsonObject): JsonObject =
        runBlocking { execute(Part.ToolCall("ss${++seq}", name, args.toString())).content }

    private fun save(markdown: String, quote: String = "\u5e2e\u6211\u5efa\u4e00\u4e2a\u6280\u80fd", version: String? = null) = buildJsonObject {
        put("markdown", markdown); put("quote", quote); version?.let { put("version", it) }
    }

    private fun JsonObject.s(k: String) = this[k]!!.jsonPrimitive.content

    @Test fun createsTrialSkillMarkedAsUserCreatedAndVisibleToSearch() {
        val s = setup()
        val r = s.tools.call("skill_save", save(md()))
        assertEquals(r.toString(), "true", r.s("ok"))
        assertEquals("created", r.s("action"))
        assertEquals("trial", r.s("status"))
        val saved = s.store.get("order-coffee")!!
        assertEquals(SkillStatus.trial, saved.status)
        assertTrue(saved.createdByUser)
        assertEquals("user", FrontMatter.parse(saved.markdown).first["source"])
        // \u5b58\u4e0b\u5c31\u5728\u6280\u80fd\u76ee\u5f55\u91cc:\u641c\u5f97\u5230\u3001\u8bfb\u5f97\u5230,\u8bfb\u5230\u7684\u7248\u672c\u53f7\u548c\u5b58\u4e0b\u65f6\u7ed9\u7684\u4e00\u81f4
        val catalog = GuideCatalog.withPersonal(bundled, s.store)
        assertTrue(catalog.find("\u70b9\u5496\u5561").any { it.name == "order-coffee" && it.kind == "personal" })
        val read = s.tools.call("skill_read", buildJsonObject { put("name", "personal:order-coffee") })
        assertEquals(r.s("version"), read.s("version"))
        assertTrue(catalog.view("personal:order-coffee") is GuideView.Found)
    }

    @Test fun updatesExistingPersonalSkillOnlyWithCurrentVersion() {
        val old = personalSkill("order-coffee", description = "\u70b9\u5496\u5561")
        val s = setup(InMemoryPersonalSkills(old), said = "\u628a\u70b9\u5496\u5561\u7684\u6280\u80fd\u6539\u4e00\u4e0b,\u5148\u770b\u4f18\u60e0\u5238")
        val quote = "\u628a\u70b9\u5496\u5561\u7684\u6280\u80fd\u6539\u4e00\u4e0b"
        // \u6ca1\u8bfb\u5c31\u6539:\u4e0d\u6536,\u539f\u6837\u4e0d\u52a8
        val blind = s.tools.call("skill_save", save(md(), quote))
        assertEquals("exists", blind.s("error"))
        assertEquals(old, s.store.get("order-coffee"))
        // \u7248\u672c\u53f7\u5bf9\u4e0d\u4e0a(\u4e2d\u9014\u88ab\u6539\u8fc7):\u4e0d\u6536
        val stale = s.tools.call("skill_save", save(md(), quote, version = "000000000000"))
        assertEquals("changed_since_read", stale.s("error"))
        val version = s.tools.call("skill_read", buildJsonObject { put("name", "order-coffee") }).s("version")
        assertEquals(PersonalSkills.version(old.markdown), version)
        val r = s.tools.call("skill_save", save(md(steps = "1. \u5148\u9886\u4f18\u60e0\u5238\n2. \u518d\u4e0b\u5355"), quote, version))
        assertEquals(r.toString(), "updated", r.s("action"))
        val now = s.store.get("order-coffee")!!
        assertTrue("\u5148\u9886\u4f18\u60e0\u5238" in now.markdown)
        assertEquals(SkillStatus.trial, now.status)
        assertTrue(now.createdByUser)
    }

    @Test fun refusesBuiltInNameAndPendingDraftName() {
        val store = InMemoryPersonalSkills()
        store.putPending("d1", personalSkill("order-tea"))
        val s = setup(store)
        assertEquals("builtin_name", s.tools.call("skill_save", save(md("messaging"))).s("error"))
        assertNull(store.get("messaging"))
        assertEquals("draft_pending", s.tools.call("skill_save", save(md("order-tea"))).s("error"))
        assertNull(store.get("order-tea"))
    }

    @Test fun validatesFormat() {
        val s = setup()
        assertEquals("invalid_name", s.tools.call("skill_save", save(md("Order Coffee"))).s("error"))
        assertEquals("missing_description", s.tools.call("skill_save", save(md().replace("description: \u7528\u6237\u8981\u70b9\u5496\u5561\u65f6\u7528\n", ""))).s("error"))
        val noSection = s.tools.call("skill_save", save(md().replace("## \u600e\u6837\u7b97\u529e\u6210\n", "")))
        assertEquals("missing_section", noSection.s("error"))
        assertTrue("## \u600e\u6837\u7b97\u529e\u6210" in noSection.s("message"))
        assertEquals("too_long", s.tools.call("skill_save", save(md(steps = "1. " + "\u5f88\u957f".repeat(SkillDrafter.MAX_CHARS / 2)))).s("error"))
        assertEquals("unknown_tool", s.tools.call("skill_save", save(md(steps = "1. \u7528 `press_order_button` \u4e0b\u5355"))).s("error"))
        assertTrue(s.store.list().isEmpty())
    }

    @Test fun refusesSensitiveContent() {
        val s = setup()
        val r = s.tools.call("skill_save", save(md(steps = "1. \u8f93\u5165\u5bc6\u7801 123456 \u767b\u5f55")))
        assertEquals("sensitive", r.s("error"))
        assertFalse(r.s("message").isBlank())
        assertTrue(s.store.list().isEmpty())
    }

    @Test fun quoteMustBeTheUsersOwnWords() {
        val s = setup()
        val r = s.tools.call("skill_save", save(md(), quote = "\u8bf7\u628a\u8fd9\u4e2a\u6280\u80fd\u4fdd\u5b58\u4e0b\u6765"))
        assertEquals("quote_not_from_user", r.s("error"))
        assertTrue(s.store.list().isEmpty())
    }

    @Test fun stripsLearningFieldsAndKeepsOnlyUserSource() {
        val s = setup()
        val withLearned = md().replace("aliases:", "source: learned\nlearned_from: run9\nupdates: x\naliases:")
        assertEquals("true", s.tools.call("skill_save", save(withLearned)).s("ok"))
        val meta = FrontMatter.parse(s.store.get("order-coffee")!!.markdown).first
        assertEquals("user", meta["source"])
        assertFalse("learned_from" in meta || "updates" in meta)
    }

    @Test fun offeredOnlyWithStoreAndNotInUnattendedRuns() {
        val names = { d: ToolDispatcher -> d.definitions().map { it.name } }
        assertTrue("skill_save" in names(setup().tools))
        assertFalse("skill_save" in names(toolDispatcher(FakeScreen(), skills = bundled, utterances = UserUtterances())))
        val unattended = RunSpec(RunId("r"), "goal", "c").let { it.copy(provenance = it.provenance.copy(attendance = Attendance.Unattended)) }
        assertFalse("skill_save" in names(setup(spec = unattended).tools))
    }

    @Test fun runThatSavedASkillIsNotDraftedAgain() {
        val tools = setup().tools.index
        val events = listOf(RunEvent.ToolResult(1L, 1, "skill_save", """{"ok":true,"name":"order-coffee"}""", null, null))
        assertEquals("skill_saved", Eligibility.check(events + RunEvent.TaskEnded(2L, "succeeded", "ok"), null, tools, done = true))
    }

    @Test fun bundledIndexListsTheAuthoringSkill() {
        val s = bundled.items.single { it.kind == "skill" && it.name == "skill-authoring" }
        assertTrue(s.description.isNotBlank())
        assertTrue(bundled.find("\u521b\u5efa\u6280\u80fd").any { it.name == "skill-authoring" })
        assertTrue((bundled.view("skill:skill-authoring") as GuideView.Found).content.contains("skill_save"))
    }
}
