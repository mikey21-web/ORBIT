package com.orbit.assistant.settings

import com.orbit.assistant.capsule.CapsuleMode
import com.orbit.assistant.core.cap.phone.OperatingPace
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** settings_list / settings_set \u7684\u767d\u540d\u5355:\u53ea\u7ed9\u80fd\u968f\u624b\u6539\u56de\u53bb\u7684\u504f\u597d;\u6a21\u578b\u3001Key\u3001\u5220\u6570\u636e\u4e00\u5f8b\u4e0d\u5728\u5176\u4e2d\u3002 */
class SelfConfigImplTest {
    private fun flags() = FeatureFlags(FeatureFlagsCapsuleTest.MemoryPrefs())

    @Test fun offersOnlyPreferencesAvailableToday() {
        val keys = SelfConfigImpl(flags()).options().map { it.key }.toSet()
        assertEquals(setOf("operating_pace", "mute_apps", "appearance", "accent_color", "capsule", "keep_screen_on"), keys)
    }

    @Test fun modelsKeysAndAnythingThatDeletesDataAreNotOffered() {
        val keys = SelfConfigImpl(flags()).options().map { it.key }
        assertTrue(keys.none { k -> listOf("model", "key", "delete", "reset", "clear").any { it in k } })
        // \u5bb9\u5668\u7684\u8054\u7f51\u4e0e\u4ee3\u7406\u4f1a\u8ba9\u6570\u636e\u79bb\u5f00\u624b\u673a,\u4e5f\u8981\u7528\u6237\u81ea\u5df1\u5728\u8bbe\u7f6e\u91cc\u51b3\u5b9a
        assertTrue("container_network" !in keys)
    }

    @Test fun changingAPreferenceTakesEffect() {
        val f = flags()
        val s = SelfConfigImpl(f)
        assertNull(s.set("operating_pace", "fast"))
        assertEquals(OperatingPace.FAST, f.operatingPace())
        assertNull(s.set("mute_apps", "off"))
        assertEquals(false, f.muteTarget())
        assertNull(s.set("appearance", "dark"))
        assertEquals(ThemeMode.Dark, f.themeMode())
        assertNull(s.set("accent_color", "Purple"))
        assertEquals(ThemeAccent.Purple, f.themeAccent())
        assertNull(s.set("capsule", "off"))
        assertEquals(CapsuleMode.Off, f.capsuleMode())
        assertNull(s.set("keep_screen_on", "off"))
        assertEquals(false, f.keepScreenOn())
    }

    @Test fun badValuesAndUnknownKeysAreReported() {
        val s = SelfConfigImpl(flags())
        assertNotNull(s.set("operating_pace", "turbo"))
        assertNotNull(s.set("appearance", "sepia"))
        assertNotNull(s.set("accent_color", "green"))
        assertNotNull(s.set("mute_apps", "maybe"))
        assertEquals("there is no such setting", s.set("api_key", "sk-123"))
        assertEquals("there is no such setting", s.set("container_network", "on"))
    }
}
