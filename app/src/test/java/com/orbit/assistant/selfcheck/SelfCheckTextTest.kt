package com.orbit.assistant.selfcheck

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** \u81ea\u68c0\u8ba4\u9875\u9762\u6587\u5b57:\u8bfb\u5c4f\u7ed9\u7684\u5927\u5c0f\u5199\u3001\u7a7a\u767d\u548c\u9875\u9762\u4e0a\u5199\u7684\u4e0d\u4e00\u6837\u65f6\u7167\u6837\u8ba4\u5f97\u51fa,\u522b\u7684\u6587\u5b57\u4e0d\u8ba4\u9519\u3002 */
class SelfCheckTextTest {
    @Test
    fun buttonTextReadBackInCapitalsStillMatches() {
        assertTrue(SelfCheckText.same("TAP ME", "Tap me"))
        assertTrue(SelfCheckText.same("tap me", "Tap me"))
    }

    @Test
    fun extraOrOddWhitespaceStillMatches() {
        assertTrue(SelfCheckText.same("  Tap  me\n", "Tap me"))
        assertTrue(SelfCheckText.same("Orbit  self-check\tpage", "Orbit self-check page"))
    }

    @Test
    fun differentTextDoesNotMatch() {
        assertFalse(SelfCheckText.same("Tap me now", "Tap me"))
        assertFalse(SelfCheckText.same("Tapme", "Tap me"))
    }

    @Test
    fun nonLatinTextMatchesAsIs() {
        assertTrue(SelfCheckText.same("\u70b9\u6211", "\u70b9\u6211"))
        assertTrue(SelfCheckText.same("НАЖМИ МЕНЯ", "Нажми меня"))
    }

    @Test
    fun containsIgnoresCaseAndWhitespace() {
        assertTrue(SelfCheckText.contains("ORBIT 123", "Orbit 123"))
        assertTrue(SelfCheckText.contains("text  CLICKED 1 here", "Clicked 1"))
        assertFalse(SelfCheckText.contains("Clicked 0", "Clicked 1"))
    }

    @Test
    fun numberedTextIgnoresCaseAndWhitespace() {
        val taps = SelfCheckText.Numbered("Taps: 987654321", "987654321")
        assertTrue(taps.matches("Taps: 0"))
        assertTrue(taps.matches("TAPS:  12"))
        assertFalse(taps.matches("Taps: "))
        assertFalse(taps.matches("Taps: x"))
        assertFalse(taps.matches("Ticks: 3"))
    }

    @Test
    fun numberedTextWithWordsAfterTheNumber() {
        val taps = SelfCheckText.Numbered("\u70b9\u4e86 987654321 \u6b21", "987654321")
        assertTrue(taps.matches("\u70b9\u4e86 3 \u6b21"))
        assertFalse(taps.matches("\u70b9\u4e86 3"))
    }

    @Test
    fun numberedTextMatchesArabicIndicDigits() {
        // \u963f\u62c9\u4f2f\u8bed\u7b49\u8bed\u8a00\u91cc %d \u4f1a\u88ab\u6e32\u67d3\u6210\u963f\u62c9\u4f2f-\u5370\u5ea6\u6570\u5b57,\u8bfb\u5c4f\u62a5\u56de\u7684\u4e5f\u662f\u5b83\u3002
        val taps = SelfCheckText.Numbered("النقرات: ٩٨٧٦٥٤٣٢١", "987654321")
        assertTrue(taps.matches("النقرات: ٠"))
        assertTrue(taps.matches("النقرات: ١٢"))
        assertFalse(taps.matches("النبضة: ٠"))
    }

    @Test
    fun digitsToAsciiNormalizesVariants() {
        assertTrue(SelfCheckText.same("Taps: ٠", "Taps: 0"))
        assertTrue(SelfCheckText.same("Taps: ٩٨٧", "Taps: 987"))
        assertFalse(SelfCheckText.same("Taps: ٠", "Taps: 1"))
    }
}
