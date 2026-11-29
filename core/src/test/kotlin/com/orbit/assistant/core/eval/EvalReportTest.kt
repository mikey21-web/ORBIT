package com.orbit.assistant.core.eval

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EvalReportTest {
    private val secret = "\u8fd9\u662f\u56de\u7b54\u5168\u6587\u91cc\u72ec\u6709\u7684\u4e00\u53e5\u8bdd"

    private fun pair(id: String, outcome: String, passed: Boolean, steps: Int, wallMs: Long, falseSuccess: Boolean = false, cls: FailureClass? = null, marker: String? = null) =
        TaskScore(id, passed, falseSuccess, outcome == "unverified", if (passed) emptyList() else listOf("0:answer_contains"), cls, marker) to
            Observed(outcome, secret, listOf("\u5c4f\u5e55\u6587\u5b57"), null, emptyMap(), emptyMap(), steps, wallMs, 1_000_000, 200_000, 400_000, null)

    private val scores = listOf(
        pair("a-ok", "succeeded", true, 4, 10_000),
        pair("b-false", "succeeded", false, 6, 20_000, falseSuccess = true, cls = FailureClass.false_success),
        pair("c-unv", "unverified", false, 8, 30_000, cls = FailureClass.unknown),
        pair("d-write", "succeeded", true, 10, 40_000, marker = "Orbit\u8bc4\u6d4b-r1"),
    )

    @Test fun containsMetricsAndNoAnswers() {
        val md = EvalReport.markdown("r1", "deepseek-flash", scores, listOf("e-xhs" to "\u672a\u5b89\u88c5 com.xingin.xhs"), null)
        assertFalse(secret in md)
        assertFalse("\u5c4f\u5e55\u6587\u5b57" in md)
        listOf("r1", "deepseek-flash", "Success rate", "2/4", "False success rate", "1/3", "1/4", "Unverified successes", "Median steps", "Median duration", "token",
            "false_success", "a-ok", "b-false", "e-xhs", "\u672a\u5b89\u88c5 com.xingin.xhs", "Orbit\u8bc4\u6d4b-r1").forEach {
            assertTrue(it, it in md)
        }
        assertTrue(md, "| Input tokens | 4000000 |" in md)
    }

    @Test fun perTaskVerdictShown() {
        val (s, o) = pair("v-ok", "succeeded", true, 4, 10_000)
        val (s2, o2) = pair("v-unv", "unverified", false, 4, 10_000)
        val md = EvalReport.markdown("r1", "m", listOf(s to o.copy(verdict = "pass"), s2 to o2.copy(verdict = "cannot_verify")), emptyList(), null)
        assertTrue(md, "Verification" in md)
        assertTrue(md, md.lines().any { it.startsWith("| v-ok |") && "pass" in it })
        assertTrue(md, md.lines().any { it.startsWith("| v-unv |") && "cannot_verify" in it })
    }

    @Test fun perTaskTokensAndCacheRatio() {
        val (s, o) = pair("t-a", "succeeded", true, 4, 10_000)
        val (s2, o2) = pair("t-b", "succeeded", true, 4, 10_000)
        val md = EvalReport.markdown("r1", "m", listOf(s to o, s2 to o2.copy(inputTokens = 1000, cachedTokens = 900, outputTokens = 7)), emptyList(), null)
        assertTrue(md, md.lines().any { it.startsWith("| t-a |") && it.endsWith("| 1000000 | 40.0% | 200000 |") })
        assertTrue(md, md.lines().any { it.startsWith("| t-b |") && it.endsWith("| 1000 | 90.0% | 7 |") })
        // \u6c47\u603b:\u6309 token \u52a0\u6743\u7684\u547d\u4e2d\u7387,\u4ee5\u53ca\u6bcf\u9898\u547d\u4e2d\u7387\u7684\u4e2d\u4f4d\u6570
        assertTrue(md, "| Cache hit rate (cached/input) | 40.0% |" in md)
        assertTrue(md, "| Median per-task cache hit rate | 65% |" in md)
    }

    @Test fun costOnlyWithPrices() {
        val none = EvalReport.markdown("r1", "m", scores, emptyList(), null)
        assertFalse("Cost" in none)
        val priced = EvalReport.markdown("r1", "m", scores, emptyList(), Prices(inputPerM = 1.0, outputPerM = 2.0, cachedPerM = 0.5))
        // \u6bcf\u9898: \u672a\u7f13\u5b58\u8f93\u5165 0.6M×1 + \u7f13\u5b58 0.4M×0.5 + \u8f93\u51fa 0.2M×2 = 1.2;\u56db\u9898 4.8
        assertTrue("Cost" in priced)
        assertTrue(priced, "4.8" in priced)
    }

    @Test fun medianAndP90() {
        assertEquals(5.0, EvalReport.median(listOf(9.0, 1.0, 5.0)), 0.0)
        assertEquals(2.5, EvalReport.median(listOf(4.0, 1.0, 2.0, 3.0)), 0.0)
        assertEquals(9.0, EvalReport.p90((1..10).map { it.toDouble() }), 0.0)
        assertEquals(7.0, EvalReport.p90(listOf(7.0)), 0.0)
        assertEquals(10.0, EvalReport.p90((1..11).map { it.toDouble() }.reversed()), 0.0)
        val md = EvalReport.markdown("r1", "m", scores, emptyList(), null)
        assertTrue(md, "| Median steps | 7 |" in md && "| Steps P90 | 10 |" in md && "| Median duration (s) | 25 |" in md)
    }

    @Test fun totalWallClockShownWhenGiven() {
        val s = Scoring.score(
            EvalTask(id = "t", goal = "g", apps = emptyList(), category = EvalCategory.Read, expect = Expect.Succeeded, checks = emptyList()),
            Observed("succeeded", "", emptyList(), null, emptyMap(), emptyMap(), 1, 60_000, 0, 0, 0, null),
        )
        val o = Observed("succeeded", "", emptyList(), null, emptyMap(), emptyMap(), 1, 60_000, 0, 0, 0, null)
        assertFalse("Total wall-clock time" in EvalReport.markdown("r", "m", listOf(s to o), emptyList(), null))
        val md = EvalReport.markdown("r", "m", listOf(s to o), emptyList(), null, totalWallMs = 90_500, parallel = 2)
        assertTrue(md, "| Total wall-clock time (s) | 90.5 |" in md)
        assertTrue(md, "2 in parallel" in md)
    }
}
