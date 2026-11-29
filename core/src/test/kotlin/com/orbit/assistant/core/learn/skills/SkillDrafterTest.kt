package com.orbit.assistant.core.learn.skills

import com.orbit.assistant.core.agent.FakeModel
import com.orbit.assistant.core.learn.knowledge.GuideCatalog
import com.orbit.assistant.core.model.ModelError
import com.orbit.assistant.core.model.ModelReply
import com.orbit.assistant.core.model.Part
import com.orbit.assistant.core.model.StopReason
import com.orbit.assistant.core.run.record.RunEvent
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import com.orbit.assistant.core.testing.TOOLS
import com.orbit.assistant.core.tool.Verb
import com.orbit.assistant.core.assembly.knownToolNames
import com.orbit.assistant.core.testing.SANDBOX_TOOLS
import com.orbit.assistant.core.testing.WEB_TOOLS

class SkillDrafterTest {
    private val goal = "\u7ed9\u300e\u8001\u5988\u300f\u53d1\u300e\u660e\u5929\u56de\u5bb6\u5403\u996d\u300f"
    private val answer = "\u5df2\u7ed9\u8001\u5988\u53d1\u4e86\u300c\u660e\u5929\u56de\u5bb6\u5403\u996d\u300d,\u804a\u5929\u91cc\u663e\u793a\u5df2\u53d1\u9001"
    private val tools = setOf("phone_launch_app", "phone_observe", "phone_tap", "phone_type_text", "phone_back", "finish", "hand_to_user")

    private val observeJson = """{"ok":true,"currentApp":"com.tencent.mm","snapshotId":"s1","elements":[""" +
        """{"ref":"@e1","role":"button","name":"\u641c\u7d22","center":{"x":1,"y":1}},""" +
        """{"ref":"@e2","role":"text","name":"\u5f20\u4e09:\u665a\u4e0a\u4e00\u8d77\u5403\u996d\u5417","center":{"x":1,"y":1}},""" +
        """{"ref":"@e3","role":"item","name":"\u8001\u5988","center":{"x":1,"y":1}}]}"""

    private fun runEvents(
        verdict: String = "pass",
        outcome: String = "succeeded",
        actions: Int = 6,
        extra: List<RunEvent> = emptyList(),
    ): List<RunEvent> {
        var t = 0L
        val ev = mutableListOf<RunEvent>(RunEvent.TaskStarted(++t, goal, "m"))
        fun act(step: Int, tool: String, args: String, changed: Boolean? = true, result: String = """{"ok":true}""") {
            ev += RunEvent.ModelReply(++t, step, "", tool, args, null, null, null)
            ev += RunEvent.ToolResult(++t, step, tool, result, changed, null)
        }
        act(1, "phone_launch_app", """{"package":"com.tencent.mm"}""")
        ev += RunEvent.ModelReply(++t, 2, "", "phone_observe", "{}", null, null, null)
        ev += RunEvent.ToolResult(++t, 2, "phone_observe", observeJson, null, 1)
        ev += com.orbit.assistant.core.testing.legacyScreenText(++t, 2, "com.tencent.mm", listOf("\u641c\u7d22", "\u5f20\u4e09:\u665a\u4e0a\u4e00\u8d77\u5403\u996d\u5417", "\u8001\u5988"))
        val script = listOf(
            Triple("phone_tap", """{"ref":"@e1","snapshotId":"s1"}""", true),
            Triple("phone_type_text", """{"text":"\u8001\u5988","ref":"@e1","snapshotId":"s1"}""", true),
            Triple("phone_tap", """{"ref":"@e3","snapshotId":"s1"}""", true),
            Triple("phone_type_text", """{"text":"\u660e\u5929\u56de\u5bb6\u5403\u996d"}""", true),
            Triple("phone_tap", """{"x":900,"y":950}""", false),
        )
        script.take(actions - 1).forEachIndexed { i, (tool, args, changed) -> act(i + 3, tool, args, changed) }
        ev += extra
        ev += RunEvent.Verifier(++t, verdict, """{"reason":"","checks":[{"criterion":"c","status":"met","quote":"\u660e\u5929\u56de\u5bb6\u5403\u996d"}]}""")
        ev += RunEvent.TaskEnded(++t, outcome, "done")
        return ev
    }

