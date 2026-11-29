package com.orbit.assistant.core.frontdesk

import com.orbit.assistant.core.agent.FailKind
import com.orbit.assistant.core.agent.TaskState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReportPolicyTest {
    private var now = 0L
    private val policy = ReportPolicy(clock = { now })

    @Test
    fun milestonesAlwaysReport() {
        val events = listOf(
            DeskEvent.Started("t1"),
            DeskEvent.Queued("t1", 1),
            DeskEvent.NeedsAnswer("t1", "\u9009\u54ea\u5bb6?", listOf("A", "B")),
            DeskEvent.NeedsAction("t1", ActionKind.Confirm),
            DeskEvent.NeedsAction("t1", ActionKind.Takeover),
            DeskEvent.NeedsAction("t1", ActionKind.Prerequisite),
            DeskEvent.Succeeded("t1", "\u597d\u4e86"),
            DeskEvent.Failed("t1", "\u6ca1\u6210"),
        )
        events.forEach { assertTrue(it.toString(), policy.shouldReport(it)) }
    }

    @Test
    fun cancelledIsNotReported() {
        assertFalse(policy.shouldReport(DeskEvent.Cancelled("t1")))
    }

    @Test
    fun progressIsQuietWithinWindowAfterLastReport() {
        assertTrue(policy.shouldReport(DeskEvent.Started("t1")))
        now = 89_999
        assertFalse(policy.shouldReport(DeskEvent.Progress("t1", "\u5728\u627e")))
        now = 90_000
        assertTrue(policy.shouldReport(DeskEvent.Progress("t1", "\u627e\u5230\u4e86")))
        now = 120_000
        assertFalse(policy.shouldReport(DeskEvent.Progress("t1", "\u5728\u6bd4\u4ef7")))
    }

    @Test
    fun firstProgressWithoutEarlierReportIsReported() {
        assertTrue(policy.shouldReport(DeskEvent.Progress("t1", "\u5728\u627e")))
    }

    @Test
    fun quietWindowIsPerTask() {
        assertTrue(policy.shouldReport(DeskEvent.Started("t1")))
        now = 10_000
        assertTrue(policy.shouldReport(DeskEvent.Progress("t2", "\u5728\u627e")))
        assertFalse(policy.shouldReport(DeskEvent.Progress("t1", "\u5728\u627e")))
    }

    @Test
    fun customQuietWindowIsHonored() {
        val short = ReportPolicy(clock = { now }, progressQuietMs = 1_000)
        assertTrue(short.shouldReport(DeskEvent.Started("t1")))
        now = 1_000
        assertTrue(short.shouldReport(DeskEvent.Progress("t1", "\u5728\u627e")))
    }

    /** \u6ca1\u4eba\u5728\u770b\u65f6:\u5f00\u59cb\u3001\u6392\u961f\u3001\u8fdb\u5ea6\u4e0d\u53d1\u901a\u77e5;\u6536\u5c3e\u548c\u524d\u7f6e\u6761\u4ef6\u624d\u53d1\u3002 */
    @Test
    fun onlyEndingsAndPrerequisitesNotify() {
        // \u56de\u7b54\u3001\u786e\u8ba4\u3001\u63a5\u7ba1\u4efb\u52a1\u81ea\u5df1\u4f1a\u53d1\u5e26\u6309\u94ae\u7684\u300c\u9700\u8981\u4f60\u5904\u7406\u300d\u901a\u77e5,\u524d\u53f0\u515c\u5e95\u53ea\u5199\u56de\u4f1a\u8bdd,\u4e0d\u518d\u53d1\u7b2c\u4e8c\u6761;
        // \u524d\u7f6e\u6761\u4ef6\u4efb\u52a1\u4e0d\u53e6\u53d1\u63d0\u9192,\u7531\u524d\u53f0\u53d1\u8fd9\u4e00\u6761\u3002
        val quiet = listOf(
            DeskEvent.Started("t1"), DeskEvent.Queued("t1", 2), DeskEvent.Progress("t1", "\u6253\u5f00\u8bbe\u7f6e"),
            DeskEvent.NeedsAnswer("t1", "\u9009\u54ea\u5bb6?", null),
            DeskEvent.NeedsAction("t1", ActionKind.Confirm),
            DeskEvent.NeedsAction("t1", ActionKind.Takeover),
        )
        val loud = listOf(
            DeskEvent.NeedsAction("t1", ActionKind.Prerequisite),
            DeskEvent.Succeeded("t1", "\u597d\u4e86"),
            DeskEvent.Failed("t1", "\u6ca1\u6210"),
            DeskEvent.Cancelled("t1"),
        )
        quiet.forEach { assertFalse(it.toString(), ReportPolicy.notifies(it)) }
        loud.forEach { assertTrue(it.toString(), ReportPolicy.notifies(it)) }
    }

    /** [ReportPolicy.saysEnding] \u548c [ReportPolicy.shouldReport] \u5bf9\u6bcf\u79cd\u7ed3\u5c40\u7684\u5224\u65ad\u4e00\u81f4\u3002 */
    @Test
    fun saysEndingMatchesWhatTheDeskReports() {
        val ends = listOf(TaskState.Succeeded("\u597d\u4e86"), TaskState.Failed("\u6ca1\u6210", FailKind.Environment), TaskState.Cancelled)
        for (end in ends) {
            val event = DeskEvents.classify("t1", running(), end)!!
            assertEquals(end.toString(), ReportPolicy(clock = { now }).shouldReport(event), ReportPolicy.saysEnding(end))
        }
        assertFalse(ReportPolicy.saysEnding(TaskState.Cancelled))
    }

    private fun running() = TaskState.Running(1, "\u6253\u5f00\u8bbe\u7f6e")
}
