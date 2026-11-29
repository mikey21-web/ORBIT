package com.orbit.assistant.core.learn.replay

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RouteSlotsTest {
    private fun route(template: String, slots: Int) = Route("r", template, slots, emptyList(), emptyMap(), emptyList(), lastUsedMs = 0)

    @Test fun bindsExactOriginalTextAndOutOfOrderSlotNumbers() {
        assertEquals(listOf("hello world", "\u5f20\u4e09\u4e30"),
            RouteSlots.extract(route("\u7ed9 {2} \u53d1\u6d88\u606f\u8bf4 {1}", 2), "\u7ed9 \u5f20\u4e09\u4e30 \u53d1\u6d88\u606f\u8bf4 hello world"))
        assertEquals(emptyList<String>(), RouteSlots.extract(route("\u6253\u5f00\u8bbe\u7f6e", 0), "\u6253\u5f00 \u8bbe\u7f6e"))
    }

    @Test fun preservesLeadingAndTrailingWhitespaceInsideOriginalParameterSpans() {
        val content = "    indented\n"
        assertEquals(listOf(content), RouteSlots.extract(route("\u628a\u4ee5\u4e0b\u5185\u5bb9\u5199\u5165\u5907\u5fd8\u5f55\uff1a{1}", 1),
            "\u628a\u4ee5\u4e0b\u5185\u5bb9\u5199\u5165\u5907\u5fd8\u5f55\uff1a$content"))
        assertEquals(listOf("\n  hello world\n", "\u5f20\u4e09"), RouteSlots.extract(route("\u7ed9{2}\u53d1\u9001\u300c{1}\u300d", 2),
            "\u7ed9\u5f20\u4e09\u53d1\u9001\u300c\n  hello world\n\u300d"))
        assertEquals(listOf("  hello  "), RouteSlots.extract(route("\u5199{1}\u7136\u540e\u4fdd\u5b58", 1), "\u5199  hello  \u7136\u540e\u4fdd\u5b58"))
    }

    @Test fun changedWhitespaceInFixedSegmentsFallsBackInsteadOfGuessingBoundaries() {
        assertNull(RouteSlots.extract(route("\u5728 \u5907\u5fd8\u5f55\u91cc\u5199{1}", 1), "\u5728\u5907\u5fd8\u5f55\u91cc\u5199\u5185\u5bb9"))
        assertNull(RouteSlots.extract(route("\u5199{1}\u7136\u540e \u4fdd\u5b58", 1), "\u5199\u5185\u5bb9\u7136\u540e\u4fdd\u5b58"))
        assertNull(RouteSlots.extract(route("\u5199{1} {2}", 2), "\u5199\u5185\u5bb9 \u5176\u4ed6"))
    }

    @Test fun ambiguousBoundariesAndRepeatedValuesAreNotGuessed() {
        assertNull(RouteSlots.extract(route("\u7ed9{1}\u53d1\u6d88\u606f\u8bf4{2}", 2), "\u7ed9\u5f20\u4e09\u53d1\u6d88\u606f\u8bf4\u674e\u56db\u53d1\u6d88\u606f\u8bf4\u4f60\u597d"))
        assertNull(RouteSlots.extract(route("\u7ed9{1}\u53d1\u6d88\u606f\u8bf4{2}", 2), "\u7ed9\u597d\u53d1\u6d88\u606f\u8bf4\u597d"))
        assertNull(RouteSlots.extract(route("\u5199{1}{2}", 2), "\u5199\u7532\u4e59\u4e19"))
        assertNull(RouteSlots.extract(route("\u5199{1}\u7136\u540e{1}", 1), "\u5199\u7532\u7136\u540e\u7532"))
    }

    @Test fun rejectsMissingBoundariesExtraInstructionsAndExcessiveSearch() {
        assertNull(RouteSlots.extract(route("\u6253\u5f00\u8bbe\u7f6e", 0), "\u6253\u5f00\u8bbe\u7f6e\u5e76\u5173\u95ed\u84dd\u7259"))
        assertNull(RouteSlots.extract(route("\u5199{1}\u7136\u540e\u4fdd\u5b58", 1), "\u5199\u5185\u5bb9\u7136\u540e\u4fdd\u5b58\u5e76\u5220\u9664"))
        assertNull(RouteSlots.extract(route("\u5199{1}", 1), "\u5199"))
        assertNull(RouteSlots.extract(route("\u5199{1}", 1), "\u5199" + "a".repeat(8_001)))
        assertNull(RouteSlots.extract(route("\u5199{1}\u7136\u540e{2}\u4fdd\u5b58", 2), "\u5199\u5185\u5bb9" + "\u7136\u540e".repeat(200)))
    }
}
