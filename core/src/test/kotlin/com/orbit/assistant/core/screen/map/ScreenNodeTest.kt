package com.orbit.assistant.core.screen.map

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class ScreenNodeTest {
    @Test fun screenIdIsDeterministicAndStable() {
        val a = ScreenId.of("com.example.app", "\u5173\u4e8e\u672c\u673a|\u8bbe\u7f6e")
        val b = ScreenId.of("com.example.app", "\u5173\u4e8e\u672c\u673a|\u8bbe\u7f6e")
        assertEquals(a, b) // \u540c\u8f93\u5165\u4e24\u6b21\u76f8\u540c
        assertEquals(16, a.length) // 16 hex
        assertNotEquals(ScreenId.of("com.example.app", "\u5173\u4e8e\u672c\u673a|\u8bbe\u7f6e"), ScreenId.of("com.other.app", "\u5173\u4e8e\u672c\u673a|\u8bbe\u7f6e")) // \u4e0d\u540c app
        assertNotEquals(ScreenId.of("com.example.app", "\u5173\u4e8e\u672c\u673a|\u8bbe\u7f6e"), ScreenId.of("com.example.app", "\u5173\u4e8e\u672c\u673a|\u8bbe\u7f6e|\u66f4\u591a")) // \u4e0d\u540c\u7b7e\u540d
        assertEquals(a, ScreenId.of("com.example.app", "\u5173\u4e8e\u672c\u673a|\u8bbe\u7f6e")) // \u7a33\u5b9a\uff0c\u4e0d\u968f\u65f6\u95f4\u53d8
    }

    @Test fun codecRoundTrips() {
        val n = ScreenNode(
            id = ScreenId.of("com.example.app", "\u5173\u4e8e\u672c\u673a|\u8bbe\u7f6e"),
            app = "com.example.app",
            name = "",
            anchors = mapOf("\u5173\u4e8e\u672c\u673a" to 3, "\u8bbe\u7f6e" to 1),
            levels = emptyMap(),
            transitions = mapOf("k" to Transition("click", "\u8bbe\u7f6e", TransitionEffect.NAVIGATED, "abc123", 2, 0)),
            visits = 5,
            status = "confirmed",
        )
        assertEquals(n, ScreenNodeCodec.decode(ScreenNodeCodec.encode(n)))
    }

    @Test fun transitionKeyUsesTupleNotCounters() {
        val a = Transition("click", "\u8bbe\u7f6e", TransitionEffect.NAVIGATED, "target", count = 1, offTrack = 0)
        val b = Transition("click", "\u8bbe\u7f6e", TransitionEffect.NAVIGATED, "target", count = 9, offTrack = 3)
        assertEquals(a.key(), b.key()) // \u540c\u4e00 (\u52a8\u4f5c, \u76ee\u6807, \u6548\u679c, \u5230\u54ea\u5c4f) \u662f\u4e00\u6761\u8fb9\uff0c\u6b21\u6570/\u8dd1\u504f\u53e6\u8ba1
        val c = Transition("click", "\u8fd4\u56de", TransitionEffect.NAVIGATED, "target", count = 1)
        assertNotEquals(a.key(), c.key()) // \u76ee\u6807\u4e0d\u540c\u5219\u4e0d\u540c\u8fb9
    }
}
