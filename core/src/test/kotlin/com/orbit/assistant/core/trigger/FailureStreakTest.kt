package com.orbit.assistant.core.trigger

import com.orbit.assistant.core.trigger.TriggerWindowState.ActionDispatched
import com.orbit.assistant.core.trigger.TriggerWindowState.Delivered
import com.orbit.assistant.core.trigger.TriggerWindowState.Failed
import com.orbit.assistant.core.trigger.TriggerWindowState.Skipped
import com.orbit.assistant.core.trigger.TriggerWindowState.Unknown
import org.junit.Assert.assertEquals
import org.junit.Test

/** \u5b9a\u65f6\u4efb\u52a1\u8fde\u7740\u5931\u8d25\u4e86\u51e0\u6b21:\u6309\u8fd9\u4e2a\u8ba1\u5212\u81ea\u5df1\u7684\u8bb0\u5f55\u5f80\u524d\u6570,\u9001\u8fbe\u8fc7\u6216\u7ed3\u679c\u4e0d\u660e\u5c31\u505c,\u8df3\u8fc7\u7684\u4e0d\u7b97\u3002 */
class FailureStreakTest {
    private fun w(due: Long, state: TriggerWindowState, plan: String = "plan") = TriggerWindow(plan, due, due, state = state)

    @Test fun countsFailuresRightBeforeThisOne() {
        val now = w(50, ActionDispatched)
        val windows = listOf(w(10, Delivered), w(20, Failed), w(30, Skipped), w(40, Failed), now)
        // 40\u300120 \u5931\u8d25,\u4e2d\u95f4 30 \u662f\u6761\u4ef6\u6ca1\u6ee1\u8db3\u8df3\u8fc7,\u4e0d\u6253\u65ad;10 \u9001\u8fbe\u8fc7,\u505c
        assertEquals(2, failureStreakBefore(windows, now.key))
    }

    @Test fun successOrUnknownResultEndsTheStreak() {
        val now = w(40, ActionDispatched)
        assertEquals(0, failureStreakBefore(listOf(w(10, Failed), w(30, Delivered), now), now.key))
        assertEquals(1, failureStreakBefore(listOf(w(10, Failed), w(20, Unknown), w(30, Failed), now), now.key))
    }

    @Test fun onlyThisPlanAndOnlyEarlierRuns() {
        val now = w(30, ActionDispatched)
        val windows = listOf(w(10, Failed), w(20, Failed, plan = "other"), now, w(40, Failed))
        assertEquals(1, failureStreakBefore(windows, now.key))
        assertEquals(0, failureStreakBefore(windows, "missing:1"))
    }
}
