package com.orbit.assistant.settings

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

/** \u300c\u5b8c\u5168\u9000\u51fa\u300d\u7684\u6807\u8bb0:\u9ed8\u8ba4\u6ca1\u6709,\u8bb0\u4e0b\u540e\u8de8\u8fdb\u7a0b\u8fd8\u5728,\u677e\u5f00\u65f6\u53d1\u4e00\u6b21\u3002 */
class FeatureFlagsQuitTest {
    @Test fun quitDefaultsOffAndIsKept() {
        val prefs = FeatureFlagsCapsuleTest.MemoryPrefs()
        assertEquals(false, FeatureFlags(prefs).quitRequested())
        FeatureFlags(prefs).setQuitRequested(true)
        assertEquals(true, FeatureFlags(prefs).quitRequested())
        FeatureFlags(prefs).setQuitRequested(false)
        assertEquals(false, FeatureFlags(prefs).quitRequested())
    }

    @Test fun changesEmitCurrentThenEachChange() = runTest {
        val flags = FeatureFlags(FeatureFlagsCapsuleTest.MemoryPrefs())
        assertEquals(false, flags.quitChanges().first())
        val seen = mutableListOf<Boolean>()
        val job = launch { flags.quitChanges().take(2).toList(seen) }
        runCurrent()
        flags.setQuitRequested(true)
        job.join()
        assertEquals(listOf(false, true), seen)
    }
}