    private fun md(
        name: String = "send-wechat-message",
        description: String = "\u7ed9\u6307\u5b9a\u8054\u7cfb\u4eba\u53d1\u4e00\u6761\u5fae\u4fe1\u6d88\u606f",
        apps: String = "com.tencent.mm",
        body: String = "",
        drop: String? = null,
        updates: String? = null,
    ): String {
        val sections = listOf(
            "## \u5165\u53e3" to "\u7528 `phone_launch_app` \u6253\u5f00\u5fae\u4fe1\u3002",
            "## \u6b65\u9aa4" to "1. \u70b9\u641c\u7d22,\u7528 `phone_type_text` \u8f93\u5165 \u8001\u5988\n2. \u8f93\u5165 \u660e\u5929\u56de\u5bb6\u5403\u996d \u540e\u70b9\u53d1\u9001$body",
            "## \u5bb9\u6613\u51fa\u9519\u7684\u5730\u65b9" to "\u641c\u7d22\u7ed3\u679c\u91cc\u53ef\u80fd\u6709\u540c\u540d\u7fa4\u804a\u3002",
            "## \u600e\u6837\u7b97\u529e\u6210(\u6838\u5b9e\u8bc1\u636e)" to "\u804a\u5929\u91cc\u51fa\u73b0\u521a\u53d1\u7684\u6d88\u606f,\u6ca1\u6709\u7ea2\u8272\u611f\u53f9\u53f7\u3002",
            "## \u4ec0\u4e48\u65f6\u5019\u505c\u4e0b\u4ea4\u7ed9\u7528\u6237" to "\u9700\u8981\u767b\u5f55\u65f6\u7528 `hand_to_user`\u3002",
        ).filter { it.first != drop }
        return "---\nname: $name\ndisplay: \u53d1\u5fae\u4fe1\u6d88\u606f\ndescription: $description\napps: [$apps]\n" + updates?.let { "updates: $it\n" }.orEmpty() + "source: learned\nlearned_from: r1\n---\n" +
            sections.joinToString("\n") { "${it.first}\n${it.second}" }
    }

    private fun text(s: String) = ModelReply(listOf(Part.Text(s)), StopReason.EndTurn, null)
    private val bundled = GuideCatalog.loadBundled()

    private fun draft(reply: Any, existing: PersonalSkills = InMemoryPersonalSkills(), model: FakeModel = FakeModel(reply)): DraftResult =
        runBlocking {
            SkillDrafter(model).draft(DraftInput("r1", goal, answer, emptyList(), runEvents(), tools, TOOLS), existing, GuideCatalog.withPersonal(bundled, existing))
        }

    @Test fun eligibilityRules() {
        assertNull(Eligibility.check(runEvents(), null, TOOLS, done = true))
        assertEquals("not_done", Eligibility.check(runEvents(), null, TOOLS, done = false))
        assertEquals("not_succeeded", Eligibility.check(runEvents(outcome = "failed"), null, TOOLS, done = true))
        assertEquals("too_few_actions", Eligibility.check(runEvents(actions = 4), null, TOOLS, done = true))
        assertEquals("takeover_skipped", Eligibility.check(runEvents(extra = listOf(RunEvent.Takeover(50, "login", "skipped", 10, 0))), null, TOOLS, done = true))
        assertNull(Eligibility.check(runEvents(extra = listOf(RunEvent.Takeover(50, "login", "complete", 10, 3))), null, TOOLS, done = true))
        assertEquals("confirmation_declined", Eligibility.check(runEvents(extra = listOf(RunEvent.Confirmation(50, "send", null, null, null, "declined"))), null, TOOLS, done = true))
        assertNull(Eligibility.check(runEvents(extra = listOf(RunEvent.Confirmation(50, "send", null, null, null, "approved"))), null, TOOLS, done = true))
        assertEquals("followed_personal_skill", Eligibility.check(runEvents(), "send-wechat-message", TOOLS, done = true))
        assertEquals("takeover_user_finished", Eligibility.check(runEvents(extra = listOf(RunEvent.Takeover(50, "payment", "user_finished", 10, 4))), null, TOOLS, done = true))
        // \u51fa\u9519\u7684\u52a8\u4f5c\u4e0d\u7b97\u6b65\u6570
        val withErrors = runEvents().map { e ->
            if (e is RunEvent.ToolResult && e.tool == "phone_tap") e.copy(resultJson = """{"ok":false,"error":"ref_expired"}""") else e
        }
        assertEquals("too_few_actions", Eligibility.check(withErrors, null, TOOLS, done = true))
    }

