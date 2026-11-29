package com.orbit.assistant.task

import com.orbit.assistant.core.agent.FailKind
import com.orbit.assistant.core.agent.GateReason
import com.orbit.assistant.core.agent.TaskState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class KeepAwakeTest {
    private class FakeLock : WakeLockPort {
        var held = false
        override fun acquire() { held = true }
        override fun release() { held = false }
    }

    @Test
    fun holdsWhileRunningAndReleasesAtEnd() = runTest {
        val lock = FakeLock()
        val awake = KeepAwake(lock, backgroundScope)
        awake.onState(TaskState.Running(1, ""))
        assertTrue(lock.held)
        awake.onState(TaskState.Succeeded("ok"))
        assertFalse(lock.held)
    }

    @Test
    fun waitingKeepsScreenOnForGraceThenReleases() = runTest {
        val lock = FakeLock()
        val awake = KeepAwake(lock, backgroundScope)
        awake.onState(TaskState.Running(1, ""))
        awake.onState(TaskState.WaitingTakeover("login", "\u8bf7\u767b\u5f55"))
        advanceTimeBy(KeepAwake.GRACE_MS - 1)
        runCurrent()
        assertTrue(lock.held)
        advanceTimeBy(2)
        runCurrent()
        assertFalse(lock.held)

        // \u7528\u6237\u5904\u7406\u5b8c\u3001\u4efb\u52a1\u7ee7\u7eed\u8dd1:\u91cd\u65b0\u5e38\u4eae
        awake.onState(TaskState.Running(2, ""))
        assertTrue(lock.held)
    }

    @Test
    fun resumingWithinGraceKeepsHolding() = runTest {
        val lock = FakeLock()
        val awake = KeepAwake(lock, backgroundScope)
        awake.onState(TaskState.Running(1, ""))
        awake.onState(TaskState.Held(TaskGate.paused("x")))
        advanceTimeBy(KeepAwake.GRACE_MS / 2)
        awake.onState(TaskState.Running(2, ""))
        advanceTimeBy(KeepAwake.GRACE_MS)
        runCurrent()
        assertTrue(lock.held)
        awake.onState(TaskState.Cancelled)
        assertFalse(lock.held)
    }

    // \u6392\u5728\u522b\u7684\u4efb\u52a1\u540e\u9762\u7b49\u865a\u62df\u5c4f:\u8fd8\u5728\u5e72\u6d3b,\u4e0d\u6309\u7b49\u4f60\u5904\u7406\u5bbd\u9650\u540e\u653e\u5f00
    @Test
    fun queuedForDisplayKeepsHolding() = runTest {
        val lock = FakeLock()
        val awake = KeepAwake(lock, backgroundScope)
        awake.onState(TaskState.Held(GateReason.queued("\u7b49\u5c4f")))
        assertTrue(lock.held)
        awake.onState(TaskState.Running(1, ""))
        awake.onState(TaskState.Held(GateReason.queued("\u7b49\u5c4f")))
        advanceTimeBy(KeepAwake.GRACE_MS * 2)
        runCurrent()
        assertTrue(lock.held)
        awake.onState(TaskState.Running(2, ""))
        awake.onState(TaskState.Succeeded("ok"))
        assertFalse(lock.held)
    }

    @Test
    fun failureAndCancelRelease() = runTest {
        for (end in listOf(TaskState.Failed("x", FailKind.GaveUp), TaskState.Cancelled)) {
            val lock = FakeLock()
            val awake = KeepAwake(lock, backgroundScope)
            awake.onState(TaskState.Running(1, ""))
            awake.onState(end)
            assertFalse(lock.held)
        }
    }

    @Test
    fun noReacquireAfterClose() = runTest {
        val lock = FakeLock()
        val awake = KeepAwake(lock, backgroundScope)
        awake.onState(TaskState.Running(1, ""))
        awake.close()
        assertFalse(lock.held)
        // \u4efb\u52a1\u7ed3\u675f\u540e\u8fdf\u5230\u7684\u72b6\u6001\u53d1\u5e03\u4e0d\u80fd\u628a\u9501\u91cd\u65b0\u62ff\u56de\u6765
        awake.onState(TaskState.Running(2, ""))
        assertFalse(lock.held)
    }

    // \u4e24\u4e2a\u4efb\u52a1\u5404\u6301\u4e00\u4efd:\u7b2c\u4e00\u4e2a\u5f00\u59cb\u65f6\u62ff\u9501,\u6700\u540e\u4e00\u4e2a\u7ed3\u675f\u65f6\u624d\u653e
    @Test
    fun refCountedAcrossRuns() = runTest {
        val lock = FakeLock()
        val shared = SharedWakeLock(lock)
        val a = KeepAwake(shared.lease(), backgroundScope)
        val b = KeepAwake(shared.lease(), backgroundScope)
        a.onState(TaskState.Running(1, ""))
        b.onState(TaskState.Running(1, ""))
        assertTrue(lock.held)
        a.onState(TaskState.Succeeded("ok"))
        assertTrue(lock.held)
        a.close()
        assertTrue(lock.held)
        b.onState(TaskState.Cancelled)
        assertFalse(lock.held)
        b.onState(TaskState.Running(2, ""))
        assertTrue(lock.held)
        b.close()
        assertFalse(lock.held)
    }

    // \u6392\u961f\u7684\u4efb\u52a1\u63a5\u73ed:\u524d\u4e00\u4e2a\u6536\u5c3e\u65f6\u5148\u66ff\u5b83\u62ff\u4e00\u4efd\u518d\u653e\u5f00\u81ea\u5df1\u7684,\u63a5\u73ed\u7684\u62ff\u4e0a\u81ea\u5df1\u90a3\u4efd\u540e\u653e\u5f00,\u4e2d\u95f4\u5c4f\u5e55\u9501\u4e0d\u65ad
    @Test
    fun handoffBridgesToQueuedRun() = runTest {
        val lock = FakeLock()
        val shared = SharedWakeLock(lock)
        val a = KeepAwake(shared.lease(), backgroundScope)
        a.onState(TaskState.Running(1, ""))
        val handoff = shared.lease().also { it.acquire() }
        a.close()
        assertTrue(lock.held)
        val b = KeepAwake(shared.lease(), backgroundScope)
        b.onState(TaskState.Running(0, ""))
        handoff.release()
        assertTrue(lock.held)
        // \u91cd\u590d\u653e\u5f00(\u5f00\u8dd1\u65f6\u653e\u8fc7\u3001\u534f\u7a0b\u7ed3\u675f\u65f6\u53c8\u653e\u4e00\u6b21)\u4e0d\u591a\u7b97
        handoff.release()
        assertTrue(lock.held)
        b.close()
        assertFalse(lock.held)
    }

    /** \u5c4f\u5e55\u53ea\u4fdd\u6301\u5f00\u7740,\u4e0d\u9501\u5728\u5168\u4eae:\u7528\u6237\u4e0d\u64cd\u4f5c\u65f6\u7531\u7cfb\u7edf\u7167\u5e38\u8c03\u6697\u3002 */
    @Suppress("DEPRECATION")
    @Test
    fun screenLockLetsTheSystemDim() {
        assertEquals(android.os.PowerManager.SCREEN_DIM_WAKE_LOCK, ScreenWakeLock.LEVEL)
    }

    /** \u4efb\u52a1\u7684 CPU \u9501:\u5f00\u8dd1\u524d\u5c31\u62ff\u4e0a,\u7ec8\u6001\u540e\u4e5f\u6491\u7740(\u7ed3\u679c\u9001\u8fbe\u3001\u8d26\u672c\u8bb0\u597d),\u7b49\u4f60\u5904\u7406\u8fc7\u4e86\u5bbd\u9650\u7167\u6837\u653e\u5f00,close \u624d\u771f\u6b63\u653e\u3002 */
    @Test
    fun cpuLeaseHoldsThroughEndButNotWhileWaitingOnUser() = runTest {
        val lock = FakeLock()
        val cpu = KeepAwake(lock, backgroundScope, keepThroughEnd = true)
        cpu.onState(TaskState.Idle)
        assertTrue(lock.held)
        cpu.onState(TaskState.Running(1, ""))
        cpu.onState(TaskState.WaitingInput("\u8981\u54ea\u4e00\u4e2a?"))
        advanceTimeBy(KeepAwake.GRACE_MS + 1)
        runCurrent()
        assertFalse(lock.held)
        cpu.onState(TaskState.Running(2, ""))
        assertTrue(lock.held)
        cpu.onState(TaskState.Succeeded("ok"))
        assertTrue(lock.held)
        cpu.close()
        assertFalse(lock.held)
        cpu.onState(TaskState.Running(3, ""))
        assertFalse(lock.held)
    }

    /** \u6bcf\u4e2a\u4efb\u52a1\u5404\u6301\u4e00\u4efd:\u4e00\u4efd\u653e\u5f00\u4e0d\u5f71\u54cd\u53e6\u4e00\u4efd,\u6700\u540e\u4e00\u4efd\u653e\u5f00\u624d\u771f\u6b63\u91ca\u653e\u3002 */
    @Test
    fun sharedCpuLockReleasesOnlyAfterLastLease() {
        val lock = FakeLock()
        val shared = SharedWakeLock(lock)
        val run = shared.lease().also { it.acquire() }
        val workflow = shared.lease().also { it.acquire() }
        run.release()
        run.release()
        assertTrue(lock.held)
        workflow.release()
        assertFalse(lock.held)
    }
}
