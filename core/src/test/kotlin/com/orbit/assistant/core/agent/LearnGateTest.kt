package com.orbit.assistant.core.agent

import com.orbit.assistant.core.screen.user.UserScreenMessage
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LearnGateTest {
    private val unreviewed = TaskState.Succeeded("ok", verified = false, reviewed = false)

    @Test fun doneWithoutReviewCounts() {
        assertTrue(LearnGate.done(unreviewed, RunOutcome.Done))
        assertTrue(LearnGate.done(TaskState.Succeeded("ok", verified = true, reviewed = true), RunOutcome.Done))
    }

    @Test fun reviewedButNotVerifiedIsBlocked() {
        assertFalse(LearnGate.done(TaskState.Succeeded("ok", verified = false, reviewed = true, note = "x"), RunOutcome.Done))
        assertFalse(LearnGate.done(TaskState.Succeeded("ok", verified = false, unconfirmed = listOf("3 \u5143"), reviewed = false), RunOutcome.Done))
    }

    @Test fun onlyDoneCounts() {
        for (o in listOf(RunOutcome.Partial, RunOutcome.NotPossible, RunOutcome.Unknown)) assertFalse(o.wire, LearnGate.done(unreviewed, o))
        assertFalse(LearnGate.done(TaskState.Failed("x", FailKind.GaveUp), RunOutcome.Done))
        assertFalse(LearnGate.done(TaskState.Cancelled, RunOutcome.Done))
    }

    @Test fun routeIsSavedOnlyForDoneRunsWithRoutesOn() {
        assertTrue(LearnGate.shouldSaveRoute(true, unreviewed, RunOutcome.Done, "r1", "\u6253\u5f00\u8bbe\u7f6e"))
        assertFalse(LearnGate.shouldSaveRoute(true, unreviewed, RunOutcome.Partial, "r1", "\u6253\u5f00\u8bbe\u7f6e"))
        assertFalse(LearnGate.shouldSaveRoute(true, unreviewed, RunOutcome.Unknown, "r1", "\u6253\u5f00\u8bbe\u7f6e"))
        assertFalse(LearnGate.shouldSaveRoute(true, TaskState.Succeeded("ok", verified = false, reviewed = true, note = "x"), RunOutcome.Done, "r1", "\u6253\u5f00\u8bbe\u7f6e"))
        assertFalse(LearnGate.shouldSaveRoute(false, unreviewed, RunOutcome.Done, "r1", "\u6253\u5f00\u8bbe\u7f6e"))
        assertFalse(LearnGate.shouldSaveRoute(true, unreviewed, RunOutcome.Done, null, "\u6253\u5f00\u8bbe\u7f6e"))
        // \u5e26\u7740\u7528\u6237\u5c4f\u5e55\u7684\u8bdd:\u610f\u601d\u5728\u5c4f\u5e55\u4e0a,\u4e0d\u6309\u5b57\u8bb0\u8def\u7ebf
        assertFalse(LearnGate.shouldSaveRoute(true, unreviewed, RunOutcome.Done, "r1", UserScreenMessage.compose("s1", "\u8fd9\u4e2a\u600e\u4e48\u5173")))
    }
}
