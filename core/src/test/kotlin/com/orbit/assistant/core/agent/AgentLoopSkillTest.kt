package com.orbit.assistant.core.agent

import com.orbit.assistant.core.learn.knowledge.GuideCatalog
import com.orbit.assistant.core.model.Message
import com.orbit.assistant.core.model.ModelReply
import com.orbit.assistant.core.model.Part
import com.orbit.assistant.core.model.Role
import com.orbit.assistant.core.model.StopReason
import com.orbit.assistant.core.run.record.RunEvent
import com.orbit.assistant.core.run.record.RunSink
import com.orbit.assistant.core.learn.skills.InMemoryPersonalSkills
import com.orbit.assistant.core.learn.skills.PersonalSkill
import com.orbit.assistant.core.learn.skills.SkillStatus
import com.orbit.assistant.core.learn.skills.personalSkill
import com.orbit.assistant.core.tool.FakeScreen
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import com.orbit.assistant.core.assembly.toolDispatcher

class AgentLoopSkillTest {
    private class ListSink : RunSink {
        val events = mutableListOf<RunEvent>()
        override fun event(e: RunEvent) { events += e }
    }

    private fun call(name: String, args: String = "{}") = Part.ToolCall("k$name${args.hashCode()}", name, args)
    private fun reply(vararg c: Part.ToolCall) = ModelReply(c.toList(), StopReason.ToolUse, null)
    private val finish = com.orbit.assistant.core.testing.answerReply("ok")
    private val bundled = GuideCatalog.loadBundled()

    private class Run(val requests: List<List<Message>>, val events: List<RunEvent>)

    private fun run(task: String, vararg personal: PersonalSkill, recommend: Boolean = true, script: List<Any> = listOf(finish)): Run {
        val catalog = GuideCatalog.withPersonal(bundled, InMemoryPersonalSkills(*personal))
        val model = FakeModel(*script.toTypedArray())
        val sink = ListSink()
        runBlocking {
            AgentLoop(model, toolDispatcher(FakeScreen(), skills = catalog), "B", sink = sink,
                skills = catalog, recommendSkills = recommend).run(task)
        }
        return Run(model.requests, sink.events)
    }

    private fun List<Message>.userTexts() = filter { it.role == Role.User }.map { it.plainText() }
    private fun List<Message>.index() = userTexts().filter { it.startsWith(SKILL_INDEX_HEADER) || it.startsWith(KNOWLEDGE_INDEX_HEADER) }
    private fun List<Message>.skillLines() = index().flatMap { it.substringAfter(SKILL_INDEX_HEADER + "\n", "").lines() }.filter { it.startsWith("- ") }
    private val zhihu = personalSkill("zhihu-collections", display = "\u67e5\u770b\u77e5\u4e4e\u6536\u85cf\u5939\u5217\u8868", description = "\u6253\u5f00\u77e5\u4e4e\u6211\u7684\u6536\u85cf,\u6570\u6536\u85cf\u5939\u548c\u6761\u6570",
        extraMeta = "aliases: [\u77e5\u4e4e\u6536\u85cf\u5939, \u6211\u7684\u6536\u85cf, \u6536\u85cf\u5939\u6761\u6570]\n")

    @Test fun knowledgeIndexStillByTaskWords() {
        val r = run("\u7528\u95f2\u9c7c\u67e5\u624b\u673a,\u518d\u53d1\u5fae\u4fe1\u7ed9\u5c0f\u738b,\u518d\u5728\u77e5\u4e4e\u641c\u4e00\u4e0b")
        val idx = r.requests.first().index().single()
        // \u77e5\u8bc6\u548c\u6280\u80fd\u5404\u5728\u81ea\u5df1\u7684\u6807\u9898\u4e0b(\u6807\u9898\u91cc\u5199\u7740\u7528\u54ea\u4e2a\u5de5\u5177\u8bfb\u5168\u6587)
        assertTrue(idx.lines().first() == KNOWLEDGE_INDEX_HEADER && idx.lines().any { it.startsWith("- app:xianyu(\u95f2\u9c7c):") })
        assertTrue(SKILL_INDEX_HEADER in idx.lines())
        // \u7d22\u5f15\u884c\u5728\u4efb\u52a1\u539f\u6587\u4e4b\u540e
        val texts = r.requests.first().userTexts()
        assertTrue(texts.indexOf(idx) > texts.indexOfFirst { it.startsWith("\u7528\u95f2\u9c7c") })
    }

