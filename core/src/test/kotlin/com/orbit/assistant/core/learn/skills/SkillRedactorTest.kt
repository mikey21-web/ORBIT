package com.orbit.assistant.core.learn.skills

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import com.orbit.assistant.core.testing.TOOLS
import com.orbit.assistant.core.tool.Verb

class SkillRedactorTest {
    @Test fun literalsFromQuotesDigitsAmountsAndCriteria() {
        val lits = SkillRedactor.literals(
            "\u7ed9\u300e\u8001\u5988\u300f\u53d1\u300c\u660e\u5929\u56de\u5bb6\u5403\u996d\u300d,\u987a\u4fbf\u8f6c 5\u5143,\u8ba2\u5355 2024 \u53f7",
            listOf("\u804a\u5929\u91cc\u51fa\u73b0“\u660e\u5929\u56de\u5bb6\u5403\u996d”", "\u5907\u6ce8\u4e3a\u300a\u5bb6\u4eba\u7fa4\u300b"),
        )
        assertEquals(setOf("\u8001\u5988", "\u660e\u5929\u56de\u5bb6\u5403\u996d", "5\u5143", "2024", "\u5bb6\u4eba\u7fa4"), lits)
        assertTrue(SkillRedactor.literals("\u6253\u5f00\u5fae\u4fe1\u770b\u770b", emptyList()).isEmpty())
        assertFalse("5" in SkillRedactor.literals("\u4e70 5 \u4e2a", emptyList())) // \u5355\u4e2a\u6570\u5b57\u4e0d\u7b97
        assertEquals(setOf("\u8001\u5988"), SkillRedactor.literals("\u7ed9\u300c\u5988\u300d\u548c\u300c\u8001\u5988\u300d\u5404\u53d1\u4e00\u6761", emptyList())) // \u4e00\u4e2a\u5b57\u7684\u4e0d\u6362
        assertEquals("\u7ed9<\u53c2\u6570>\u53d1", SkillRedactor.redact("\u7ed9\u8001\u5988\u53d1", setOf("\u8001\u5988", "\u5988")))
    }

    @Test fun nfkcAndNumberScrub() {
        assertEquals("\u5355\u53f7<\u53c2\u6570>,\u4ef7\u683c<\u53c2\u6570>,\u6253\u5f00\u94c1\u8def12306", SkillRedactor.scrubNumbers("\u5355\u53f7\uff12\uff10\uff12\uff14\uff11\uff10\uff12\uff13\uff0c\u4ef7\u683c35\u5143\uff0c\u6253\u5f00\u94c1\u8def12306", setOf("12306")))
        val front = "---\napps: [com.a1b2]\nlearned_from: run-2024\n---\nlearned_from: 2024"
        assertEquals("---\napps: [com.a1b2]\nlearned_from: run-2024\n---\nlearned_from: <\u53c2\u6570>", SkillRedactor.scrubNumbers(front, emptySet()))
        assertEquals("\u5171<\u53c2\u6570>,\u7535\u8bdd <\u53c2\u6570>,\u7f16\u53f7<\u53c2\u6570>", SkillRedactor.scrubNumbers("\u51711,234\u5143,\u7535\u8bdd 138 0013 8000,\u7f16\u53f7\u4e00\u4e09\u516b\u96f6\u96f6\u4e00\u4e09\u516b\u96f6\u96f6\u96f6", emptySet()))
        assertEquals(setOf("\u738b\u5c0f\u660e:\u660e\u5929\u89c1", "\u738b\u5c0f\u660e", "\u660e\u5929\u89c1", "2024"), SkillRedactor.textLiterals(listOf(" \u738b\u5c0f\u660e:\u660e\u5929\u89c1 ", "2024")))
    }

    @Test fun redactLongestFirstAndWholeDigitRuns() {
        val md = "\u6253\u5f00 12306,\u7ed9\u8001\u5988\u53d1 \u660e\u5929\u56de\u5bb6\u5403\u996d,\u7b2c 12 \u4e2a"
        val out = SkillRedactor.redact(md, setOf("12", "\u8001\u5988", "\u660e\u5929\u56de\u5bb6", "\u660e\u5929\u56de\u5bb6\u5403\u996d"))
        assertEquals("\u6253\u5f00 12306,\u7ed9<\u53c2\u6570>\u53d1 <\u53c2\u6570>,\u7b2c <\u53c2\u6570> \u4e2a", out)
    }
}

class SkillValidateTest {
    private val ok = "---\nname: a-b\ndescription: d\n---\n## \u5165\u53e3\nx\n## \u6b65\u9aa4\n\u7528 `phone_tap`\n## \u5bb9\u6613\u51fa\u9519\u7684\u5730\u65b9\nx\n## \u600e\u6837\u7b97\u529e\u6210\nx\n## \u4ec0\u4e48\u65f6\u5019\u505c\u4e0b\u4ea4\u7ed9\u7528\u6237\nx"

    @Test fun sharedValidation() {
        assertEquals(null, SkillDrafter.validate(ok, setOf("phone_tap"), TOOLS.nameOf(Verb.RunBundledScript)))
        assertEquals("unknown_tool", SkillDrafter.validate(ok, emptySet(), TOOLS.nameOf(Verb.RunBundledScript)))
        assertEquals("invalid_name", SkillDrafter.validate(ok.replace("a-b", "A B"), setOf("phone_tap"), TOOLS.nameOf(Verb.RunBundledScript)))
        assertEquals("missing_description", SkillDrafter.validate(ok.replace("description: d", "description:"), setOf("phone_tap"), TOOLS.nameOf(Verb.RunBundledScript)))
        assertEquals("missing_section", SkillDrafter.validate(ok.replace("## \u5165\u53e3", "## \u5f00\u5934"), setOf("phone_tap"), TOOLS.nameOf(Verb.RunBundledScript)))
        assertEquals("sensitive", SkillDrafter.validate(ok.replace("\u7528 `phone_tap`", "\u652f\u4ed8\u5bc6\u7801\u662f123456"), setOf("phone_tap"), TOOLS.nameOf(Verb.RunBundledScript)))
        assertEquals("too_long", SkillDrafter.validate(ok + "\u5f88".repeat(4000), setOf("phone_tap"), TOOLS.nameOf(Verb.RunBundledScript)))
    }
}
