package com.orbit.assistant.core.action

import com.orbit.assistant.core.assembly.toolDispatcher
import com.orbit.assistant.core.safety.guard.OperationGuards
import com.orbit.assistant.core.model.Part
import com.orbit.assistant.core.run.record.RunEvent
import com.orbit.assistant.core.run.record.RunSink
import com.orbit.assistant.core.tool.FakeScreen
import com.orbit.assistant.core.tool.execute
import com.orbit.assistant.core.screen.uistate.ActionResult
import com.orbit.assistant.core.screen.uistate.ScreenPort
import com.orbit.assistant.core.screen.uistate.ScreenSnapshot
import com.orbit.assistant.core.screen.uistate.UiElement
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** \u5bf9\u5916\u52a8\u4f5c\u4e4b\u95f4\u7684\u95f4\u9694:\u7b2c\u4e00\u6b21\u4e0d\u7b49\u3001\u9694\u591f\u4e86\u4e0d\u7b49\u3001\u522b\u7684\u7f51\u7ad9\u5404\u7b97\u5404\u7684,\u95f4\u9694\u6709\u4e0a\u4e0b\u9650\u4e14\u968f\u6b21\u6570\u53d8\u957f;\u6267\u884c\u5165\u53e3\u7167\u5b83\u7b49,\u7b49\u7684\u65f6\u95f4\u8bb0\u6210\u7b49\u5f85\u3002 */
class OutwardPacingTest {
    private val limits = OutwardPacing.Limits()

    @Test fun firstActionOnASiteDoesNotWait() {
        val p = OutwardPacing.human(Random(1))
        assertEquals(0, p.waitBefore("example.com", 0))
        p.noteDone("example.com", 0)
        assertEquals(0, p.waitBefore("other.com", 10))
        assertEquals(0, OutwardPacing.Off.also { it.noteDone("example.com", 0) }.waitBefore("example.com", 1))
    }

    @Test fun gapIsWithinTheFirstRangeAndCountsElapsedTime() {
        repeat(50) { seed ->
            val p = OutwardPacing.human(Random(seed))
            p.noteDone("example.com", 1_000)
            val gap = p.waitBefore("example.com", 1_000)
            assertTrue("$gap", gap in limits.firstGapMs)
            // \u4e2d\u95f4\u8bfb\u9875\u9762\u3001\u60f3\u4e0b\u4e00\u6b65\u82b1\u6389\u7684\u65f6\u95f4\u7b97\u5728\u95f4\u9694\u91cc
            assertEquals(gap - 3_000, p.waitBefore("example.com", 4_000))
            assertEquals(0, p.waitBefore("example.com", 1_000 + gap))
        }
    }

    @Test fun gapGrowsWithCountAndNeverPassesTheCap() {
        val p = OutwardPacing.human(Random(3))
        var t = 0L
        for (n in 1..40) {
            p.noteDone("example.com", t)
            val gap = p.waitBefore("example.com", t)
            val lo = (limits.firstGapMs.first + (n - 1) * limits.perActionMs.first).coerceAtMost(limits.maxGapMs)
            assertTrue("action $n: $gap", gap in lo..limits.maxGapMs)
            t += gap
        }
    }

    @Test fun oldActionsFallOutOfTheWindow() {
        val p = OutwardPacing.human(Random(5), OutwardPacing.Limits(windowMs = 60_000))
        p.noteDone("example.com", 0)
        assertEquals(0, p.waitBefore("example.com", 61_000))
    }

    @Test fun sitesAreRegistrableDomainsOnTheWebAndPackagesOnThePhone() {
        assertEquals("example.com", OutwardPacing.siteOf("www.example.com", web = true))
        assertEquals("example.com", OutwardPacing.siteOf("m.example.com", web = true))
        assertEquals("com.chat.app", OutwardPacing.siteOf("com.chat.app", web = false))
        assertEquals(null, OutwardPacing.siteOf(null, web = false))
    }

