package com.orbit.assistant.cap.phone.a11y

import com.orbit.assistant.cap.phone.display.FrameMath
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StillFrameReadTest {
    private val cells = FrameMath.GRID_W * FrameMath.GRID_H
    private val pageA = IntArray(cells) { 200 }
    private val pageB = IntArray(cells) { 20 }
    /** \u6bcf 50 ms \u90fd\u4e0d\u4e00\u6837\u7684\u8fc7\u6e21\u5e27(\u9875\u9762\u5728\u6ed1\u5165\u3001\u952e\u76d8\u5728\u5347\u8d77)\u3002 */
    private fun moving(t: Long) = IntArray(cells) { ((t / 50 * 37 + it * 11) % 256).toInt() }
    /** A \u9875\u4e0a\u6709\u4e00\u5c0f\u5757\u4e00\u76f4\u5728\u52a8(\u52a8\u56fe\u5934\u50cf):\u53ea\u52a8\u51e0\u683c\u3002 */
    private fun animatedA(t: Long) = pageA.copyOf().also { f -> for (i in 0 until 4) f[i] = if ((t / 100) % 2 == 0L) 0 else 255 }

    private class Clock { var now = 0L }

    @Test fun waitsForTheTransitionToEndBeforeReading() = runTest {
        val c = Clock()
        val frame = { if (c.now < 500) moving(c.now) else pageA }
        var readAt = -1L
        val r = StillFrameRead.read({ c.now }, { c.now += it }, frame) { readAt = c.now; "lines" }
        assertEquals("lines", r)
        assertTrue("read at $readAt", readAt >= 500)
    }

    @Test fun smallAnimationsDoNotDiscardTheText() = runTest {
        val c = Clock()
        // \u5934\u50cf\u4e00\u76f4\u5728\u52a8:\u7b49\u5230\u4e0a\u9650\u5c31\u8ba4,\u8ba4\u5b8c\u53ea\u6709\u90a3\u51e0\u683c\u53d8\u4e86,\u7167\u7528
        val r = StillFrameRead.read({ c.now }, { c.now += it }, { animatedA(c.now) }) { c.now += 300; "lines" }
        assertEquals("lines", r)
        assertTrue(c.now <= StillFrameRead.STILL_CAP_MS + 400)
    }

    @Test fun pageSwitchDuringRecognitionReadsAgainOnTheNewPage() = runTest {
        val c = Clock()
        var reads = 0
        // \u7b2c\u4e00\u6b21\u8ba4\u7684\u65f6\u5019\u6362\u4e86\u9875:\u4e22\u6389,\u6309\u65b0\u7684\u4e00\u9875\u518d\u8ba4
        val r = StillFrameRead.read({ c.now }, { c.now += it }, { if (reads == 0 || c.now < 1_000) pageA else pageB }) {
            reads++
            if (reads == 1) c.now = 1_000
            "read $reads"
        }
        assertEquals("read 2", r)
        // \u4e00\u76f4\u5728\u6574\u9875\u53d8:\u8ba4\u4e24\u6b21\u90fd\u5bf9\u4e0d\u4e0a,\u4e0d\u7ed9
        var n = 0
        assertNull(StillFrameRead.read({ c.now }, { c.now += it }, { if (n % 2 == 0) pageA else pageB }) { n++; "x" })
    }

    @Test fun noFrameMeansNothingToRead() = runTest {
        val c = Clock()
        assertNull(StillFrameRead.read<String>({ c.now }, { c.now += it }, { null }) { null })
        assertTrue(StillFrameRead.awaitStill({ c.now }, { c.now += it }, { null }))
        assertFalse(StillFrameRead.awaitStill({ c.now }, { c.now += it }, { moving(c.now) }))
    }

    @Test fun pageChangedNeedsAQuarterOfTheScreen() {
        val few = pageA.copyOf().also { for (i in 0 until 10) it[i] = 0 }
        assertTrue(FrameMath.differs(pageA, few))
        assertFalse(FrameMath.pageChanged(pageA, few))
        assertTrue(FrameMath.pageChanged(pageA, pageB))
        assertFalse(FrameMath.pageChanged(null, pageB))
    }
}
