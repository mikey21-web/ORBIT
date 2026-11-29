package com.orbit.assistant.core.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** \u641c\u7d22\u6458\u8981\u622a\u5230 600 \u4e2a\u7801\u70b9,\u4e0d\u80fd\u7559\u4e0b\u534a\u4e2a\u4ee3\u7406\u5bf9\u3002 */
class SearchSnippetClipTest {
    @Test fun blankUrlsAreDropped() {
        assertNull(SearchHttp.hit("t", "  ", "s"))
    }

    @Test fun longSnippetsAreClippedWithoutSplittingASurrogatePair() {
        // \u5f00\u5934\u4e00\u4e2a ASCII \u5b57\u7b26\u8ba9\u7b2c 600 \u4e2a char \u6b63\u597d\u843d\u5728\u67d0\u4e2a emoji \u7684\u9ad8\u4ee3\u7406\u4e0a
        val text = SearchHttp.hit("t", "https://example.com", "x" + "😀".repeat(700))!!.snippet
        assertTrue(text.endsWith("…"))
        val body = text.removeSuffix("…")
        assertEquals(600, body.codePointCount(0, body.length))
        assertFalse("must not end with a lone high surrogate", body.last().isHighSurrogate())
        assertEquals("clipped snippet must be valid Unicode", body,
            String(body.toByteArray(Charsets.UTF_8), Charsets.UTF_8))
    }

    @Test fun shortSnippetsAreOnlyTrimmed() {
        assertEquals("hello", SearchHttp.hit("t", "https://example.com", "  hello  ")!!.snippet)
        assertEquals("😀😀", SearchHttp.hit("t", "https://example.com", "😀😀")!!.snippet)
    }
}
