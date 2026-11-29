package com.orbit.assistant.core.screen.uistate

import org.junit.Assert.assertEquals
import org.junit.Test

class HantTest {
    // \u4e24\u4e32\u9010\u5b57\u914d\u5bf9:\u957f\u5ea6\u4e0d\u7b49\u4f1a\u6084\u6084\u622a\u65ad\u3001\u6574\u5f20\u8868\u9519\u4f4d;\u4e00\u4e2a\u7e41\u4f53\u5b57\u53ea\u80fd\u5bf9\u4e00\u4e2a\u7b80\u4f53\u5b57
    @Test fun tableLinesUp() {
        assertEquals(Hant.TRADITIONAL.length, Hant.SIMPLIFIED.length)
        assertEquals(Hant.TRADITIONAL.length, Hant.TRADITIONAL.toSet().size)
        assertEquals("", Hant.TRADITIONAL.filter { it in Hant.SIMPLIFIED })
    }

    @Test fun foldsWordsToSimplified() {
        assertEquals("\u6ce8\u9500\u8d26\u6237", Hant.fold("\u8a3b\u92b7\u5e33\u6237"))
        assertEquals("\u56de\u590d", Hant.fold("\u56de\u8986"))
        assertEquals("\u53d1\u5e03", Hant.fold("\u767c\u4f48"))
        assertEquals("\u8054\u7cfb\u5bf9\u65b9", Hant.fold("\u806f\u7e6b\u5c0d\u65b9"))
        assertEquals("\u5df2\u7ecf\u7b80\u4f53", Hant.fold("\u5df2\u7ecf\u7b80\u4f53"))
    }
}
