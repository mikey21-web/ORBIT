package com.orbit.assistant.core.cap.phone

import com.orbit.assistant.core.screen.uistate.TextField
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** \u6253\u5b57\u7684\u8282\u594f:\u524d\u7f00\u8d8a\u6765\u8d8a\u957f\u3001\u6700\u540e\u662f\u5168\u6587;\u5b57\u4e0d\u62c6\u5f00;\u4e2d\u65e5\u97e9\u6587\u5b57\u4e00\u4e2a\u8bcd\u4e00\u4e2a\u8bcd\u4e0a\u5c4f;\u957f\u6587\u5206\u6bb5\u4e14\u6709\u603b\u65f6\u957f\u4e0a\u9650;\u5206\u6bb5\u5199\u5165\u4e0d\u6210\u5c31\u9000\u56de\u6574\u6bb5\u5199\u5165\u3002 */
class TypingPacingTest {
    private val limits = TypingPacing.Limits()

    private fun checkShape(text: String, steps: List<TypingPacing.Step>) {
        assertEquals(text.length, steps.last().end)
        steps.zipWithNext().forEach { (a, b) -> assertTrue("$a $b", a.end < b.end) }
        // \u6bb5\u7684\u8fb9\u754c\u4e0d\u843d\u5728\u4e00\u4e2a\u5b57\u7684\u4e2d\u95f4
        val units = TypingPacing.units(text).toSet() + text.length
        steps.forEach { assertTrue("${it.end} in $text", it.end in units) }
        steps.forEach { assertTrue(it.delayMs >= 0) }
    }

    @Test fun instantWritesTheWholeTextAtOnce() {
        assertEquals(listOf(TypingPacing.Step(5, 0)), TypingPacing.Instant.plan("hello"))
        assertFalse(TypingPacing.Instant.paced)
    }

    @Test fun latinTextGoesOutOneCharacterAtATimeWithBoundedDelays() {
        repeat(30) { seed ->
            val text = "hello world"
            val steps = TypingPacing.human(Random(seed)).plan(text)
            checkShape(text, steps)
            assertEquals(text.length, steps.size)
            val most = limits.latinMs.last + limits.pauseMs.last
            steps.forEach { assertTrue("${it.delayMs}", it.delayMs in limits.latinMs.first..most) }
        }
    }

    @Test fun cjkTextGoesOutAWordAtATime() {
        repeat(30) { seed ->
            val text = "\u4eca\u5929\u5929\u6c14\u5f88\u597d\uff0c\u6211\u4eec\u53bb\u516c\u56ed\u6563\u6b65\u5427"
            val steps = TypingPacing.human(Random(seed)).plan(text)
            checkShape(text, steps)
            // \u6c49\u5b57\u4e00\u6bb5 1–3 \u4e2a,\u6807\u70b9\u81ea\u6210\u4e00\u6bb5
            var start = 0
            for (s in steps) {
                val chunk = text.substring(start, s.end)
                if (chunk == "\uff0c") assertTrue(s.delayMs >= limits.latinMs.first)
                else {
                    assertTrue(chunk, chunk.length in limits.cjkGroup)
                    assertTrue("${s.delayMs}", s.delayMs >= chunk.length * limits.cjkMs.first)
                }
                start = s.end
            }
        }
    }

    @Test fun charactersAreNeverSplit() {
        // a\u3001\u7b11\u8138(\u4ee3\u7406\u5bf9)\u3001b\u3001\u70b9\u8d5e\u52a0\u80a4\u8272\u3001c\u3001\u4e00\u5bb6\u4eba(\u96f6\u5bbd\u8fde\u63a5)\u3001e \u52a0\u9644\u52a0\u7684\u91cd\u97f3\u3001\u4e2d
        val text = "a😀b👍🏽c👨‍👩‍👧é\u4e2d"
        assertEquals(listOf(0, 1, 3, 4, 8, 9, 17, 19), TypingPacing.units(text))
        repeat(20) { seed -> checkShape(text, TypingPacing.human(Random(seed)).plan(text)) }
    }

