package com.orbit.assistant.core.screen.map

import com.orbit.assistant.core.run.record.RunEvent
import com.orbit.assistant.core.learn.replay.Anchors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenMapMergeGateTest {
    private fun at(beforePkg: String?, before: List<String>, afterPkg: String?, after: List<String>) = RunEvent.ActionTarget(
        atMs = 0, step = 1, tool = "tap", argsJson = "{}", target = null,
        before = Anchors(beforePkg, before), after = Anchors(afterPkg, after), effective = true,
    )

    private fun graph(app: String) = ScreenGraph(app, mapOf(
        "x" to ScreenNode(id = "x", app = app, anchors = mapOf("\u5b57" to 1)),
    ))

    @Test fun wrongMergeDetectsSameStructureWithDifferentLabels() {
        val a = ScreenNode(id = "A", app = "x", anchors = mapOf("\u9996\u9875" to 1, "\u8bbe\u7f6e" to 1))
        val b = ScreenNode(id = "B", app = "x", anchors = mapOf("\u9996\u9875" to 1, "\u8bbe\u7f6e" to 1))
        val pairs = ScreenMapMergeGate.wrongMerge(listOf(a, b), mapOf("A" to "\u7532", "B" to "\u4e59"))
        assertTrue(pairs.isNotEmpty())
        // B \u88ab\u8ba4\u6210\u4e86 A
        assertEquals("A", pairs.first().second)
    }

    @Test fun wrongMergeEmptyWhenLabelsMissing() {
        val a = ScreenNode(id = "A", app = "x", anchors = mapOf("\u9996\u9875" to 1, "\u8bbe\u7f6e" to 1))
        val b = ScreenNode(id = "B", app = "x", anchors = mapOf("\u9996\u9875" to 1, "\u8bbe\u7f6e" to 1))
        assertTrue(ScreenMapMergeGate.wrongMerge(listOf(a, b), emptyMap()).isEmpty())
    }

    @Test fun wrongMergeEmptyWhenScreensResolveToThemselves() {
        val a = ScreenNode(id = "A", app = "x", anchors = mapOf("\u9996\u9875" to 1))
        val b = ScreenNode(id = "B", app = "x", anchors = mapOf("\u8bbe\u7f6e" to 1))
        assertTrue(ScreenMapMergeGate.wrongMerge(listOf(a, b), mapOf("A" to "\u7532", "B" to "\u4e59")).isEmpty())
    }

    @Test fun wrongOwnerDetectsSameScreenUnderTwoApps() {
        val events = listOf(
            at("com.a", listOf("\u9996\u9875"), "com.a", listOf("\u8bbe\u7f6e")),
            at("com.b", listOf("\u9996\u9875"), "com.b", listOf("\u8be6\u60c5")),
        )
        val graphs = mapOf("com.a" to graph("com.a"), "com.b" to graph("com.b"))
        assertEquals(listOf("\u9996\u9875"), ScreenMapMergeGate.wrongOwner(events, graphs))
    }

    @Test fun wrongOwnerEmptyWhenScreensWellOwned() {
        val events = listOf(
            at("com.a", listOf("\u9996\u9875"), "com.a", listOf("\u8bbe\u7f6e")),
            at("com.b", listOf("\u6211\u7684"), "com.b", listOf("\u8be6\u60c5")),
        )
        val graphs = mapOf("com.a" to graph("com.a"), "com.b" to graph("com.b"))
        assertTrue(ScreenMapMergeGate.wrongOwner(events, graphs).isEmpty())
    }

    @Test fun wrongOwnerAllowsNullPackageAndNoGraph() {
        // \u5f52 system/unknown(null \u5305\u540d)\u5141\u8bb8;\u6ca1\u56fe\u7684\u5305\u540d\u4e5f\u4e0d\u5224
        val events = listOf(
            at(null, listOf("\u9996\u9875"), "com.a", listOf("\u8bbe\u7f6e")),
            at("com.noGraph", listOf("\u9996\u9875"), "com.noGraph", listOf("\u8bbe\u7f6e")),
        )
        val graphs = mapOf("com.a" to graph("com.a"))
        assertTrue(ScreenMapMergeGate.wrongOwner(events, graphs).isEmpty())
    }
}