    @Test fun digestOmitsTypedTextAndScreens() {
        val lines = ActionDigest.of(runEvents(), TOOLS)
        assertEquals(listOf("phone_launch_app", "phone_tap", "phone_type_text", "phone_tap", "phone_type_text", "phone_tap"), lines.map { it.tool })
        assertEquals(listOf("com.tencent.mm", "\u641c\u7d22", "\u641c\u7d22", "\u8001\u5988", null, null), lines.map { it.target })
        assertTrue(lines.all { it.where == "com.tencent.mm" })
        assertEquals(false, lines.last().changed)
        val text = ActionDigest.render(lines)
        assertTrue(text.contains("<\u8f93\u5165\u5185\u5bb9>"))
        assertFalse(text.contains("\u660e\u5929\u56de\u5bb6\u5403\u996d"))
        assertFalse(text.contains("\u5f20\u4e09"))
        assertEquals(2, ActionDigest.of(runEvents(), TOOLS, maxLines = 2).size)
        val failed = ActionDigest.of(listOf(
            RunEvent.ModelReply(1, 1, "", "phone_tap", """{"x":1,"y":2}""", null, null, null),
            RunEvent.ToolResult(2, 1, "phone_tap", """{"ok":false,"error":"ref_expired"}""", null, null),
        ), TOOLS)
        assertEquals("ref_expired", failed.single().error)
    }

    @Test fun goalLiteralsRedacted() {
        val d = draft(text(md())) as DraftResult.Draft
        assertFalse(d.skill.markdown.contains("\u8001\u5988"))
        assertFalse(d.skill.markdown.contains("\u660e\u5929\u56de\u5bb6\u5403\u996d"))
        assertTrue(d.skill.markdown.contains("\u8f93\u5165 <\u53c2\u6570>\n2. \u8f93\u5165 <\u53c2\u6570> \u540e\u70b9\u53d1\u9001"))
        assertEquals(SkillStatus.pending, d.skill.status)
        assertEquals("r1", d.skill.learnedFrom)
        assertNull(d.isUpdateOf)
    }

    @Test fun requestHasNoScreenText() {
        val model = FakeModel(text(md()))
        draft(text(md()), model = model)
        val request = model.requests.single().flatMap { it.parts }.filterIsInstance<Part.Text>().joinToString("\n") { it.text }
        assertFalse(request.contains("\u5f20\u4e09"))
        assertFalse(request.contains("\u665a\u4e0a\u4e00\u8d77\u5403\u996d"))
        assertFalse(request.contains("\u8001\u5988"))
        assertFalse(request.contains("\u660e\u5929\u56de\u5bb6\u5403\u996d"))
        assertTrue(request.contains("\u76ee\u6807:\u7ed9\u300e<\u53c2\u6570>\u300f\u53d1\u300e<\u53c2\u6570>\u300f"))
        assertTrue(request.contains("<\u8f93\u5165\u5185\u5bb9>"))
        assertTrue(request.contains("tap \u300c\u641c\u7d22\u300d"))
        assertTrue(model.offeredTools.single().isEmpty())
    }

    @Test fun numbersFromTheRunNeverInDraft() {
        val ev = runEvents()
        val model = FakeModel(text(md(body = "\n3. \u6838\u5bf9 \u8ba2\u535520241023001\u5df2\u63d0\u4ea4,\u5355\u53f7 20241023001,\u5171 35\u5143")))
        val d = runBlocking { SkillDrafter(model).draft(DraftInput("r1", goal, "\u8ba2\u535520241023001\u5df2\u63d0\u4ea4", emptyList(), ev, tools, TOOLS), InMemoryPersonalSkills(), bundled) } as DraftResult.Draft
        assertFalse(d.skill.markdown.contains("20241023001"))
        assertFalse(d.skill.markdown.contains("35"))
        val request = model.requests.single().flatMap { it.parts }.filterIsInstance<Part.Text>().joinToString { it.text }
        assertFalse(request.contains("20241023001"))
        assertTrue(d.skill.markdown.contains("learned_from: r1"))
    }

