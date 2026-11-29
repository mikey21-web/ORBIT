package com.orbit.assistant.core.agent

import com.orbit.assistant.core.model.Message
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** \u89e6\u53d1\u70b9\u521a\u597d\u4e0d\u4f4e\u4e8e [trigger] \u7684\u6700\u5c0f\u7a97\u53e3(\u89e6\u53d1\u70b9\u968f\u7a97\u53e3\u5355\u8c03\u4e0d\u51cf)\u3002 */
internal fun windowFor(trigger: Int): Int {
    var lo = 1
    var hi = 100_000_000
    while (lo < hi) {
        val mid = (lo + hi) / 2
        if (ContextLimits.of(mid).trigger >= trigger) hi = mid else lo = mid + 1
    }
    return lo
}

/** \u8fd8\u6ca1\u6821\u51c6\u65f6\u6574\u4efd\u8bf7\u6c42\u7684\u4f30\u7b97(\u6d88\u606f + \u56fa\u5b9a\u5f00\u9500,\u4e58 [ContextCompressor.UNCALIBRATED_SCALE])\u3002 */
internal fun uncalibrated(ms: List<Message>, overhead: Int = 0) = UsageMeter.of(ms, overhead, ContextCompressor.UNCALIBRATED_SCALE)

class ContextLimitsTest {
    @Test fun smallLocalWindow32k() {
        val l = ContextLimits.of(32_000)
        // \u8f93\u51fa\u9884\u7559 8K(\u7a97\u53e3\u7684\u56db\u5206\u4e4b\u4e00),\u4f59\u91cf 6K(\u53ef\u7528\u7684\u56db\u5206\u4e4b\u4e00)
        assertEquals(24_000, l.usable)
        assertEquals(6_000, l.margin)
        assertEquals(18_000, l.trigger)
        assertEquals(12_000, l.target)
        // \u56fa\u5b9a\u5f00\u9500 11K \u7b97\u5728\u6574\u4efd\u8bf7\u6c42\u91cc,\u4e0d\u518d\u4ece\u89e6\u53d1\u70b9\u91cc\u6263\u7b2c\u4e8c\u6b21:\u6d88\u606f\u8fd8\u6709 7K \u53ef\u7528,\u4e0d\u4f1a\u4e00\u5f00\u5c40\u5c31\u538b
        assertTrue(l.trigger - 11_000 >= 7_000)
    }

    @Test fun commonWindow128k() {
        val l = ContextLimits.of(128_000)
        assertEquals(108_000, l.usable)
        assertEquals(95_000, l.trigger)
        assertEquals(54_000, l.target)
    }

    @Test fun hugeWindow1m() {
        val l = ContextLimits.of(1_000_000)
        assertEquals(980_000, l.usable)
        assertEquals(967_000, l.trigger)
        assertEquals(490_000, l.target)
    }

    @Test fun triggerNeverBelowFloorNorAboveUsable() {
        for (w in listOf(100, 1_000, 4_096, 8_192, 32_000, 128_000, 1_000_000)) {
            val l = ContextLimits.of(w)
            assertTrue("$w", l.trigger >= w * ContextLimits.MIN_TRIGGER_SHARE && l.trigger <= l.usable)
            assertTrue("$w", l.target < l.trigger)
        }
        // \u6309\u6a21\u578b\u7ed9\u7684\u89e6\u53d1\u70b9:\u9650\u5728\u4e0b\u9650\u548c\u53ef\u7528\u7a97\u53e3\u4e4b\u95f4;\u76ee\u6807\u8ddf\u7740\u964d
        assertEquals(16_000, ContextLimits.of(32_000, triggerOverride = 1_000).trigger)
        assertEquals(24_000, ContextLimits.of(32_000, triggerOverride = 99_999).trigger)
        val low = ContextLimits.of(1_000_000, triggerOverride = 600_000)
        assertEquals(600_000, low.trigger)
        assertEquals(490_000, low.target)
        assertEquals(0, ContextLimits.of(0).trigger)
    }
}
