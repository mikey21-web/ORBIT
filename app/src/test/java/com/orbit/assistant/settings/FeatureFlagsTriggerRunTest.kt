package com.orbit.assistant.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** \u5b9a\u65f6\u4efb\u52a1\u6700\u957f\u8fd0\u884c\u65f6\u95f4:\u9ed8\u8ba4\u4e0d\u9650\u5236,\u53ea\u8ba4\u90a3\u51e0\u6863,\u522b\u7684\u503c\u6309\u4e0d\u9650\u5236\u7b97\u3002 */
class FeatureFlagsTriggerRunTest {
    @Test fun defaultsToNoLimitAndKeepsOnlyKnownChoices() {
        val prefs = FeatureFlagsCapsuleTest.MemoryPrefs()
        val flags = FeatureFlags(prefs)
        assertNull(flags.triggerRunMinutes())
        flags.setTriggerRunMinutes(30)
        assertEquals(30, flags.triggerRunMinutes())
        flags.setTriggerRunMinutes(null)
        assertNull(flags.triggerRunMinutes())
        // \u4e0d\u5728\u51e0\u6863\u91cc\u7684(\u624b\u6539\u7684\u3001\u4ee5\u540e\u53bb\u6389\u7684\u4e00\u6863)\u6309\u4e0d\u9650\u5236\u7b97
        flags.setTriggerRunMinutes(45)
        assertNull(flags.triggerRunMinutes())
        prefs.edit().putInt("trigger_run_limit_minutes", 7).commit()
        assertNull(flags.triggerRunMinutes())
    }
}
