package com.orbit.assistant.task

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExactAlarmGuideTest {
    // \u6ca1\u6709\u51c6\u65f6\u95f9\u949f\u6743\u9650\u65f6\u53ea\u4e3b\u52a8\u63d0\u9192\u4e00\u6b21;\u6709\u6743\u9650\u4e0d\u6253\u6270
    @Test fun promptsOnceOnlyWhenPermissionMissing() {
        assertTrue(ExactAlarmGuide.shouldPrompt(granted = false, prompted = false))
        assertFalse(ExactAlarmGuide.shouldPrompt(granted = false, prompted = true))
        assertFalse(ExactAlarmGuide.shouldPrompt(granted = true, prompted = false))
    }
}
