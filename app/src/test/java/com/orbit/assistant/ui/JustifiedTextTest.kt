package com.orbit.assistant.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/** \u4e2d\u6587\u4e24\u7aef\u5bf9\u9f50\u53ea\u5728\u5b57\u4e0e\u5b57\u4e4b\u95f4\u644a\u95f4\u8ddd,\u51b3\u5b9a\u300c\u54ea\u91cc\u80fd\u644a\u300d\u7684\u662f [cjkGapRanges]\u3002 */
class JustifiedTextTest {
    private fun ranges(text: String) = cjkGapRanges(text, 0, text.length)

    @Test
    fun gapsBetweenHanCharacters() {
        // \u56db\u4e2a\u5b57\u4e4b\u95f4\u6709 3 \u4e2a\u76f8\u90bb\u5b57\u5bf9
        assertEquals(listOf(0..0, 1..1, 2..2), ranges("\u4e2d\u6587\u5b57\u6570"))
    }

    @Test
    fun noGapsAroundPunctuation() {
        // \u300c\uff0c\u300d\u4e24\u4fa7\u4e0d\u644a:\u4e2d\u6587\u6807\u70b9\u81ea\u5e26\u5168\u89d2\u7a7a\u9699,\u518d\u62c9\u5c31\u6563\u4e86
        assertEquals(listOf(0..0), ranges("\u4e2d\u6587\uff0c\u5b57"))
    }

    @Test
    fun noGapsAroundLatinAndDigits() {
        assertEquals(emptyList<IntRange>(), ranges("App123"))
        // \u6c49\u5b57\u4e0e\u82f1\u6587\u76f8\u90bb\u5904\u4e5f\u4e0d\u644a,\u82f1\u6587\u5355\u8bcd\u5185\u90e8\u66f4\u4e0d\u80fd\u88ab\u62c9\u5f00
        assertEquals(emptyList<IntRange>(), ranges("\u8bfbPDF"))
        assertEquals(listOf(1..1), ranges("a\u4e2d\u6587b"))
    }

    @Test
    fun kanaCounted() {
        assertEquals(listOf(0..0, 1..1, 2..2), ranges("かなカナ"))
    }

    @Test
    fun surrogatePairsStayWhole() {
        // \u6269\u5c55 B \u533a\u7684\u5b57\u662f\u4ee3\u7406\u5bf9,\u533a\u95f4\u4e0d\u80fd\u5288\u5f00
        val text = "\u20000\u20001" // \u20000\u20001
        assertEquals(listOf(0..1), ranges(text))
    }

    @Test
    fun clampedToLineWindow() {
        val text = "\u4e00\u4e8c\u4e09\u56db\u4e94"
        assertEquals(listOf(1..1, 2..2), cjkGapRanges(text, 1, 4))
    }
}
