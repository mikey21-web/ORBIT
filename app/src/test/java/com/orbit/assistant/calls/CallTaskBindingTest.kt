package com.orbit.assistant.calls

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CallTaskBindingTest {
    @Test fun `handoff keeps the confirmed call objective until the carrier call ends`() {
        val carrierCall = Any()
        val binding = CallTaskBinding(carrierCall)
        val questions = mutableListOf("\u786e\u8ba4\u4eca\u5929\u51e0\u70b9\u5173\u95e8")
        val brief = CallTaskBrief("\u8be2\u95ee\u8425\u4e1a\u65f6\u95f4", questions, "\u4eca\u665a\u5230\u5e97", "\u4e0d\u505a\u9884\u8ba2")
        binding.bind(brief)

        // The AI session may release its work and the owner may edit the next draft.
        // Neither event ends or changes the already bound carrier call's objective.
        questions[0] = "\u4e0b\u4e00\u901a\u7535\u8bdd\u7684\u95ee\u9898"
        val afterHandoff = binding.visibleFor(carrierCall, true, true)
        assertEquals("\u8be2\u95ee\u8425\u4e1a\u65f6\u95f4", afterHandoff?.goal)
        assertEquals(listOf("\u786e\u8ba4\u4eca\u5929\u51e0\u70b9\u5173\u95e8"), afterHandoff?.questions)
        assertEquals("\u4eca\u665a\u5230\u5e97", afterHandoff?.context)
        assertEquals("\u4e0d\u505a\u9884\u8ba2", afterHandoff?.constraints)

        binding.end()
        assertNull(binding.visibleFor(carrierCall, true, true))
        // An obsolete outgoing callback after disconnected/removed must not resurrect it.
        binding.bind(brief)
        assertNull(binding.visibleFor(carrierCall, true, true))
    }

    @Test fun `unbound or failed outgoing attempts never appear on another carrier call`() {
        val attemptedCall = Any()
        val unrelatedCall = Any()
        val failedAttempt = CallTaskBinding(attemptedCall)
        assertNull(failedAttempt.visibleFor(attemptedCall, true, true))
        assertNull(failedAttempt.visibleFor(unrelatedCall, true, true))

        failedAttempt.end()
        val next = CallTaskBinding(unrelatedCall)
        assertNull(next.visibleFor(unrelatedCall, true, true))
        next.bind(CallTaskBrief("\u65b0\u7684\u72ec\u7acb\u76ee\u6807"))
        assertEquals("\u65b0\u7684\u72ec\u7acb\u76ee\u6807", next.visibleFor(unrelatedCall, true, true)?.goal)
        assertNull(failedAttempt.visibleFor(unrelatedCall, true, true))
    }

    @Test fun `multiple calls hide context and removing one cannot move its task to the survivor`() {
        val firstCall = Any()
        val secondCall = Any()
        val first = CallTaskBinding(firstCall)
        val second = CallTaskBinding(secondCall)
        first.bind(CallTaskBrief("\u7b2c\u4e00\u901a\u76ee\u6807"))
        val calls = mutableListOf(firstCall)
        assertEquals("\u7b2c\u4e00\u901a\u76ee\u6807", first.visibleFor(calls.singleOrNull(), true, true)?.goal)

        calls.add(secondCall)
        assertNull(first.visibleFor(calls.singleOrNull(), true, true))
        assertNull(second.visibleFor(calls.singleOrNull(), true, true))
        first.end()
        calls.remove(firstCall)
        assertNull(first.visibleFor(calls.singleOrNull(), true, true))
        assertNull(second.visibleFor(calls.singleOrNull(), true, true))
    }

    @Test fun `service loss and non carrier details hide context and service destruction clears it`() {
        val call = Any()
        val binding = CallTaskBinding(call)
        binding.bind(CallTaskBrief("\u672c\u6b21\u76ee\u6807"))
        assertNull(binding.visibleFor(call, false, true))
        assertNull(binding.visibleFor(call, true, false))
        assertNull(binding.visibleFor(null, true, true))
        binding.end() // Runtime onCallRemoved, also delivered by service onUnbind/onDestroy.
        assertNull(binding.visibleFor(call, true, true))
    }

    @Test fun `confirmed snapshot is not replaced by a later work or another call identity`() {
        val call = Any()
        val binding = CallTaskBinding(call)
        binding.bind(CallTaskBrief("\u672c\u6b21\u5df2\u786e\u8ba4\u76ee\u6807"))
        binding.bind(CallTaskBrief("\u540e\u6765\u7f16\u8f91\u7684\u76ee\u6807"))
        assertEquals("\u672c\u6b21\u5df2\u786e\u8ba4\u76ee\u6807", binding.visibleFor(call, true, true)?.goal)
        assertNull(binding.visibleFor(Any(), true, true))
    }
}
