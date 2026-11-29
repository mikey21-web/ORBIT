package com.orbit.assistant.core.model.usage

import com.orbit.assistant.core.model.ModelError
import com.orbit.assistant.core.model.Usage
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test

class RunUsageTallyTest {
    @Test fun inputPlusOutputReachesTheBudgetWithoutCountingCachedInputTwice() {
        val tally = RunUsageTally(tokenBudget = 5)
        tally.add(Usage(inputTokens = 3, outputTokens = 2, cachedInputTokens = 2), httpAttempts = 1)
        assertEquals(5L, tally.totalTokens())
        try {
            tally.checkBudget()
            fail("\u8fbe\u5230\u4e0a\u9650\u540e\u5fc5\u987b\u62d2\u7edd\u4e0b\u4e00\u6b21\u8bf7\u6c42")
        } catch (e: ModelError.TaskBudgetExceeded) {
            assertEquals(5L, e.limit)
            assertEquals(5L, e.used)
        }
    }

    @Test fun unreportedUsageDoesNotAdvanceTheTokenBudget() {
        val tally = RunUsageTally(tokenBudget = 5)
        tally.add(Usage(2, 1), httpAttempts = 1)
        tally.checkBudget()
        tally.add(null, httpAttempts = 1)
        tally.add(null, httpAttempts = 0)
        assertEquals(3L, tally.totalTokens())
        tally.checkBudget()
        val event = tally.event(1)
        assertEquals(3, event.calls)
        assertEquals(2, event.unreported)
        assertEquals(2L, event.inputTokens)
        assertEquals(1L, event.outputTokens)
    }

    @Test fun noBudgetNeverRejects() {
        val tally = RunUsageTally()
        tally.add(Usage(Int.MAX_VALUE, Int.MAX_VALUE), httpAttempts = 1)
        tally.checkBudget()
    }
}