    @Test fun longTextIsChunkedAndCappedInTotal() {
        val latin = "The quick brown fox jumps over the lazy dog. ".repeat(20)
        val cjk = "\u6211\u4eec\u660e\u5929\u4e0a\u5348\u5341\u70b9\u5728\u516c\u53f8\u95e8\u53e3\u89c1\u9762\uff0c\u8bb0\u5f97\u5e26\u4e0a\u8d44\u6599\u3002".repeat(20)
        for (text in listOf(latin, cjk)) {
            for (l in listOf(TypingPacing.Limits(), TypingPacing.Limits.CAREFUL)) {
                val steps = TypingPacing.human(Random(7), l).plan(text)
                checkShape(text, steps)
                assertTrue("${steps.size}", steps.size <= l.maxSteps)
                // \u6309\u6bd4\u4f8b\u7f29\u77ed\u65f6\u53d6\u6574,\u81f3\u591a\u6bcf\u6bb5\u5dee 1 \u6beb\u79d2
                assertTrue("${steps.sumOf { it.delayMs }}", steps.sumOf { it.delayMs } <= l.maxTotalMs + steps.size)
            }
        }
        // \u77ed\u7684\u4e0d\u7f29
        val short = TypingPacing.human(Random(3)).plan("ok")
        assertTrue(short.sumOf { it.delayMs } >= 2 * limits.latinMs.first)
    }

    @Test fun carefulIsSlower() {
        val text = "\u6211\u60f3\u95ee\u4e00\u4e0b\u8fd9\u4e2a\u8fd8\u5728\u5417"
        val normal = (0 until 20).sumOf { TypingPacing.human(Random(it)).plan(text).sumOf { s -> s.delayMs } }
        val careful = (0 until 20).sumOf { TypingPacing.human(Random(it), TypingPacing.Limits.CAREFUL).plan(text).sumOf { s -> s.delayMs } }
        assertTrue("$normal < $careful", normal < careful)
    }

    /** \u8bb0\u4e0b\u5199\u5165\u7684\u8f93\u5165\u6846;[accepts] \u4e3a\u5047\u65f6\u50cf\u4e0d\u63a5\u53d7\u534a\u622a\u5b57\u7684\u6846(\u8bfb\u56de\u603b\u662f\u7a7a\u7684)\u3002 */
    private class Field(private val accepts: Boolean = true, private val writable: Boolean = true) : TextField {
        val writes = mutableListOf<String>()
        private var text = ""
        override fun read(): String? = if (accepts) text else ""
        override fun write(text: String): Boolean {
            if (!writable) return false
            writes += text
            this.text = text
            return true
        }
    }

    @Test fun leadInWritesGrowingPrefixesAndLeavesTheWholeTextToTheCaller() = runTest {
        val text = "\u4f60\u597d\uff0cworld"
        // \u540c\u4e00\u4e2a\u79cd\u5b50\u6392\u51fa\u7684\u6bb5\u548c\u5199\u5165\u65f6\u7684\u4e00\u6837
        val plan = TypingPacing.human(Random(1)).plan(text)
        val pacing = TypingPacing.human(Random(1))
        val field = Field()
        val slept = mutableListOf<Long>()
        assertTrue(pacing.leadIn(field, text) { slept += it })
        assertEquals(plan.dropLast(1).map { text.substring(0, it.end) }, field.writes)
        assertEquals(plan.map { it.delayMs }, slept)
    }

    @Test fun leadInStopsWhenTheFieldRejectsPartialText() = runTest {
        val rejecting = Field(accepts = false)
        assertFalse(TypingPacing.human(Random(1)).leadIn(rejecting, "hello") {})
        assertEquals(listOf("h"), rejecting.writes)
        val locked = Field(writable = false)
        assertFalse(TypingPacing.human(Random(1)).leadIn(locked, "hello") {})
        // \u4e0d\u5206\u6bb5\u65f6\u4ec0\u4e48\u4e5f\u4e0d\u5199,\u8c03\u7528\u65b9\u7167\u65e7\u6574\u6bb5\u5199\u5165
        val instant = Field()
        assertFalse(TypingPacing.Instant.leadIn(instant, "hello") { error("no wait") })
        assertTrue(instant.writes.isEmpty())
    }

    @Test fun passwordAndPasteOnlyWebFieldsAreWrittenAtOnce() {
        val human = TypingPacing.human(Random(1))
        assertSame(human, human.forField(web = false, secret = false))
        assertSame(TypingPacing.Instant, human.forField(web = false, secret = true))
        assertSame(TypingPacing.Instant, human.forField(web = true, secret = false))
    }
}
