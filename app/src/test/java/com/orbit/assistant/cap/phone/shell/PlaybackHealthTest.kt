package com.orbit.assistant.cap.phone.shell

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackHealthTest {
    @Test
    fun headStallNeedsFrozenHeadAndLiveAudio() {
        val d = ShellCallAudio.PlaybackDiagnostics()
        // \u6ca1\u6709\u64ad\u653e\u5934\u89c2\u6d4b\u3001\u6ca1\u6709\u6570\u636e:\u4e0d\u7b97\u6b7b
        assertFalse(d.headStalled(10_000))

        d.recordWrite(480, 1_000)
        d.recordPlaybackHead(0, 1_000)
        // \u6570\u636e\u5728\u8d70\u3001\u5934\u51bb\u4e86 500ms:\u8fd8\u6ca1\u5230\u9608\u503c
        assertFalse(d.headStalled(1_500))
        // \u5934\u51bb\u6ee1 1s:\u6b7b
        assertTrue(d.headStalled(2_100))

        // \u5934\u91cd\u65b0\u8d70\u4e86:\u6d3b
        d.recordPlaybackHead(240, 2_200)
        assertFalse(d.headStalled(2_600))
    }

    @Test
    fun headStallCoversSilentDeathWithUnplayedAudio() {
        val d = ShellCallAudio.PlaybackDiagnostics()
        d.recordWrite(480, 1_000) // 240 \u5e27\u8fdb\u4e86 track
        d.recordPlaybackHead(240, 1_100) // \u5168\u64ad\u5b8c\u4e86
        d.recordWrite(960, 1_200) // \u53c8\u8fdb 480 \u5e27
        // \u6570\u636e\u65e9\u505c\u4e86,\u4f46 track \u91cc\u8fd8\u538b\u7740 480 \u5e27\u6ca1\u64ad\u3001\u5934\u4e5f\u4e0d\u52a8:\u9759\u9ed8\u6b7b
        assertTrue(d.headStalled(9_000))
    }

    @Test
    fun headStallClearsWhenTrackDrainsEverything() {
        val d = ShellCallAudio.PlaybackDiagnostics()
        d.recordWrite(480, 1_000)
        d.recordPlaybackHead(240, 1_100)
        // \u64ad\u5b8c\u3001\u65e0\u65b0\u6570\u636e:\u6b63\u5e38\u9759\u9ed8,\u4e0d\u662f\u6b7b
        assertFalse(d.headStalled(9_000))
    }

    @Test
    fun headStallResetsAcrossFlushEpochs() {
        val d = ShellCallAudio.PlaybackDiagnostics()
        d.recordWrite(480, 1_000)
        d.recordPlaybackHead(0, 1_000)
        assertTrue(d.headStalled(2_100))
        // \u6253\u65ad flush:\u65b0\u7eaa\u5143,\u65e7\u89c2\u6d4b\u4e0d\u518d\u7b97\u6570
        d.recordTrackFlush()
        assertFalse(d.headStalled(3_000))
    }

    @Test
    fun trackQueueAccountsWrittenPrimeAndHead() {
        val d = ShellCallAudio.PlaybackDiagnostics()
        d.recordWrite(960, 100) // 480 \u5e27\u6570\u636e
        d.recordPrime(480) // 240 \u5e27\u5148\u5bfc\u9759\u97f3
        assertEquals(-1L, d.trackQueuedFrames()) // \u5934\u672a\u77e5
        d.recordPlaybackHead(240, 200)
        assertEquals(480 + 240 - 240L, d.trackQueuedFrames())
    }

    @Test
    fun rebuildPolicyThrottlesAndEventuallyGivesUp() {
        val p = ShellCallAudio.PlaybackRebuildPolicy(maxInWindow = 3, windowMs = 15_000, minIntervalMs = 1_000)
        assertFalse(p.throttled(0))
        assertTrue(p.allow(0))
        assertTrue(p.throttled(500))
        assertFalse(p.throttled(1_000))
        assertTrue(p.allow(1_000))
        assertTrue(p.allow(2_000))
        // \u7a97\u53e3\u5185\u7b2c 4 \u6b21:\u653e\u5f03,\u4ea4\u8fd8\u7cfb\u7edf
        assertFalse(p.allow(3_000))
        // \u7a97\u53e3\u6ed1\u8fc7\u540e\u53c8\u53ef\u4ee5
        assertTrue(p.allow(16_500))
    }
}
