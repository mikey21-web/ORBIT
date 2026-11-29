package com.orbit.assistant.core.learn.skills

import com.orbit.assistant.core.learn.knowledge.PERSONAL_KIND
import com.orbit.assistant.core.learn.knowledge.RECOMMEND_MIN_SCORE
import com.orbit.assistant.core.learn.knowledge.GuideCatalog
import com.orbit.assistant.core.learn.knowledge.GuideView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GuideCatalogMergeTest {
    private val bundled = GuideCatalog.loadBundled()
    private fun merged(vararg s: PersonalSkill) = GuideCatalog.withPersonal(bundled, InMemoryPersonalSkills(*s))

    @Test fun personalOverridesBundled() {
        val c = merged(personalSkill("xianyu", body = "## \u5165\u53e3\n\u6211\u7684\u95f2\u9c7c\u505a\u6cd5", display = "\u6211\u7684\u95f2\u9c7c"))
        val xianyus = c.items.filter { it.name == "xianyu" }
        assertEquals(listOf(PERSONAL_KIND), xianyus.map { it.kind })
        val v = c.view("xianyu") as GuideView.Found
        assertEquals(PERSONAL_KIND, v.info.kind)
        assertEquals("## \u5165\u53e3\n\u6211\u7684\u95f2\u9c7c\u505a\u6cd5", v.content)
        assertTrue(c.view("personal:xianyu") is GuideView.Found)
        assertEquals("skill_not_found", (c.view("app:xianyu") as GuideView.Failed).error)
        // \u4e0d\u5f71\u54cd\u522b\u7684\u5185\u7f6e\u6280\u80fd
        assertTrue(c.view("app:wechat") is GuideView.Found)
        assertEquals(bundled.items.size, c.items.size)
    }

    @Test fun invalidPersonalFailsLoudly() {
        val broken = PersonalSkill("xianyu", "\u6ca1\u6709\u5934\u90e8\u7684\u4e71\u7801", SkillStatus.active, null, null, 0L, emptyList())
        val c = merged(broken)
        assertEquals("personal_skill_invalid", (c.view("xianyu") as GuideView.Failed).error)
        assertNull(c.fullText(c.items.first { it.name == "xianyu" }))
        // \u540d\u5b57\u5bf9\u4e0d\u4e0a\u3001\u6b63\u6587\u4e3a\u7a7a\u4e5f\u7b97\u574f
        assertEquals("personal_skill_invalid", (merged(personalSkill("xianyu").copy(name = "xianyu2")).view("xianyu2") as GuideView.Failed).error)
        assertEquals("personal_skill_invalid", (merged(personalSkill("my-x", body = "  ")).view("my-x") as GuideView.Failed).error)
    }

    @Test fun pendingAndSuspendedHidden() {
        val store = InMemoryPersonalSkills(personalSkill("xianyu", status = SkillStatus.suspended), personalSkill("my-trip"))
        store.putPending("d1", personalSkill("my-draft"))
        val c = GuideCatalog.withPersonal(bundled, store)
        assertTrue(c.find("my-draft").isEmpty())
        assertEquals("skill_not_found", (c.view("my-draft") as GuideView.Failed).error)
        // \u505c\u7528\u7684\u4e2a\u4eba\u6280\u80fd\u4e0d\u9876\u66ff\u5185\u7f6e
        assertEquals(listOf("app"), c.items.filter { it.name == "xianyu" }.map { it.kind })
        assertEquals(listOf("my-trip"), c.find("my-trip").map { it.name })
        // \u6536\u4e0b\u540e\u7acb\u5373\u53ef\u89c1
        store.approve("d1")
        assertEquals(listOf("my-draft"), c.find("my-draft").map { it.name })
    }

    @Test fun minScoreFilters() {
        val c = merged(personalSkill("family-msg", description = "\u7ed9\u5bb6\u4eba\u53d1\u6d88\u606f"))
        assertEquals(listOf("family-msg"), c.find("\u5bb6\u4eba", kind = PERSONAL_KIND).map { it.name })
        assertTrue(c.find("\u5bb6\u4eba", kind = PERSONAL_KIND, minScore = RECOMMEND_MIN_SCORE).isEmpty())
        // \u6574\u53e5\u76ee\u6807\u91cc\u51fa\u73b0\u663e\u793a\u540d/\u522b\u540d:\u7b97\u90e8\u5206\u5bf9\u4e0a
        assertTrue("xianyu" in c.find("\u5e2e\u6211\u7528\u95f2\u9c7c\u67e5\u53bb\u516c\u53f8\u7684\u8def\u7ebf", minScore = RECOMMEND_MIN_SCORE).map { it.name })
        assertFalse(bundled.find("\u5e2e\u6211\u67e5\u4e00\u4e0b\u660e\u5929\u7684\u5929\u6c14\u600e\u4e48\u6837\u554a", minScore = RECOMMEND_MIN_SCORE).any { it.name == "xianyu" })
    }
}
