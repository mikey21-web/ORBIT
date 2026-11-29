package com.orbit.assistant.core.frontdesk

import com.orbit.assistant.core.agent.FailKind
import com.orbit.assistant.core.agent.GateReason
import com.orbit.assistant.core.agent.TaskState
import com.orbit.assistant.core.safety.gate.ConfirmationRequest
import com.orbit.assistant.core.safety.gate.IrrevAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DeskEventTest {
    private fun running(narration: String?) = TaskState.Running(step = 1, note = "tap", narration = narration)

    private fun classify(previous: TaskState?, next: TaskState) = DeskEvents.classify("t1", previous, next)

    @Test
    fun idleToRunningIsStarted() {
        assertEquals(DeskEvent.Started("t1"), classify(TaskState.Idle, running("\u6253\u5f00\u8bbe\u7f6e")))
    }

    @Test
    fun firstSeenRunningIsStarted() {
        assertEquals(DeskEvent.Started("t1"), classify(null, running("\u6253\u5f00\u8bbe\u7f6e")))
    }

    @Test
    fun queuedToRunningIsStarted() {
        assertEquals(DeskEvent.Started("t1"), classify(TaskState.Held(GateReason.queued("\u524d\u9762\u8fd8\u6709 1 \u4ef6")), running(null)))
    }

    @Test
    fun narrationChangeIsCleanedProgress() {
        val event = classify(running("\u6253\u5f00\u8bbe\u7f6e"), running("\u70b9\u4e86\u300c\u5f20\u4e09\u7684\u751f\u65e5\u4f1a\u300d [120,340] \u90a3\u4e00\u884c"))
        assertEquals(DeskEvent.Progress("t1", "\u70b9\u4e86 \u90a3\u4e00\u884c"), event)
    }

    @Test
    fun progressLineIsCappedAtLineLimit() {
        val event = classify(running("a"), running("\u5b57".repeat(DESK_LINE_MAX_CHARS + 10))) as DeskEvent.Progress
        assertEquals(DESK_LINE_MAX_CHARS, event.line.length)
    }

    @Test
    fun narrationUnchangedAfterCleaningIsNull() {
        assertNull(classify(running("\u70b9\u51fb [1,2]"), running("\u70b9\u51fb [3,4]")))
    }

    @Test
    fun narrationBlankAfterCleaningIsNull() {
        assertNull(classify(running("\u6253\u5f00\u8bbe\u7f6e"), running("\u300c\u53ea\u6709\u5f15\u53f7\u300d")))
        assertNull(classify(running("\u6253\u5f00\u8bbe\u7f6e"), running(null)))
    }

    @Test
    fun otherRunningFieldsChangingIsNull() {
        assertNull(classify(running("\u6253\u5f00\u8bbe\u7f6e"), TaskState.Running(step = 2, note = "swipe", narration = "\u6253\u5f00\u8bbe\u7f6e")))
    }

    @Test
    fun waitingInputIsNeedsAnswer() {
        assertEquals(
            DeskEvent.NeedsAnswer("t1", "\u9009\u54ea\u5bb6?", listOf("A", "B")),
            classify(running("\u627e\u5e97"), TaskState.WaitingInput("\u9009\u54ea\u5bb6?", listOf("A", "B"))),
        )
    }

    @Test
    fun waitingConfirmationIsConfirmAction() {
        val next = TaskState.WaitingConfirmation(ConfirmationRequest(IrrevAction.send, target = "\u5f20\u4e09", content = "\u5230\u4e86", amount = null, app = "chat"))
        assertEquals(DeskEvent.NeedsAction("t1", ActionKind.Confirm), classify(running("\u53d1\u6d88\u606f"), next))
    }

    @Test
    fun waitingTakeoverIsTakeoverAction() {
        assertEquals(
            DeskEvent.NeedsAction("t1", ActionKind.Takeover),
            classify(running("\u767b\u5f55"), TaskState.WaitingTakeover("login", "\u8bf7\u767b\u5f55")),
        )
    }

    @Test
    fun heldNeedingYouIsPrerequisiteAction() {
        val held = TaskState.Held(GateReason("unlock", needsYou = true))
        assertEquals(DeskEvent.NeedsAction("t1", ActionKind.Prerequisite), classify(running("\u6253\u5f00"), held))
    }

    @Test
    fun heldNotNeedingYouIsNull() {
        assertNull(classify(running("\u6253\u5f00"), TaskState.Held(GateReason("network"))))
    }

    @Test
    fun terminalStatesMapToTerminalEvents() {
        assertEquals(DeskEvent.Succeeded("t1", "\u8ba2\u597d\u4e86"), classify(running("\u4e0b\u5355"), TaskState.Succeeded("\u8ba2\u597d\u4e86")))
        assertEquals(
            DeskEvent.Failed("t1", "\u6ca1\u627e\u5230"),
            classify(running("\u627e"), TaskState.Failed("\u6ca1\u627e\u5230", FailKind.GaveUp)),
        )
        assertEquals(DeskEvent.Cancelled("t1"), classify(running("\u627e"), TaskState.Cancelled))
    }

    @Test
    fun succeededAnswerKeepsTheWholeResult() {
        val event = classify(running("\u8bfb"), TaskState.Succeeded("x".repeat(DESK_RESULT_MAX_CHARS + 5))) as DeskEvent.Succeeded
        assertEquals(DESK_RESULT_MAX_CHARS + 5, event.answer.length)
    }

    @Test
    fun unchangedStateIsNull() {
        val waiting = TaskState.WaitingInput("\u9009\u54ea\u5bb6?", listOf("A", "B"))
        assertNull(classify(waiting, waiting))
        assertNull(classify(TaskState.Cancelled, TaskState.Cancelled))
        assertNull(classify(running("\u6253\u5f00\u8bbe\u7f6e"), running("\u6253\u5f00\u8bbe\u7f6e")))
    }

    @Test
    fun idleIsNull() {
        assertNull(classify(null, TaskState.Idle))
    }

    @Test
    fun stripDetailsRemovesCoordinatesAndQuotedSegments() {
        assertEquals("\u70b9 \u518d\u70b9", stripDetails("\u70b9 [1, 2]\uff083\uff0c4\uff09 \u300e\u6807\u9898\u300f \"x\" \u518d\u70b9"))
    }
}
