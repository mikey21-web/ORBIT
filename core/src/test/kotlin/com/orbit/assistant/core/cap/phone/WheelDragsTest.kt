package com.orbit.assistant.core.cap.phone

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.roundToInt

/**
 * \u62ff\u6a21\u62df\u7684\u3001App \u81ea\u5df1\u753b\u7684\u6eda\u8f6e\u8dd1 [WheelDrags]:\u53ea\u80fd\u62d6,\u8bfb\u56de\u7684\u662f\u9009\u4e2d\u9879\u4e0a\u4e0b\u5404 [radius] \u9879,\u9009\u4e2d\u9879\u7684\u540d\u5b57\u53ef\u80fd\u5e26\u72b6\u6001\u8bcd\u3002
 * \u91cd\u73b0\u771f\u673a\u4e0a\u7684\u65f6\u949f:24 \u5c0f\u65f6\u7684\u65f6\u3001\u5206\u6eda\u8f6e\u90fd\u5faa\u73af,\u9009\u4e2d\u9879\u53eb\u300c\u5df2\u9009\u4e2d\uff0c21\u300d,\u4e0a\u4e0b\u662f 20\u300122\u3002
 */
class WheelDragsTest {
    /**
     * [size] \u4e2a\u503c(0 \u8d77),[value] \u9009\u4e2d\u7684;\u624b\u6307\u5f80\u4e0a\u62d6\u4e00\u683c [rowPx] \u50cf\u7d20\u8f6c\u8fc7\u4e00\u683c(\u6570\u53d8\u5927,[upIncreases] \u4e3a false \u65f6\u53d8\u5c0f);
     * \u524d [deadDrags] \u6b21\u62d6\u52a8\u6ca1\u6709\u53cd\u5e94;[label] \u662f\u6bcf\u4e00\u9879\u7684\u540d\u5b57(\u9009\u4e2d\u9879\u7b2c\u4e8c\u4e2a\u53c2\u6570\u4e3a true)\u3002
     */
    private class Wheel(
        var value: Int,
        val size: Int,
        val wrap: Boolean,
        val radius: Int = 1,
        val rowPx: Int = 80,
        val upIncreases: Boolean = true,
        var deadDrags: Int = 0,
        val label: (Int, Boolean) -> String = { v, sel -> if (sel) "\u5df2\u9009\u4e2d\uff0c$v" else "$v" },
    ) {
        var drags = 0
        private fun visibleValues(): List<Pair<Int, Boolean>> = (-radius..radius).mapNotNull { o ->
            val v = value + o
            val shown = if (wrap) Math.floorMod(v, size) else v.takeIf { it in 0 until size }
            shown?.let { it to (o == 0) }
        }
        fun items() = visibleValues().map { (v, sel) -> label(v, sel) }
        fun selected() = visibleValues().indexOfFirst { it.second }
        /** \u8bfb\u56de\u7684\u5404\u9879\u4e2d\u5fc3:\u6309\u4f30\u7684\u4e00\u683c 80 \u50cf\u7d20\u6392(\u5b9e\u9645\u4e00\u683c\u662f [rowPx]),\u597d\u6d4b\u6821\u51c6\u3002 */
        fun centers() = visibleValues().indices.map { 300 + it * 80 }
        fun drag(upPx: Int) {
            drags++
            if (deadDrags > 0) { deadDrags--; return }
            val n = (upPx.toDouble() / rowPx).roundToInt() * if (upIncreases) 1 else -1
            value = if (wrap) Math.floorMod(value + n, size) else (value + n).coerceIn(0, size - 1)
        }
    }

    /** \u8dd1\u5230\u505c\u4e3a\u6b62,\u8fd4\u56de\u6700\u540e\u4e00\u6b65\u548c\u7b2c\u4e00\u6b21\u62d6\u4e86\u51e0\u683c\u3002 */
    private fun run(w: Wheel, target: String, rowHeight: Int = 80): Pair<WheelDrags.Step, Int?> {
        val plan = WheelDrags(target, rowHeight)
        var dragged = 0
        var first: Int? = null
        repeat(60) {
            when (val s = plan.next(w.items(), w.selected(), w.centers(), dragged)) {
                is WheelDrags.Step.Drag -> {
                    if (first == null) first = s.steps
                    dragged = (s.steps * plan.itemHeight * s.boost).roundToInt()
                    w.drag(dragged)
                }
                else -> return s to first
            }
        }
        error("did not stop")
    }

    @Test fun hoursFrom21To7WithStatePrefixedLabel() {
        val w = Wheel(21, 24, wrap = true)
        assertEquals(WheelDrags.Step.Done, run(w, "7").first)
        assertEquals(7, w.value)
    }

