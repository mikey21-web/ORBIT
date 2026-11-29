package com.orbit.assistant.core.screen.map

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenRecognizerTest {
    private fun node(id: String, vararg anchors: String) = ScreenNode(id = id, app = "com.example.app", anchors = anchors.associateWith { 1 })

    @Test fun fullMatchRecognizesScreen() {
        val n = node("a", "\u5173\u4e8e\u672c\u673a", "\u8bbe\u7f6e", "\u66f4\u591a")
        val r = ScreenRecognizer.identify(setOf("\u5173\u4e8e\u672c\u673a", "\u8bbe\u7f6e", "\u66f4\u591a"), listOf(n))
        assertNotNull(r)
        assertEquals("a", r!!.id)
        assertEquals(setOf("\u5173\u4e8e\u672c\u673a", "\u8bbe\u7f6e", "\u66f4\u591a"), r.matched)
        assertEquals(1.0, r.confidence, 1e-9)
    }

    @Test fun missingOneAnchorStillRecognizes() {
        // \u4e00\u9875\u4e24\u79cd\u7ed3\u6784\u7684\u300c\u7f3a banner\u300d\uff1a\u5c11\u4e00\u4e2a\u9aa8\u67b6\u951a\u70b9\u4ecd\u8ba4\u5bf9\uff08\u8986\u76d6\u7387 < 1.0 \u5bb9\u5fcd\uff09
        val n = node("a", "\u5173\u4e8e\u672c\u673a", "\u8bbe\u7f6e", "\u66f4\u591a")
        val r = ScreenRecognizer.identify(setOf("\u5173\u4e8e\u672c\u673a", "\u8bbe\u7f6e"), listOf(n))
        assertNotNull(r)
        assertEquals("a", r!!.id)
        assertEquals(setOf("\u5173\u4e8e\u672c\u673a", "\u8bbe\u7f6e"), r.matched)
        assertTrue(r.confidence >= 0.5)
    }

    @Test fun commonWordAcrossScreensDoesNotMergeThem() {
        // \u300c\u786e\u5b9a\u300d\u5728\u4e24\u5c4f\u90fd\u51fa\u73b0\uff1a\u53ea\u770b\u5230\u8fd9\u4e2a\u901a\u7528\u5b57\uff0c\u7a00\u6709\u5ea6\u628a\u7f6e\u4fe1\u5ea6\u538b\u5230\u9608\u503c\u4e0b\uff0c\u4e0d\u8ba4\u6210\u4efb\u4f55\u4e00\u5c4f
        val a = node("a", "\u4fdd\u5b58", "\u786e\u5b9a")
        val b = node("b", "\u53d6\u6d88", "\u786e\u5b9a")
        assertNull(ScreenRecognizer.identify(setOf("\u786e\u5b9a"), listOf(a, b)))
    }

    @Test fun rarityDisambiguatesWhenUniqueAnchorAlsoPresent() {
        // \u901a\u7528\u5b57 + \u53ea\u5c5e\u4e8e A \u7684\u300c\u4fdd\u5b58\u300d→ \u8ba4 A\uff0c\u4e0d\u8ba4 B
        val a = node("a", "\u4fdd\u5b58", "\u786e\u5b9a")
        val b = node("b", "\u53d6\u6d88", "\u786e\u5b9a")
        val r = ScreenRecognizer.identify(setOf("\u786e\u5b9a", "\u4fdd\u5b58"), listOf(a, b))
        assertNotNull(r)
        assertEquals("a", r!!.id)
    }

    @Test fun screenNotInGraphReturnsNull() {
        val n = node("a", "\u5173\u4e8e\u672c\u673a", "\u8bbe\u7f6e")
        assertNull(ScreenRecognizer.identify(setOf("\u67d0\u4e2a\u5168\u65b0\u754c\u9762\u7684\u6807\u9898"), listOf(n)))
    }

    @Test fun onlyFuzzyAnchorsReturnsNull() {
        // \u4e24\u5c4f\u5171\u4eab\u300c\u786e\u5b9a\u300d\u300c\u8fd4\u56de\u300d\uff0c\u53ea\u770b\u5230\u8fd9\u4e9b\u6a21\u7cca\u5b57 → \u4f4e\u4e8e\u9608\u503c → \u4e0d\u77e5\u9053
        val a = node("a", "\u786e\u5b9a", "\u8fd4\u56de", "\u5173\u4e8e\u672c\u673a")
        val b = node("b", "\u786e\u5b9a", "\u8fd4\u56de", "\u8bbe\u7f6e")
        assertNull(ScreenRecognizer.identify(setOf("\u786e\u5b9a", "\u8fd4\u56de"), listOf(a, b)))
    }
}
