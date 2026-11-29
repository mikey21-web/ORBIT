package com.orbit.assistant.task

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** \u4efb\u52a1\u89e3\u9501\u4e86\u624b\u673a\u4e4b\u540e\u7559\u4e0b\u7684\u56de\u9501\u4e49\u52a1:\u7cfb\u7edf\u786e\u8ba4\u5df2\u9501\u4e4b\u524d\u4e00\u76f4\u6302\u7740\u3002 */
class TaskRelockTest {
    @Test fun keepsObligationUntilSystemConfirmsLock() {
        val c = TaskRelock()
        c.unlocked(7)
        assertEquals(TaskRelock.Decision.WAIT, c.decide(runsRemain = true, locked = false, interactions = 7, canLock = true))
        assertEquals(TaskRelock.Decision.LOCK, c.decide(runsRemain = false, locked = false, interactions = 7, canLock = true))
        // \u7cfb\u7edf\u6ca1\u786e\u8ba4\u524d\u4e49\u52a1\u8fd8\u5728:\u56de\u9501\u88ab\u62d2\u6216\u672a\u751f\u6548\u90fd\u80fd\u91cd\u8bd5
        assertTrue(c.hasPending())
        assertEquals(TaskRelock.Decision.LOCK, c.decide(runsRemain = false, locked = false, interactions = 7, canLock = true))
        c.confirmed()
        assertFalse(c.hasPending())
        assertEquals(TaskRelock.Decision.NONE, c.decide(runsRemain = false, locked = false, interactions = 7, canLock = true))
    }

    @Test fun onlyLocksAfterAnIdleGracePeriod() {
        val c = TaskRelock()
        c.unlocked(3)
        // \u7b49\u5f85\u671f\u95f4\u4e3b\u5c4f\u6709\u65b0\u4ea4\u4e92:\u5148\u7b49\u7a7a\u95f2,\u4e0d\u6309\u65e7\u57fa\u7ebf\u9501
        assertEquals(TaskRelock.Decision.WAIT_IDLE, c.decide(runsRemain = false, locked = false, interactions = 4, canLock = true))
        // \u7a7a\u95f2\u671f\u91cc\u4ea4\u4e92\u53c8\u53d8\u4e86:\u4e0d\u63a5\u53d7\u3001\u4e49\u52a1\u8fd8\u5728
        assertFalse(c.acceptIdle(start = 4, current = 5))
        assertTrue(c.hasPending())
        // \u7a7a\u95f2\u671f\u7ed3\u675f\u4ea4\u4e92\u6ca1\u518d\u53d8:\u63a5\u53d7\u6b64\u523b\u7684\u8ba1\u6570\u4e3a\u65b0\u57fa\u7ebf
        assertTrue(c.acceptIdle(start = 5, current = 5))
        assertEquals(TaskRelock.Decision.LOCK, c.decide(runsRemain = false, locked = false, interactions = 5, canLock = true))
        assertEquals(TaskRelock.Decision.WAIT_IDLE, c.decide(runsRemain = false, locked = false, interactions = 6, canLock = true))
    }

    @Test fun unavailableLockPathWarnsWithoutDroppingObligation() {
        val c = TaskRelock()
        c.unlocked(5)
        assertEquals(TaskRelock.Decision.WARN, c.decide(runsRemain = false, locked = false, interactions = 5, canLock = false))
        assertTrue(c.hasPending())
        // \u5df2\u7ecf\u9501\u4e0a\u4e86(\u6bd4\u5982\u7528\u6237\u81ea\u5df1\u9501\u7684):\u4e49\u52a1\u4e86\u7ed3
        assertEquals(TaskRelock.Decision.NONE, c.decide(runsRemain = false, locked = true, interactions = 5, canLock = false))
        assertFalse(c.hasPending())
    }

    @Test fun nothingToRelockWithoutAnUnlock() {
        val c = TaskRelock()
        assertFalse(c.hasPending())
        assertEquals(TaskRelock.Decision.NONE, c.decide(runsRemain = false, locked = false, interactions = 0, canLock = true))
    }
}