    @Test fun learnedFromIsTheRealRunIdEvenWithDigits() {
        val runId = "20261031-155435-xjx9g3"
        val d = runBlocking { SkillDrafter(FakeModel(text(md()))).draft(DraftInput(runId, goal, answer, emptyList(), runEvents(), tools, TOOLS), InMemoryPersonalSkills(), bundled) } as DraftResult.Draft
        assertTrue(d.skill.markdown, d.skill.markdown.contains("learned_from: $runId\n"))
    }

    @Test fun interfaceNamesFromTheAnswerStayInTheDraft() {
        // \u56de\u7b54\u91cc\u63d0\u5230\u7684\u9875\u9762\u540d\u5b57\u6b63\u662f\u505a\u6cd5\u672c\u8eab:\u8349\u7a3f\u91cc\u5199\u5230\u5b83\u4e0d\u7b97\u7167\u6284,\u7167\u6536
        val model = FakeModel(text(md(body = "\n3. \u8fdb\u300c\u5173\u4e8e\u624b\u673a\u300d\u9875\u770b\u7248\u672c\u53f7")))
        val r = runBlocking { SkillDrafter(model).draft(DraftInput("r1", goal, "\u7248\u672c\u53f7\u5728\u300c\u5173\u4e8e\u624b\u673a\u300d\u9875\u4e0a", emptyList(), runEvents(), tools, TOOLS), InMemoryPersonalSkills(), bundled) }
        assertTrue((r as DraftResult.Draft).skill.markdown.contains("\u5173\u4e8e\u624b\u673a"))
    }

    // \u8d77\u8349\u65f6\u628a\u5df2\u6709\u7684\u4e2a\u4eba\u6280\u80fd(\u8fde\u540c\u5f85\u786e\u8ba4\u7684\u8349\u7a3f)\u5217\u7ed9\u6a21\u578b,\u662f\u4e0d\u662f\u540c\u4e00\u7c7b\u4e8b\u7531\u5b83\u5224\u65ad
    @Test fun requestListsExistingSkillsAndDrafts() {
        val store = InMemoryPersonalSkills(personalSkill("zhihu-collections", display = "\u67e5\u770b\u77e5\u4e4e\u6536\u85cf\u5939\u5217\u8868", description = "\u6570\u77e5\u4e4e\u6536\u85cf\u5939", status = SkillStatus.suspended))
        store.putPending("d0", personalSkill("wechat-msg", display = "\u5fae\u4fe1\u6d88\u606f", description = "\u53d1\u5fae\u4fe1"))
        val model = FakeModel(text(md()))
        draft(text(md()), existing = store, model = model)
        val request = model.requests.single().flatMap { it.parts }.filterIsInstance<Part.Text>().joinToString("\n") { it.text }
        assertTrue(request, request.contains("- zhihu-collections(\u67e5\u770b\u77e5\u4e4e\u6536\u85cf\u5939\u5217\u8868):\u6570\u77e5\u4e4e\u6536\u85cf\u5939"))
        assertTrue(request, request.contains("- wechat-msg(\u5fae\u4fe1\u6d88\u606f):\u53d1\u5fae\u4fe1"))
    }

    @Test fun modelMarkedUpdateOfExistingSkill() {
        val mine = personalSkill("wechat-msg", display = "\u5fae\u4fe1\u6d88\u606f", status = SkillStatus.suspended)
        val d = draft(text("```markdown\n" + md(updates = "wechat-msg") + "\n```"), existing = InMemoryPersonalSkills(mine)) as DraftResult.Draft
        assertEquals("wechat-msg", d.isUpdateOf)
        assertEquals("wechat-msg", d.skill.name)
        assertEquals("wechat-msg", d.skill.replacesDraftOf)
        assertEquals(PersonalSkills.fingerprint(mine.markdown), d.skill.baseHash)
        assertNull(d.replacesPending)
        assertTrue(d.skill.markdown.startsWith("---\nname: wechat-msg\n"))
        assertFalse(d.skill.markdown.contains("updates:"))
    }

