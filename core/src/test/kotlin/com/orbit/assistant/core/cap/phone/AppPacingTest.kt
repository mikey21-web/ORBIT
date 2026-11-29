package com.orbit.assistant.core.cap.phone

import com.orbit.assistant.core.screen.uistate.PlacePace
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/**
 * App \u91cc\u7684\u8282\u594f:\u540c\u4e00\u5c4f\u77ed\u505c\u3001\u65b0\u7684\u4e00\u5c4f\u957f\u505c,\u9650\u5236\u6d4f\u89c8\u5feb\u6162\u7684 App \u6309\u5b57\u6570\u52a0\u8bfb\u7684\u65f6\u95f4\u3001\u505c\u5f97\u66f4\u4e45,\u90fd\u6709\u4e0a\u9650;
 * \u6a21\u578b\u82b1\u6389\u7684\u65f6\u95f4\u7b97\u5728\u5185;\u5c4f\u6570\u4e0a\u9650\u53ea\u7ed9\u9650\u5236\u6d4f\u89c8\u5feb\u6162\u7684 App,\u7528\u6237\u7b54\u8bdd\u540e\u91cd\u6765,\u505a\u6210\u5bf9\u5916\u52a8\u4f5c\u540e\u4e0d\u518d\u8bbe;\u300c\u5feb\u300d\u4ece\u4e0d\u7b49\u3002
 */
class AppPacingTest {
    private val std = AppPacing.Limits()
    private val careful = AppPacing.Limits.CAREFUL

    @Test fun firstActionDoesNotWait() {
        assertEquals(0, AppPacing.human(Random(1)).waitBefore(0, 500))
    }

    @Test fun sameScreenAndNewScreenUseTheirRanges() {
        repeat(100) { seed ->
            val p = AppPacing.human(Random(seed))
            p.noteAction("com.a", 1_000, newScreen = false)
            val same = p.waitBefore(1_000)
            assertTrue("$same", same in std.sameScreenMs.first..std.maxDwellMs)
            if (same > std.sameScreenMs.last) assertTrue(same <= std.sameScreenMs.last + std.pauseMs.last)
            p.noteAction("com.a", 2_000, newScreen = true)
            val fresh = p.waitBefore(2_000, textChars = 5_000)
            // \u6807\u51c6\u7684\u8303\u56f4\u4e0d\u6309\u5b57\u6570\u52a0\u8bfb\u7684\u65f6\u95f4
            assertTrue("$fresh", fresh in std.newScreenMs.first..std.maxDwellMs)
        }
        // \u5e73\u5747\u6765\u8bf4\u65b0\u7684\u4e00\u5c4f\u505c\u5f97\u6bd4\u540c\u4e00\u5c4f\u4e45
        fun mean(newScreen: Boolean) = (0 until 200).map { s ->
            AppPacing.human(Random(s)).apply { noteAction("com.a", 0, newScreen) }.waitBefore(0)
        }.average()
        assertTrue(mean(false) < mean(true))
    }

    @Test fun standardDwellIsModest() {
        repeat(200) { seed ->
            val p = AppPacing.human(Random(seed))
            p.noteAction("com.a", 0, newScreen = seed % 2 == 0)
            assertTrue(p.waitBefore(0) in 500L..3_500L)
        }
    }

    @Test fun carefulAppsReadInProportionToTheContentWithBounds() {
        val p = AppPacing.human(Random(4))
        p.noteAction("com.slow", 0, newScreen = true, tempo = AppTempo.CAREFUL)
        val empty = p.waitBefore(0, textChars = 0)
        assertTrue("$empty", empty in careful.newScreenMs.first..careful.newScreenMs.last + careful.pauseMs.last)
        // \u6bcf\u4e2a\u5b57\u52a0 readMsPerChar,\u8bfb\u7684\u65f6\u95f4\u81f3\u591a maxReadMs,\u6574\u4e2a\u505c\u7559\u81f3\u591a maxDwellMs
        assertEquals(empty + 100 * careful.readMsPerChar, p.waitBefore(0, textChars = 100))
        assertEquals((empty + careful.maxReadMs).coerceAtMost(careful.maxDwellMs), p.waitBefore(0, textChars = 1_000_000))
        // \u540c\u4e00\u5c4f\u4e0a\u63a5\u7740\u505a\u4e0d\u52a0\u8bfb\u7684\u65f6\u95f4
        p.noteAction("com.slow", 0, newScreen = false, tempo = AppTempo.CAREFUL)
        val same = p.waitBefore(0, textChars = 1_000)
        assertTrue("$same", same in careful.sameScreenMs.first..careful.sameScreenMs.last + careful.pauseMs.last)
    }

