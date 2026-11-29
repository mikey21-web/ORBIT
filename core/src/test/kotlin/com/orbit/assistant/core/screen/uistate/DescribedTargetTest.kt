package com.orbit.assistant.core.screen.uistate

import com.orbit.assistant.core.testing.button
import com.orbit.assistant.core.testing.field
import com.orbit.assistant.core.testing.label
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DescribedTargetTest {
    private val screen = listOf(
        label("@e1", "\u767b\u5f55"),
        button("@e2", "\u767b\u5f55", y = 300),
        button("@e3", "\u5173\u6ce8", y = 400),
        button("@e4", "\u5173\u6ce8", y = 500),
        button("@e5", "Sign in with email", y = 600),
        field("@e6", "\u641c\u7d22\u5546\u54c1", y = 700).copy(placeholder = "\u641c\u7d22\u5546\u54c1"),
        field("@e7", "\u5f20\u4e09", y = 800, hint = false).copy(placeholder = "\u6536\u4ef6\u4eba"),
        UiElement("@e8", "link", "\u5173\u6ce8", 540, 2200, listOf(0, 880, 999, 960), null, true, false, false),
    )

    private fun match(text: String, role: String? = null, field: Boolean = false) = DescribedTarget.match(screen, ElementQuery(text, role, field))

    @Test fun uniqueExactNameIsFound() {
        assertEquals("@e5", (match("sign in with EMAIL") as DescribedMatch.Found).element.ref)
    }

    @Test fun sameTextOnALabelAndAButtonPicksTheOneThatCanBeTapped() {
        assertEquals("@e2", (match("\u767b\u5f55") as DescribedMatch.Found).element.ref)
    }

    @Test fun severalTappableMatchesAreAmbiguous() {
        val m = match("\u5173\u6ce8") as DescribedMatch.Ambiguous
        assertEquals(listOf("@e3", "@e4", "@e8"), m.candidates.map { it.ref })
    }

    @Test fun roleNarrowsSameNamedElements() {
        assertEquals("@e8", (match("\u5173\u6ce8", role = "LINK") as DescribedMatch.Found).element.ref)
        assertTrue(match("\u5173\u6ce8", role = "button") is DescribedMatch.Ambiguous)
    }

    @Test fun exactMatchWinsOverPartialMatches() {
        val els = listOf(button("@e1", "\u63d0\u4ea4"), button("@e2", "\u63d0\u4ea4\u8ba2\u5355"))
        assertEquals("@e1", (DescribedTarget.match(els, ElementQuery("\u63d0\u4ea4")) as DescribedMatch.Found).element.ref)
    }

    @Test fun partialTextIsUsedWhenNothingMatchesExactly() {
        assertEquals("@e5", (match("Sign in") as DescribedMatch.Found).element.ref)
    }

    @Test fun exactnessIsReported() {
        assertEquals(true, (match("sign in with email") as DescribedMatch.Found).exact)
        assertEquals(false, (match("Sign in") as DescribedMatch.Found).exact)
    }

    @Test fun disabledElementsDoNotCountAsActionable() {
        val off = button("@e1", "\u4e0b\u4e00\u6b65").copy(states = setOf(UiStates.DISABLED))
        val on = button("@e2", "\u4e0b\u4e00\u6b65", y = 300)
        assertEquals("@e2", (DescribedTarget.match(listOf(off, on), ElementQuery("\u4e0b\u4e00\u6b65")) as DescribedMatch.Found).element.ref)
    }

    @Test fun substringOnlyMatchesActionableElements() {
        val els = listOf(label("@e1", "\u8bf7\u5148\u9605\u8bfb\u7528\u6237\u534f\u8bae"), button("@e2", "\u540c\u610f\u7528\u6237\u534f\u8bae\u5e76\u7ee7\u7eed", y = 300))
        // \u300c\u7528\u6237\u534f\u8bae\u300d\u53ea\u662f\u6b63\u6587\u91cc\u7684\u4e00\u6bb5:\u5305\u542b\u8fd9\u4e00\u5c42\u53ea\u8ba4\u80fd\u70b9\u7684
        assertEquals("@e2", (DescribedTarget.match(els, ElementQuery("\u7528\u6237\u534f\u8bae")) as DescribedMatch.Found).element.ref)
        assertEquals(DescribedMatch.None, DescribedTarget.match(listOf(els[0]), ElementQuery("\u7528\u6237\u534f\u8bae")))
    }

    @Test fun ambiguousListsActionableCandidatesFirst() {
        val els = listOf(label("@e1", "\u5173\u6ce8"), label("@e2", "\u5173\u6ce8", y = 300))
        assertEquals(listOf("@e1", "@e2"), (DescribedTarget.match(els, ElementQuery("\u5173\u6ce8")) as DescribedMatch.Ambiguous).candidates.map { it.ref })
        val mixed = listOf(label("@e1", "\u5173\u6ce8"), button("@e2", "\u5173\u6ce8", y = 300), button("@e3", "\u5173\u6ce8", y = 400))
        assertEquals(listOf("@e2", "@e3", "@e1"), (DescribedTarget.match(mixed, ElementQuery("\u5173\u6ce8")) as DescribedMatch.Ambiguous).candidates.map { it.ref })
    }

    @Test fun neighbourIsTheClosestOtherText() {
        val els = listOf(label("@e1", "\u5f20\u4e09", y = 290), button("@e2", "\u5173\u6ce8", y = 300), label("@e3", "\u674e\u56db", y = 600))
        assertEquals("\u5f20\u4e09", DescribedTarget.neighbour(els[1], els))
    }

    @Test fun nothingMatching() {
        assertEquals(DescribedMatch.None, match("\u8d2d\u7269\u8f66"))
        assertEquals(DescribedMatch.None, match("   "))
        assertEquals(DescribedMatch.None, match("\u5173\u6ce8", role = "checkbox"))
    }

    @Test fun typingLooksOnlyAtInputFieldsAndTheirPlaceholders() {
        assertEquals("@e7", (match("\u6536\u4ef6\u4eba", field = true) as DescribedMatch.Found).element.ref)
        assertEquals("@e6", (match("\u641c\u7d22", field = true) as DescribedMatch.Found).element.ref)
        assertEquals(DescribedMatch.None, match("\u767b\u5f55", field = true))
    }
}
