package com.orbit.assistant.core.screen.map

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenMapRenderTest {
    private fun graph(): ScreenGraph {
        val a = ScreenNode(id = "A", app = "x", anchors = mapOf("\u4e3b\u9875" to 1, "\u8bbe\u7f6e" to 1),
            transitions = mapOf("a-b" to Transition("tap", "\u8bbe\u7f6e", TransitionEffect.NAVIGATED, "B", 1)))
        val b = ScreenNode(id = "B", app = "x", anchors = mapOf("\u5173\u4e8e\u672c\u673a" to 1))
        return ScreenGraph("x", mapOf("A" to a, "B" to b))
    }

    @Test fun renderPositionShowsCurrentScreen() {
        assertEquals("You are on the \"\u4e3b\u9875\u3001\u8bbe\u7f6e\" screen", ScreenMapRender.renderPosition(graph(), "A"))
    }

    @Test fun renderPositionUnknownIsEmpty() {
        assertEquals("", ScreenMapRender.renderPosition(graph(), null))
        assertEquals("", ScreenMapRender.renderPosition(graph(), "\u4e0d\u5b58\u5728\u7684\u5c4f"))
    }

    @Test fun renderMapListsScreensAndOutgoingEdges() {
        val s = ScreenMapRender.renderMap(graph(), "A")
        assertTrue(s.contains("screens (2)"))
        assertTrue(s.contains("\u4e3b\u9875\u3001\u8bbe\u7f6e"))
        assertTrue(s.contains("\u5173\u4e8e\u672c\u673a"))
        assertTrue(s.contains("Now on the \"\u4e3b\u9875\u3001\u8bbe\u7f6e\" screen"))
        assertTrue(s.contains("Tap \"\u8bbe\u7f6e\" → \u5173\u4e8e\u672c\u673a"))
    }

    @Test fun renderMapTruncatesToMaxChars() {
        assertTrue(ScreenMapRender.renderMap(graph(), "A", maxChars = 20).length <= 20)
    }

    @Test fun renderMapTruncatesScreenListToMaxScreens() {
        val nodes = (1..15).associate { i ->
            val id = "s$i"
            id to ScreenNode(id = id, app = "x", anchors = mapOf("\u9875${i.toString().padStart(2, '0')}" to 1))
        }
        val g = ScreenGraph("x", nodes)
        val s = ScreenMapRender.renderMap(g, "s1", maxScreens = 12)
        assertTrue(s.contains("screens (15)")) // \u603b\u6570\u4ecd\u62a5 15
        assertFalse(s.contains("\u987515")) // \u4f46\u6e05\u5355\u622a\u5230 12\uff0c\u7b2c 15 \u4e2a\u4e0d\u5728
    }

    @Test fun renderMapEmptyGraphIsEmpty() {
        assertEquals("", ScreenMapRender.renderMap(ScreenGraph("x", emptyMap()), null))
    }

    @Test fun renderMapForRecognizesCurrentScreen() {
        val s = ScreenMapRender.renderMapFor(graph(), setOf("\u4e3b\u9875", "\u8bbe\u7f6e"))
        assertTrue(s!!.contains("Now on the \"\u4e3b\u9875\u3001\u8bbe\u7f6e\" screen"))
        assertTrue(s.contains("Tap \"\u8bbe\u7f6e\" → \u5173\u4e8e\u672c\u673a"))
    }

    @Test fun renderMapForUnrecognizedGivesListOnly() {
        val s = ScreenMapRender.renderMapFor(graph(), setOf("\u522b\u7684\u5b57"))
        assertTrue(s!!.contains("screens (2)"))
        assertFalse(s.contains("Now on the"))
    }

    @Test fun renderMapForNullGraphIsNull() {
        assertEquals(null, ScreenMapRender.renderMapFor(null, setOf("\u4e3b\u9875")))
        assertEquals(null, ScreenMapRender.renderMapFor(ScreenGraph("x", emptyMap()), setOf("\u4e3b\u9875")))
    }

    @Test fun renderMapForUnreadScreenIsNull() {
        assertEquals(null, ScreenMapRender.renderMapFor(graph(), null))
    }
}
