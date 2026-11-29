package com.orbit.assistant.settings

import com.orbit.assistant.core.cap.phone.OperatingPace
import com.orbit.assistant.core.learn.knowledge.GuideCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** \u6309\u5e94\u7528\u64cd\u4f5c\u8282\u594f:\u9996\u6b21\u8bfb\u53d6\u628a\u5185\u7f6e careful App \u9884\u7f6e\u4e3a\u300c\u50cf\u4eba\u300d,\u4e4b\u540e\u53ea\u770b\u5b58\u4e0b\u7684\u5217\u8868;\u5220\u5149\u4e5f\u4e0d\u518d\u91cd\u65b0\u9884\u7f6e\u3002 */
class FeatureFlagsAppPaceTest {
    private fun flags() = FeatureFlags(FeatureFlagsCapsuleTest.MemoryPrefs())

    @Test fun seedsBuiltInCarefulAppsOnFirstRead() {
        val f = flags()
        val overrides = f.appPaceOverrides()
        // \u5185\u7f6e App \u77e5\u8bc6\u6807 careful \u7684\u5168\u90e8\u5305\u540d,\u9884\u7f6e\u4e3a\u300c\u50cf\u4eba\u300d
        val careful = GuideCatalog.loadBundled().carefulApps()
        assertTrue(careful.isNotEmpty())
        assertEquals(careful.associateWith { OperatingPace.HUMAN }, overrides)
        // \u5df2\u843d\u76d8:\u7b2c\u4e8c\u6b21\u8bfb\u540c\u4e00\u4efd,\u4e0d\u518d\u91cd\u65b0\u9884\u7f6e
        assertEquals(overrides, f.appPaceOverrides())
    }

    @Test fun keepsEditsAndEmptyMeansEmpty() {
        val f = flags()
        f.appPaceOverrides()
        f.setAppPaceOverrides(mapOf("com.xing" to OperatingPace.FAST))
        assertEquals(mapOf("com.xing" to OperatingPace.FAST), f.appPaceOverrides())
        // \u5220\u5149 = \u660e\u786e\u4e0d\u518d\u6309\u5e94\u7528\u533a\u5206,\u4e0d\u91cd\u65b0\u9884\u7f6e
        f.setAppPaceOverrides(emptyMap())
        assertEquals(emptyMap<String, OperatingPace>(), f.appPaceOverrides())
    }

    @Test fun survivesOddPackageNamesAndUnknownPaces() {
        val f = flags()
        f.setAppPaceOverrides(mapOf("com.\"we\\ird\"" to OperatingPace.HUMAN))
        assertEquals(mapOf("com.\"we\\ird\"" to OperatingPace.HUMAN), f.appPaceOverrides())
        // \u624b\u5199\u8fdb\u6765\u7684\u574f\u503c:\u8ba4\u4e0d\u51fa\u7684\u6863\u540d\u8df3\u8fc7(\u5411\u524d\u517c\u5bb9,\u65e7\u7248\u5b58\u7684\u6863\u4f4d\u65b0\u7248\u6539\u540d\u4e0d\u81f3\u4e8e\u6574\u8868\u4f5c\u5e9f)
        val prefs = FeatureFlagsCapsuleTest.MemoryPrefs()
        prefs.edit().putString("app_pace_overrides", """{"com.a":"FAST","com.b":"quick"}""").commit()
        assertEquals(mapOf("com.a" to OperatingPace.FAST), FeatureFlags(prefs).appPaceOverrides())
    }

    @Test fun corruptStoredJsonFallsBackToSeeding() {
        val prefs = FeatureFlagsCapsuleTest.MemoryPrefs()
        prefs.edit().putString("app_pace_overrides", "{oops").commit()
        val overrides = FeatureFlags(prefs).appPaceOverrides()
        assertEquals(GuideCatalog.loadBundled().carefulApps().associateWith { OperatingPace.HUMAN }, overrides)
    }
}