    // \u6307\u5411\u4e0d\u5b58\u5728\u7684\u6280\u80fd(\u6216\u5185\u7f6e\u6280\u80fd)\u7684 updates \u4e0d\u7b97\u6570:\u5f53\u4f5c\u65b0\u7684\u4e00\u4efd
    @Test fun bogusUpdatesTreatedAsNew() {
        val mine = personalSkill("wechat-msg", display = "\u5fae\u4fe1\u6d88\u606f")
        for (bogus in listOf("no-such-skill", "messaging")) {
            val d = draft(text(md(updates = bogus)), existing = InMemoryPersonalSkills(mine)) as DraftResult.Draft
            assertNull(d.isUpdateOf)
            assertNull(d.replacesPending)
            assertEquals("send-wechat-message", d.skill.name)
            assertNull(d.skill.replacesDraftOf)
            assertFalse(d.skill.markdown.contains("updates:"))
        }
        // \u6ca1\u5199 updates:\u540d\u5b57\u518d\u50cf\u4e5f\u4e0d\u66ff\u6a21\u578b\u5e76\u8fdb\u5df2\u6709\u7684
        val d = draft(text(md()), existing = InMemoryPersonalSkills(personalSkill("wechat-msg", display = "\u5fae\u4fe1\u6d88\u606f", extraMeta = "apps: [com.tencent.mm]\n"))) as DraftResult.Draft
        assertNull(d.isUpdateOf)
        // \u65b0\u7684\u4e00\u4efd\u4e0d\u80fd\u5360\u5df2\u6709\u7684\u540d\u5b57
        assertEquals(DraftResult.Dropped("name_taken"), draft(text(md(name = "wechat-msg", updates = "nope")), existing = InMemoryPersonalSkills(mine)))
    }

    // \u6307\u5411\u4e00\u4efd\u5f85\u786e\u8ba4\u7684\u8349\u7a3f:\u6362\u6389\u90a3\u4efd\u8349\u7a3f,\u4e0d\u518d\u5806\u4e00\u4efd
    @Test fun updatesPendingDraftReplacesIt() {
        val store = InMemoryPersonalSkills(personalSkill("wechat-msg"))
        store.putPending("d0", personalSkill("new-thing", display = "\u65b0\u4e8b"))
        val d = draft(text(md(updates = "new-thing")), existing = store) as DraftResult.Draft
        assertEquals("d0", d.replacesPending)
        assertEquals("new-thing", d.skill.name)
        assertNull(d.isUpdateOf)
        assertNull(d.skill.replacesDraftOf)
        // \u90a3\u4efd\u8349\u7a3f\u672c\u8eab\u662f\u5df2\u6709\u6280\u80fd\u7684\u66f4\u65b0:\u65b0\u8349\u7a3f\u63a5\u7740\u66f4\u65b0\u540c\u4e00\u4efd
        store.putPending("d1", personalSkill("wechat-msg").copy(replacesDraftOf = "wechat-msg"))
        val u = draft(text(md(updates = "wechat-msg")), existing = store) as DraftResult.Draft
        assertEquals("d1", u.replacesPending)
        assertEquals("wechat-msg", u.isUpdateOf)
        assertEquals("wechat-msg", u.skill.replacesDraftOf)
        assertEquals(PersonalSkills.fingerprint(store.get("wechat-msg")!!.markdown), u.skill.baseHash)
    }

    @Test fun approveRewritesName() {
        val store = InMemoryPersonalSkills(personalSkill("wechat-msg"))
        store.putPending("d1", personalSkill("send-wechat-message").copy(replacesDraftOf = "wechat-msg"))
        val got = store.approve("d1", editedMarkdown = "---\nname: renamed-by-user\ndisplay: x\n---\n## \u5165\u53e3\n\u6539\u8fc7")!!
        assertTrue(got.markdown.startsWith("---\nname: wechat-msg\n"))
    }

