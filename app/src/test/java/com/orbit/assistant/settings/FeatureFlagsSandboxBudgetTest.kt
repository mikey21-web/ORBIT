package com.orbit.assistant.settings

import org.junit.Assert.assertEquals
import org.junit.Test

/** \u6bcf\u4efb\u52a1\u6c99\u7bb1\u547d\u4ee4\u7d2f\u8ba1\u65f6\u957f:\u9ed8\u8ba4 30 \u5206\u949f,\u53ea\u8ba4\u90a3\u51e0\u6863,\u522b\u7684\u503c\u6309\u9ed8\u8ba4\u7b97\u3002 */
class FeatureFlagsSandboxBudgetTest {
    @Test fun defaultsToThirtyMinutesAndKeepsOnlyKnownTiers() {
        val prefs = FeatureFlagsCapsuleTest.MemoryPrefs()
        val flags = FeatureFlags(prefs)
        assertEquals(30, flags.sandboxBudgetMinutes())
        flags.setSandboxBudgetMinutes(120)
        assertEquals(120, flags.sandboxBudgetMinutes())
        flags.setSandboxBudgetMinutes(30)
        assertEquals(30, flags.sandboxBudgetMinutes())
        // \u4e0d\u5728\u51e0\u6863\u91cc\u7684(\u624b\u6539\u7684\u3001\u4ee5\u540e\u53bb\u6389\u7684\u4e00\u6863)\u6309\u9ed8\u8ba4\u7b97
        flags.setSandboxBudgetMinutes(45)
        assertEquals(30, flags.sandboxBudgetMinutes())
        prefs.edit().putInt("sandbox_budget_limit_minutes", 7).commit()
        assertEquals(30, flags.sandboxBudgetMinutes())
    }
}
