package com.orbit.assistant.core.agent

import com.orbit.assistant.core.screen.observation.ObsKind
import com.orbit.assistant.core.screen.observation.Observation
import com.orbit.assistant.core.screen.observation.Place
import com.orbit.assistant.core.run.record.RunEvent
import com.orbit.assistant.core.tool.ToolExecution
import com.orbit.assistant.core.tool.Verb
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TaskProgressTest {
    private fun extractDecoded(raw: String) = CompletionPlanBlock.extract(
        Regex("\\\\u([0-9a-fA-F]{4})").replace(raw) { it.groupValues[1].toInt(16).toChar().toString() }
    )

    @Test fun progressBlockMergesQuantityAndBoundaryWithoutLeakingIntoNarration() {
        val first = extractDecoded("""
            <task_progress>{"criteria":["36 \u6761\u90fd\u5df2\u4fdd\u5b58"],"metric":{"name":"\u5df2\u4fdd\u5b58","done":12,"total":36,"boundary":"\u7b2c 12 \u6761"},"complete":false}</task_progress>
            \u7ee7\u7eed\u4fdd\u5b58
        """.trimIndent())
        assertEquals("\u7ee7\u7eed\u4fdd\u5b58", first.text)
        assertTrue(first.errors.isEmpty())
        val plan = CompletionPlan().apply(first.updates.single())
        assertEquals(listOf("36 \u6761\u90fd\u5df2\u4fdd\u5b58"), plan.criteria)
        assertEquals(12, plan.metric?.done)
        assertEquals("\u7b2c 12 \u6761", plan.metric?.boundary)
        assertFalse(plan.complete)

        val update = extractDecoded("""<task_progress>{"metric":{"done":36,"boundary":"\u7b2c 36 \u6761"}}</task_progress>""")
        val done = plan.apply(update.updates.single())
        assertEquals(36, done.metric?.done)
        assertEquals(36, done.metric?.total)
        assertEquals("\u7b2c 36 \u6761", done.metric?.boundary)
        assertTrue(done.complete)
        assertEquals("\u5df2\u4fdd\u5b58 · 36/36 · \u7b2c 36 \u6761", done.metric?.state()?.display)

        val event = RunEvent.decode(RunEvent.encode(done.event(7))) as RunEvent.Criteria
        assertEquals(RunEvent.Progress("\u5df2\u4fdd\u5b58", 36, 36, "\u7b2c 36 \u6761"), event.progress)
        assertTrue(event.complete)
    }

    @Test fun explicitCriteriaCompletionDoesNotRequireAMetric() {
        val parsed = extractDecoded("""<task_progress>{"criteria":["\u5df2\u56de\u7b54\u76ee\u6807"],"complete":true}</task_progress>\u5b8c\u6210""")
        val plan = CompletionPlan().apply(parsed.updates.single())
        assertTrue(plan.complete)
        assertNull(plan.metric)
        assertEquals("\u5b8c\u6210", parsed.text)
    }

    @Test fun invalidConfirmationsAndDuplicatesCannotAdvanceOrRefreshTheChecklist() {
        val events = mutableListOf<RunEvent>()
        val tracker = TaskProgressTracker({ 0L }, events::add)
        fun update(step: Int, json: String) = tracker.accept("<task_progress>$json</task_progress>", step)
        update(1, """{"criteria":["A","B"]}""")
        update(2, """{"confirmed":[{"id":1,"evidence":"observed A"}]}""")
        update(3, """{"confirmed":[{"id":3,"evidence":"out of range"}]}""")
        update(4, """{"confirmed":[{"id":2,"evidence":"  "}]}""")
        update(4, """{"criteria":["B","A"]}""")
        update(5, """{"confirmed":[{"id":1,"evidence":"A again"}]}""")
        assertEquals(3, events.filterIsInstance<RunEvent.State>().count { it.name == "task_progress_invalid" })
        assertEquals(2, events.filterIsInstance<RunEvent.Criteria>().size)
        assertEquals(GoalChecklist(listOf("A", "B"), setOf(1), true), tracker.state(5)?.goals)
        update(6, """{"confirmed":[{"id":2,"evidence":"observed B"}]}""")
        assertEquals(GoalChecklist(listOf("A", "B"), setOf(1, 2), false), tracker.state(10)?.goals)
        assertNull(tracker.pending(10))
        val saved = RunEvent.decode(RunEvent.encode(events.last())) as RunEvent.Criteria
        assertEquals(setOf(1, 2), saved.confirmedIds)
    }

    @Test fun subquantityForSingleGoalDoesNotFinishTheTask() {
        val tracker = TaskProgressTracker({ 0L }) {}
        tracker.accept("""<task_progress>{"criteria":["\u603b\u7ed3\u4e94\u7bc7\u7b14\u8bb0"],"metric":{"name":"\u5df2\u8bfb","scope":"part","done":4,"total":5}}</task_progress>""", 1)
        tracker.accept("""<task_progress>{"metric":{"done":5}}</task_progress>""", 2)
        assertFalse(tracker.plan.complete)
        tracker.accept("""\u603b\u7ed3\u597d\u4e86<task_progress>{"confirmed":[{"id":1,"evidence":"\u5df2\u7ed9\u51fa\u4e09\u70b9\u5c0f\u7ed3"}]}</task_progress>""", 3)
        assertTrue(tracker.plan.complete)
    }

    @Test fun malformedProgressIsRemovedAndReportedWithoutBreakingTheReply() {
        val parsed = extractDecoded("""<task_progress>{"metric":{"done":-1}}</task_progress>\u7ee7\u7eed""")
        assertEquals("\u7ee7\u7eed", parsed.text)
        assertTrue(parsed.updates.isEmpty())
        assertTrue(parsed.errors.isNotEmpty())
        assertFalse(CompletionPlan().complete)
    }

    @Test fun incompleteProgressIsHiddenFromStreamingAndReportedAtTheEnd() {
        assertEquals("\u4fdd\u5b58", CompletionPlanBlock.visible("\u4fdd\u5b58<task_pro"))
        assertEquals("\u4fdd\u5b58", CompletionPlanBlock.visible("\u4fdd\u5b58<task_progress>{\"done\":"))
        assertEquals("\u524d\u540e", CompletionPlanBlock.visible("\u524d<task_progress>{\"done\":1}</task_progress>\u540e"))
        val parsed = extractDecoded("\u7ee7\u7eed<task_progress>{\"done\":")
        assertEquals("\u7ee7\u7eed", parsed.text)
        assertTrue(parsed.errors.any { "unclosed" in it })
    }

    @Test fun onlyRealNewDataResetsTheStreak() {
        val tracker = NewDataTracker()
        fun seen(text: String, verb: Verb = Verb.Observe) = tracker.after(verb, exec(text))
        assertFalse(seen("\u7b2c 1 \u6761"))
        assertFalse(seen("\u7b2c 1 \u6761"))
        assertEquals(1, tracker.stale)
        assertFalse(seen("\u7b2c 1 \u6761", Verb.Tap)) // \u975e\u91c7\u96c6\u8c03\u7528\u65e2\u4e0d\u6e05\u96f6\u4e5f\u4e0d\u9012\u589e
        assertEquals(1, tracker.stale)
        assertFalse(seen("\u7b2c 2 \u6761", Verb.Scroll))
        assertEquals(0, tracker.stale)
        assertFalse(seen("\u7b2c 2 \u6761", Verb.Scroll))
        assertFalse(seen("\u7b2c 2 \u6761", Verb.Scroll))
        assertTrue(seen("\u7b2c 2 \u6761", Verb.Scroll))
        assertEquals(NewDataTracker.LIMIT, tracker.stale)
    }

    @Test fun overlappingScreensWithAnyNewContentAreProgress() {
        val tracker = NewDataTracker()
        assertFalse(tracker.after(Verb.Scroll, exec("\u65e7\u6761\u76ee\n\u65b0\u6761\u76ee 1")))
        assertFalse(tracker.after(Verb.Scroll, exec("\u65b0\u6761\u76ee 1\n\u65b0\u6761\u76ee 2")))
        assertEquals(0, tracker.stale)
    }

    private fun exec(text: String) = ToolExecution(
        buildJsonObject { put("ok", true) },
        observations = listOf(Observation(ObsKind.Read, text, place = Place.app("example.app"))),
    )
}
