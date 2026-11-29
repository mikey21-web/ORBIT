package com.orbit.assistant.cap.phone.shell

import com.orbit.assistant.cap.phone.shell.SettleBehind.Plan
import com.orbit.assistant.cap.phone.shell.SettleBehind.Seen
import org.junit.Assert.assertEquals
import org.junit.Test

class SettleBehindTest {
    private fun behind(id: Int) = Seen(id, onMain = true, visible = false)
    private fun front(id: Int) = Seen(id, onMain = true, visible = true)

    @Test fun nothingMovedIsDoneAtOnce() {
        assertEquals(Plan.Done(emptySet(), emptySet(), emptySet()), SettleBehind.plan(emptySet(), emptyList(), 0, null))
    }

    @Test fun allBehindIsKept() {
        assertEquals(Plan.Done(setOf(1, 2), emptySet(), emptySet()),
            SettleBehind.plan(setOf(1, 2), listOf(behind(1), behind(2)), 0, null))
    }

    @Test fun visibleDuringTheTransitionWaitsInsteadOfFailing() {
        // \u7b2c\u4e00\u6b21\u770b\u5230\u5c31\u518d\u6392\u4e00\u6b21
        assertEquals(Plan.Wait(setOf(1), emptySet()), SettleBehind.plan(setOf(1, 2), listOf(front(1), behind(2)), 0, null))
        // \u521a\u6392\u8fc7:\u53ea\u7b49,\u4e0d\u8fde\u7740\u6392
        assertEquals(Plan.Wait(emptySet(), emptySet()), SettleBehind.plan(setOf(1, 2), listOf(front(1), behind(2)), 300, 300))
        // \u9694\u591f\u4e86\u518d\u6392
        assertEquals(Plan.Wait(setOf(1), emptySet()),
            SettleBehind.plan(setOf(1), listOf(front(1)), 900, SettleBehind.REORDER_EVERY_MS))
        // \u843d\u5b9a\u4e86:\u7559\u4e0b
        assertEquals(Plan.Done(setOf(1, 2), emptySet(), emptySet()),
            SettleBehind.plan(setOf(1, 2), listOf(behind(1), behind(2)), 1_200, 300))
    }

    @Test fun stillVisibleAtTheDeadlineTakesTheFallback() {
        assertEquals(Plan.Done(setOf(2), setOf(1), emptySet()),
            SettleBehind.plan(setOf(1, 2), listOf(front(1), behind(2)), SettleBehind.TIMEOUT_MS, 100))
        assertEquals(Plan.Done(emptySet(), setOf(1), emptySet()),
            SettleBehind.plan(setOf(1), listOf(front(1)), SettleBehind.TIMEOUT_MS + 500, null))
    }

    @Test fun closeOutRechecksUnderTheLock() {
        // \u8d85\u65f6\u8fd8\u770b\u5f97\u89c1\u7684\u4ecd\u770b\u5f97\u89c1:\u8d70\u9000\u8def;\u53e6\u4e00\u4e2a\u7559\u4e0b
        assertEquals(Plan.Done(setOf(2), setOf(1), emptySet()),
            SettleBehind.closeOut(setOf(1, 2), setOf(1), listOf(front(1), behind(2))))
        // \u8d85\u65f6\u90a3\u4e2a\u8fd9\u4f1a\u513f\u843d\u5b9a\u4e86:\u7559\u4e0b
        assertEquals(Plan.Done(setOf(1, 2), emptySet(), emptySet()),
            SettleBehind.closeOut(setOf(1, 2), setOf(1), listOf(behind(1), behind(2))))
        // \u5df2\u843d\u5b9a\u3001\u6b64\u523b\u53c8\u770b\u5f97\u89c1\u7684\u662f\u7528\u6237\u70b9\u5f00\u7684:\u7167\u7559,\u4e0d\u62ff\u8d70
        assertEquals(Plan.Done(setOf(2), emptySet(), emptySet()), SettleBehind.closeOut(setOf(2), emptySet(), listOf(front(2))))
        // \u7b49\u7684\u65f6\u5019\u88ab\u522b\u7684\u4efb\u52a1\u62ff\u5230\u5b83\u5c4f\u4e0a\u3001\u6216\u5173\u4e86:\u4e0d\u7b97\u7559\u4e0b,\u4e5f\u4e0d\u8d70\u9000\u8def
        assertEquals(Plan.Done(emptySet(), emptySet(), setOf(1, 2)),
            SettleBehind.closeOut(setOf(1, 2), setOf(1), listOf(Seen(1, onMain = false, visible = true))))
    }

    @Test fun tasksNoLongerOnMainAreDroppedNotKept() {
        // \u88ab\u522b\u7684\u4efb\u52a1\u62ff\u5230\u53e6\u4e00\u5757\u5c4f\u4e0a\u3001\u6216\u5df2\u7ecf\u5173\u4e86(\u6ca1\u5217\u51fa)
        val elsewhere = Seen(3, onMain = false, visible = true)
        assertEquals(Plan.Wait(setOf(1), setOf(3, 4)), SettleBehind.plan(setOf(1, 3, 4), listOf(front(1), elsewhere), 0, null))
        assertEquals(Plan.Done(setOf(1), emptySet(), setOf(3, 4)), SettleBehind.plan(setOf(1, 3, 4), listOf(behind(1), elsewhere), 0, null))
        // \u8d85\u65f6\u65f6\u5df2\u4e0d\u5728\u4e3b\u5c4f\u7684\u4e0d\u8d70\u9000\u8def
        assertEquals(Plan.Done(emptySet(), setOf(1), setOf(3)),
            SettleBehind.plan(setOf(1, 3), listOf(front(1), elsewhere), SettleBehind.TIMEOUT_MS, null))
    }
}