    @Test fun minutesFrom21To25() {
        val w = Wheel(21, 60, wrap = true)
        val (step, first) = run(w, "25")
        assertEquals(WheelDrags.Step.Done, step)
        assertEquals(25, w.value)
        assertEquals(4, first)
    }

    @Test fun englishStatePrefixAndUnitSuffix() {
        val en = Wheel(21, 24, wrap = true, label = { v, sel -> if (sel) "Selected, $v" else "$v" })
        assertEquals(WheelDrags.Step.Done, run(en, "7").first)
        assertEquals(7, en.value)
        val unit = Wheel(21, 24, wrap = true, label = { v, _ -> "${v}\u70b9" })
        assertEquals(WheelDrags.Step.Done, run(unit, "7").first)
        assertEquals(7, unit.value)
    }

    /** \u770b\u5f97\u5230 23 → 0 \u65f6\u8d70\u8fd1\u7684\u4e00\u8fb9:21 → 7 \u5f80\u524d 10 \u683c,\u4e0d\u662f\u5f80\u56de 14 \u683c\u3002 */
    @Test fun wrapSeenTakesTheShortWayRound() {
        val w = Wheel(21, 24, wrap = true, radius = 3)
        val (step, first) = run(w, "7")
        assertEquals(WheelDrags.Step.Done, step)
        assertEquals(10, first)
        assertEquals(7, w.value)
    }

    /** \u7b2c\u4e00\u4e0b\u62d6\u4e86\u6ca1\u53cd\u5e94(\u62d6\u5f97\u592a\u77ed\u3001\u521a\u597d\u88ab\u5f53\u6210\u70b9\u6309):\u4e0d\u5f53\u4f5c\u5230\u5934,\u62d6\u8fdc\u4e00\u70b9\u518d\u6765\u3002 */
    @Test fun aDragWithNoEffectIsRetriedNotReportedAsTheEnd() {
        val w = Wheel(21, 24, wrap = true, deadDrags = 1)
        assertEquals(WheelDrags.Step.Done, run(w, "7").first)
        assertEquals(7, w.value)
    }

    /** \u600e\u4e48\u62d6\u90fd\u4e0d\u52a8:\u62a5 not_moving(\u6a21\u578b\u81ea\u5df1\u5212),\u4e0d\u62a5 at_end\u3002 */
    @Test fun wheelThatNeverMovesIsNotMovingNotAtEnd() {
        val w = Wheel(21, 24, wrap = true, deadDrags = 100)
        assertEquals(WheelDrags.Step.Stop("not_moving"), run(w, "7").first)
        assertEquals(3, w.drags)
        assertEquals(21, w.value)
    }

    /** \u4e0d\u5faa\u73af\u7684\u6eda\u8f6e\u62d6\u5230\u4e86\u5934\u3001\u5f80\u90a3\u8fb9\u5df2\u7ecf\u6ca1\u6709\u9879:\u624d\u662f\u5230\u5934\u3002 */
    @Test fun nonWrappingWheelStopsAtItsEnd() {
        val w = Wheel(8, 11, wrap = false)
        assertEquals(WheelDrags.Step.Stop("at_end"), run(w, "15").first)
        assertEquals(10, w.value)
    }

    /** \u5f80\u4e0a\u62d6\u6570\u53d8\u5c0f\u7684\u6eda\u8f6e:\u7b2c\u4e00\u6b21\u8f6c\u52a8\u540e\u6821\u6b63\u65b9\u5411\u3002 */
    @Test fun wheelWhoseUpDragDecreasesIsCalibrated() {
        val w = Wheel(21, 60, wrap = true, upIncreases = false)
        assertEquals(WheelDrags.Step.Done, run(w, "25").first)
        assertEquals(25, w.value)
    }

    /** \u4e00\u683c\u6bd4\u4f30\u7684\u9ad8:\u6309\u5b9e\u9645\u8f6c\u8fc7\u7684\u683c\u6570\u6821\u51c6\u540e\u8865\u62d6\u5230\u4f4d\u3002 */
    @Test fun rowHeightIsCalibrated() {
        val w = Wheel(21, 60, wrap = true, rowPx = 120)
        val (step, _) = run(w, "40", rowHeight = 80)
        assertEquals(WheelDrags.Step.Done, step)
        assertEquals(40, w.value)
        assertTrue(w.drags <= 4)
    }

    @Test fun valueNotOnTheWheelIsNotForced() {
        val w = Wheel(0, 60, wrap = true, radius = 2)
        val (step, _) = run(w, "75")
        assertTrue("$step", step is WheelDrags.Step.Stop)
    }
}