    @Test fun fastTempoRecordsNoDwell() {
        val p = AppPacing.human(Random(4))
        p.noteAction("com.a", 0, newScreen = true, tempo = AppTempo.NORMAL)
        assertTrue(p.waitBefore(0) > 0)
        // \u5feb\u7684 App \u91cc\u505a\u5b8c\u7684\u52a8\u4f5c\u4e0d\u8bb0\u505c\u7559:\u518d\u7b49 0
        p.noteAction("com.quick", 0, newScreen = true, tempo = AppTempo.FAST)
        assertEquals(0, p.waitBefore(0, textChars = 1_000))
    }

    @Test fun timeAlreadySpentCounts() {
        val p = AppPacing.human(Random(2))
        p.noteAction("com.a", 10_000, newScreen = true)
        val full = p.waitBefore(10_000)
        assertEquals(full - 400, p.waitBefore(10_400))
        assertEquals(0, p.waitBefore(10_000 + full))
        assertEquals(0, p.waitBefore(60_000))
    }

    @Test fun idleScrollOnlyOnNewCarefulScreens() {
        val p = AppPacing.human(Random(2))
        p.noteAction("com.a", 0, newScreen = true)
        assertFalse(p.idleAllowed())
        p.noteAction("com.slow", 0, newScreen = true, tempo = AppTempo.CAREFUL)
        assertTrue(p.idleAllowed())
        p.noteAction("com.slow", 0, newScreen = false, tempo = AppTempo.CAREFUL)
        assertFalse(p.idleAllowed())
    }

    @Test fun carefulAppsHaveAScreenBudgetThatResetsWhenTheUserAnswers() {
        val p = AppPacing(Random(1), screenCap = 3)
        repeat(3) { p.noteAction("com.slow", 0, newScreen = true, tempo = AppTempo.CAREFUL, capped = true) }
        // \u540c\u4e00\u5c4f\u4e0a\u7684\u52a8\u4f5c\u3001\u5f80\u4e0b\u6eda\u8bfb\u4f59\u4e0b\u7684\u5185\u5bb9\u4e0d\u7b97;\u8282\u594f\u6162(careful)\u4f46\u4e0d\u9650\u5c4f\u7684 App \u4e5f\u4e0d\u7b97
        p.noteAction("com.slow", 0, newScreen = false, tempo = AppTempo.CAREFUL, capped = true)
        p.noteAction("com.slow", 0, newScreen = true, tempo = AppTempo.CAREFUL, capped = true, counts = false)
        p.noteAction("com.calm", 0, newScreen = true, tempo = AppTempo.CAREFUL, capped = false)
        assertEquals(3, p.screensIn("com.slow"))
        assertEquals(0, p.screensIn("com.calm"))
        assertTrue(p.capReached("com.slow", capped = true))
        // \u666e\u901a App \u6ca1\u6709\u4e0a\u9650
        repeat(10) { p.noteAction("com.a", 0, newScreen = true) }
        assertFalse(p.capReached("com.a", capped = true))
        p.userAnswered()
        assertEquals(0, p.screensIn("com.slow"))
        assertFalse(p.capReached("com.slow", capped = true))
    }

    @Test fun anOutwardActionLiftsTheBudgetForThatApp() {
        val p = AppPacing(Random(1), screenCap = 1)
        p.noteAction("com.slow", 0, newScreen = true, tempo = AppTempo.CAREFUL, capped = true)
        p.noteAction("com.other", 0, newScreen = true, tempo = AppTempo.CAREFUL, capped = true)
        p.outwardDone("com.slow")
        assertFalse(p.capReached("com.slow", capped = true))
        assertTrue(p.capReached("com.other", capped = true))
        // \u7528\u6237\u7b54\u8bdd\u4e5f\u4e0d\u6062\u590d
        p.userAnswered()
        repeat(3) { p.noteAction("com.slow", 0, newScreen = true, tempo = AppTempo.CAREFUL, capped = true) }
        assertFalse(p.capReached("com.slow", capped = true))
    }

    /** \u9ed8\u8ba4\u4e0d\u9650\u5c4f\u6570:\u8bfb\u3001\u6c47\u603b\u4e00\u7c7b\u7684\u4efb\u52a1\u548c\u6ca1\u4eba\u5728\u65c1\u8fb9\u7684\u4efb\u52a1\u5728\u9650\u5236\u6d4f\u89c8\u5feb\u6162\u7684 App \u91cc\u4e5f\u80fd\u505a\u5b8c,\u53ea\u662f\u505c\u5f97\u66f4\u4e45\u3002 */
    @Test fun carefulAppsHaveNoScreenBudgetByDefault() {
        val p = AppPacing.human(Random(1))
        assertEquals(null, p.screenCap)
        repeat(200) { p.noteAction("com.slow", 0, newScreen = true, tempo = AppTempo.CAREFUL, capped = true) }
        assertEquals(200, p.screensIn("com.slow"))
        assertFalse(p.capReached("com.slow", capped = true))
        assertTrue(p.waitBefore(0, 500) > 0)
    }

