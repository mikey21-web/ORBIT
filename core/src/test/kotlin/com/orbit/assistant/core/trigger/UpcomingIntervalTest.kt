package com.orbit.assistant.core.trigger

import org.junit.Assert.assertEquals
import org.junit.Test

/** \u7f16\u8f91\u8ba1\u5212\u65f6\u9884\u89c8\u300c\u63a5\u4e0b\u6765\u51e0\u6b21\u300d:\u6070\u597d\u843d\u5728\u95f4\u9694\u6574\u500d\u6570\u4e0a\u7684\u90a3\u6b21\u4e5f\u8981\u7b97\u8fdb\u53bb\u3002 */
class UpcomingIntervalTest {
    private fun plan() = TriggerDefinition("p", "t", "goal", 1_000, intervalMs = 1_000)

    @Test fun aTriggerExactlyAtAfterMsIsTheFirstPreviewedOne() {
        assertEquals(listOf(5_000L, 6_000L, 7_000L), upcoming(plan(), 5_000, 3))
        assertEquals(listOf(2_000L, 3_000L), upcoming(plan(), 2_000, 2))
    }

    @Test fun justBeforeAndJustAfterABoundary() {
        assertEquals(listOf(5_000L, 6_000L), upcoming(plan(), 4_500, 2))
        assertEquals(listOf(6_000L, 7_000L), upcoming(plan(), 5_001, 2))
    }

    @Test fun aPlanAlreadyInTheFutureStartsAtItsOwnTime() {
        assertEquals(listOf(9_000L, 10_000L), upcoming(plan().copy(nextAtMs = 9_000), 1_000, 2))
        assertEquals(listOf(9_000L), upcoming(plan().copy(intervalMs = null, nextAtMs = 9_000), 1_000, 3))
    }
}
