package com.orbit.assistant.capsule

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Test

class CapsuleCardScaleTest {
    @Test fun defaultsToNormal() {
        assertEquals(CapsuleCardScale.Normal, CapsuleCardScale.DEFAULT)
        assertEquals(1f, CapsuleCardScale.DEFAULT.factor, 0f)
    }

    @Test fun unknownPercentFallsBackToNormal() {
        assertEquals(CapsuleCardScale.Normal, CapsuleCardScale.parse(101))
        assertEquals(CapsuleCardScale.Normal, CapsuleCardScale.parse(0))
        assertEquals(CapsuleCardScale.XLarge, CapsuleCardScale.parse(130))
    }

    @Test fun normalKeepsTodaySWidth() {
        // \u6807\u51c6\u6863\u4e0e\u73b0\u72b6\u4e00\u81f4:\u653e\u5f97\u4e0b\u5c31 322dp,\u7a84\u5c4f\u4e0a\u8ba9\u5230\u5c4f\u5bbd−24dp,\u6781\u7a84\u4e0d\u4f4e\u4e8e 240dp
        assertEquals(322.dp, CapsuleCardScale.Normal.width(600))
        assertEquals(322.dp, CapsuleCardScale.Normal.width(360))
        assertEquals(296.dp, CapsuleCardScale.Normal.width(320))
        assertEquals(240.dp, CapsuleCardScale.Normal.width(250))
    }

    @Test fun scaledWidthNeverLeavesTheSamePixelBounds() {
        for (s in CapsuleCardScale.entries) {
            // \u6e32\u67d3\u5bbd = \u539f\u59cb dp × factor,\u6362\u7b97\u540e\u4efb\u610f\u6863\u4f4d\u90fd\u843d\u5728\u548c\u6807\u51c6\u6863\u540c\u4e00\u4e2a\u7b49\u6548\u533a\u95f4:
            // [240dp, \u5c4f\u5bbd−24dp];\u8d85\u7a84\u5c4f(\u5c4f\u5bbd−24 < 240)\u4e0a\u548c\u73b0\u72b6\u4e00\u6837\u6309\u4e0b\u9650 240dp \u7b97
            for (screen in listOf(250, 320, 360, 411, 600, 840)) {
                val rendered = s.width(screen) * s.factor
                val upper = maxOf(screen - 24, 240).dp
                assert(rendered <= upper + 0.01.dp) { "$s on $screen -> $rendered" }
                assert(rendered >= 240.dp - 0.01.dp) { "$s on $screen -> $rendered" }
            }
        }
    }

    @Test fun wideScreenKeepsFullCardWidthWhenItFits() {
        // 600dp \u5bbd\u7684\u5c4f(\u6298\u53e0\u5c4f\u5c55\u5f00)\u4e0a,130% \u6e32\u67d3 322×1.3=418.6dp,\u4ecd\u653e\u5f97\u4e0b 576dp,\u6240\u4ee5\u4e0d\u538b\u5bbd
        assertEquals(322.dp, CapsuleCardScale.XLarge.width(600))
        // 360dp \u7a84\u5c4f\u4e0a\u538b\u5230\u5c4f\u5bbd−24dp \u7684\u7b49\u6548
        assertEquals(336.dp, CapsuleCardScale.XLarge.width(360) * CapsuleCardScale.XLarge.factor)
    }
}
