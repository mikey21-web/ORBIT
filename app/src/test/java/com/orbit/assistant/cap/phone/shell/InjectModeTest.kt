package com.orbit.assistant.cap.phone.shell

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * \u6ce8\u5165\u65b9\u5f0f:\u6309\u952e\u7b49\u7cfb\u7edf\u5b9a\u4e0b\u6295\u7ed9\u8c01,\u6ca1\u6295\u51fa\u53bb\u5c31\u62a5\u5931\u8d25(\u8c03\u7528\u65b9\u624d\u4f1a\u9000\u56de);\u89e6\u6478\u7167\u65e7\u4e0d\u7b49\u3002
 * \u4e00\u5bf9\u6309\u4e0b/\u62ac\u8d77:\u6309\u4e0b\u6ca1\u6210\u624d\u9000\u56de,\u6309\u4e0b\u6210\u4e86\u53ea\u8865\u62ac\u8d77\u3002
 */
class InjectModeTest {
    // InputManager.INJECT_INPUT_EVENT_MODE_*
    private val async = 0
    private val waitForResult = 1
    private val waitForFinish = 2

    @Test fun keysWaitForTheDispatchResult() {
        assertEquals(waitForResult, ShellService.injectMode(key = true, waitForFinish = false))
    }

    @Test fun touchesStayAsync() {
        assertEquals(async, ShellService.injectMode(key = false, waitForFinish = false))
    }

    @Test fun explicitWaitForFinishWins() {
        assertEquals(waitForFinish, ShellService.injectMode(key = true, waitForFinish = true))
        assertEquals(waitForFinish, ShellService.injectMode(key = false, waitForFinish = true))
    }

    @Test fun undeliveredDownFallsBack() {
        var ups = 0
        var fallbacks = 0
        assertTrue(ShellService.sendPair({ false }, { ups++; true }, { fallbacks++; true }))
        assertEquals(1, fallbacks)
        assertEquals(0, ups)
        assertFalse(ShellService.sendPair({ false }, { true }, { false }))
    }

    @Test fun deliveredDownNeverFallsBackAndRetriesUpOnce() {
        var ups = 0
        var fallbacks = 0
        assertFalse(ShellService.sendPair({ true }, { ups++; false }, { fallbacks++; true }))
        assertEquals(2, ups)
        assertEquals(0, fallbacks)
    }
}
