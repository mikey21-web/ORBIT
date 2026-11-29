package com.orbit.assistant.core.agent

import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** \u6298\u53e0\u6458\u8981\u7684\u8fb9\u754c:\u4e8b\u5b9e\u53bb\u91cd\u3001\u8fdb\u5c55\u53ea\u7559\u6700\u8fd1\u51e0\u884c\u3001\u7ed3\u5c40\u79cd\u7c7b\u4e0d\u8d8a\u4e0a\u9650\u3002 */
class StepSummaryTest {
    private val result = buildJsonObject {
        put("currentApp", "com.tencent.mm")
        put("url", "https://a.example/")
        put("path", "/tmp/x")
    }

    @Test fun picksUpFactsFromToolResults() {
        val s = StepSummary("goal").next("step 1 → done", listOf(result), "plan")
        assertEquals("goal", s.goal)
        assertEquals(listOf("com.tencent.mm"), s.facts["apps visited"])
        assertEquals(listOf("https://a.example/"), s.facts["pages opened"])
        assertEquals(listOf("/tmp/x"), s.facts["files read or written"])
        assertEquals("plan", s.intent)
    }

    @Test fun repeatedFactsMoveToTheEndAndStayCapped() {
        var s = StepSummary("g")
        for (pkg in listOf("a", "b", "a", "c", "d", "e")) {
            s = s.next("x → done", listOf(buildJsonObject { put("currentApp", pkg) }), null)
        }
        assertEquals(listOf("b", "a", "c", "d", "e").takeLast(4), s.facts["apps visited"])
        assertEquals(4, s.facts["apps visited"]!!.size)
    }

    @Test fun earlierOutcomesNeverExceedTheKindCap() {
        var s = StepSummary("g")
        repeat(25) { i -> s = s.next("step $i → kind${i % 8}", emptyList(), null) }
        assertEquals(15, s.progress.size)
        assertEquals(10, s.earlier.values.sum())
        assertTrue("earlier kinds were ${s.earlier.size}: ${s.earlier}", s.earlier.size <= 5)
    }

    @Test fun aFewDistinctOutcomesAreKeptByName() {
        var s = StepSummary("g")
        repeat(25) { i -> s = s.next("step $i → kind${i % 2}", emptyList(), null) }
        assertEquals(2, s.earlier.size)
        assertEquals(10, s.earlier.values.sum())
    }

    @Test fun clipsLongValuesAndKeepsTheLastStatedIntent() {
        val long = "x".repeat(150)
        val s = StepSummary("g").next("step → done", listOf(buildJsonObject { put("currentApp", long) }), long)
        assertEquals(101, s.facts["apps visited"]!!.single().length)
        assertEquals(101, s.intent!!.length)
        val kept = s.next("step → done", emptyList(), "")
        assertEquals(s.intent, kept.intent)
    }

    @Test fun renderListsGoalFactsProgressAndIntent() {
        val text = StepSummary("goal").next("step 1 → done", listOf(result), "plan").render("HEADER")
        assertTrue(text.startsWith("HEADER\n"))
        assertTrue("Goal: goal" in text)
        assertTrue("apps visited: com.tencent.mm" in text)
        assertTrue("- step 1 → done" in text)
        assertTrue("last stated plan before folding: plan" in text)
    }
}