    @Test fun sensitiveAfterRedactionDropsDraft() {
        assertEquals(DraftResult.Dropped("sensitive"), draft(text(md(body = "\n3. \u652f\u4ed8\u5bc6\u7801\u662f 778899"))))
    }

    @Test fun missingSectionDropped() {
        assertEquals(DraftResult.Dropped("missing_section"), draft(text(md(drop = "## \u5bb9\u6613\u51fa\u9519\u7684\u5730\u65b9"))))
    }

    @Test fun unknownToolNameDropped() {
        assertEquals(DraftResult.Dropped("unknown_tool"), draft(text(md(body = "\n3. \u7528 `open_chat` \u6253\u5f00\u804a\u5929"))))
    }

    // \u6c99\u7bb1\u6280\u80fd\u811a\u672c:\u53ea\u6709\u6e05\u5355\u91cc\u6807\u4e3a\u53ef\u8fd0\u884c\u7684\u624d\u80fd\u5199\u8fdb\u8349\u7a3f
    @Test fun runScriptOnlyForRunnableManifestEntries() {
        val runnable = bundled.runnableScripts()
        assertTrue("skills/documents/scripts/extract_pdf.py" in runnable)
        assertFalse(runnable.any { it.endsWith("scripts/fetch_transcript.py") })
        val withSandbox = tools + "run_bundled_script"
        fun check(body: String) = SkillDrafter.validate(md(body = body), withSandbox, TOOLS.nameOf(Verb.RunBundledScript), runnable)
        assertNull(check("\n3. \u7528 `run_bundled_script` \u8dd1 skills/documents/scripts/extract_pdf.py \u53d6 PDF \u6587\u5b57"))
        assertNull(check("\n3. \u7528 `run_bundled_script` \u8dd1 scripts/extract_pdf.py"))
        assertEquals("unrunnable_script", check("\n3. \u7528 `run_bundled_script` \u8dd1 sites/youtube.com/scripts/fetch_transcript.py"))
        assertEquals("unrunnable_script", check("\n3. \u7528 `run_bundled_script` \u8dd1 scripts/palettes.py \u548c scripts/extract_marker.py"))
        assertEquals("unrunnable_script", check("\n3. \u7528 `run_bundled_script` \u8dd1\u4e00\u4e2a\u811a\u672c"))
        // \u8d77\u8349\u8def\u5f84\u7528\u76ee\u5f55\u91cc\u7684\u6e05\u5355
        val events = runEvents()
        val r = runBlocking {
            SkillDrafter(FakeModel(text(md(body = "\n3. \u7528 `run_bundled_script` \u8dd1 sites/youtube.com/scripts/fetch_transcript.py"))))
                .draft(DraftInput("r1", goal, answer, emptyList(), events, withSandbox, TOOLS), InMemoryPersonalSkills(), bundled)
        }
        assertEquals(DraftResult.Dropped("unrunnable_script"), r)
    }

    // \u7f51\u9875\u4efb\u52a1:\u7f51\u9875\u5de5\u5177\u540d\u7b97\u5df2\u77e5\u5de5\u5177;\u7f51\u5740\u91cc\u7684\u67e5\u8be2\u8bcd\u548c\u8bfb\u5230\u7684\u7f51\u9875\u6b63\u6587\u90fd\u4e0d\u8fdb\u8d77\u8349\u8bf7\u6c42
    @Test fun webRunDraftKeepsUrlsAndPageTextOut() {
        val known = knownToolNames()
        assertTrue(known.containsAll(WEB_TOOLS))
        assertTrue(known.containsAll(SANDBOX_TOOLS))
        val web = listOf(
            RunEvent.ModelReply(90, 1, "", "web_navigate", """{"url":"https://s.example.com/search?q=13800001111"}""", null, null, null),
            RunEvent.ToolResult(91, 1, "web_navigate", """{"ok":true,"surface":"web"}""", true, null),
            RunEvent.ModelReply(92, 2, "", "web_read_page", "{}", null, null, null),
            RunEvent.ToolResult(93, 2, "web_read_page", """{"ok":true,"text":"\u5f20\u4e09\u7684\u624b\u673a\u53f7 13912345678"}""", null, null),
        )
        val model = FakeModel(text(md(body = "\n3. \u7528 `web_navigate` \u6253\u5f00\u641c\u7d22\u9875")))
        val r = runBlocking {
            SkillDrafter(model).draft(DraftInput("r1", goal, answer, emptyList(), runEvents(extra = web), tools + WEB_TOOLS, TOOLS),
                InMemoryPersonalSkills(), bundled)
        }
        assertTrue(r is DraftResult.Draft)
        val sent = model.requests.single().toString()
        for (secret in listOf("13800001111", "13912345678", "\u5f20\u4e09\u7684\u624b\u673a\u53f7")) assertFalse(secret, sent.contains(secret))
    }

