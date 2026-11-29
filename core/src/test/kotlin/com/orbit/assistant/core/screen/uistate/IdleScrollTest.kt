package com.orbit.assistant.core.screen.uistate

import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.random.Random

/** \u505c\u7559\u65f6\u987a\u624b\u6eda\u51e0\u4e0b\u7684\u5b89\u6392:\u591f\u957f\u624d\u6eda,\u4e0b\u6570\u3001\u5e45\u5ea6\u3001\u51c0\u79fb\u52a8\u90fd\u6709\u754c,\u65f6\u523b\u843d\u5728\u505c\u7559\u91cc\u3002 */
class IdleScrollTest {
    private val l = IdleScroll.Limits()

    @Test
    fun `short dwells get no scrolls`() {
        val s = IdleScroll(Random(1))
        assertTrue(s.plan(0).isEmpty())
        assertTrue(s.plan(l.minWaitMs - 1).isEmpty())
    }

    @Test
    fun `plans are bounded small and mostly downward`() {
        var ups = 0
        var steps = 0
        for (seed in 0 until 500) {
            val wait = 3_000L + seed * 53 % 27_000
            val plan = IdleScroll(Random(seed)).plan(wait)
            assertTrue("$seed $plan", plan.size in 1..l.count.last)
            assertTrue("$seed $plan", plan.sumOf { abs(it.fraction) } <= l.maxTotal + 1e-9)
            val net = plan.sumOf { it.fraction }
            assertTrue("$seed $plan", net >= -1e-9 && net <= l.maxNet + 1e-9)
            // \u7b2c\u4e00\u4e0b\u603b\u5f80\u4e0b;\u5f80\u56de\u62e8\u4e0d\u8d85\u8fc7\u4e4b\u524d\u5f80\u4e0b\u6eda\u7684
            assertTrue("$seed $plan", plan.first().fraction > 0)
            var pos = 0.0
            plan.forEach { pos += it.fraction; assertTrue("$seed $plan", pos >= -1e-9) }
            plan.forEach { assertTrue("$seed $plan", abs(it.fraction) <= l.stepFraction.endInclusive + 1e-9) }
            // \u65f6\u523b\u5728\u505c\u7559\u91cc,\u524d\u540e\u7559\u51fa\u4f59\u5730,\u4e24\u4e0b\u4e4b\u95f4\u9694\u5f97\u5f00
            plan.forEach { assertTrue("$seed $plan", it.atMs >= l.leadMs && it.atMs <= wait - l.tailMs) }
            plan.zipWithNext().forEach { (a, b) -> assertTrue("$seed $plan", b.atMs - a.atMs >= l.gapMs) }
            ups += plan.count { it.fraction < 0 }
            steps += plan.size
        }
        assertTrue("$ups/$steps", ups > 0 && ups * 4 < steps)
    }
}
