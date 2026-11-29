package com.orbit.assistant.chat.ui

import com.orbit.assistant.chat.ui.PipPhysics.Corner
import org.junit.Assert.assertEquals
import org.junit.Test

class PipPhysicsTest {
    // 1080×2400 \u7684\u5c4f\u5e55:\u9876\u680f\u5360 300(\u542b\u72b6\u6001\u680f)\u3001\u8f93\u5165\u680f\u5360 250(\u542b\u5bfc\u822a\u680f),\u7cfb\u7edf\u680f\u662f 60 \u548c 40
    private val collapsedTop = 300f
    private val collapsedBottom = 250f
    private val safeTop = 60f
    private val safeBottom = 40f

    @Test fun collapsedPipKeepsClearOfTheTopBarAndComposer() {
        assertEquals(collapsedTop to collapsedBottom, insets(1f))
    }

    @Test fun expandedPipOnlyAvoidsTheSystemBars() {
        assertEquals(safeTop to safeBottom, insets(0f))
    }

    @Test fun insetsSlideBetweenTheTwoStates() {
        val (top, bottom) = insets(0.5f)
        assertEquals(180f, top, 0.01f)
        assertEquals(145f, bottom, 0.01f)
        // \u8d8a\u51fa\u8303\u56f4\u7684\u6bd4\u4f8b\u5939\u4f4f
        assertEquals(collapsedTop to collapsedBottom, insets(3f))
        assertEquals(safeTop to safeBottom, insets(-1f))
    }

    @Test fun expandedPipReachesTheScreenEdges() {
        val pipWidth = 220f
        val pipHeight = 470f
        val margin = 30f
        val collapsed = PipPhysics.Bounds(1080f, 2400f, pipWidth, pipHeight, margin, collapsedTop, collapsedBottom)
        val expanded = PipPhysics.Bounds(1080f, 2400f, pipWidth, pipHeight, margin, safeTop, safeBottom)
        // \u5c55\u5f00\u65f6\u4e0a\u8fb9\u8d34\u7740\u72b6\u6001\u680f\u3001\u4e0b\u8fb9\u8d34\u7740\u5bfc\u822a\u680f:\u6574\u5c4f\u90fd\u80fd\u505c,\u4e0d\u53ea\u5728\u4e2d\u95f4
        assertEquals(30f to 90f, expanded.position(Corner.TopStart))
        assertEquals(830f to 1860f, expanded.position(Corner.BottomEnd))
        // \u6536\u8d77\u65f6\u4ecd\u7136\u5728\u9876\u680f\u4e0b\u9762\u3001\u8f93\u5165\u680f\u4e0a\u9762
        assertEquals(30f to 330f, collapsed.position(Corner.TopStart))
        assertEquals(830f to 1650f, collapsed.position(Corner.BottomEnd))
    }

    private fun insets(share: Float): Pair<Float, Float> =
        PipPhysics.restingInsets(collapsedTop, collapsedBottom, safeTop, safeBottom, share)
}
