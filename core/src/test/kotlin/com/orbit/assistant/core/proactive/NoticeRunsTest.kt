package com.orbit.assistant.core.proactive

import com.orbit.assistant.core.general.NOTICES_READ
import com.orbit.assistant.core.learn.memory.TaskMemory
import com.orbit.assistant.core.learn.memory.TaskMemoryRecorder
import com.orbit.assistant.core.run.record.RunEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NoticeRunsTest {
    private val private = "\u5988\u5988\u8bf4\u5979\u5468\u4e94\u5728\u533b\u9662\u590d\u67e5"

    private fun act(step: Int, kind: String, label: String, target: String? = null) =
        RunEvent.Activity(step * 100L, step, kind, label, target = target)

    private fun recorded(events: List<RunEvent>): TaskMemory =
        TaskMemoryRecorder.record("\u4eca\u5929\u6709\u4ec0\u4e48\u8981\u7d27\u7684\u6d88\u606f", events, now = 9_000L, id = "r1")!!

    private fun everyWord(m: TaskMemory) = listOf(m.goal, m.conclusion) + m.steps.flatMap { listOf(it.label, it.detail) }

    @Test fun aRunThatCalledTheNoticeToolKeepsOnlyTheOutcomeWord() {
        val events: List<RunEvent> = listOf(
            act(1, "observe", NOTICES_READ), act(2, "observe", NOTICES_READ),
            RunEvent.TaskEnded(500L, "succeeded", "\u6709\u4e00\u6761\u8981\u7d27\u7684:$private"),
        )
        val before = recorded(events)
        assertTrue("\u6ca1\u5904\u7406\u4e4b\u524d\u56de\u7b54\u5728\u6458\u8981\u91cc", before.conclusion.contains(private))
        val m = NoticeRuns.summary(before, events, noticeTurnInContext = false)
        assertEquals("\u5b8c\u6210", m.conclusion)
        assertFalse(everyWord(m).any { it.contains(private) })
        // \u522b\u7684\u7167\u7559:\u76ee\u6807\u662f\u7528\u6237\u81ea\u5df1\u7684\u8bdd,\u6b65\u9aa4\u53ea\u6709\u5de5\u5177\u7684\u540d\u5b57
        assertEquals(before.goal, m.goal)
        assertEquals(before.steps, m.steps)
        assertEquals(before.id, m.id)
    }

    @Test fun theJudgedReasonGoesTooNotJustTheAnswer() {
        val events: List<RunEvent> = listOf(
            act(1, "observe", NOTICES_READ), act(2, "act", "tap", target = "com.example.chat"),
            RunEvent.TaskEnded(400L, "succeeded", "\u5df2\u56de\u590d:$private"),
            RunEvent.OutcomeJudged(500L, "done", "\u56de\u7b54\u63d0\u5230\u4e86$private"),
        )
        val m = NoticeRuns.summary(recorded(events), events, noticeTurnInContext = false)
        assertEquals("\u529e\u6210", m.conclusion)
        assertFalse(everyWord(m).any { it.contains(private) })
    }

    @Test fun aRunInAReminderConversationCountsAsHavingReadThem() {
        // \u6ca1\u8c03\u8bfb\u901a\u77e5\u7684\u5de5\u5177,\u4f46\u63d0\u9192\u90a3\u4e00\u8f6e(\u901a\u77e5\u539f\u6587)\u5c31\u5728\u4e0a\u6587\u91cc
        val events: List<RunEvent> = listOf(
            act(1, "act", "launch_app", target = "com.example.chat"), act(2, "act", "tap", target = "com.example.chat"),
            RunEvent.TaskEnded(500L, "failed", "\u6ca1\u627e\u5230\u300c$private\u300d\u90a3\u6761"),
        )
        assertTrue(NoticeRuns.readNotices(events, noticeTurnInContext = true))
        assertEquals("\u5931\u8d25", NoticeRuns.summary(recorded(events), events, noticeTurnInContext = true).conclusion)
    }

    @Test fun carryingTheDigestBlockAloneDoesNotCount() {
        // \u5f00\u5de5\u65f6\u5e26\u7740\u300c\u6765\u81ea\u901a\u77e5\u300d\u7684\u90a3\u4e00\u6bb5\u5f52\u7eb3\u3001\u4f46\u6ca1\u8bfb\u901a\u77e5\u539f\u6587:\u7167\u5e38\u8bb0\u3002\u4e0d\u7136\u975e\u4fdd\u5b88\u6863\u4e0b\u51e0\u4e4e\u6bcf\u4e2a\u4efb\u52a1\u7684\u6458\u8981\u90fd\u6ca1\u4e86\u56de\u7b54
        val events: List<RunEvent> = listOf(
            RunEvent.State(10L, ObservedContext.RUN_STATE, "420"),
            act(1, "act", "launch_app", target = "com.example.shop"), act(2, "act", "tap", target = "com.example.shop"),
            RunEvent.TaskEnded(500L, "succeeded", "\u5df2\u4e0b\u5355\u4e00\u676f\u7f8e\u5f0f"),
        )
        assertFalse(NoticeRuns.readNotices(events, noticeTurnInContext = false))
        val before = recorded(events)
        assertEquals("\u5b8c\u6210\uff1a\u5df2\u4e0b\u5355\u4e00\u676f\u7f8e\u5f0f", before.conclusion)
        assertEquals(before, NoticeRuns.summary(before, events, noticeTurnInContext = false))
    }

    @Test fun anOrdinaryRunIsLeftAsItWas() {
        val events: List<RunEvent> = listOf(
            act(1, "observe", "list_elements", target = "com.example.shop"), act(2, "act", "tap", target = "com.example.shop"),
            RunEvent.OutcomeJudged(500L, "partial", "\u53ea\u52a0\u4e86\u8d2d\u7269\u8f66"),
        )
        val before = recorded(events)
        assertEquals("\u53ea\u529e\u6210\u4e00\u90e8\u5206\uff1a\u53ea\u52a0\u4e86\u8d2d\u7269\u8f66", before.conclusion)
        assertEquals(before, NoticeRuns.summary(before, events, noticeTurnInContext = false))
    }

    @Test fun outcomeAloneCoversEveryEndingAndAnEmptyOne() {
        fun ended(outcome: String) = TaskMemoryRecorder.outcome(listOf(RunEvent.TaskEnded(1L, outcome, private)))
        assertEquals(listOf("\u5b8c\u6210", "\u5b8c\u6210(\u672a\u6838\u5b9e)", "\u5931\u8d25", "\u5df2\u53d6\u6d88", "\u51fa\u9519", ""),
            listOf("succeeded", "unverified", "failed", "cancelled", "error", "something_else").map(::ended))
        assertEquals("", TaskMemoryRecorder.outcome(emptyList()))
        assertEquals("\u6ca1\u529e\u6210", TaskMemoryRecorder.outcome(listOf(RunEvent.OutcomeJudged(1L, "not_possible", private))))
    }
}
