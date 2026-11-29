package com.orbit.assistant.cap.phone.a11y

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import kotlinx.coroutines.runBlocking
import org.junit.Test

/** \u5047\u65f6\u949f:\u6bcf\u6b21\u300c\u7761\u300d\u90fd\u76f4\u63a5\u628a\u65f6\u949f\u63a8\u8fc7\u53bb,\u7b49\u5f85\u5faa\u73af\u540c\u6b65\u8d70\u5b8c,\u4e0d\u9700\u8981\u534f\u7a0b\u6d4b\u8bd5\u6846\u67b6\u3002 */
private class FakeClock(start: Long = 1_000L) {
    var now = start
        private set
    val slept = mutableListOf<Long>()
    val sleep: suspend (Long) -> Unit = { ms -> slept += ms; now += ms }
    fun advance(ms: Long) { now += ms }
}

class FrameFreshnessTest {
    private fun clock(frameAt: Long?) = FakeClock() to ({ frameAt } as () -> Long?)

    @Test
    fun awaitsNothingWhenTheFrameIsAlreadyNewer() {
        val (c, f) = clock(frameAt = 1_400L)
        runBlocking { assertTrue(FrameFreshness.awaitNewFrame({ c.now }, c.sleep, f, since = 1_000L)) }
        // \u4e00\u6b21\u90fd\u6ca1\u7761:\u5df2\u7ecf\u5728\u624b\u4e0a\u7684\u65b0\u5e27\u4e0d\u767d\u7b49
        assertTrue(c.slept.isEmpty())
    }

    @Test
    fun timesOutWhenNoFrameEverComes() {
        val (c, f) = clock(frameAt = null)
        runBlocking { assertFalse(FrameFreshness.awaitNewFrame({ c.now }, c.sleep, f, since = 1_000L, timeoutMs = 1_500L)) }
        assertTrue(c.now >= 1_000L + 1_500L)
    }

    @Test
    fun timesOutWhenOnlyTheOldFrameExists() {
        val (c, f) = clock(frameAt = 900L)
        runBlocking { assertFalse(FrameFreshness.awaitNewFrame({ c.now }, c.sleep, f, since = 1_000L, timeoutMs = 1_500L)) }
    }

    @Test
    fun servingIsOpenWithoutALaunch() {
        val (c, f) = clock(frameAt = 900L)
        assertEquals(FrameFreshness.Serve.Fresh, FrameFreshness.serve(f, since = null))
    }

    @Test
    fun aNewerFrameServesFresh() {
        val (c, f) = clock(frameAt = 1_200L)
        assertEquals(FrameFreshness.Serve.Fresh, FrameFreshness.serve(f, since = 1_000L))
    }

    @Test
    fun aStaleFrameIsGuardedInsideTheWindow() {
        val (c, f) = clock(frameAt = 900L)
        // \u542f\u52a8\u540e 1 \u79d2,\u8fd8\u6ca1\u6709\u65b0\u5e27:\u4e0d\u7ed9\u65e7\u5e27
        c.advance(1_000L)
        assertEquals(FrameFreshness.Serve.Guarded, FrameFreshness.serve(f, since = 1_000L))
        // \u6ca1\u6709\u8fc7\u5e27\u4e5f\u4e00\u6837\u62e6\u7740
        val (c2, f2) = clock(frameAt = null)
        c2.advance(1_000L)
        assertEquals(FrameFreshness.Serve.Guarded, FrameFreshness.serve(f2, since = 1_000L))
    }

    @Test
    fun anOldFrameNeverBecomesFreshMerelyBecauseTimePassed() {
        val (c, f) = clock(frameAt = 900L)
        c.advance(60_000L)
        assertEquals(FrameFreshness.Serve.Guarded, FrameFreshness.serve(f, since = 1_000L))
        // \u53ea\u6709\u8fd9\u6b21\u542f\u52a8\u4e4b\u540e\u7684\u65b0\u5e27\u80fd\u89e3\u9664\u4fdd\u62a4\u3002
        val newer = FrameFreshness.serve({ 1_001L }, since = 1_000L)
        assertEquals(FrameFreshness.Serve.Fresh, newer)
    }
}
