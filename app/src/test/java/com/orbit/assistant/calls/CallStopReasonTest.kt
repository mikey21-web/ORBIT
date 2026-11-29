package com.orbit.assistant.calls

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CallStopReasonTest {
    @Test fun closingMediaAfterTakeoverDoesNotReplaceHistoryOutcome() {
        val stop = CallStopReason()
        val takeover = "\u5df2\u505c\u6b62 AI\uff0c\u901a\u8bdd\u4ea4\u7ed9\u7cfb\u7edf\u62e8\u53f7\u5668"
        assertTrue(stop.record(takeover))
        assertFalse(stop.record("AI \u97f3\u9891\u8fde\u63a5\u5931\u8d25\uff0c\u7535\u8bdd\u7531\u7cfb\u7edf\u5904\u7406"))
        stop.refine("\u5df2\u8fbe\u5230 AI \u901a\u8bdd\u65f6\u957f\u4e0a\u9650", "\u8fbe\u5230\u65f6\u957f\u4e0a\u9650\uff0cAndroid \u5df2\u6302\u65ad")
        assertEquals(takeover, stop.value)
    }

    @Test fun aGenuineMediaFailureStaysRecordedWhenCallLaterEnds() {
        val stop = CallStopReason()
        val mediaFailure = "AI \u97f3\u9891\u8fde\u63a5\u5931\u8d25\uff0c\u7535\u8bdd\u7531\u7cfb\u7edf\u5904\u7406"
        assertTrue(stop.record(mediaFailure))
        assertFalse(stop.record("\u901a\u8bdd\u5df2\u7ed3\u675f"))
        assertEquals(mediaFailure, stop.value)
    }

    @Test fun timeoutMayBeRefinedWithItsOwnTelecomResult() {
        val stop = CallStopReason()
        val timeout = "\u5df2\u8fbe\u5230 AI \u901a\u8bdd\u65f6\u957f\u4e0a\u9650"
        assertTrue(stop.record(timeout))
        stop.refine(timeout, "\u8fbe\u5230\u65f6\u957f\u4e0a\u9650\uff0cAndroid \u5df2\u6302\u65ad")
        assertEquals("\u8fbe\u5230\u65f6\u957f\u4e0a\u9650\uff0cAndroid \u5df2\u6302\u65ad", stop.value)
    }
}
