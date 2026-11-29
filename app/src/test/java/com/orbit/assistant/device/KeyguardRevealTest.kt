package com.orbit.assistant.device

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class KeyguardRevealTest {
    private val window = KeyguardReveal.Bounds(0, 0, 1080, 2400)

    private fun b(left: Int, top: Int, right: Int, bottom: Int) = KeyguardReveal.Bounds(left, top, right, bottom)

    @Test fun noCandidatesOrAllTooSmallReturnNull() {
        assertNull(KeyguardReveal.fallbackTarget(emptyList(), window, 0.08f))
        // \u5c0f\u6587\u5b57\u94fe\u63a5(\u53d6\u6d88/\u7d27\u6025\u547c\u53eb)\u9762\u79ef\u4e0d\u5230\u9608\u503c,\u4e0d\u7b97
        val small = listOf(
            KeyguardReveal.Candidate(b(0, 2200, 300, 2300), clickable = true, digit = false),
        )
        assertNull(KeyguardReveal.fallbackTarget(small, window, 0.08f))
    }

    @Test fun digitsAndNonClickableAreExcluded() {
        val candidates = listOf(
            KeyguardReveal.Candidate(b(200, 1600, 880, 2100), clickable = true, digit = true), // \u6570\u5b57\u952e,\u6392\u9664
            KeyguardReveal.Candidate(b(200, 1600, 880, 2100), clickable = false, digit = false), // \u4e0d\u53ef\u70b9,\u6392\u9664
        )
        assertNull(KeyguardReveal.fallbackTarget(candidates, window, 0.08f))
    }

    @Test fun largestLargeClickableNonDigitWins() {
        val small = KeyguardReveal.Candidate(b(0, 2250, 260, 2350), clickable = true, digit = false)
        val fallback = KeyguardReveal.Candidate(b(200, 1600, 880, 2100), clickable = true, digit = false)
        val bigger = KeyguardReveal.Candidate(b(100, 1200, 980, 2000), clickable = true, digit = false)
        assertEquals(bigger.bounds, KeyguardReveal.fallbackTarget(listOf(small, fallback, bigger), window, 0.08f))
    }

    @Test fun candidatesOutsideTheWindowAreIgnored() {
        val outside = KeyguardReveal.Candidate(b(-500, 1600, 100, 2100), clickable = true, digit = false)
        assertNull(KeyguardReveal.fallbackTarget(listOf(outside), window, 0.08f))
    }

    @Test fun centerIsTheMidpoint() {
        assertEquals(540 to 2000, KeyguardReveal.center(b(200, 1800, 880, 2200)))
    }
}
