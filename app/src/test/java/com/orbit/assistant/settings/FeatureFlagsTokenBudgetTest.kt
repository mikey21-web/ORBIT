package com.orbit.assistant.settings

import com.orbit.assistant.core.model.usage.TokenBudgetLimits
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FeatureFlagsTokenBudgetTest {
    private fun flags() = FeatureFlags(FeatureFlagsCapsuleTest.MemoryPrefs())

    @Test fun defaultsToUnlimitedAndCanBeCleared() {
        val f = flags()
        assertNull(f.taskTokenBudget())
        f.setTaskTokenBudget(500_000)
        assertEquals(500_000L, f.taskTokenBudget())
        f.setTaskTokenBudget(null)
        assertNull(f.taskTokenBudget())
    }

    @Test fun acceptsBothBoundsAndRejectsValuesOutsideThem() {
        val f = flags()
        f.setTaskTokenBudget(TokenBudgetLimits.MIN)
        assertEquals(TokenBudgetLimits.MIN, f.taskTokenBudget())
        f.setTaskTokenBudget(TokenBudgetLimits.MAX)
        assertEquals(TokenBudgetLimits.MAX, f.taskTokenBudget())
        for (invalid in listOf(-1L, 0L, TokenBudgetLimits.MIN - 1, TokenBudgetLimits.MAX + 1)) {
            f.setTaskTokenBudget(invalid)
            assertNull("\u975e\u6cd5\u503c\u6309\u4e0d\u9650\u5236\u5904\u7406: $invalid", f.taskTokenBudget())
        }
    }

    @Test fun proactiveDailyBudgetDefaultsTo200kAndNeverBecomesUnlimited() {
        val f = flags()
        assertEquals(200_000L, f.proactiveDailyTokenBudget())
        f.setProactiveDailyTokenBudget(50_000)
        assertEquals(50_000L, f.proactiveDailyTokenBudget())
        f.setProactiveDailyTokenBudget(null)
        assertEquals(200_000L, f.proactiveDailyTokenBudget())
        f.setProactiveDailyTokenBudget(TokenBudgetLimits.MIN)
        assertEquals(TokenBudgetLimits.MIN, f.proactiveDailyTokenBudget())
        for (invalid in listOf(-1L, 0L, TokenBudgetLimits.MIN - 1, TokenBudgetLimits.MAX + 1)) {
            f.setProactiveDailyTokenBudget(invalid)
            assertEquals("\u975e\u6cd5\u503c\u6309\u9ed8\u8ba4\u503c\u5904\u7406: $invalid", 200_000L, f.proactiveDailyTokenBudget())
        }
    }
}
