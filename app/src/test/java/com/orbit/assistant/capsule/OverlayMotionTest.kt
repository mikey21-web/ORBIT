package com.orbit.assistant.capsule

import androidx.compose.ui.MotionDurationScale
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OverlayMotionTest {
    @Test fun reducedMotionSkipsTheAnimation() = runTest {
        var animated = false
        runOverlayClose(reduceMotion = true) { animated = true }
        assertFalse(animated)
    }

    @Test fun normalAnimationFinishesBeforeClose() = runTest {
        val events = mutableListOf<String>()
        runOverlayClose(reduceMotion = false) {
            events += "start"
            delay(100)
            events += "end"
        }
        events += "closed"
        assertEquals(listOf("start", "end", "closed"), events)
    }

    @Test fun missingFramesCannotKeepTheOverlayClosingForever() = runTest {
        var returned = false
        runOverlayClose(reduceMotion = false) { awaitCancellation() }
        returned = true
        assertTrue("\u52a8\u753b\u6c38\u8fdc\u4e0d\u6765\u4e0b\u4e00\u5e27\u65f6\u4e5f\u8981\u56de\u5230\u8c03\u7528\u65b9\u6536\u5c3e", returned)
    }

    @Test fun systemSlowMotionGetsEnoughTimeToFinish() = runTest {
        var finished = false
        val slow = object : MotionDurationScale {
            override val scaleFactor = 10f
        }
        withContext(slow) {
            runOverlayClose(reduceMotion = false) {
                delay(1_000)
                finished = true
            }
        }
        assertTrue(finished)
    }

    @Test fun reducedMotionSkipsTheOpenAnimation() = runTest {
        var animated = false
        runOverlayOpen(reduceMotion = true) { animated = true }
        assertFalse(animated)
    }

    @Test fun normalAnimationFinishesBeforeOpenTimeout() = runTest {
        val events = mutableListOf<String>()
        runOverlayOpen(reduceMotion = false) {
            events += "start"
            delay(100)
            events += "end"
        }
        events += "settled"
        assertEquals(listOf("start", "end", "settled"), events)
    }

    @Test fun missingFramesCannotKeepTheOverlayOpeningForever() = runTest {
        var returned = false
        runOverlayOpen(reduceMotion = false) { awaitCancellation() }
        returned = true
        assertTrue("\u6d6e\u5c42\u62ff\u4e0d\u5230\u4e0b\u4e00\u5e27\u65f6\u4e5f\u8981\u56de\u5230\u8c03\u7528\u65b9\u5c31\u4f4d", returned)
    }

    @Test fun openSystemSlowMotionGetsEnoughTimeToFinish() = runTest {
        var finished = false
        val slow = object : MotionDurationScale {
            override val scaleFactor = 10f
        }
        withContext(slow) {
            runOverlayOpen(reduceMotion = false) {
                delay(1_000)
                finished = true
            }
        }
        assertTrue(finished)
    }
}
