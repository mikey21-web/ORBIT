package com.orbit.assistant.core.cap.phone

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WheelMathTest {
    @Test fun numbersOnWheelItems() {
        assertEquals(9, WheelMath.number("09"))
        assertEquals(9, WheelMath.number("9\u65f6"))
        assertEquals(9, WheelMath.number(" 9 \u70b9 "))
        assertEquals(2026, WheelMath.number("2026\u5e74"))
        assertEquals(40, WheelMath.number("\uff14\uff10"))
        assertEquals(3, WheelMath.number("\u7b2c3\u5468"))
        assertNull(WheelMath.number("\u4e0a\u5348"))
        assertNull(WheelMath.number(""))
        assertNull(WheelMath.number(null))
    }

    @Test fun matchingNumbersIgnoresPaddingAndUnits() {
        assertTrue(WheelMath.matches("09", "9"))
        assertTrue(WheelMath.matches("9", "09"))
        assertTrue(WheelMath.matches("40\u5206", "40"))
        assertTrue(WheelMath.matches("2026\u5e74", "2026"))
        assertFalse(WheelMath.matches("19", "9"))
        assertFalse(WheelMath.matches("4", "40"))
        assertFalse(WheelMath.matches(null, "9"))
    }

    /** \u9009\u4e2d\u90a3\u4e00\u9879\u7684\u65e0\u969c\u788d\u540d\u5b57\u5e38\u5e26\u72b6\u6001\u8bcd\u6216\u5355\u4f4d:\u300c\u5df2\u9009\u4e2d\uff0c21\u300d\u300cSelected, 21\u300d\u300c21 (selected)\u300d\u300c21\u70b9\u300d\u3002 */
    @Test fun valueIsFoundInsideLabelsWithStateWords() {
        assertEquals(21, WheelMath.number("\u5df2\u9009\u4e2d\uff0c21"))
        assertEquals(21, WheelMath.number("Selected, 21"))
        assertEquals(21, WheelMath.number("21 (selected)"))
        assertEquals(21, WheelMath.number("21\u70b9"))
        assertEquals(9, WheelMath.number("\u5df2\u9009\u4e2d\uff0c09"))
        assertTrue(WheelMath.matches("\u5df2\u9009\u4e2d\uff0c21", "21"))
        assertTrue(WheelMath.matches("Selected, 21", "21"))
        assertTrue(WheelMath.matches("\u5df2\u9009\u4e2d\uff0c07", "7"))
        assertFalse(WheelMath.matches("\u5df2\u9009\u4e2d\uff0c21", "1"))
        assertTrue(WheelMath.matches("\u5df2\u9009\u4e2d\uff0c\u4e0b\u5348", "\u4e0b\u5348"))
        assertTrue(WheelMath.matches("\u4e0b\u5348 (selected)", "\u4e0b\u5348"))
        assertFalse(WheelMath.matches("\u5df2\u9009\u4e2d\uff0c\u4e0a\u5348", "\u4e0b\u5348"))
        // \u62a5\u7ed9\u6a21\u578b\u7684\u503c\u53ea\u7559\u503c\u90a3\u4e00\u6bb5
        assertEquals("21", WheelMath.clean("\u5df2\u9009\u4e2d\uff0c21"))
        assertEquals("21", WheelMath.clean("Selected, 21"))
        assertEquals("21", WheelMath.clean("21 (selected)"))
        assertEquals("21\u70b9", WheelMath.clean("21\u70b9"))
        assertEquals("\u5df2\u9009\u4e2d\uff0c\u4e0b\u5348", WheelMath.clean("\u5df2\u9009\u4e2d\uff0c\u4e0b\u5348"))
        assertEquals(null, WheelMath.clean(null))
    }

    /** \u771f\u673a\u4e0a\u7684\u65f6\u949f:24 \u5c0f\u65f6\u7684\u65f6\u3001\u5206\u4e24\u4e2a\u6eda\u8f6e\u90fd\u5faa\u73af,\u9009\u4e2d\u9879\u53eb\u300c\u5df2\u9009\u4e2d\uff0c21\u300d,\u4e0a\u4e0b\u662f 20\u300122\u3002 */
    @Test fun stepsFromASelectedLabelWithStatePrefix() {
        val near = listOf("20", "\u5df2\u9009\u4e2d\uff0c21", "22")
        // \u770b\u4e0d\u51fa\u5faa\u73af\u65f6\u6309\u6570\u5dee\u8d70(\u5f80\u56de 14 \u683c,\u5faa\u73af\u7684\u6eda\u8f6e\u4e5f\u5230\u5f97\u4e86)
        assertEquals(-14, WheelMath.stepsTo(near, 1, "7"))
        // \u4e4b\u524d\u770b\u51fa\u8fc7 0–23 \u5faa\u73af,\u6216\u773c\u524d\u5c31\u770b\u5f97\u5230 23 → 0:\u8d70\u8fd1\u7684\u4e00\u8fb9,\u5f80\u524d 10 \u683c
        assertEquals(10, WheelMath.stepsTo(near, 1, "7", knownModulus = 24))
        assertEquals(10, WheelMath.stepsTo(listOf("18", "19", "20", "\u5df2\u9009\u4e2d\uff0c21", "22", "23", "0"), 3, "7"))
        // \u5206:21 → 25 \u5f80\u524d 4 \u683c
        assertEquals(4, WheelMath.stepsTo(near, 1, "25"))
        assertEquals(1, WheelMath.stepsTo(listOf("Selected, 21", "22"), 0, "22"))
        assertEquals(-1, WheelMath.stepsTo(listOf("20\u70b9", "21\u70b9", "22\u70b9"), 1, "20"))
    }

    @Test fun selectedItemPrefersTheSelectedFlag() {
        val items = listOf(WheelMath.Item("20", 100, 100), WheelMath.Item("\u5df2\u9009\u4e2d\uff0c21", 100, 180, selected = true), WheelMath.Item("22", 100, 260))
        assertEquals(1, WheelMath.selectedIndex(items, 260, 80))
        // \u6ca1\u6709\u6807\u7740\u9009\u4e2d\u7684:\u4e2d\u7ebf\u4e0a\u7684
        assertEquals(2, WheelMath.selectedIndex(items.map { it.copy(selected = false) }, 260, 80))
    }

    /**
     * \u539f\u7248\u6570\u5b57\u6eda\u8f6e\u6709\u65f6\u53ea\u62a5\u4e0a\u4e0b\u4e24\u683c(39\u300141),\u4e2d\u95f4\u90a3\u4e00\u683c\u6ca1\u62a5\u51fa\u6765:\u4e0d\u80fd\u62ff\u79bb\u4e2d\u7ebf\u6700\u8fd1\u7684\u90bb\u5c45(39)\u5f53\u9009\u4e2d\u7684,
     * \u90a3\u6837\u505c\u5728 40 \u4e5f\u8bfb\u6210 39\u3002\u5404\u9879\u5e26\u7740\u9ad8\u5ea6\u65f6\u53ea\u8ba4\u76d6\u4f4f\u4e2d\u7ebf\u7684;\u6ca1\u6709\u5c31\u6309\u4e0a\u4e0b\u4e24\u9879\u63a8\u51fa\u4e2d\u95f4\u7684\u3002
     */
    @Test fun missingCenterItemIsNotReplacedByANeighbour() {
        val pair = listOf(WheelMath.Item("39", 100, 100, height = 120), WheelMath.Item("41", 100, 340, height = 120))
        assertEquals(-1, WheelMath.selectedIndex(pair, 220, 240))
        val three = listOf(pair[0], WheelMath.Item("40", 100, 220, height = 80), pair[1])
        assertEquals(1, WheelMath.selectedIndex(three, 220, 120))
        assertEquals("40", WheelMath.between("39", "41"))
        assertEquals("00", WheelMath.between("59", "01"))
        assertEquals("23", WheelMath.between("22", "0"))
        assertEquals("0", WheelMath.between("23", "1"))
        assertEquals("1", WheelMath.between("12", "2"))
        assertEquals("12", WheelMath.between("11", "1"))
        assertEquals("12", WheelMath.between("1", "11"))
        assertEquals("12\u70b9", WheelMath.between("11\u70b9", "1\u70b9"))
        assertEquals("0", WheelMath.between("1", "59"))
        assertEquals("09\u70b9", WheelMath.between("08\u70b9", "10\u70b9"))
        assertEquals(null, WheelMath.between("39", "40"))
        assertEquals(null, WheelMath.between("5", "30"))
        assertEquals(null, WheelMath.between("\u4e0a\u5348", "\u4e0b\u5348"))
    }

    @Test fun columnDropsTitlesAndButtonsAroundTheWheel() {
        val items = listOf(
            WheelMath.Item("\u5c0f\u65f6", 100, 20),
            WheelMath.Item("20", 100, 300), WheelMath.Item("21", 100, 380), WheelMath.Item("22", 100, 460),
            WheelMath.Item("\u786e\u5b9a", 100, 900),
        )
        assertEquals(listOf("20", "21", "22"), WheelMath.column(items, 2).map { it.text })
        assertEquals(items.take(2), WheelMath.column(items.take(2), 1))
    }

    @Test fun matchingTextIsWholeOrAffix() {
        assertTrue(WheelMath.matches("\u5317\u4eac\u5e02", "\u5317\u4eac"))
        assertTrue(WheelMath.matches("PM", "pm"))
        assertTrue(WheelMath.matches("\u4e0b\u5348", "\u4e0b\u5348"))
        assertFalse(WheelMath.matches("\u4e0a\u5348", "\u4e0b\u5348"))
        assertFalse(WheelMath.matches("\u5357\u4eac", "\u5317\u4eac\u5e02"))
    }

    @Test fun wrapLengthFromVisibleItems() {
        assertEquals(60, WheelMath.modulus(listOf("58", "59", "00", "01", "02")))
        assertEquals(24, WheelMath.modulus(listOf("22", "23", "0", "1")))
        assertEquals(12, WheelMath.modulus(listOf("11", "12", "1", "2")))
        assertNull(WheelMath.modulus(listOf("07", "08", "09")))
        assertNull(WheelMath.modulus(listOf("\u4e0a\u5348", "\u4e0b\u5348")))
        assertNull(WheelMath.modulus(listOf("5")))
    }

    @Test fun distanceTakesTheShortWayRoundWhenItWraps() {
        assertEquals(40, WheelMath.distance(0, 40, null))
        assertEquals(-20, WheelMath.distance(0, 40, 60))
        assertEquals(2, WheelMath.distance(59, 1, 60))
        assertEquals(-3, WheelMath.distance(2, 23, 24))
        assertEquals(10, WheelMath.distance(2026, 2036, null))
        assertEquals(0, WheelMath.distance(7, 7, 60))
    }

    @Test fun movedAcrossTheWrapIsOneStep() {
        assertEquals(1, WheelMath.moved("59", "00", 60))
        assertEquals(-59, WheelMath.moved("59", "00", null))
        assertNull(WheelMath.moved("\u4e0a\u5348", "\u4e0b\u5348", null))
    }

    @Test fun itemHeightIsTheMedianGap() {
        assertEquals(100, WheelMath.itemHeight(listOf(300, 100, 200, 400)))
        assertEquals(100, WheelMath.itemHeight(listOf(100, 200, 300, 600)))
        assertNull(WheelMath.itemHeight(listOf(100)))
        assertNull(WheelMath.itemHeight(emptyList()))
    }

    @Test fun selectedIsTheItemOnTheCenterLine() {
        assertEquals(2, WheelMath.selected(listOf(100, 200, 300, 400, 500), 310, 100))
        // \u6ca1\u6709\u6b63\u5bf9\u4e2d\u7ebf\u7684(\u6574\u4e2a\u6eda\u8f6e\u5728\u522b\u5904)
        assertEquals(-1, WheelMath.selected(listOf(100, 200), 900, 100))
        assertEquals(-1, WheelMath.selected(emptyList(), 0, null))
    }

    @Test fun stepsToVisibleTargetFollowsPosition() {
        val visible = listOf("\u4e0a\u5348", "\u4e0b\u5348")
        assertEquals(1, WheelMath.stepsTo(visible, 0, "\u4e0b\u5348"))
        assertEquals(-1, WheelMath.stepsTo(visible, 1, "\u4e0a\u5348"))
        // \u6570\u5b57:\u76ee\u6807\u5728\u773c\u524d\u6309\u4f4d\u7f6e,\u4e0d\u5728\u6309\u6570\u5dee(\u5faa\u73af\u770b\u5f97\u51fa\u6765\u5c31\u8d70\u8fd1\u7684\u4e00\u8fb9)
        assertEquals(2, WheelMath.stepsTo(listOf("07", "08", "09", "10", "11"), 2, "11"))
        assertEquals(31, WheelMath.stepsTo(listOf("07", "08", "09", "10", "11"), 2, "40"))
        assertEquals(-19, WheelMath.stepsTo(listOf("58", "59", "00", "01", "02"), 2, "41"))
        assertEquals(-31, WheelMath.stepsTo(listOf("07", "08", "09", "10", "11"), 2, "40", increasingForward = false))
        // \u6587\u5b57\u5217\u8868\u3001\u76ee\u6807\u4e0d\u5728\u773c\u524d:\u4e0d\u77e5\u9053
        assertNull(WheelMath.stepsTo(listOf("\u5317\u4eac", "\u5929\u6d25", "\u4e0a\u6d77"), 1, "\u5e7f\u5dde"))
        assertNull(WheelMath.stepsTo(listOf("07"), 5, "9"))
    }

    @Test fun dragsSplitIntoWheelSizedPieces() {
        assertEquals(listOf(300), WheelMath.drags(3, 100, 400))
        assertEquals(listOf(400, 400, 200), WheelMath.drags(10, 100, 450))
        assertEquals(listOf(-200), WheelMath.drags(-2, 100, 400))
        assertEquals(emptyList<Int>(), WheelMath.drags(0, 100, 400))
        // \u4e00\u6b21\u81f3\u5c11\u62d6\u4e00\u683c
        assertEquals(listOf(100, 100), WheelMath.drags(2, 100, 50))
    }

    @Test fun calibrationFromWhatADragActuallyMoved() {
        assertEquals(120, WheelMath.calibrated(600, 5))
        assertEquals(120, WheelMath.calibrated(-600, -5))
        assertNull(WheelMath.calibrated(600, 0))
    }

    @Test fun wheelShapeIsShortCenteredEvenlySpacedValues() {
        fun items(vararg t: String, x: Int = 500, gap: Int = 100) = t.mapIndexed { i, s -> WheelMath.Item(s, x, 200 + i * gap) }
        assertTrue(WheelMath.looksLikeWheel(items("08", "09", "10", "11", "12"), 400, 600))
        assertTrue(WheelMath.looksLikeWheel(items("\u4e0a\u5348", "\u4e0b\u5348", "\u665a\u4e0a"), 400, 600))
        // \u9760\u5de6\u6392\u7684\u8bbe\u7f6e\u9879\u3001\u592a\u957f\u7684\u6587\u5b57\u3001\u91cd\u590d\u7684\u3001\u592a\u5c11\u7684\u3001\u95f4\u8ddd\u4e71\u7684\u90fd\u4e0d\u7b97
        assertFalse(WheelMath.looksLikeWheel(items("Wi-Fi", "\u84dd\u7259", "\u663e\u793a", x = 120), 0, 1000))
        assertFalse(WheelMath.looksLikeWheel(items("\u4eca\u5929\u4e0b\u5348\u4e09\u70b9\u5f00\u4f1a\u522b\u5fd8\u4e86", "\u597d\u7684", "\u6536\u5230"), 400, 600))
        assertFalse(WheelMath.looksLikeWheel(items("1", "1", "1"), 400, 600))
        assertFalse(WheelMath.looksLikeWheel(items("1", "2"), 400, 600))
        assertFalse(WheelMath.looksLikeWheel(listOf(WheelMath.Item("1", 500, 100), WheelMath.Item("2", 500, 200), WheelMath.Item("3", 500, 500)), 400, 600))
    }
}
