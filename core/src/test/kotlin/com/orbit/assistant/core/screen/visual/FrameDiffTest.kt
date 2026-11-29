package com.orbit.assistant.core.screen.visual

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** \u753b\u9762\u7c97\u6bd4\u8f83:\u5408\u6210\u7684\u753b\u9762(\u50cf\u7d20\u51fd\u6570),\u6574\u5c4f\u4e0e\u76ee\u6807\u533a\u57df\u5206\u522b\u7b97\u53d8\u4e86\u591a\u5c11\u3002 */
class FrameDiffTest {
    private val w = 1080
    private val h = 2400
    private fun gray(v: Int) = (0xff shl 24) or (v shl 16) or (v shl 8) or v

    /** \u767d\u5e95,[boxes] \u91cc\u7684\u77e9\u5f62(\u50cf\u7d20)\u6d82\u6210 [v]\u3002 */
    private fun frame(v: Int = 0, vararg boxes: IntArray) = FrameGrid.sample(w, h) { x, y ->
        if (boxes.any { x in it[0] until it[2] && y in it[1] until it[3] }) gray(v) else gray(255)
    }!!

    @Test fun sameFrameHasNoChange() {
        val c = FrameDiff.compare(frame(), frame())!!
        assertEquals(0.0, c.whole, 0.0)
        assertFalse(c.visible); assertFalse(c.large)
    }

    @Test fun cursorSizedChangeIsNotVisible() {
        val c = FrameDiff.compare(frame(), frame(0, intArrayOf(500, 1000, 504, 1040)))!!
        assertFalse(c.visible)
    }

    @Test fun toggleInTheTargetRegionIsVisibleThereButSmallOverall() {
        val toggle = intArrayOf(880, 300, 1040, 400)
        val c = FrameDiff.compare(frame(), frame(0, toggle), roi = listOf(800, 110, 970, 180))!!
        assertTrue(c.whole < FrameTuning.FRAME_LARGE)
        assertTrue(c.region!! >= FrameTuning.REGION_VISIBLE)
        assertTrue(c.visible)
    }

    @Test fun newPageIsLarge() {
        val c = FrameDiff.compare(frame(), frame(30, intArrayOf(0, 0, w, h * 2 / 3)))!!
        assertTrue(c.large)
    }

    @Test fun mismatchedOrMissingFramesAreUnknown() {
        assertNull(FrameDiff.compare(null, frame()))
        assertNull(FrameDiff.compare(frame(), FrameGrid(2, 2, IntArray(4))))
        assertNull(FrameGrid.sample(10, 10) { _, _ -> 0 })
        assertNotNull(FrameDiff.compare(frame(), frame(), roi = listOf(0, 0, 999, 999))!!.region)
    }
}
