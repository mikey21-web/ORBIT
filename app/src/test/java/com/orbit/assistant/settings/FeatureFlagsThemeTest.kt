package com.orbit.assistant.settings

import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** \u5916\u89c2\u6539\u4e86(\u8bbe\u7f6e\u9875\u6216\u4efb\u52a1\u91cc)\u754c\u9762\u5f53\u573a\u8ddf\u7740\u6362,\u4e0d\u9760\u91cd\u5efa\u754c\u9762\u3002 */
class FeatureFlagsThemeTest {
    @Test fun defaultsToSystemAndUnknownFallsBack() {
        val prefs = FeatureFlagsCapsuleTest.MemoryPrefs()
        assertEquals(ThemeMode.System, FeatureFlags(prefs).themeMode())
        prefs.edit().putString("theme_mode", "Sepia").commit()
        assertEquals(ThemeMode.System, FeatureFlags(prefs).themeMode())
    }

    @Test fun changesEmitCurrentThenEachChange() = runTest {
        val flags = FeatureFlags(FeatureFlagsCapsuleTest.MemoryPrefs())
        val seen = mutableListOf<ThemeMode>()
        val job = launch { flags.themeModeChanges().take(3).toList(seen) }
        runCurrent()
        flags.setThemeMode(ThemeMode.Dark)
        runCurrent()
        SelfConfigImpl(flags).set("appearance", "light")
        job.join()
        assertEquals(listOf(ThemeMode.System, ThemeMode.Dark, ThemeMode.Light), seen)
    }

    @Test fun accentDefaultsToBlueAndUnknownFallsBack() {
        val prefs = FeatureFlagsCapsuleTest.MemoryPrefs()
        assertEquals(ThemeAccent.Blue, FeatureFlags(prefs).themeAccent())
        prefs.edit().putString("theme_accent", "Neon").commit()
        assertEquals(ThemeAccent.Blue, FeatureFlags(prefs).themeAccent())
    }

    @Test fun accentChangesEmitCurrentThenEachChange() = runTest {
        val flags = FeatureFlags(FeatureFlagsCapsuleTest.MemoryPrefs())
        val seen = mutableListOf<ThemeAccent>()
        val job = launch { flags.themeAccentChanges().take(3).toList(seen) }
        runCurrent()
        flags.setThemeAccent(ThemeAccent.Teal)
        runCurrent()
        SelfConfigImpl(flags).set("accent_color", "graphite")
        job.join()
        assertEquals(listOf(ThemeAccent.Blue, ThemeAccent.Teal, ThemeAccent.Graphite), seen)
    }

    @Test fun skinStartsEmptyWithReadableDefaults() {
        val skin = FeatureFlags(FeatureFlagsCapsuleTest.MemoryPrefs()).skin()
        assertEquals(SkinSpec(), skin)
        assertEquals(false, skin.active)
        assertNull(skin.accentHue)
    }

    @Test fun skinRoundTripsAndOutOfRangeValuesAreClamped() {
        val prefs = FeatureFlagsCapsuleTest.MemoryPrefs()
        val flags = FeatureFlags(prefs)
        val spec = SkinSpec(version = 7L, scrim = 88, blur = SkinBlur.Strong, focus = -0.5f, accentFromImage = false, hue = 210f)
        flags.setSkin(spec)
        assertEquals(spec, flags.skin())
        // \u624b\u6539\u8fc7\u7684\u3001\u65e7\u7248\u672c\u5b58\u4e0b\u7684\u8d8a\u754c\u503c:\u906e\u7f69\u4e0d\u4f4e\u4e8e\u4e0b\u9650,\u4f4d\u7f6e\u5728 -1..1
        prefs.edit().putInt("skin_scrim", 10).putFloat("skin_focus", 9f).putString("skin_blur", "Gauss").commit()
        val read = flags.skin()
        assertEquals(SkinSpec.MIN_SCRIM, read.scrim)
        assertEquals(1f, read.focus)
        assertEquals(SkinBlur.Light, read.blur)
        // \u6362\u56de\u7eaf\u8272\u65f6\u53d6\u5230\u7684\u989c\u8272\u4e00\u8d77\u6e05\u6389
        flags.setSkin(read.copy(version = 0L, hue = null))
        assertNull(flags.skin().hue)
    }

    @Test fun imageAccentOnlyWhenThereIsAnImageAndItIsWanted() {
        assertEquals(30f, SkinSpec(version = 1L, hue = 30f).accentHue)
        assertNull(SkinSpec(version = 0L, hue = 30f).accentHue)
        assertNull(SkinSpec(version = 1L, hue = 30f, accentFromImage = false).accentHue)
        assertNull(SkinSpec(version = 1L, hue = null).accentHue)
    }

    @Test fun skinChangesEmitCurrentThenEachChange() = runTest {
        val flags = FeatureFlags(FeatureFlagsCapsuleTest.MemoryPrefs())
        val seen = mutableListOf<SkinSpec>()
        val job = launch { flags.skinChanges().take(3).toList(seen) }
        runCurrent()
        flags.setSkin(SkinSpec(version = 100L, hue = 40f))
        runCurrent()
        flags.setSkin(SkinSpec(version = 100L, hue = 40f, scrim = 90))
        job.join()
        assertEquals(listOf(SkinSpec(), SkinSpec(version = 100L, hue = 40f), SkinSpec(version = 100L, hue = 40f, scrim = 90)), seen)
    }
}
