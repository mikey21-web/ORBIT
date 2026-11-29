package com.orbit.assistant.core.learn.memory

import com.orbit.assistant.core.screen.observation.ObsKind
import com.orbit.assistant.core.screen.observation.Place
import com.orbit.assistant.core.run.record.RunEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TaskMemoryRecorderTest {
    private fun act(step: Int, kind: String, label: String, target: String? = null, outward: Boolean = false, atMs: Long = step * 100L) =
        RunEvent.Activity(atMs, step, kind, label, target = target, outward = outward)

    private fun read(step: Int, text: String, place: Place? = null) =
        RunEvent.Observed(step * 100L, step, text, kind = ObsKind.Read.wire, place = place)

    @Test fun skipsFragmentsThatNeverActed() {
        // \u53ea\u8bfb\u4e86\u4e00\u5c4f\u3001\u6ca1\u505a\u52a8\u4f5c:\u4e0d\u8bb0
        val events: List<RunEvent> = listOf(read(1, "\u4e00\u5c4f", Place.app("com.x")))
        assertNull(TaskMemoryRecorder.record("\u770b\u770b", events, 0L, "id"))
    }

    @Test fun recordsGoalConclusionAppsSitesAndSteps() {
        val events: List<RunEvent> = listOf(
            read(1, "\u8ba2\u5355\u9875", Place.app("com.taobao")),
            act(1, "observe", "list_elements", target = "com.taobao"),
            read(2, "\u6536\u8d27\u5730\u5740\u5df2\u586b\u597d", Place.site("example.com")),
            act(2, "click", "tap", target = "com.taobao", outward = true),
            RunEvent.OutcomeJudged(500L, "done", "\u8ba2\u5355\u5df2\u4e0b"),
        )
        val m = TaskMemoryRecorder.record(
            "\u5728\u6dd8\u5b9d\u4e0b\u5355", events, now = 9_000L, id = "r1",
            label = { "\u5de5\u5177:$it" }, appLabel = { "\u5e94\u7528:$it" },
        )!!
        assertEquals("r1", m.id)
        assertEquals("\u5728\u6dd8\u5b9d\u4e0b\u5355", m.goal)
        assertEquals("\u529e\u6210\uff1a\u8ba2\u5355\u5df2\u4e0b", m.conclusion)
        assertEquals(listOf("com.taobao"), m.apps)
        assertEquals(listOf("example.com"), m.sites)
        assertEquals(9_000L, m.createdAt)
        assertEquals(2, m.steps.size)
        assertTrue(m.steps[0].label.contains("\u5de5\u5177:list_elements"))
        assertTrue(m.steps[0].label.contains("\u5e94\u7528:com.taobao"))
        assertEquals("\u8ba2\u5355\u9875", m.steps[0].detail)
        assertEquals("\u6536\u8d27\u5730\u5740\u5df2\u586b\u597d", m.steps[1].detail)
    }

    @Test fun conclusionFallsBackToTaskEnded() {
        val events: List<RunEvent> = listOf(
            act(1, "click", "tap", target = "com.x"),
            RunEvent.TaskEnded(400L, "failed", "\u6ca1\u627e\u5230\u6309\u94ae"),
        )
        assertEquals("\u5931\u8d25\uff1a\u6ca1\u627e\u5230\u6309\u94ae", TaskMemoryRecorder.record("\u8bd5\u4e00\u4e0b", events, 0L, "id")!!.conclusion)
    }

    @Test fun sitesFromSitePrefixedTargetsAndObservedPlace() {
        val events: List<RunEvent> = listOf(
            act(1, "observe", "browse", target = "\u7f51\u7ad9 example.org"),
            read(1, "\u9875\u9762", Place.site("other.net")),
            act(2, "submit", "send", target = "\u7f51\u7ad9 example.org"),
        )
        val m = TaskMemoryRecorder.record("\u67e5\u7f51\u7ad9", events, 0L, "id")!!
        assertEquals(listOf("example.org", "other.net"), m.sites)
    }

    @Test fun goalAndConclusionAreClipped() {
        val longGoal = "\u5b57".repeat(500)
        val events: List<RunEvent> = listOf(act(1, "click", "tap", target = "com.x"), RunEvent.OutcomeJudged(1L, "done", "\u597d"))
        val m = TaskMemoryRecorder.record(longGoal, events, 0L, "id")!!
        assertTrue(m.goal.length <= 121) // 120 + \u7701\u7565\u53f7
    }
}
