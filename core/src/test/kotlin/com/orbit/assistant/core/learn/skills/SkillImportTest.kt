package com.orbit.assistant.core.learn.skills

import com.orbit.assistant.core.assembly.knownToolNames
import com.orbit.assistant.core.learn.knowledge.FrontMatter
import com.orbit.assistant.core.learn.knowledge.GuideCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** \u522b\u4eba\u5206\u4eab\u6765\u7684 SKILL.md \u8fdb\u5f85\u6536\u4e0b(#165):\u51fa\u5904\u3001\u6821\u9a8c\u3001\u5185\u7f6e\u540d\u3001\u540c\u540d\u66f4\u65b0\u3001\u5df2\u6709\u8349\u7a3f\u3002 */
class SkillImportTest {
    private val builtin = GuideCatalog.loadBundled().items.map { it.name }.toSet()

    private fun md(name: String = "meeting-notes", extra: String = "", steps: String = "1. \u63d0\u53d6\u51b3\u5b9a\u3001\u8d1f\u8d23\u4eba\u548c\u622a\u6b62\u65f6\u95f4\n2. \u6309\u4e3b\u9898\u6574\u7406\u5f85\u529e") = """
        |---
        |name: $name
        |display: \u4f1a\u8bae\u7eaa\u8981\u6574\u7406
        |description: \u628a\u4f1a\u8bae\u8bb0\u5f55\u6574\u7406\u6210\u51b3\u5b9a\u548c\u5f85\u529e
        |$extra---
        |## \u5165\u53e3
        |\u6253\u5f00\u4e00\u4efd\u4f1a\u8bae\u8bb0\u5f55\u3002
        |## \u6b65\u9aa4
        |$steps
        |## \u5bb9\u6613\u51fa\u9519\u7684\u5730\u65b9
        |\u51b3\u5b9a\u548c\u5f85\u529e\u8981\u5206\u5f00\u6574\u7406\u3002
        |## \u600e\u6837\u7b97\u529e\u6210
        |\u7eaa\u8981\u91cc\u6709\u660e\u786e\u7684\u51b3\u5b9a\u3001\u8d1f\u8d23\u4eba\u548c\u5f85\u529e\u3002
        |## \u4ec0\u4e48\u65f6\u5019\u505c\u4e0b\u4ea4\u7ed9\u7528\u6237
        |\u5185\u5bb9\u4e0d\u6e05\u695a\u65f6\u4ea4\u7ed9\u7528\u6237\u786e\u8ba4\u3002
        |""".trimMargin()

    private fun prepare(raw: String, store: PersonalSkills = InMemoryPersonalSkills()) =
        SkillImport.prepare(raw, store, builtin, knownToolNames(), scriptTool = null, id = "imp1", now = 42L)

    @Test fun becomesAPendingDraftMarkedImported() {
        val r = prepare(md()) as SkillImport.Result.Ready
        assertEquals("imp1", r.id)
        assertEquals(SkillStatus.pending, r.skill.status)
        assertTrue(r.skill.imported)
        assertNull(r.skill.learnedFrom)
        assertNull(r.skill.replacesDraftOf)
        assertEquals(PersonalSkill.SOURCE_IMPORTED, FrontMatter.parse(r.skill.markdown).first["source"])
    }

    @Test fun localFieldsFromTheSenderAreDropped() {
        // \u91cd\u590d\u6216\u5e26\u7a7a\u767d\u7684\u672c\u673a\u5b57\u6bb5\u4e5f\u4e0d\u80fd\u7559\u4e0b,\u51fa\u5904\u53ea\u7531\u4ee3\u7801\u5199
        val raw = md(extra = "source: user\nsource: learned\nlearned_from: run-42\nlearned_from : run-43\nupdates: other-skill\nupdates : another-skill\n")
        val result = (prepare(raw) as SkillImport.Result.Ready).skill
        val meta = FrontMatter.parse(result.markdown).first
        assertEquals(PersonalSkill.SOURCE_IMPORTED, meta["source"])
        assertNull(meta["learned_from"])
        assertNull(meta["updates"])
        assertEquals(1, result.markdown.lines().count { it.substringBefore(':').trim() == "source" })
    }

    @Test fun fencedAndCrlfTextIsAccepted() {
        val raw = "```markdown\n" + md().replace("\n", "\r\n") + "\n```"
        assertTrue(prepare(raw) is SkillImport.Result.Ready)
    }

    @Test fun sameChecksAsLearnedDrafts() {
        assertEquals(SkillImport.Result.Rejected("missing_section"), prepare(md().substringBefore("## \u5bb9\u6613\u51fa\u9519\u7684\u5730\u65b9")))
        assertEquals(SkillImport.Result.Rejected("invalid_name"), prepare(md(name = "Meeting Notes")))
        assertEquals(SkillImport.Result.Rejected("unknown_tool"), prepare(md(steps = "1. \u8c03\u7528 `missing_tool` \u6574\u7406\u8bb0\u5f55")))
        assertEquals(SkillImport.Result.Rejected("too_long"), prepare(md(steps = "1. " + "\u5f88\u957f".repeat(SkillDrafter.MAX_CHARS))))
    }

    @Test fun builtinNamesAreRefused() {
        val name = builtin.first()
        assertEquals(SkillImport.Result.Rejected("builtin_name"), prepare(md(name = name)))
    }

    @Test fun sameNameAsMySkillBecomesAnUpdateDraft() {
        val mine = personalSkill("meeting-notes")
        val r = prepare(md(), InMemoryPersonalSkills(mine)) as SkillImport.Result.Ready
        assertEquals("meeting-notes", r.skill.replacesDraftOf)
        assertEquals(PersonalSkills.fingerprint(mine.markdown), r.skill.baseHash)
    }

    @Test fun refusedWhileADraftWithThatNameWaits() {
        val store = InMemoryPersonalSkills().apply { putPending("d1", personalSkill("meeting-notes", status = SkillStatus.pending)) }
        assertEquals(SkillImport.Result.Rejected("draft_pending"), prepare(md(), store))
    }

    @Test fun refusedWhileAnUpdateForThatSkillWaits() {
        val store = InMemoryPersonalSkills().apply {
            putPending("d1", personalSkill("other-notes", status = SkillStatus.pending).copy(replacesDraftOf = "meeting-notes"))
        }
        assertEquals(SkillImport.Result.Rejected("draft_pending"), prepare(md(), store))
    }

    @Test fun shareableDropsLocalFieldsOnly() {
        val shared = SkillImport.shareable(md(extra = "source: user\nsource: learned\nlearned_from: run-42\nlearned_from : run-43\n"))
        val meta = FrontMatter.parse(shared).first
        assertNull(meta["source"])
        assertNull(meta["learned_from"])
        assertEquals("meeting-notes", meta["name"])
        assertTrue(shared, "## \u6b65\u9aa4" in shared)
        assertFalse(shared, "\r" in shared)
    }

    @Test fun importedSkillGoesBackToTrialWhenRestored() {
        val s = (prepare(md()) as SkillImport.Result.Ready).skill.copy(status = SkillStatus.suspended)
        assertEquals(SkillStatus.trial, s.restoredStatus())
    }
}
