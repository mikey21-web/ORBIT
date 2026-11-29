package com.orbit.assistant.core.safety.guard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GuardRulesTest {
    @Test fun climbWarnsOncePerRungAndStopsAtTop() {
        val ladder = GuardRules.repeatLadder(diagnostic = false)
        assertNull(GuardRules.climb(2, ladder, 0, canStop = true))
        assertEquals(GuardRules.Rung(3, Severity.Warn), GuardRules.climb(3, ladder, 0, canStop = true))
        assertNull(GuardRules.climb(4, ladder, 3, canStop = true))
        assertEquals(GuardRules.Rung(6, Severity.Warn), GuardRules.climb(6, ladder, 3, canStop = true))
        assertNull(GuardRules.climb(11, ladder, 6, canStop = true))
        assertEquals(GuardRules.Rung(12, Severity.Stop), GuardRules.climb(12, ladder, 6, canStop = true))
        // \u4e0d\u8bb8\u53eb\u505c\u7684\u8303\u56f4\u91cc\u6700\u9ad8\u4e00\u7ea7\u4e5f\u53ea\u63d0\u9192
        assertEquals(GuardRules.Rung(12, Severity.Warn), GuardRules.climb(13, ladder, 6, canStop = false))
    }

    @Test fun diagnosticReadsHaveHigherLadder() {
        assertNull(GuardRules.climb(5, GuardRules.repeatLadder(diagnostic = true), 0, canStop = true))
        assertEquals(Severity.Stop, GuardRules.climb(12, GuardRules.REREAD_LADDER, 8, canStop = true)!!.severity)
    }

    /** \u5b89\u5168\u7f51\u8fdc\u5728\u63d0\u9192\u4e4b\u540e:\u6bcf\u6761\u9636\u68af\u53eb\u505c\u7684\u95e8\u69db\u81f3\u5c11\u662f\u7b2c\u4e00\u6b21\u63d0\u9192\u7684\u4e24\u500d\u3002 */
    @Test fun stopsAreFarBehindNudges() {
        val ladders = listOf(
            GuardRules.repeatLadder(false), GuardRules.repeatLadder(true), GuardRules.NO_EFFECT_LADDER, GuardRules.sameStateLadder(null),
            GuardRules.cycleLadder(null), GuardRules.noNewStateLadder(null), GuardRules.REREAD_LADDER, GuardRules.FAILURE_LADDER,
            GuardRules.sameStateLadder(5), GuardRules.cycleLadder(5), GuardRules.noNewStateLadder(5),
        )
        for (l in ladders) assert(l.last() >= 2 * l.first() && l == l.sorted()) { "ladder $l" }
        assertEquals(12, GuardRules.NO_EFFECT_LADDER.last())
    }

    /** \u6162\u6162\u515c\u5708\u5b50\u7684\u5b89\u5168\u7f51\u8ddf\u7740\u4efb\u52a1\u7684\u6b65\u6570\u4e0a\u9650\u8d70,\u4f46\u4e0d\u4f4e\u4e8e\u4e0b\u9650\u3002 */
    @Test fun lateStopsFollowTheStepBudget() {
        assertEquals(30, GuardRules.noNewStateLadder(null).last())
        assertEquals(50, GuardRules.noNewStateLadder(100).last())
        assertEquals(24, GuardRules.noNewStateLadder(20).last())
        assertEquals(25, GuardRules.sameStateLadder(100).last())
        assertEquals(20, GuardRules.cycleLadder(100).last())
    }

    @Test fun shortCyclesAreFound() {
        assertNull(GuardRules.cycle(listOf(1L, 2L)))
        assertEquals(GuardRules.Cycle(2, 3), GuardRules.cycle(listOf(1L, 2L, 1L)))
        assertEquals(2, GuardRules.cycle(listOf(5L, 3L, 1L, 2L, 1L, 2L))!!.rounds)
        assertNull(GuardRules.cycle(listOf(1L, 2L, 1L, 3L)))
        // \u4e09\u4e2a\u72b6\u6001\u4e00\u5708
        val three = GuardRules.cycle(listOf(1L, 2L, 3L, 1L, 2L, 3L))!!
        assertEquals(3, three.period); assertEquals(2, three.rounds)
    }

    @Test fun failures() {
        assertNull(GuardRules.failures(1, 0))
        assertEquals(Severity.Warn, GuardRules.failures(2, 0))
        assertEquals(Severity.Warn, GuardRules.failures(1, 1))
        assertEquals(Severity.Warn, GuardRules.failures(7, 0))
        assertEquals(Severity.Stop, GuardRules.failures(8, 0))
        assertEquals(Severity.Stop, GuardRules.failures(3, 3))
    }
}
