package com.orbit.assistant.cap.phone.shell

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * \u81ea\u6210\u4e00\u7ec4\u7684\u865a\u62df\u5c4f\u4e00\u76f4\u4e0d\u7761:\u5c4f\u5728\u5c31\u6309\u65f6\u66ff\u5b83\u62a5\u7528\u6237\u64cd\u4f5c,\u5c4f\u653e\u6389\u5c31\u505c;\u62a5\u4e0d\u4e86\u5c31\u6574\u4e2a\u4e0d\u518d\u8bd5;
 * \u53ea\u8ba4\u6309\u5c4f\u62a5\u7684\u63a5\u53e3,\u4e0d\u8ba4\u4f1a\u62a5\u7ed9\u9ed8\u8ba4\u7ec4(\u7528\u6237\u4e3b\u5c4f)\u7684\u8001\u63a5\u53e3\u3002
 */
class DisplayAwakeTest {
    private val ownGroup = 1 shl 11

    /** \u8bb0\u4e0b\u767b\u8bb0\u7684\u5468\u671f\u4efb\u52a1,\u7531\u6d4b\u8bd5\u624b\u52a8\u300c\u5230\u70b9\u300d\u3002 */
    private class Timer {
        val tasks = mutableListOf<Runnable>()
        val cancelled = mutableSetOf<Runnable>()
        fun repeat(r: Runnable): () -> Unit { tasks += r; return { cancelled += r } }
        fun tick() = tasks.toList().forEach { if (it !in cancelled) it.run() }
        val live get() = tasks.count { it !in cancelled }
    }

    @Test fun pokesEachDisplayUntilItIsReleased() {
        val timer = Timer()
        val poked = mutableListOf<Int>()
        val awake = DisplayAwake({ poked += it; true }, timer::repeat)
        awake.start(5)
        awake.start(7)
        timer.tick()
        timer.tick()
        assertEquals(listOf(5, 7, 5, 7), poked)
        awake.stop(5)
        poked.clear()
        timer.tick()
        assertEquals(listOf(7), poked)
        awake.stopAll()
        assertEquals(0, timer.live)
    }

    @Test fun startingTheSameDisplayAgainKeepsOnlyOneTimer() {
        val timer = Timer()
        val awake = DisplayAwake({ true }, timer::repeat)
        awake.start(5)
        awake.start(5)
        assertEquals(1, timer.live)
        awake.stop(5)
        assertEquals(0, timer.live)
    }

    @Test fun givesUpEverywhereOnceThePowerCallIsUnavailable() {
        val timer = Timer()
        var calls = 0
        val awake = DisplayAwake({ calls++; false }, timer::repeat)
        awake.start(5)
        awake.start(7)
        timer.tick()
        assertEquals(0, timer.live)
        // \u4e4b\u540e\u5efa\u7684\u5c4f\u4e0d\u518d\u767b\u8bb0
        awake.start(9)
        assertEquals(0, timer.live)
        assertEquals(1, calls)
    }

    @Test fun onlyDisplaysInTheirOwnGroupAreKeptAwake() {
        assertTrue(DisplayAwake.needed(ownGroup or 1, ownGroup, groupId = 3))
        // \u8bfb\u4e0d\u5230\u6240\u5728\u7684\u7ec4:\u6309\u5efa\u5c4f\u65f6\u7684\u6807\u5fd7\u7b97
        assertTrue(DisplayAwake.needed(ownGroup, ownGroup, groupId = null))
        // \u6ca1\u6709\u81ea\u5df1\u7684\u7ec4(\u9000\u56de\u4e0d\u53ef\u4fe1\u5c4f)\u6216\u5b9e\u9645\u843d\u5728\u9ed8\u8ba4\u7ec4:\u62a5\u4e86\u4f1a\u8ba9\u7528\u6237\u7684\u4e3b\u5c4f\u4e0d\u706d
        assertFalse(DisplayAwake.needed(1, ownGroup, groupId = null))
        assertFalse(DisplayAwake.needed(ownGroup, ownGroup, groupId = 0))
    }

    @Suppress("unused", "UNUSED_PARAMETER")
    private class OldPower { fun userActivity(time: Long, event: Int, flags: Int) {} }

    @Suppress("unused", "UNUSED_PARAMETER")
    private class NewPower {
        fun userActivity(time: Long, event: Int, flags: Int) {}
        fun userActivity(displayId: Int, time: Long, event: Int, flags: Int) {}
    }

    @Test fun picksOnlyThePerDisplayUserActivity() {
        assertNull(DisplayAwake.userActivityMethod(OldPower::class.java))
        val m = DisplayAwake.userActivityMethod(NewPower::class.java)
        assertNotNull(m)
        m!!
        assertEquals(4, m.parameterCount)
        assertEquals(Int::class.javaPrimitiveType, m.parameterTypes[0])
    }
}
