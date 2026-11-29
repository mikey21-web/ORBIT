package com.orbit.assistant.settings

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FeatureFlagsPersonaTest {
    /** \u53d1\u884c\u7248\u548c\u8c03\u8bd5\u7248\u4e00\u6837\u9ed8\u8ba4\u5f00;\u5173\u6389\u540e\u8bb0\u5f97\u4f4f\u3002 */
    @Test fun defaultsOnAndPersistsChanges() {
        val prefs = FeatureFlagsCapsuleTest.MemoryPrefs()
        val flags = FeatureFlags(prefs)
        assertTrue(flags.persona())
        flags.setPersona(false)
        assertFalse(FeatureFlags(prefs).persona())
        flags.setPersona(true)
        assertTrue(FeatureFlags(prefs).persona())
    }
}
