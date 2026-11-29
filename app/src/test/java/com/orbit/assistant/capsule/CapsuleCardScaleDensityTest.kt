package com.orbit.assistant.capsule

import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * \u9501\u5b9a\u7f29\u653e\u7528\u7684 [Density] \u6784\u9020:\u5361\u7247\u7f29\u653e\u9760\u6362 LocalDensity \u5b9e\u73b0,dp \u548c sp \u5fc5\u987b\u7b49\u6bd4\u653e\u5927,
 * \u54ea\u4e2a\u5206\u91cf\u8d77\u4f5c\u7528\u3001\u8d77\u591a\u5927,\u4ee5\u8fd9\u91cc\u7684\u5b9e\u6d4b\u4e3a\u51c6(Compose \u7684\u6362\u7b97\u516c\u5f0f\u6ca1\u6709\u516c\u5f00\u627f\u8bfa)\u3002
 */
class CapsuleCardScaleDensityTest {
    private val base = Density(2.75f, 1.3f)

    private fun dpRatio(zoomed: Density): Float = with(zoomed) { 100.dp.toPx() } / with(base) { 100.dp.toPx() }
    private fun spRatio(zoomed: Density): Float = with(zoomed) { 100.sp.toPx() } / with(base) { 100.sp.toPx() }

    @Test fun zoomScalesDpAndSpByTheSameFactor() {
        val zoomed = base.zoomed(1.3f)
        assertEquals(1.3f, dpRatio(zoomed), 0.001f)
        assertEquals(dpRatio(zoomed), spRatio(zoomed), 0.001f)
    }
}
