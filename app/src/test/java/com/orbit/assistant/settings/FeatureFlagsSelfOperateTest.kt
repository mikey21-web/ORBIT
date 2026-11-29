package com.orbit.assistant.settings

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** \u300c\u5141\u8bb8 Orbit \u64cd\u4f5c\u81ea\u5df1\u7684\u754c\u9762\u300d\u9ed8\u8ba4\u5173,\u53ea\u80fd\u7528\u6237\u6539;\u5b83\u4e0d\u5728\u6a21\u578b\u80fd\u6539\u7684\u8bbe\u7f6e\u767d\u540d\u5355\u91cc\u3002 */
class FeatureFlagsSelfOperateTest {
    @Test fun defaultsOffAndToggles() {
        val flags = FeatureFlags(FeatureFlagsCapsuleTest.MemoryPrefs())
        assertFalse(flags.selfOperate())
        flags.setSelfOperate(true)
        assertTrue(flags.selfOperate())
    }

    @Test fun theModelCannotTurnItOnThroughSettings() {
        val flags = FeatureFlags(FeatureFlagsCapsuleTest.MemoryPrefs())
        val keys = SelfConfigImpl(flags).options().map { it.key }
        assertFalse("self_operate" in keys || "self_config" in keys)
    }
}