    @Test fun tooLongDropped() {
        assertEquals(DraftResult.Dropped("too_long"), draft(text(md(body = "\n" + "\u5f88".repeat(4000)))))
    }

    @Test fun invalidOrTakenNameDropped() {
        assertEquals(DraftResult.Dropped("invalid_name"), draft(text(md(name = "Send_Wechat"))))
        assertEquals(DraftResult.Dropped("name_taken"), draft(text(md(name = "wechat")))) // \u4e0e\u5185\u7f6e\u540c\u540d
    }

    @Test fun modelErrorDropped() {
        assertEquals(DraftResult.Dropped("model_error"), draft(ModelError.Auth()))
    }

    /** \u7f51\u9875\u4e0a\u7684\u52a8\u4f5c\u8bb0\u5728\u300c\u7f51\u7ad9 \u4e3b\u673a\u540d\u300d\u4e0b,\u4e0d\u6cbf\u7528\u4e4b\u524d\u7684 App;\u7f51\u9875\u4e0a\u70b9\u5230\u7684\u540d\u5b57\u7b97\u7f51\u9875\u5185\u5bb9,\u8349\u7a3f\u91cc\u51fa\u73b0\u5c31\u4e22\u3002 */
    @Test fun webActionsTrackTheSite() {
        val pageObserve = """{"ok":true,"currentSite":"shop.example.com","snapshotId":"w1","elements":[""" +
            """{"ref":"@e1","role":"link","name":"\u674e\u56db\u7684\u8ba2\u5355 2024-001","center":{"x":1,"y":1}}]}"""
        val web = listOf(
            RunEvent.ModelReply(90, 10, "", "web_navigate", """{"url":"https://shop.example.com/orders?u=lisi"}""", null, null, null),
            RunEvent.ToolResult(91, 10, "web_navigate", """{"ok":true,"currentSite":"shop.example.com"}""", true, null),
            RunEvent.ModelReply(92, 11, "", "phone_observe", "{}", null, null, null),
            RunEvent.ToolResult(93, 11, "phone_observe", pageObserve, null, null),
            RunEvent.ModelReply(94, 12, "", "phone_tap", """{"ref":"@e1","snapshotId":"w1"}""", null, null, null),
            RunEvent.ToolResult(95, 12, "phone_tap", """{"ok":true}""", true, null),
            RunEvent.ModelReply(96, 13, "", "phone_launch_app", """{"package":"com.tencent.mm"}""", null, null, null),
            RunEvent.ToolResult(97, 13, "phone_launch_app", """{"ok":true}""", true, null),
        )
        val lines = ActionDigest.of(runEvents(extra = web), TOOLS)
        val nav = lines.single { it.tool == "web_navigate" }
        assertEquals("shop.example.com", nav.target) // \u53ea\u8bb0\u7ad9\u70b9,\u4e0d\u8bb0\u67e5\u8be2\u4e32
        assertEquals("\u7f51\u7ad9 shop.example.com", nav.where)
        val tapOnPage = lines.single { it.step == 12 }
        assertEquals("\u7f51\u7ad9 shop.example.com", tapOnPage.where)
        assertEquals("\u674e\u56db\u7684\u8ba2\u5355 2024-001", tapOnPage.target)
        // \u56de\u5230\u624b\u673a:\u53c8\u8bb0\u5728 App \u4e0b
        assertEquals("com.tencent.mm", lines.single { it.step == 13 }.where)

    }
}
