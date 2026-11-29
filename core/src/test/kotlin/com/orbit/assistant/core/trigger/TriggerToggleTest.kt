package com.orbit.assistant.core.trigger

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TriggerToggleTest {
    private val now = 1_000_000L

    private fun plan(enabled: Boolean = false) =
        TriggerDefinition("plan", "thread", "goal", now + 60_000, enabled = enabled)

    private fun window(dueAtMs: Long, state: TriggerWindowState = TriggerWindowState.Delivered) =
        TriggerWindow("plan", dueAtMs, dueAtMs, state = state)

    private fun engine(plan: TriggerDefinition, window: TriggerWindow?): TriggerEngine {
        val store = MemoryTriggerStore(TriggerSnapshot(listOf(plan), listOfNotNull(window)))
        return TriggerEngine(store, {}, dispatch = { _, _ -> })
    }

    /** \u624b\u52a8\u8fd0\u884c\u53ea\u8bb0\u5728“\u73b0\u5728”\u8fd9\u4e2a\u65f6\u6bb5,\u4e0d\u4f1a\u5360\u6389\u8ba1\u5212\u81ea\u5df1\u7684\u4e0b\u4e00\u6b21\u65f6\u6bb5,\u6240\u4ee5\u6682\u505c\u540e\u8fd8\u80fd\u518d\u6253\u5f00\u3002 */
    @Test fun manualRunDoesNotBlockResumingAOneShot() {
        val plan = plan()
        val manual = window(now)

        assertTrue(plan.canToggle(listOf(manual)))
        assertTrue(engine(plan, manual).setEnabled(plan.id, true, now))
    }

    /** \u4e00\u6b21\u6027\u8ba1\u5212\u6309\u8ba1\u5212\u65f6\u95f4\u8dd1\u8fc7\u4e4b\u540e\u4e0d\u80fd\u518d\u5f00,\u8981\u518d\u8dd1\u5f97\u6539\u65f6\u95f4\u6216\u7acb\u5373\u6267\u884c;\u5f00\u5173\u548c\u5f15\u64ce\u7684\u5224\u65ad\u8981\u4e00\u81f4\u3002 */
    @Test fun aOneShotThatUsedItsOwnSlotCannotBeResumed() {
        val plan = plan()
        val used = window(plan.nextAtMs)

        assertFalse(plan.canToggle(listOf(used)))
        assertFalse(engine(plan, used).setEnabled(plan.id, true, now))
    }

    @Test fun enabledPlansCanAlwaysBePaused() {
        val plan = plan(enabled = true)
        assertTrue(plan.canToggle(listOf(window(plan.nextAtMs))))
    }

    @Test fun repeatingPlansStayToggleable() {
        val plan = plan().copy(intervalMs = 60_000)

        assertTrue(plan.canToggle(emptyList()))
        assertTrue(engine(plan, null).setEnabled(plan.id, true, now))
    }
}