    /** \u4e00\u5c4f:\u4e00\u4e2a\u300c\u7acb\u5373\u6c9f\u901a\u300d\u3001\u4e00\u4e2a\u666e\u901a\u6309\u94ae;\u8bb0\u4e0b\u70b9\u4e86\u4ec0\u4e48\u3002 */
    private class GreetPage : ScreenPort by FakeScreen() {
        val taps = mutableListOf<String>()
        private val shown = listOf(
            UiElement("@e1", "button", "\u7acb\u5373\u6c9f\u901a", 900, 300, listOf(800, 100, 999, 160), null, true, false, false),
            UiElement("@e2", "button", "\u4e0b\u4e00\u4e2a", 900, 1300, listOf(800, 500, 999, 560), null, true, false, false),
        )
        override suspend fun snapshot() = ScreenSnapshot("s1", "com.jobs", shown, 1080, 2400)
        override suspend fun peek() = snapshot()
        override suspend fun tapRef(ref: String, snapshotId: String) = ActionResult.Ok(changed = true).also { taps += ref }
    }

    // \u81ea\u4e3b\u6267\u884c\u65f6\u4e5f\u7167\u5224\u5b9a\u9694\u5f00:\u7b2c\u4e8c\u6b21\u300c\u7acb\u5373\u6c9f\u901a\u300d\u524d\u7b49\u591f\u95f4\u9694,\u8bb0\u6210\u8fd9\u6b21\u8c03\u7528\u7684\u7b49\u5f85,\u4e0d\u7b97\u8fdb\u64cd\u4f5c\u7528\u65f6;\u666e\u901a\u70b9\u51fb\u4e0d\u7b49
    @Test fun executorWaitsBetweenOutwardTapsAndRecordsTheWait() = runTest {
        val events = mutableListOf<RunEvent>()
        val sink = object : RunSink { override fun event(e: RunEvent) { events += e } }
        val screen = GreetPage()
        val tools = toolDispatcher(screen)
        tools.execute(Part.ToolCall("o", "phone_observe", "{}"))
        val pacing = OutwardPacing.human(Random(9))
        val executor = ActionExecutor(tools, OperationGuards(), null, gate = {}, recorder = ActionRecorder(sink, { currentTime }), autonomous = true, pacing = pacing)
        suspend fun tap(id: String, ref: String) = executor.run(Part.ToolCall(id, "phone_tap", """{"ref":"$ref","snapshotId":"s1"}"""), Origin.Model(1))
        tap("c1", "@e1")
        val gap = pacing.waitBefore("com.jobs", currentTime)
        assertTrue("$gap", gap in limits.firstGapMs)
        val before = currentTime
        tap("c2", "@e2")
        val spent = currentTime - before
        tap("c3", "@e1")
        assertEquals(listOf("@e1", "@e2", "@e1"), screen.taps)
        val results = events.filterIsInstance<RunEvent.ToolResult>().associateBy { it.callId }
        assertEquals(0L, results.getValue("c1").waitMs)
        assertEquals(0L, results.getValue("c2").waitMs)
        // \u666e\u901a\u70b9\u51fb\u82b1\u6389\u7684\u65f6\u95f4\u7b97\u5728\u95f4\u9694\u91cc,\u53ea\u8865\u4e0d\u591f\u7684\u90e8\u5206
        assertEquals(gap - spent, results.getValue("c3").waitMs)
        assertTrue(results.getValue("c3").durationMs < results.getValue("c3").waitMs)
        // \u6d3b\u52a8\u4e0a\u6807\u51fa\u54ea\u51e0\u6b21\u662f\u5bf9\u5916\u52a8\u4f5c:\u505c\u6b62\u540e\u4ea4\u4ee3\u65f6\u6309\u5b83\u6570\u53d1\u51fa\u4e86\u51e0\u6b21
        val outward = events.filterIsInstance<RunEvent.Activity>().associate { it.callId to it.outward }
        assertEquals(mapOf("c1" to true, "c2" to false, "c3" to true), outward)
    }
}
