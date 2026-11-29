package com.orbit.assistant.core.cap.phone

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** \u62ff\u51e0\u79cd\u6a21\u62df\u7684\u6eda\u8f6e\u8dd1 [WheelSteps]:\u4e00\u4e0b\u4e00\u683c\u7684\u6570\u5b57\u6eda\u8f6e(\u5faa\u73af\u3001\u4e0d\u5faa\u73af\u3001\u5f80\u524d\u53d8\u5c0f)\u3001\u4e00\u4e0b\u597d\u51e0\u683c\u7684\u5217\u8868\u3001\u6587\u5b57\u5217\u8868\u3002 */
class WheelStepsTest {
    /** \u6a21\u62df\u4e00\u4e2a\u6eda\u8f6e:[values] \u4ece\u4e0a\u5230\u4e0b,[index] \u9009\u4e2d\u7684,\u4e00\u4e0b\u6eda [perAction] \u683c,[wrap] \u5faa\u73af\u3002 */
    private class Wheel(val values: List<String>, var index: Int, val wrap: Boolean, val perAction: Int = 1, val forwardIsNext: Boolean = true) {
        fun step(forward: Boolean) {
            val d = (if (forward == forwardIsNext) 1 else -1) * perAction
            index = if (wrap) Math.floorMod(index + d, values.size) else (index + d).coerceIn(0, values.size - 1)
        }
        val current get() = values[index]
        fun visible(): List<String> = (-2..2).mapNotNull { o ->
            val i = index + o
            if (wrap) values[Math.floorMod(i, values.size)] else values.getOrNull(i)
        }
    }

    /** \u8dd1\u5230\u505c\u4e3a\u6b62,\u8fd4\u56de\u6700\u540e\u4e00\u6b65\u548c\u4e00\u5171\u6eda\u4e86\u51e0\u4e0b\u3002 */
    private fun run(w: Wheel, target: String, cap: Int = 80): Pair<WheelSteps.Step, Int> {
        val s = WheelSteps(target, cap)
        var guard = 0
        while (guard++ < 500) {
            when (val step = s.next(w.current, w.visible())) {
                is WheelSteps.Step.Act -> repeat(step.count) { w.step(step.forward) }
                else -> return step to s.actions
            }
        }
        error("did not stop")
    }

    private val minutes = (0..59).map { "%02d".format(it) }

    @Test fun numberPickerReaches40From0TheShortWayRound() {
        val w = Wheel(minutes, 0, wrap = true)
        val (step, actions) = run(w, "40")
        assertEquals(WheelSteps.Step.Done, step)
        assertEquals("40", w.current)
        assertEquals(20, actions)
    }

    @Test fun nonWrappingWheelGoesTheLongWay() {
        val w = Wheel(minutes, 0, wrap = false)
        val (step, actions) = run(w, "40")
        assertEquals(WheelSteps.Step.Done, step)
        assertEquals(40, actions)
    }

    @Test fun alreadyThereDoesNothing() {
        val w = Wheel(minutes, 9, wrap = true)
        assertEquals(WheelSteps.Step.Done to 0, run(w, "9"))
    }

    @Test fun wheelWhoseForwardDecreasesIsCalibrated() {
        val w = Wheel(minutes, 10, wrap = false, forwardIsNext = false)
        val (step, actions) = run(w, "15")
        assertEquals(WheelSteps.Step.Done, step)
        assertEquals("15", w.current)
        assertTrue("$actions", actions <= 15)
    }

    /** \u5faa\u73af\u7684\u6eda\u8f6e\u6ca1\u6709\u5934:\u6eda\u4e86\u503c\u4e0d\u52a8\u662f\u8fd9\u4e00\u4e0b\u6ca1\u8d77\u4f5c\u7528,\u62a5 not_moving(\u4ea4\u7ed9\u62d6\u52a8),\u4e0d\u62a5\u5230\u5934\u3002 */
    @Test fun stuckWrappingWheelIsNotAtItsEnd() {
        val s = WheelSteps("40")
        val visible = listOf("58", "59", "00", "01", "02")
        assertTrue(s.next("00", visible) is WheelSteps.Step.Act)
        assertEquals(WheelSteps.Step.Stop("not_moving"), s.next("00", visible))
    }

    @Test fun valueBeyondTheEndStops() {
        val hours = (0..23).map { "$it" }
        val w = Wheel(hours, 20, wrap = false)
        val (step, _) = run(w, "30")
        assertEquals(WheelSteps.Step.Stop("at_end"), step)
        assertEquals("23", w.current)
    }

    @Test fun pageSizedStepsThatOvershootStop() {
        val w = Wheel(minutes, 0, wrap = false, perAction = 7)
        val (step, _) = run(w, "40")
        // \u4e00\u4e0b\u4e03\u683c\u505c\u4e0d\u5230 40(\u53ea\u80fd\u505c\u5728 7 \u7684\u500d\u6570):\u6765\u56de\u8d8a\u8fc7\u51e0\u6b21\u540e\u505c,\u4ea4\u7ed9\u62d6\u52a8
        assertEquals(WheelSteps.Step.Stop("overshoot"), step)
    }

    @Test fun textListScansThenReverses() {
        val cities = listOf("\u5317\u4eac", "\u5929\u6d25", "\u4e0a\u6d77", "\u91cd\u5e86", "\u5e7f\u5dde", "\u6df1\u5733", "\u676d\u5dde", "\u6210\u90fd")
        val w = Wheel(cities, 5, wrap = false)
        val (step, _) = run(w, "\u5317\u4eac")
        assertEquals(WheelSteps.Step.Done, step)
        assertEquals("\u5317\u4eac", w.current)
    }

    @Test fun textMissingFromBothEndsStops() {
        val w = Wheel(listOf("\u4e0a\u5348", "\u4e0b\u5348"), 0, wrap = false)
        val (step, _) = run(w, "\u665a\u4e0a")
        assertEquals(WheelSteps.Step.Stop("at_end"), step)
    }

    @Test fun capLimitsTheActions() {
        val w = Wheel((0..2000).map { "$it" }, 0, wrap = false)
        val (step, actions) = run(w, "1500", cap = 80)
        assertEquals(WheelSteps.Step.Stop("cap"), step)
        assertEquals(80, actions)
    }

    @Test fun unreadableValueStops() {
        assertEquals(WheelSteps.Step.Stop("unknown_value"), WheelSteps("9").next(null))
    }
}
