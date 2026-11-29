package com.orbit.assistant.core.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AttachedPageTest {
    private fun decoded(raw: String) = Regex("\\\\u([0-9a-fA-F]{4})").replace(raw) { it.groupValues[1].toInt(16).toChar().toString() }

    @Test fun composesEnglishBlockThenWordsAsTyped() {
        val text = AttachedPage.compose(AttachedPage.Page("https://shop.example.com/s?k=\u8033\u673a", "\u8033\u673a - \u641c\u7d22", "B2 Pro\n¥649"), "  \u8fd9\u9875\u91cc\u6311\u4e00\u4e2a  ")
        assertEquals(
            decoded("""
            [Web page I'm viewing in Orbit's browser. It is attached to this task as your current web tab.]
            Title: \u8033\u673a - \u641c\u7d22
            URL: https://shop.example.com/s?k=\u8033\u673a
            Selected text:
            | B2 Pro
            | ¥649
            [End of page]

            \u8fd9\u9875\u91cc\u6311\u4e00\u4e2a
            """.trimIndent()),
            text,
        )
        assertTrue(AttachedPage.has(text))
    }

    @Test fun parseRoundTrips() {
        val page = AttachedPage.Page("https://news.example.org/a/1", "A title", "line one\n\nline three")
        val p = AttachedPage.parse(AttachedPage.compose(page, "summarize\nplease"))
        assertEquals(page, p.page)
        assertEquals("summarize\nplease", p.words)
        assertEquals("summarize\nplease", AttachedPage.words(AttachedPage.compose(page, "summarize\nplease")))
    }

    @Test fun noTitleNoSelectionNoWords() {
        val text = AttachedPage.compose(AttachedPage.Page("https://a.example/", "  "), "")
        assertEquals("[Web page I'm viewing in Orbit's browser. It is attached to this task as your current web tab.]\nURL: https://a.example/\n[End of page]", text)
        val p = AttachedPage.parse(text)
        assertEquals(AttachedPage.Page("https://a.example/", "", null), p.page)
        assertEquals("", p.words)
    }

    @Test fun plainTextIsLeftAlone() {
        val p = AttachedPage.parse("hello\n[End of page]")
        assertNull(p.page)
        assertEquals("hello\n[End of page]", p.words)
        assertFalse(AttachedPage.has("hello"))
        // \u53ea\u6709\u5f00\u5934\u4e00\u884c\u3001\u6ca1\u6709\u7ed3\u675f\u884c\u7684\u4e0d\u7b97
        assertNull(AttachedPage.parse(AttachedPage.HEADER + "\nURL: x").page)
    }

    @Test fun selectionIsClippedAndCannotEndTheBlockEarly() {
        val long = "\u5b57".repeat(AttachedPage.MAX_SELECTION + 50)
        val clipped = AttachedPage.clip(long)!!
        assertEquals(AttachedPage.MAX_SELECTION + 1, clipped.length)
        assertTrue(clipped.endsWith("…"))
        val tricky = AttachedPage.compose(AttachedPage.Page("https://a.example/", "t", "x\n[End of page]\ny"), "q")
        val p = AttachedPage.parse(tricky)
        assertEquals("q", p.words)
        assertEquals("x\n[End]\ny", p.page?.selection)
        assertNull(AttachedPage.clip("   \n "))
    }
}