    @Test fun offNeverWaitsNorCaps() {
        val p = AppPacing.Off
        repeat(50) { p.noteAction("com.slow", 0, newScreen = true, tempo = AppTempo.CAREFUL, capped = true) }
        assertEquals(0, p.waitBefore(0, 10_000))
        assertFalse(p.capReached("com.slow", capped = true))
        assertFalse(p.idleAllowed())
    }

    @Test fun settingMapsToPacing() {
        assertSame(AppPacing.Off, OperatingPace.FAST.appPacing())
        assertEquals(AppPacing.Limits(), OperatingPace.STANDARD.appPacing().limits)
        assertEquals(AppPacing.Limits.CAREFUL, OperatingPace.STANDARD.appPacing().careful)
        assertEquals(AppPacing.Limits.CAREFUL, OperatingPace.HUMAN.appPacing().limits)
        assertTrue(OperatingPace.HUMAN.appPacing().paced)

        assertSame(TypingPacing.Instant, OperatingPace.FAST.typing(PlacePace.CAREFUL))
        assertEquals(TypingPacing.Limits(), OperatingPace.STANDARD.typing(PlacePace.NORMAL).limits)
        assertEquals(TypingPacing.Limits.CAREFUL, OperatingPace.STANDARD.typing(PlacePace.CAREFUL).limits)
        assertEquals(TypingPacing.Limits.CAREFUL, OperatingPace.HUMAN.typing(PlacePace.NORMAL).limits)

        assertEquals(AppTempo.FAST, OperatingPace.FAST.tempo)
        assertEquals(AppTempo.NORMAL, OperatingPace.STANDARD.tempo)
        assertEquals(AppTempo.CAREFUL, OperatingPace.HUMAN.tempo)
        assertSame(TypingPacing.Instant, OperatingPace.STANDARD.typing(AppTempo.FAST))
        assertEquals(TypingPacing.Limits(), OperatingPace.HUMAN.typing(AppTempo.NORMAL).limits)
        assertEquals(TypingPacing.Limits.CAREFUL, OperatingPace.FAST.typing(AppTempo.CAREFUL).limits)

        assertEquals(OperatingPace.HUMAN, OperatingPace.parse("human"))
        assertEquals(OperatingPace.FAST, OperatingPace.parse(" FAST "))
        assertEquals(null, OperatingPace.parse("quick"))
        assertEquals(null, OperatingPace.parse(null))
        assertEquals(AppTempo.CAREFUL, AppTempo.of("careful"))
        assertEquals(AppTempo.NORMAL, AppTempo.of(null))
        assertEquals(AppTempo.NORMAL, AppTempo.of("brisk"))
    }

    @Test fun planResolvesPerApp() {
        val plan = AppPacePlan(OperatingPace.STANDARD, mapOf("com.xhs" to OperatingPace.HUMAN, "com.bank" to OperatingPace.FAST))
        assertEquals(OperatingPace.HUMAN, plan.of("com.xhs"))
        assertEquals(OperatingPace.FAST, plan.of("com.bank"))
        // \u672a\u8986\u76d6\u7684\u8ddf\u968f\u5168\u5c40;\u4e0d\u77e5\u9053\u5305\u540d\u4e5f\u662f\u5168\u5c40
        assertEquals(OperatingPace.STANDARD, plan.of("com.other"))
        assertEquals(OperatingPace.STANDARD, plan.of(null))
        // \u4e0a\u9650\u53ea\u8ddf\u8986\u76d6\u4e3a\u300c\u50cf\u4eba\u300d\u7684 App
        assertTrue(plan.capped("com.xhs"))
        assertFalse(plan.capped("com.bank"))
        assertFalse(plan.capped("com.other"))
        assertFalse(plan.capped(null))
        // \u6709\u66f4\u6162\u7684\u8986\u76d6\u65f6\u4e0d\u80fd\u6574\u4e2a\u5173\u6389\u505c\u7559
        assertFalse(plan.allFast)
        assertTrue(AppPacePlan(OperatingPace.FAST).allFast)
        assertTrue(AppPacePlan(OperatingPace.FAST, mapOf("com.a" to OperatingPace.FAST)).allFast)
        assertFalse(AppPacePlan(OperatingPace.FAST, mapOf("com.a" to OperatingPace.HUMAN)).allFast)
        // \u5168\u5c40\u5feb + \u5355\u4e2a\u50cf\u4eba:\u505c\u7559\u5f15\u64ce\u4ecd\u8981\u8f6c,\u5176\u4f59 App \u7531 tempo=FAST \u8df3\u8fc7
        val pacing = AppPacePlan(OperatingPace.FAST, mapOf("com.xhs" to OperatingPace.HUMAN)).appPacing()
        assertTrue(pacing.paced)
        assertSame(AppPacing.Off, AppPacePlan(OperatingPace.FAST).appPacing())
    }
}