    // \u76ee\u6807\u548c\u6280\u80fd\u540d\u4e00\u4e2a\u5b57\u9762\u4e5f\u5bf9\u4e0d\u4e0a:\u6280\u80fd\u7167\u6837\u5168\u90e8\u5217\u51fa,\u7531\u6a21\u578b\u6309\u63cf\u8ff0\u5224\u65ad
    @Test fun allSkillsListedEvenWithoutSharedWords() {
        val r = run("\u77e5\u4e4e\u4e0a\u6211\u4e00\u5171\u5efa\u4e86\u51e0\u4e2a\u6536\u85cf\u5939\uff1f\u54ea\u4e2a\u6536\u85cf\u5939\u91cc\u7684\u5185\u5bb9\u6700\u591a\uff1f", zhihu, personalSkill("a-trip", display = "\u6211\u7684\u51fa\u884c"))
        val lines = r.requests.first().skillLines()
        val builtIn = bundled.items.filter { it.kind == "skill" }.map { it.name }.sorted()
        assertEquals(builtIn.map { "skill:$it" } + listOf("personal:a-trip", "personal:zhihu-collections"), lines.map { it.removePrefix("- ").substringBefore('(') })
        assertTrue(lines.contains("- personal:zhihu-collections(\u67e5\u770b\u77e5\u4e4e\u6536\u85cf\u5939\u5217\u8868):\u6253\u5f00\u77e5\u4e4e\u6211\u7684\u6536\u85cf,\u6570\u6536\u85cf\u5939\u548c\u6761\u6570"))
        // \u548c\u4efb\u52a1\u6beb\u4e0d\u76f8\u5e72\u7684\u4e5f\u5217\u51fa:\u4e0d\u6309\u5b57\u9762\u6311
        assertTrue(run("\u628a\u5c4f\u5e55\u4eae\u5ea6\u8c03\u9ad8\u4e00\u70b9", zhihu).requests.first().skillLines().any { it.startsWith("- personal:zhihu-collections(") })
    }

    @Test fun suspendedAndPendingNotListedTrialMarked() {
        val store = InMemoryPersonalSkills(zhihu.copy(status = SkillStatus.trial), personalSkill("old-one", status = SkillStatus.suspended))
        store.putPending("d1", personalSkill("draft-one"))
        val catalog = GuideCatalog.withPersonal(bundled, store)
        val lines = GuideRecommender.index(catalog, "\u968f\u4fbf")!!.lines()
        assertTrue(lines.any { it.startsWith("- personal:zhihu-collections(\u67e5\u770b\u77e5\u4e4e\u6536\u85cf\u5939\u5217\u8868):[unverified") })
        assertTrue(lines.none { "old-one" in it || "draft-one" in it })
    }

    // \u5f00\u5934\u53ea\u7ed9\u7d22\u5f15,\u4e2a\u4eba\u6280\u80fd\u7684\u5168\u6587\u8981\u6a21\u578b\u81ea\u5df1\u7528 skill_read \u8bfb
    @Test fun noPersonalFullTextAtStart() {
        val mine = personalSkill("lao-ma-msg", body = "## \u5165\u53e3\n\u6253\u5f00\u5fae\u4fe1\u627e\u8001\u5988", display = "\u7ed9\u8001\u5988\u53d1\u6d88\u606f")
        val r = run("\u7ed9\u8001\u5988\u53d1\u6d88\u606f\u8bf4\u665a\u70b9\u5230", mine)
        val first = r.requests.first()
        assertTrue(first.userTexts().none { "\u6253\u5f00\u5fae\u4fe1\u627e\u8001\u5988" in it })
        assertTrue(first.userTexts().any { "- personal:lao-ma-msg(\u7ed9\u8001\u5988\u53d1\u6d88\u606f):" in it })
        assertTrue(r.events.none { it is RunEvent.SkillUsed })
    }

    @Test fun skillReadOfPersonalRecordsSkillUsed() {
        val r = run("\u77e5\u4e4e\u4e0a\u6211\u4e00\u5171\u5efa\u4e86\u51e0\u4e2a\u6536\u85cf\u5939\uff1f", zhihu, personalSkill("my-trip", display = "\u6211\u7684\u51fa\u884c"), script = listOf(
            reply(call("skill_read", """{"name":"zhihu-collections"}""")),
            reply(call("knowledge_read", """{"name":"app:wechat"}""")), // \u5185\u7f6e\u7684\u4e0d\u8bb0
            finish,
        ))
        // \u5168\u6587\u7531 skill_read \u7684\u7ed3\u679c\u7ed9\u51fa
        assertTrue(r.requests.last().any { m -> m.parts.any { it is Part.ToolResult && "\u6253\u5f00 App" in it.content } })
        val used = r.events.filterIsInstance<RunEvent.SkillUsed>().map { it.name to it.how }
        assertEquals(listOf("zhihu-collections" to "viewed"), used)
    }

    @Test fun indexOffWhenRecommendDisabled() {
        val off = run("\u7ed9\u8001\u5988\u53d1\u6d88\u606f", personalSkill("lao-ma-msg", display = "\u7ed9\u8001\u5988\u53d1\u6d88\u606f"), recommend = false)
        assertTrue(off.requests.first().index().isEmpty())
    }
}
