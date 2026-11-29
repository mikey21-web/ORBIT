package com.orbit.assistant.core.agent

import com.orbit.assistant.core.assembly.toolDispatcher
import com.orbit.assistant.core.model.ModelReply
import com.orbit.assistant.core.model.Part
import com.orbit.assistant.core.model.StopReason
import com.orbit.assistant.core.run.record.RunEvent
import com.orbit.assistant.core.run.record.RunSink
import com.orbit.assistant.core.testing.answerReply
import com.orbit.assistant.core.testing.assertAnswered
import com.orbit.assistant.core.tool.FakeScreen
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class ProgressToolCallTest {
    private val events = mutableListOf<RunEvent>()
    private val sink = object : RunSink { override fun event(e: RunEvent) { events += e } }
    private val plan = """{"criteria":["\u786e\u8ba4\u5730\u5740","\u9009\u51fa\u5496\u5561\u9986","\u6c47\u603b\u63a8\u8350"]}"""
    private fun report(args: String = plan) = Part.ToolCall("report", "task_progress", args, opaque = "signature")
    private val listApps = Part.ToolCall("apps", "phone_list_apps", "{}")
    private fun turn(vararg parts: Part) = ModelReply(parts.toList(), StopReason.ToolUse, null)
    private fun loop(model: FakeModel, maxSteps: Int = 10) =
        AgentLoop(model, toolDispatcher(FakeScreen()), "BASE", maxSteps = maxSteps, sink = sink)
    private fun results(model: FakeModel, request: Int) =
        model.requests[request].flatMap { it.parts }.filterIsInstance<Part.ToolResult>()

    @Test fun firstCoffeeChecklistAloneIsAcceptedThenTheRealActionRuns() = runTest {
        val model = FakeModel(turn(Part.Text("\u6211\u5148\u5217\u51fa\u4e09\u9879\u76ee\u6807\u3002"), report()), turn(listApps), answerReply("\u5b8c\u6210"))
        assertAnswered("\u5b8c\u6210", loop(model).run("\u67e5\u5496\u5561\u9986"))
        assertEquals(3, model.requests.size)
        val logged = events.filterIsInstance<RunEvent.Criteria>().single()
        assertEquals(listOf("\u786e\u8ba4\u5730\u5740", "\u9009\u51fa\u5496\u5561\u9986", "\u6c47\u603b\u63a8\u8350"), logged.criteria)
        assertFalse(logged.complete)
        assertFalse(results(model, 1).single().isError)
        assertEquals("report", results(model, 1).single().callId)
        assertTrue(model.requests[1].flatMap { it.parts }.contains(report()))
        assertEquals(listOf("phone_list_apps"), events.filterIsInstance<RunEvent.ToolResult>().map { it.tool })
        assertTrue(model.offeredTools.all { "task_progress" !in it })
    }

    @Test fun metadataAndRealCallsReceiveTheirOwnResultsInOriginalOrder() = runTest {
        val other = Part.ToolCall("another", "phone_observe", "{}")
        for (calls in listOf(listOf(report(), listApps, other), listOf(listApps, report(), other))) {
            events.clear()
            val model = FakeModel(turn(*calls.toTypedArray()), answerReply("\u5b8c\u6210"))
            assertAnswered("\u5b8c\u6210", loop(model).run("\u67e5\u5496\u5561\u9986"))
            val returned = results(model, 1)
            assertEquals(calls.map { it.id }, returned.map { it.callId })
            assertEquals(listOf(false, false, true), returned.map { it.isError })
            assertTrue("parallel_tool_call_skipped" in returned.last().content)
            assertEquals(listOf("phone_list_apps"), events.filterIsInstance<RunEvent.ToolResult>().map { it.tool })
            assertEquals(1, events.filterIsInstance<RunEvent.Criteria>().size)
        }
    }

    @Test fun invalidReportsAndUnrelatedUnknownToolsKeepDistinctErrors() = runTest {
        val unknown = Part.ToolCall("bad", "task_progres", "{}")
        val model = FakeModel(turn(report("""{"criteria":"wrong"}"""), unknown), answerReply("\u7ed3\u675f"))
        assertAnswered("\u7ed3\u675f", loop(model).run("\u67e5\u5496\u5561\u9986"))
        val returned = results(model, 1)
        assertTrue(returned.all { it.isError })
        assertTrue("invalid_task_progress" in returned[0].content)
        assertTrue("unknown_tool" in returned[1].content)
        assertTrue(events.none { it is RunEvent.Criteria })
        assertTrue(events.filterIsInstance<RunEvent.State>().any { it.name == "task_progress_invalid" })
    }

    @Test fun tagsInsideArgumentsStayDataAndDuplicateReportsAreIdempotent() = runTest {
        val criterion = "\u6838\u5bf9 </task_progress> \u6807\u7b7e"
        val body = """{"criteria":["$criterion"]}"""
        val model = FakeModel(turn(report(body)), turn(listApps, report(body)), answerReply("\u5b8c\u6210"))
        assertAnswered("\u5b8c\u6210", loop(model).run("\u6838\u5bf9\u6807\u7b7e"))
        assertEquals(listOf(criterion), events.filterIsInstance<RunEvent.Criteria>().single().criteria)
    }

    @Test fun modelCanCorrectAnInvalidReportBeforeActing() = runTest {
        val model = FakeModel(turn(report("""{"metric":{"done":1}}""")), turn(report()), turn(listApps), answerReply("\u5b8c\u6210"))
        assertAnswered("\u5b8c\u6210", loop(model).run("\u67e5\u5496\u5561\u9986"))
        assertTrue(results(model, 1).last().isError)
        assertFalse(results(model, 2).last().isError)
        assertEquals(1, events.filterIsInstance<RunEvent.Criteria>().size)
    }

    @Test fun repeatedReportsWithoutActionStopOnUnlimitedRuns() = runTest {
        val model = FakeModel(turn(report()), repeatLast = true)
        assertTrue(loop(model, AgentLoop.UNLIMITED_STEPS).run("\u67e5\u5496\u5561\u9986") is TaskState.Failed)
        assertEquals(3, model.requests.size)
        assertTrue(events.none { it is RunEvent.ToolResult })
    }

    @Test fun lightModelCannotHideAMainOnlyActionBehindProgress() = runTest {
        val observe = turn(Part.ToolCall("view", "phone_observe", "{}"))
        val main = FakeModel(observe, observe, answerReply("\u5df2\u7ed3\u675f"))
        val light = FakeModel(turn(report(), Part.ToolCall("end", "end_not_done", """{"message":"\u6ca1\u6709\u627e\u5230"}""")))
        val loop = AgentLoop(main, toolDispatcher(FakeScreen()), "BASE", sink = sink,
            flags = SpeedFlags(lightSteps = true), router = ModelRouter(main, light))
        assertAnswered("\u5df2\u7ed3\u675f", loop.run("\u67e5\u5496\u5561\u9986"))
        assertTrue(events.filterIsInstance<RunEvent.State>().any { it.name == "light_to_main" && it.detail == "end_not_done" })
        assertTrue(events.none { it is RunEvent.Criteria || it is RunEvent.ToolResult && it.tool == "end_not_done" })
    }

    @Test fun closeoutKeepsAnswerAndAcceptsMisplacedReport() = runTest {
        val model = FakeModel(turn(listApps), turn(report(), Part.Text("\u7ed3\u679c\u5df2\u6574\u7406")))
        assertAnswered("\u7ed3\u679c\u5df2\u6574\u7406", loop(model, maxSteps = 1).run("\u6574\u7406\u7ed3\u679c"))
        assertEquals(1, events.filterIsInstance<RunEvent.Criteria>().size)
    }
}
