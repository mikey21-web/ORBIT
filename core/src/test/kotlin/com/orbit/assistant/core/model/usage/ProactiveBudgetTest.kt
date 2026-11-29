package com.orbit.assistant.core.model.usage

import com.orbit.assistant.core.model.ModelError
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class ProactiveBudgetTest {
    @Test fun defaultIsAValidBudget() {
        assertEquals(200_000L, ProactiveBudget.DEFAULT_DAILY_LIMIT)
        assertTrue(TokenBudgetLimits.valid(ProactiveBudget.DEFAULT_DAILY_LIMIT))
    }

    @Test fun missingOrInvalidStoredLimitFallsBackToDefaultNeverUnlimited() {
        for (bad in listOf(null, 0L, -1L, TokenBudgetLimits.MIN - 1, TokenBudgetLimits.MAX + 1)) {
            assertEquals("$bad", ProactiveBudget.DEFAULT_DAILY_LIMIT, ProactiveBudget.limitOf(bad))
        }
        assertEquals(TokenBudgetLimits.MIN, ProactiveBudget.limitOf(TokenBudgetLimits.MIN))
        assertEquals(TokenBudgetLimits.MAX, ProactiveBudget.limitOf(TokenBudgetLimits.MAX))
    }

    @Test fun stopsOnceUsageReachesTheLimit() {
        assertTrue(ProactiveBudget.allowed(0, 20_000))
        assertTrue(ProactiveBudget.allowed(19_999, 20_000))
        assertFalse(ProactiveBudget.allowed(20_000, 20_000))
        assertFalse(ProactiveBudget.allowed(25_000, 20_000))
        ProactiveBudget.check(19_999, 20_000)
        try {
            ProactiveBudget.check(20_001, 20_000)
            fail("\u7528\u5230\u4e0a\u9650\u5e94\u62d2\u7edd")
        } catch (e: ModelError.ProactiveBudgetExceeded) {
            assertEquals(20_000L, e.limit)
            assertEquals(20_001L, e.used)
            assertFalse(e.byCalls)
        }
    }

    /** \u670d\u52a1\u5546\u4e0d\u62a5\u7528\u91cf\u65f6 Token \u4e00\u76f4\u662f 0:\u8bf7\u6c42\u6b21\u6570\u5230\u4e86\u4e0a\u9650\u4e5f\u8981\u505c\u3002\u4e0a\u9650\u8ddf\u7740 Token \u4e0a\u9650\u7b97(2 \u4e07 Token \u65f6\u662f\u4e0b\u9650 200 \u6b21)\u3002 */
    @Test fun stopsOnceTheDailyCallCountIsReachedEvenWithNoReportedTokens() {
        assertEquals(200L, ProactiveBudget.callLimit(20_000))
        ProactiveBudget.check(0, 20_000, callsToday = 199)
        try {
            ProactiveBudget.check(0, 20_000, callsToday = 200)
            fail("\u8bf7\u6c42\u6b21\u6570\u5230\u4e0a\u9650\u5e94\u62d2\u7edd")
        } catch (e: ModelError.ProactiveBudgetExceeded) {
            assertTrue(e.byCalls)
            assertEquals(200L, e.limit)
            assertEquals(200L, e.used)
        }
    }

    @Test fun callLimitFollowsTheTokenLimitWithAFloor() {
        assertEquals("\u4e0b\u9650", 200L, ProactiveBudget.callLimit(TokenBudgetLimits.MIN))
        assertEquals("\u4e0b\u9650", 200L, ProactiveBudget.callLimit(50_000))
        assertEquals(200L, ProactiveBudget.callLimit(50_249))
        assertEquals("\u8d85\u8fc7\u4e0b\u9650\u540e\u6309\u6bd4\u4f8b", 201L, ProactiveBudget.callLimit(50_250))
        assertEquals("\u9ed8\u8ba4 20 \u4e07", 800L, ProactiveBudget.callLimit(ProactiveBudget.DEFAULT_DAILY_LIMIT))
        assertEquals(8_000L, ProactiveBudget.callLimit(2_000_000))
        assertEquals(400_000L, ProactiveBudget.callLimit(TokenBudgetLimits.MAX))
        // \u6bcf\u6b21\u7ea6 500 Token \u65f6\u5148\u5230\u7684\u662f Token \u4e0a\u9650
        assertTrue(ProactiveBudget.callLimit(ProactiveBudget.DEFAULT_DAILY_LIMIT) * 500 > ProactiveBudget.DEFAULT_DAILY_LIMIT)
    }

    @Test fun checkUsesTheDerivedCallLimit() {
        ProactiveBudget.check(0, 200_000, callsToday = 799)
        try {
            ProactiveBudget.check(0, 200_000, callsToday = 800)
            fail("20 \u4e07 Token \u65f6\u8bf7\u6c42\u4e0a\u9650\u662f 800 \u6b21")
        } catch (e: ModelError.ProactiveBudgetExceeded) {
            assertTrue(e.byCalls)
            assertEquals(800L, e.limit)
        }
    }

    @Test fun triageStopsAtItsShareOfEachLimitOthersUseTheWhole() {
        assertEquals(80L, ProactiveBudget.TRIAGE_SHARE_PERCENT)
        assertEquals(160_000L, ProactiveBudget.triageShare(200_000))
        assertEquals(640L, ProactiveBudget.triageShare(800))
        val limit = 200_000L
        assertEquals(null, ProactiveBudget.triageExhausted(159_999, 639, limit))
        assertEquals(ProactiveBudget.Limit.Tokens, ProactiveBudget.triageExhausted(160_000, 0, limit))
        assertEquals(ProactiveBudget.Limit.Calls, ProactiveBudget.triageExhausted(0, 640, limit))
        // \u6574\u4efd\u8fd8\u6709
        assertEquals(null, ProactiveBudget.exhausted(160_000, 640, limit))
        ProactiveBudget.check(160_000, limit, 640)
        assertEquals(ProactiveBudget.Limit.Tokens, ProactiveBudget.exhausted(200_000, 0, limit))
        assertEquals(ProactiveBudget.Limit.Calls, ProactiveBudget.exhausted(0, 800, limit))
    }
}
