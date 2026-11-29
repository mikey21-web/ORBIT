package com.orbit.assistant.task

import com.orbit.assistant.core.agent.TaskState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LockStateTest {
    private var interactive = false
    private var keyguardLocked = true
    private var deviceLocked = true
    private var reads = 0

    private fun TestScope.lockState() = LockState({ reads++; LockState.Reading(interactive, keyguardLocked, deviceLocked) }, backgroundScope)

    private fun TestScope.tick() {
        advanceTimeBy(DeviceStateWatcher.POLL_MS)
        runCurrent()
    }

    // \u89e3\u9501\u7684\u5e7f\u64ad\u6765\u5f97\u6bd4\u9501\u5c4f\u754c\u9762\u9000\u4e0b\u65e9:\u8bfb\u5230\u7684\u8fd8\u662f\u9501\u7740,\u4e4b\u540e\u6ca1\u6709\u5e7f\u64ad,\u4e5f\u8981\u81ea\u5df1\u770b\u5230\u89e3\u9501
    @Test fun unlockSeenWithoutAnotherBroadcast() = runTest {
        val lock = lockState()
        val gate = TaskGate(lock.locked, MutableStateFlow(true)) { true }
        val reported = mutableListOf<TaskState?>()
        var passed = false
        launch { gate.pass { reported += it }; passed = true }
        runCurrent()
        assertEquals(TaskState.Held(TaskGate.LOCKED), reported.last())

        interactive = true
        lock.refresh() // SCREEN_ON \u6216 USER_PRESENT:\u4eae\u4e86,\u9501\u5c4f\u754c\u9762\u8fd8\u5728
        tick()
        assertFalse(passed)
        deviceLocked = false // \u8bbe\u5907\u771f\u6b63\u89e3\u9501(\u9501\u5c4f\u754c\u9762\u9000\u4e0b),\u6ca1\u6709\u5e7f\u64ad
        tick()
        assertTrue(passed)
        assertEquals(null, reported.last())

        // \u8bfb\u5230\u89e3\u9501\u540e\u4e0d\u518d\u8bfb
        val unlocked = reads
        repeat(10) { tick() }
        assertEquals(unlocked, reads)
    }

    // #638:\u7184\u5c4f\u671f\u95f4\u8f6e\u8be2\u4e0d\u505c\u6b62;\u4eae\u5c4f\u3001\u89e3\u9501\u7684\u5e7f\u64ad\u5168\u90fd\u4e0d\u6765,\u4e5f\u8981\u9760\u8f6e\u8be2\u81ea\u52a8\u7ee7\u7eed\u3002
    // \u65e7\u5b88\u536b\u7528\u7184\u5c4f\u65f6\u7684\u5feb\u7167(interactive=false)\u6321\u4f4f\u91cd\u8bfb,\u6f0f\u4e00\u6761 SCREEN_ON \u5c31\u6c38\u8fdc\u505c\u5728\u300c\u7b49\u4f60\u89e3\u9501\u624b\u673a\u300d\u3002
    @Test fun screenOnAndUnlockSeenWithoutAnyBroadcast() = runTest {
        val lock = lockState() // \u7184\u5c4f\u3001\u9501\u7740
        val gate = TaskGate(lock.locked, MutableStateFlow(true)) { true }
        val reported = mutableListOf<TaskState?>()
        var passed = false
        launch { gate.pass { reported += it }; passed = true }
        runCurrent()
        assertEquals(TaskState.Held(TaskGate.LOCKED), reported.last())

        val dark = reads
        repeat(5) { tick() } // \u7184\u5c4f\u671f\u95f4\u4e5f\u5728\u8bfb:\u4eae\u5c4f\u540e\u6ca1\u6709\u5e7f\u64ad\u53ef\u4f9d\u8d56
        assertTrue(reads > dark)
        assertFalse(passed)

        interactive = true // \u4eae\u5c4f,SCREEN_ON \u6ca1\u6765
        tick()
        assertFalse(passed) // \u8bbe\u5907\u8fd8\u9501\u7740,\u4e0d\u653e\u884c
        deviceLocked = false // \u89e3\u9501,USER_PRESENT \u4e5f\u6ca1\u6765
        tick()
        assertTrue(passed)
        assertEquals(null, reported.last())
    }

    // \u90e8\u5206 ROM \u4e0a\u9501\u5c4f\u754c\u9762\u5148\u9000\u4e0b\u53bb(keyguardLocked \u5df2 false)\u3001\u8bbe\u5907\u4ecd\u672a\u89e3\u9501(deviceLocked \u4ecd true):
    // \u4e0d\u80fd\u56e0\u4e3a\u9501\u5c4f\u754c\u9762\u6ca1\u4e86\u5c31\u505c\u8f6e\u8be2,\u5426\u5219 deviceLocked \u6c38\u8fdc\u8bfb\u4e0d\u5230 false,\u4efb\u52a1\u5361\u5728\u300c\u7b49\u4f60\u89e3\u9501\u624b\u673a\u300d\u3002
    @Test fun unlockSeenWhenKeyguardClearsBeforeDevice() = runTest {
        interactive = true
        keyguardLocked = true
        deviceLocked = true
        val lock = lockState()
        val gate = TaskGate(lock.locked, MutableStateFlow(true)) { true }
        val reported = mutableListOf<TaskState?>()
        var passed = false
        launch { gate.pass { reported += it }; passed = true }
        runCurrent()
        assertEquals(TaskState.Held(TaskGate.LOCKED), reported.last())

        keyguardLocked = false // \u9501\u5c4f\u754c\u9762\u5148\u9000
        tick()
        assertFalse(passed) // \u8bbe\u5907\u8fd8\u9501\u7740,\u4e0d\u80fd\u653e\u884c
        deviceLocked = false // \u8bbe\u5907\u771f\u6b63\u89e3\u9501,\u6ca1\u6709\u5e7f\u64ad
        tick()
        assertTrue(passed)
        assertEquals(null, reported.last())
    }

    // \u8ba2\u9605\u521a\u5f00\u59cb\u5c31\u91cd\u8bfb\u4e00\u6b21:\u6f0f\u6389\u7684\u4eae\u5c4f/\u89e3\u9501\u4e0d\u7528\u518d\u7b49\u4e00\u4e2a\u8f6e\u8be2\u5468\u671f
    @Test fun staleLockedHealsOnSubscribe() = runTest {
        val lock = lockState() // \u5efa\u7acb\u65f6\u8bfb\u5230:\u7184\u5c4f\u3001\u9501\u7740
        interactive = true
        deviceLocked = false // \u7cfb\u7edf\u5176\u5b9e\u5df2\u4eae\u5c4f\u89e3\u9501,\u4f46\u6ca1\u6709\u5e7f\u64ad\u3001\u4e4b\u524d\u6ca1\u6709\u8ba2\u9605\u8005\u5728\u8bfb

        val gate = TaskGate(lock.locked, MutableStateFlow(true)) { true }
        val reported = mutableListOf<TaskState?>()
        var passed = false
        launch { gate.pass { reported += it }; passed = true }
        runCurrent() // \u8ba2\u9605\u5f00\u59cb,\u7acb\u5373\u91cd\u8bfb,\u4e0d\u7528\u7b49\u7b2c\u4e00\u4e2a 500ms
        assertTrue(passed)
        assertEquals(null, reported.last())
    }

    // \u6ca1\u4eba\u770b\u8fd9\u4efd\u72b6\u6001\u65f6\u4e0d\u8bfb
    @Test fun noReadsWithoutSubscribers() = runTest {
        interactive = true
        val lock = lockState()
        runCurrent()
        val start = reads
        repeat(10) { tick() }
        assertEquals(start, reads)
        assertTrue(lock.locked.value)
    }
}
