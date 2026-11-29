package com.orbit.assistant.selfcheck

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** \u81ea\u68c0\u6309\u8fd4\u56de:\u8f93\u5165\u6cd5\u5f39\u7740\u65f6\u6309\u7684\u90a3\u51e0\u4e0b\u662f\u6536\u8d77\u8f93\u5165\u6cd5,\u4e0d\u7b97\u5728\u6b21\u6570\u91cc;\u603b\u4e0b\u6570\u6709\u4e0a\u9650\u3002 */
class BackPressesTest {
    /** \u4e00\u5757\u5c4f:\u8f93\u5165\u6cd5\u8981\u6309 [imePresses] \u4e0b\u624d\u6536\u8d77(\u5148\u6e05\u6ca1\u4e0a\u5c4f\u7684\u5b57\u3001\u518d\u6536\u8d77),\u4e4b\u540e\u518d\u6309 [pageLeavesAfter] \u4e0b\u9875\u9762\u79bb\u5f00\u3002 */
    private class Screen(var imePresses: Int, val pageLeavesAfter: Int = 1) {
        var presses = 0
        private var pageBacks = 0
        var gone = false
        fun press() {
            presses++
            if (imePresses > 0) imePresses-- else if (++pageBacks >= pageLeavesAfter) gone = true
        }
    }

    private fun run(screen: Screen, tries: Int = 2, max: Int = 5) = runBlocking {
        BackPresses.until(tries, max, { screen.imePresses > 0 }, { screen.press() }, { screen.gone })
    }

    @Test fun keyboardThatTakesTwoPressesNoLongerFailsTheCheck() {
        // \u539f\u6765\u4e24\u4e0b\u90fd\u88ab\u8f93\u5165\u6cd5\u5403\u6389\u5c31\u5224\u5931\u8d25
        val screen = Screen(imePresses = 2)
        assertTrue(run(screen))
        assertEquals(3, screen.presses)
    }

    @Test fun withoutKeyboardOnlyTheTriesCount() {
        val screen = Screen(imePresses = 0, pageLeavesAfter = Int.MAX_VALUE)
        assertFalse(run(screen))
        assertEquals(2, screen.presses)
    }

    @Test fun keyboardThatNeverHidesStopsAtTheCap() {
        val screen = Screen(imePresses = Int.MAX_VALUE)
        assertFalse(run(screen))
        assertEquals(5, screen.presses)
    }

    @Test fun firstPressLeavingIsEnough() {
        val screen = Screen(imePresses = 0)
        assertTrue(run(screen))
        assertEquals(1, screen.presses)
    }
}
