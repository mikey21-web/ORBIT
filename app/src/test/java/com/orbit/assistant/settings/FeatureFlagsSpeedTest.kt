package com.orbit.assistant.settings

import com.orbit.assistant.core.agent.SpeedFlags
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FeatureFlagsSpeedTest {
    @Test fun freshInstallTurnsOnDefaultsIncludingReplay() {
        val f = FeatureFlags(FeatureFlagsCapsuleTest.MemoryPrefs()).speedFlags()
        assertTrue(f.inlineScreen && f.batchSteps && f.adaptiveVision && f.replay && f.lightSteps && f.tablesAtBirth)
    }

    @Test fun earlierUpgradeOnlyAddsReplayOnce() {
        val prefs = FeatureFlagsCapsuleTest.MemoryPrefs()
        // \u4e0a\u4e00\u7248\u5347\u7ea7\u8fc7\u3001\u7528\u6237\u53c8\u5173\u6389\u4e86\u8fde\u7eed\u64cd\u4f5c:\u8fd9\u6b21\u53ea\u52a0\u4e0a\u56de\u653e\u3001\u5927\u5c0f\u6a21\u578b\u5206\u5de5\u548c\u754c\u9762\u538b\u8868,\u4e0d\u52a8\u522b\u7684
        prefs.edit().putString("speed_flags", "inlineScreen,adaptiveVision").putBoolean("speed_defaults_applied_v2", true).commit()
        val flags = FeatureFlags(prefs)
        assertEquals(SpeedFlags(inlineScreen = true, adaptiveVision = true, replay = true, lightSteps = true, tablesAtBirth = true), flags.speedFlags())
        // \u5347\u7ea7\u4e4b\u540e\u7528\u6237\u624b\u52a8\u5173\u6389\u56de\u653e\u5c31\u4fdd\u6301\u5173\u95ed
        flags.setSpeed(flags.speedFlags().copy(replay = false))
        assertFalse(FeatureFlags(prefs).speedFlags().replay)
    }
}
