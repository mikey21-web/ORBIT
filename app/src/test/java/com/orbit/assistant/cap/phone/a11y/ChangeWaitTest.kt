package com.orbit.assistant.cap.phone.a11y

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChangeWaitTest {
    private val before = IntArray(288) { 200 }
    private val after = IntArray(288) { 20 }
    /** \u6bcf 50 ms \u753b\u9762\u90fd\u4e0d\u4e00\u6837\u7684\u4e2d\u95f4\u6001(\u8fd8\u5728\u753b\u3001\u5728\u64ad\u653e)\u3002 */
    private fun moving(t: Long) = IntArray(288) { ((t / 50 * 37 + it * 11) % 256).toInt() }

    /** \u5047\u65f6\u949f:sleep \u63a8\u8fdb\u65f6\u95f4;frameAt/lastEventAt \u6309\u65f6\u95f4\u7ed9\u51fa\u753b\u9762\u4e0e\u6700\u8fd1\u4e00\u6b21\u4e8b\u4ef6\u65f6\u523b\u3002 */
    private class Fake(
        val frameAt: (Long) -> IntArray?,
        val lastEventAt: (Long) -> Long = { -10_000 },
        val treeChangedAt: Long = Long.MAX_VALUE,
    ) {
        var now = 0L
        suspend fun run(before: IntArray?, fallback: (suspend () -> Boolean)? = null) = ChangeWait.awaitStableChange(
            now = { now },
            sleep = { now += it },
            frame = { frameAt(now) },
            quietForMs = { now - lastEventAt(now) },
            treeChanged = { now >= treeChangedAt },
            beforeFrame = before,
            fallback = fallback,
        )
    }

    @Test fun slowPageChangeIsReportedAfterFramesSettle() = runTest {
        // \u9875\u9762 1.2 s \u540e\u624d\u5f00\u59cb\u753b,1.6 s \u624d\u753b\u5b8c;\u4e8b\u4ef6\u4e00\u76f4\u5f88\u5b89\u9759,\u63a7\u4ef6\u6811\u6ca1\u53d8(\u81ea\u7ed8\u754c\u9762)
        val f = Fake(frameAt = { t -> when { t < 1_200 -> before; t < 1_600 -> moving(t); else -> after } })
        assertTrue(f.run(before))
        assertTrue("waited for the frame to settle, at ${f.now}", f.now >= 1_600)
        assertTrue(f.now <= ChangeWait.CAP_MS)
    }

    @Test fun fastPathReturnsAsSoonAsChangeIsStable() = runTest {
        val f = Fake(frameAt = { t -> if (t < 100) before else after })
        assertTrue(f.run(before))
        assertTrue("returned early, at ${f.now}", f.now <= 2 * ChangeWait.POLL_MS)
    }

    @Test fun normalPageChangeReturnsSoonAfterEventsQuiet() = runTest {
        // \u666e\u901a\u7ffb\u9875:\u4e8b\u4ef6\u6301\u7eed\u5230 100 ms,\u63a7\u4ef6\u6811\u548c\u753b\u9762\u90fd\u53d8\u4e86
        val f = Fake(frameAt = { t -> if (t < 100) before else after }, lastEventAt = { t -> minOf(t, 100) }, treeChangedAt = 50)
        assertTrue(f.run(before))
        assertTrue("returned at ${f.now}", f.now in 100 + ChangeWait.QUIET_MS..100 + ChangeWait.QUIET_MS + ChangeWait.POLL_MS)
    }

    @Test fun neverStillPageWithTreeChangeReturnsFast() = runTest {
        // \u89c6\u9891\u3001\u76f4\u64ad:\u753b\u9762\u4e00\u76f4\u5728\u52a8,\u4f46\u4e8b\u4ef6\u5b89\u9759\u4e86\u3001\u63a7\u4ef6\u6811\u53d8\u4e86,\u4e0d\u7528\u7b49\u753b\u9762\u505c
        val f = Fake(frameAt = ::moving, treeChangedAt = 0)
        assertTrue(f.run(before))
        assertTrue("returned at ${f.now}", f.now <= ChangeWait.POLL_MS)
    }

    @Test fun nothingChangesReturnsFalseAtCap() = runTest {
        val f = Fake(frameAt = { before })
        assertFalse(f.run(before))
        assertTrue(f.now >= ChangeWait.CAP_MS)
        assertTrue(f.now < ChangeWait.CAP_MS + ChangeWait.POLL_MS)
    }

    @Test fun waitsForEventQuietBeforeJudging() = runTest {
        // \u63a7\u4ef6\u6811\u4e00\u5f00\u59cb\u5c31\u53d8\u4e86,\u4f46\u4e8b\u4ef6\u6301\u7eed\u5230 1 s
        val f = Fake(frameAt = { after }, lastEventAt = { t -> minOf(t, 1_000) }, treeChangedAt = 0)
        assertTrue(f.run(before))
        assertTrue("judged at ${f.now}", f.now >= 1_000 + ChangeWait.QUIET_MS)
    }

    @Test fun treeChangeWithoutFrameCounts() = runTest {
        // \u6ca1\u6709\u753b\u9762(\u9884\u89c8\u5e27\u4e0d\u53ef\u7528):\u53ea\u770b\u63a7\u4ef6\u6811
        val f = Fake(frameAt = { null }, treeChangedAt = 900)
        assertTrue(f.run(null))
        assertTrue(f.now in 900..ChangeWait.CAP_MS)
    }

    @Test fun stillAnimatingAtCapButChangedCountsAsChanged() = runTest {
        val f = Fake(frameAt = ::moving)
        assertTrue(f.run(before))
        assertTrue(f.now >= ChangeWait.CAP_MS)
    }

    @Test fun eventsNeverQuietDecidesAtCapWithCurrentState() = runTest {
        // \u4e8b\u4ef6\u4e00\u76f4\u4e0d\u505c(\u4f8b\u5982\u8fdb\u5ea6\u6761):\u5230\u4e0a\u9650\u6309\u5f53\u65f6\u7684\u72b6\u6001\u4e0b\u7ed3\u8bba
        val changed = Fake(frameAt = { after }, lastEventAt = { it }, treeChangedAt = 0)
        assertTrue(changed.run(before))
        assertTrue(changed.now >= ChangeWait.CAP_MS)
        assertFalse(Fake(frameAt = { before }, lastEventAt = { it }).run(before))
    }

    @Test fun fallbackRunsAtProbeWhenPrimaryHasNoEffect() = runTest {
        var fallbackAt = -1L
        val f = Fake(
            frameAt = { t -> if (fallbackAt in 0..t) after else before },
            lastEventAt = { t -> if (fallbackAt in 0..t) fallbackAt else -10_000 },
        )
        val changed = f.run(before) {
            fallbackAt = f.now
            true
        }
        assertTrue(changed)
        assertTrue("fallback triggered at $fallbackAt", fallbackAt == ChangeWait.PROBE_MS)
        assertTrue("settled at ${f.now}", f.now in (ChangeWait.PROBE_MS + ChangeWait.QUIET_MS)..(ChangeWait.PROBE_MS + ChangeWait.QUIET_MS + ChangeWait.POLL_MS))
    }

    @Test fun fallbackSkippedWhenPrimaryAlreadyAnimatingOrEmittingEvents() = runTest {
        var calls = 0
        // 550 ms \u65f6\u753b\u9762\u5df2\u7ecf\u5f00\u59cb\u52a8\u4e86,\u4e0d\u80fd\u8bef\u89e6\u53d1\u5907\u7528\u70b9\u51fb
        val animating = Fake(frameAt = { t -> when { t < 300 -> before; t < 900 -> moving(t); else -> after } })
        assertTrue(animating.run(before) { calls++; true })
        assertTrue(calls == 0)

        // 550 ms \u65f6\u65e0\u969c\u788d\u4e8b\u4ef6\u8fd8\u6ca1\u5b89\u9759,\u4e5f\u4e0d\u80fd\u62a2\u7740\u8865\u70b9
        val noisy = Fake(
            frameAt = { t -> if (t < 800) before else after },
            lastEventAt = { t -> minOf(t, 700) },
            treeChangedAt = 800,
        )
        assertTrue(noisy.run(before) { calls++; true })
        assertTrue(calls == 0)
    }

    @Test fun fallbackExtendsDeadlineAndSkippedFallbackKeepsOriginalCap() = runTest {
        // \u5907\u7528\u901a\u9053\u5728 550 ms \u89e6\u53d1\u540e,\u9875\u9762\u5230 2_700 ms(\u8d85\u8fc7\u539f 2_500 ms \u4e0a\u9650)\u624d\u53d8,\u65b0\u7a97\u53e3\u4ecd\u80fd\u7b49\u5230
        var fallbackAt = -1L
        val extended = Fake(frameAt = { t -> if (t < 2_700) before else after })
        assertTrue(extended.run(before) { fallbackAt = extended.now; true })
        assertTrue(fallbackAt == ChangeWait.PROBE_MS)
        assertTrue("settled at ${extended.now}", extended.now in 2_700..(ChangeWait.PROBE_MS + ChangeWait.CAP_MS))

        // \u5907\u7528\u901a\u9053\u8fd4\u56de false(\u65e0\u53ef\u7528\u5907\u7528\u76ee\u6807)\u65f6,\u7167\u539f\u4e0a\u9650 2_500 ms \u7ed3\u675f,\u4e0d\u767d\u7b49\u53cc\u500d\u65f6\u95f4
        val noTarget = Fake(frameAt = { before })
        assertFalse(noTarget.run(before) { false })
        assertTrue("ended at ${noTarget.now}", noTarget.now in ChangeWait.CAP_MS..(ChangeWait.CAP_MS + ChangeWait.POLL_MS))
    }
}
