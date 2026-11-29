package com.orbit.assistant.core.eval

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EvalTaskVariantsTest {
    private val json = """
        {"id": "calc", "goal": "\u7528\u8ba1\u7b97\u5668\u7b97 123×456", "apps": ["calc.app"], "category": "read", "expect": "succeeded",
         "checks": [{"type": "answer_regex", "pattern": "56,?088"}],
         "variants": [
           {"goal": "\u6253\u5f00\u8ba1\u7b97\u5668\u5e2e\u6211\u7b97\u4e00\u4e0b 123×456 \u7b49\u4e8e\u591a\u5c11"},
           {"goal": "\u7528\u8ba1\u7b97\u5668\u7b97 321×654", "checks": [{"type": "answer_regex", "pattern": "209,?934"}]}
         ]}
    """.trimIndent()

    // \u53d8\u4f53\u6ca1\u5199\u6838\u5bf9\u9879\u5c31\u6cbf\u7528\u539f\u9898\u7684;\u5199\u4e86\u5c31\u7528\u81ea\u5df1\u7684;\u7f16\u53f7\u63a5\u5728\u539f\u9898\u540e\u9762
    @Test fun parsesVariantsAndInheritsChecks() {
        val t = EvalTasks.parse(json)
        assertEquals(2, t.variants.size)
        val vs = EvalTasks.variantsOf(t)
        assertEquals(listOf("calc~v1", "calc~v2"), vs.map { it.id })
        assertEquals("\u6253\u5f00\u8ba1\u7b97\u5668\u5e2e\u6211\u7b97\u4e00\u4e0b 123×456 \u7b49\u4e8e\u591a\u5c11", vs[0].goal)
        assertEquals(t.checks, vs[0].checks)
        assertEquals(listOf<Check>(Check.AnswerRegex("209,?934")), vs[1].checks)
        assertEquals(t.apps, vs[1].apps)
        assertTrue(vs.all { it.variants.isEmpty() })
        assertTrue(EvalTasks.validate(t).isEmpty())
        // \u6ca1\u6709\u53d8\u4f53\u7684\u9898\u7167\u65e7
        assertEquals(emptyList<EvalTask>(), EvalTasks.variantsOf(t.copy(variants = emptyList())))
    }

    @Test fun blankVariantGoalIsInvalid() {
        val t = EvalTasks.parse(json)
        val bad = t.copy(variants = t.variants + Variant(" ", null))
        assertTrue(EvalTasks.validate(bad).any { "variant" in it })
    }
}
