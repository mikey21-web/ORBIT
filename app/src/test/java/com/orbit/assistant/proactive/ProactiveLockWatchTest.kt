package com.orbit.assistant.proactive

import com.orbit.assistant.proactive.ProactiveLockWatch.Reading
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ProactiveLockWatchTest {
    private var interactive = false
    private var keyguardLocked = true
    private var reads = 0

    private fun TestScope.watch() = ProactiveLockWatch({ reads++; Reading(interactive, keyguardLocked) }, backgroundScope)

    private fun TestScope.ticks(n: Int) = repeat(n) {
        advanceTimeBy(ProactiveLockWatch.POLL_MS)
        runCurrent()
    }

    @Test fun pollsOnlyWhenWatchingAndScreenOnWithKeyguard() {
        for (active in listOf(true, false)) for (i in listOf(true, false)) for (k in listOf(true, false)) {
            assertEquals("$active $i $k", active && i && k, ProactiveLockWatch.shouldPoll(active, Reading(i, k)))
        }
    }

    // \u7184\u5c4f\u65f6\u6ca1\u6709\u8f6e\u8be2,\u8fc7\u591a\u4e45\u90fd\u4e0d\u8bfb
    @Test fun noPollWhileScreenOff() = runTest {
        val w = watch()
        w.start()
        assertTrue(w.locked.value)
        assertNull(w.pollJob)
        val before = reads
        advanceTimeBy(3_600_000); runCurrent()
        assertEquals(before, reads)
        assertNull(w.pollJob)
        // \u7184\u5c4f\u65f6\u9501\u5c4f\u754c\u9762\u4e0d\u5728(\u521a\u7184\u3001\u8fd8\u6ca1\u4e0a\u9501)\u4e5f\u4e00\u6837
        keyguardLocked = false
        w.refresh()
        assertTrue(w.locked.value)
        assertNull(w.pollJob)
    }

    // \u4eae\u7740\u4f46\u9501\u5c4f\u754c\u9762\u8fd8\u5728:\u8f6e\u8be2,\u76f4\u5230\u8bfb\u5230\u89e3\u9501\u5c31\u505c;\u4e4b\u540e\u4e0d\u518d\u8bfb
    @Test fun pollStopsOnUnlock() = runTest {
        val w = watch()
        w.start()
        interactive = true
        w.refresh() // SCREEN_ON
        assertNotNull(w.pollJob)
        ticks(3)
        assertTrue(w.locked.value)
        keyguardLocked = false // \u9501\u5c4f\u754c\u9762\u9000\u4e0b,\u6ca1\u6709\u5e7f\u64ad
        ticks(1)
        assertFalse(w.locked.value)
        assertNull(w.pollJob)
        val after = reads
        ticks(20)
        assertEquals(after, reads)
    }

    // \u8f6e\u8be2\u4e2d\u7184\u5c4f:\u4e0b\u4e00\u6b21\u8bfb\u5230\u7184\u5c4f\u5c31\u505c
    @Test fun pollStopsWhenScreenGoesOff() = runTest {
        val w = watch()
        interactive = true
        w.start()
        assertNotNull(w.pollJob)
        interactive = false // \u5e7f\u64ad\u8fd8\u6ca1\u5230,\u8f6e\u8be2\u81ea\u5df1\u8bfb\u5230
        ticks(1)
        assertNull(w.pollJob)
        val after = reads
        ticks(20)
        assertEquals(after, reads)
        // \u5e7f\u64ad\u5148\u5230\u4e5f\u4e00\u6837\u7acb\u523b\u505c
        interactive = true
        w.refresh()
        assertNotNull(w.pollJob)
        interactive = false
        w.refresh() // SCREEN_OFF
        assertNull(w.pollJob)
        val now = reads
        ticks(20)
        assertEquals(now, reads)
    }

    // \u505c\u6b62\u770b\u5b88\u5c31\u505c\u8f6e\u8be2;\u505c\u7740\u65f6\u5e7f\u64ad\u6765\u4e86\u4e5f\u4e0d\u5f00
    @Test fun stopCancelsAndKeepsPollOff() = runTest {
        val w = watch()
        interactive = true
        w.start()
        assertNotNull(w.pollJob)
        w.stop()
        assertNull(w.pollJob)
        w.refresh()
        assertNull(w.pollJob)
        val after = reads
        ticks(20)
        assertEquals(after, reads)
    }

    // \u89e3\u9501 → \u518d\u9501 → \u4eae\u5c4f:\u8f6e\u8be2\u91cd\u65b0\u5f00\u8d77\u6765
    @Test fun pollRestartsOnTheNextLockedScreenOn() = runTest {
        val w = watch()
        interactive = true
        w.start()
        keyguardLocked = false
        ticks(1)
        assertNull(w.pollJob)
        interactive = false; keyguardLocked = true
        w.refresh() // SCREEN_OFF
        assertNull(w.pollJob)
        interactive = true
        w.refresh() // SCREEN_ON
        assertNotNull(w.pollJob)
        assertTrue(w.pollJob!!.isActive)
        keyguardLocked = false
        ticks(1)
        assertFalse(w.locked.value)
        assertNull(w.pollJob)
    }
}
