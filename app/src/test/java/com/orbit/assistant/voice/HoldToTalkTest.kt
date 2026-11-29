package com.orbit.assistant.voice

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HoldToTalkTest {
    /** \u5047\u4f1a\u8bdd:\u53ea\u8bb0\u677e\u5f00\u3001\u53d6\u6d88\u5404\u88ab\u8c03\u4e86\u51e0\u6b21;\u4e8b\u4ef6\u7531\u6d4b\u8bd5\u76f4\u63a5\u5582\u7ed9 [HoldToTalk.onEvent]\u3002 */
    private class FakeSession(override val live: Boolean = true, override val unlimited: Boolean = false) : SpeechSession {
        override val events: Flow<SpeechEvent> = emptyFlow()
        var released = 0
        var cancelled = 0
        override fun release() { released++ }
        override fun cancel() { cancelled++ }
    }

    private var now = 0L
    private val hold = HoldToTalk(clock = { now })

    private fun pressed(live: Boolean = true): FakeSession = FakeSession(live).also { hold.press(it) }

    @Test
    fun partialShowsLive() {
        pressed()
        hold.onEvent(SpeechEvent.Partial("\u5e2e\u6211", "\u8ba2\u7968"))
        val s = hold.state.value as HoldToTalk.State.Listening
        assertEquals("\u5e2e\u6211", s.stable)
        assertEquals("\u8ba2\u7968", s.tail)
        assertTrue(s.live)
    }

    @Test
    fun releaseGivesDone() {
        val session = pressed()
        now = 2_000
        hold.release()
        assertEquals(1, session.released)
        hold.onEvent(SpeechEvent.Final("\u5e2e\u6211\u8ba2\u7968"))
        assertEquals(HoldToTalk.State.Done("\u5e2e\u6211\u8ba2\u7968"), hold.state.value)
    }

    @Test
    fun cancelArmedDropsText() {
        val session = pressed()
        now = 2_000
        hold.onEvent(SpeechEvent.Partial("\u5e2e\u6211", "\u8ba2\u7968"))
        hold.drag(100f, 80f)
        assertTrue((hold.state.value as HoldToTalk.State.Listening).cancelArmed)
        hold.release()
        assertEquals(HoldToTalk.State.Idle, hold.state.value)
        assertEquals(1, session.cancelled)
        assertEquals(0, session.released)
        // \u53d6\u6d88\u4ee5\u540e\u8fdf\u5230\u7684\u7ed3\u679c\u4e0d\u518d\u5192\u51fa\u6765
        hold.onEvent(SpeechEvent.Final("\u5e2e\u6211\u8ba2\u7968"))
        assertEquals(HoldToTalk.State.Idle, hold.state.value)
    }

    @Test
    fun dragBackDisarms() {
        pressed()
        hold.drag(100f, 80f)
        hold.drag(10f, 80f)
        assertFalse((hold.state.value as HoldToTalk.State.Listening).cancelArmed)
    }

    @Test
    fun tooShortIsNoMatch() {
        val session = pressed()
        now = 300
        hold.release()
        // \u592a\u77ed\u4e0d\u4ea4\u7ed9\u4f1a\u8bdd\u53bb\u8f6c(\u670d\u52a1\u5546\u7684\u8fd8\u8981\u82b1\u989d\u5ea6):\u76f4\u63a5\u4e22\u6389,\u5f53\u6ca1\u542c\u6e05
        assertEquals(0, session.released)
        assertEquals(1, session.cancelled)
        assertEquals(HoldToTalk.State.Problem(null), hold.state.value)
        // \u4f1a\u8bdd\u8fdf\u5230\u7684\u7ed3\u679c\u4e0d\u8986\u76d6\u300c\u6ca1\u542c\u6e05\u300d
        hold.onEvent(SpeechEvent.Final("\u5e2e\u6211"))
        assertEquals(HoldToTalk.State.Problem(null), hold.state.value)
    }

    @Test
    fun blankFinalIsNoMatch() {
        val session = pressed()
        now = 2_000
        hold.release()
        assertEquals(1, session.released)
        assertTrue(hold.state.value is HoldToTalk.State.Listening)
        hold.onEvent(SpeechEvent.Final("  "))
        assertEquals(HoldToTalk.State.Problem(null), hold.state.value)
    }

    @Test
    fun minimumIsConfigurable() {
        // \u8f93\u5165\u680f\u5f00\u59cb\u542c\u65f6\u624b\u6307\u5df2\u7ecf\u6309\u4e86 300ms,\u53ea\u518d\u6570 200ms:\u5408\u8d77\u6765\u4e0d\u5230\u534a\u79d2\u624d\u7b97\u592a\u77ed
        val short = HoldToTalk(clock = { now }, minMs = 200)
        val session = FakeSession().also { short.press(it) }
        now = 250
        short.release()
        assertEquals(1, session.released)
        assertEquals(0, session.cancelled)
    }

    @Test
    fun maxDurationReleases() {
        val session = pressed()
        now = 30_000
        hold.tick()
        assertEquals(0, session.released)
        assertEquals(30_000L, (hold.state.value as HoldToTalk.State.Listening).elapsedMs)
        now = 60_000
        hold.tick()
        assertEquals(1, session.released)
        // \u5230\u70b9\u4ee5\u540e\u518d tick \u4e0d\u91cd\u590d\u6536\u5c3e
        now = 61_000
        hold.tick()
        assertEquals(1, session.released)
    }

    // \u6d41\u5f0f\u8bc6\u522b\u4e0d\u5c01\u9876:\u8fc7\u4e86 60 \u79d2\u7167\u6837\u542c,\u4e0d\u6536\u5c3e,\u677e\u5f00\u624d\u6536\u5c3e
    @Test
    fun unlimitedSessionKeepsListeningPastTheCap() {
        val session = FakeSession(unlimited = true).also { hold.press(it) }
        assertTrue((hold.state.value as HoldToTalk.State.Listening).unlimited)
        now = 180_000
        hold.tick()
        assertEquals(0, session.released)
        assertEquals(180_000L, (hold.state.value as HoldToTalk.State.Listening).elapsedMs)
        hold.release()
        assertEquals(1, session.released)
    }

    @Test
    fun providerShowsConverting() {
        pressed(live = false)
        now = 2_000
        hold.release()
        hold.onEvent(SpeechEvent.Converting)
        assertEquals(HoldToTalk.State.Converting, hold.state.value)
        // \u670d\u52a1\u5546\u7684\u5f15\u64ce\u53ef\u80fd\u665a\u5230\u4e00\u4e2a\u97f3\u91cf:\u8f6c\u6587\u5b57\u65f6\u4e0d\u518d\u56de\u5230\u5728\u542c
        hold.onEvent(SpeechEvent.Level(0.5f))
        assertEquals(HoldToTalk.State.Converting, hold.state.value)
        hold.onEvent(SpeechEvent.Final("\u4f60\u597d"))
        assertEquals(HoldToTalk.State.Done("\u4f60\u597d"), hold.state.value)
    }

    @Test
    fun providerConvertsRightOnRelease() {
        val session = pressed(live = false)
        now = 2_000
        hold.release()
        // \u5f55\u97f3\u5668\u505c\u4e0b\u8981\u4e00\u5c0f\u4f1a\u513f,Converting \u4e8b\u4ef6\u665a\u5230;\u677e\u5f00\u90a3\u4e00\u523b\u5c31\u8be5\u663e\u793a\u8f6c\u6587\u5b57,\u4e0d\u95ea\u56de\u5360\u4f4d
        assertEquals(HoldToTalk.State.Converting, hold.state.value)
        assertEquals(1, session.released)
        hold.tick()
        assertEquals(HoldToTalk.State.Converting, hold.state.value)
        hold.onEvent(SpeechEvent.Final(""))
        assertEquals(HoldToTalk.State.Problem(null), hold.state.value)
    }

    @Test
    fun failureSurfaces() {
        pressed()
        hold.onEvent(SpeechEvent.Failed(SpeechFailure.Busy))
        assertEquals(HoldToTalk.State.Problem(SpeechFailure.Busy), hold.state.value)
    }

    @Test
    fun disposeCancels() {
        val session = pressed()
        hold.dispose()
        hold.dispose()
        assertEquals(1, session.cancelled)
        assertEquals(HoldToTalk.State.Idle, hold.state.value)
    }

    @Test
    fun levelMovesWhileListening() {
        pressed()
        hold.onEvent(SpeechEvent.Level(0.7f))
        assertEquals(0.7f, (hold.state.value as HoldToTalk.State.Listening).level, 0.0001f)
    }

    @Test
    fun resetAfterDoneGoesIdle() {
        pressed()
        now = 2_000
        hold.release()
        hold.onEvent(SpeechEvent.Final("\u597d"))
        hold.reset()
        assertEquals(HoldToTalk.State.Idle, hold.state.value)
    }

    @Test
    fun pressAgainDropsTheOldSession() {
        val first = pressed()
        val second = pressed()
        assertEquals(1, first.cancelled)
        assertEquals(0, second.cancelled)
        assertTrue(hold.state.value is HoldToTalk.State.Listening)
    }

    @Test
    fun earlyFinalWaitsForReleaseThenAppliesOnce() {
        // \u624b\u673a\u81ea\u5e26\u8bc6\u522b\u5728\u624b\u8fd8\u6309\u7740\u65f6\u81ea\u5df1\u7ed3\u675f\u4e86:\u5148\u4e0d\u4ea4\u51fa\u53bb,\u624b\u6307\u79bb\u5f00\u624d\u7b97\u6570
        val session = pressed()
        now = 2_000
        hold.onEvent(SpeechEvent.Final("\u5e2e\u6211\u8ba2\u7968"))
        val s = hold.state.value as HoldToTalk.State.Listening
        assertTrue(s.ended)
        assertEquals("\u5e2e\u6211\u8ba2\u7968", s.stable)
        now = 3_000
        hold.tick()
        assertTrue(hold.state.value is HoldToTalk.State.Listening)
        hold.release()
        assertEquals(HoldToTalk.State.Done("\u5e2e\u6211\u8ba2\u7968"), hold.state.value)
        // \u4f1a\u8bdd\u5df2\u7ecf\u7ed3\u675f,\u4e0d\u518d\u53bb\u6536\u5c3e;\u518d\u677e\u5f00\u4e00\u6b21\u4e5f\u4e0d\u91cd\u590d\u4ea4\u51fa
        assertEquals(0, session.released)
        hold.reset()
        hold.release()
        assertEquals(HoldToTalk.State.Idle, hold.state.value)
    }

    @Test
    fun earlyFinalWithCancelArmedIsDropped() {
        val session = pressed()
        now = 2_000
        hold.drag(100f, 80f)
        hold.onEvent(SpeechEvent.Final("\u5e2e\u6211\u8ba2\u7968"))
        assertTrue(hold.state.value is HoldToTalk.State.Listening)
        hold.release()
        assertEquals(HoldToTalk.State.Idle, hold.state.value)
        assertEquals(0, session.released)
    }

    @Test
    fun earlyFinalThenDragToCancelIsDropped() {
        pressed()
        now = 2_000
        hold.onEvent(SpeechEvent.Final("\u5e2e\u6211\u8ba2\u7968"))
        hold.drag(100f, 80f)
        assertTrue((hold.state.value as HoldToTalk.State.Listening).cancelArmed)
        hold.release()
        assertEquals(HoldToTalk.State.Idle, hold.state.value)
    }

    @Test
    fun earlyFinalThenDragBackOffCancelIsApplied() {
        pressed()
        now = 2_000
        hold.drag(100f, 80f)
        hold.onEvent(SpeechEvent.Final("\u5e2e\u6211\u8ba2\u7968"))
        hold.drag(10f, 80f)
        hold.release()
        assertEquals(HoldToTalk.State.Done("\u5e2e\u6211\u8ba2\u7968"), hold.state.value)
    }

    @Test
    fun earlyFailureWithCancelArmedIsDropped() {
        pressed()
        now = 2_000
        hold.armCancel(true)
        hold.onEvent(SpeechEvent.Failed(SpeechFailure.Busy))
        assertTrue((hold.state.value as HoldToTalk.State.Listening).ended)
        hold.release()
        assertEquals(HoldToTalk.State.Idle, hold.state.value)
    }

    @Test
    fun earlyFinalAppliedWhenTimeRunsOut() {
        pressed()
        now = 2_000
        hold.onEvent(SpeechEvent.Final("\u597d"))
        now = 60_000
        hold.tick()
        assertEquals(HoldToTalk.State.Done("\u597d"), hold.state.value)
    }

    @Test
    fun pressWhileConvertingDropsTheOldSession() {
        // \u670d\u52a1\u5546\u8f6c\u5199\u5361\u4f4f\u65f6\u7528\u6237\u91cd\u65b0\u6309:\u65e7\u7684\u90a3\u6bb5\u53d6\u6d88,\u65b0\u7684\u4e00\u6bb5\u7167\u5e38\u542c\u3001\u7167\u5e38\u51fa\u7ed3\u679c
        val first = pressed(live = false)
        now = 2_000
        hold.release()
        assertEquals(HoldToTalk.State.Converting, hold.state.value)
        val second = pressed()
        assertEquals(1, first.cancelled)
        assertEquals(0, second.cancelled)
        assertTrue(hold.state.value is HoldToTalk.State.Listening)
        now = 4_000
        hold.release()
        assertEquals(1, second.released)
        hold.onEvent(SpeechEvent.Final("\u65b0\u7684"))
        assertEquals(HoldToTalk.State.Done("\u65b0\u7684"), hold.state.value)
    }

    @Test
    fun joinRules() {
        assertEquals("\u4f60\u597d", HoldToTalk.join("", "\u4f60\u597d"))
        assertEquals("\u5e2e\u6211\u8ba2\u7968", HoldToTalk.join("\u5e2e\u6211", "\u8ba2\u7968"))
        assertEquals("book a train", HoldToTalk.join("book", "a train"))
        assertEquals("\u5e2e\u6211 book", HoldToTalk.join("\u5e2e\u6211", "book"))
        assertEquals("\u597d\u7684\uff0c\u8ba2\u7968", HoldToTalk.join("\u597d\u7684\uff0c", "\u8ba2\u7968"))
        assertEquals("book ", HoldToTalk.join("book ", ""))
        assertEquals("book a", HoldToTalk.join("book ", "a"))
    }

    @Test
    fun sendArmedGivesDoneToSend() {
        val session = pressed()
        now = 2_000
        hold.aim(cancel = false, send = true)
        assertTrue((hold.state.value as HoldToTalk.State.Listening).sendArmed)
        hold.release()
        assertEquals(1, session.released)
        hold.onEvent(SpeechEvent.Final("\u5e2e\u6211\u8ba2\u7968"))
        assertEquals(HoldToTalk.State.Done("\u5e2e\u6211\u8ba2\u7968", send = true), hold.state.value)
    }

    @Test
    fun sendDisarmedFillsAsBefore() {
        pressed()
        now = 2_000
        hold.aim(cancel = false, send = true)
        hold.aim(cancel = false, send = false)
        hold.release()
        hold.onEvent(SpeechEvent.Final("\u5e2e\u6211\u8ba2\u7968"))
        assertEquals(HoldToTalk.State.Done("\u5e2e\u6211\u8ba2\u7968", send = false), hold.state.value)
    }

    @Test
    fun sendArmedKeepsPendingResultAndSendsOnRelease() {
        pressed()
        now = 2_000
        // \u624b\u8fd8\u6309\u7740\u65f6\u4f1a\u8bdd\u5148\u7ed3\u675f\u4e86:\u7559\u7740,\u677e\u5f00\u5728\u300c\u677e\u5f00 \u53d1\u9001\u300d\u4e0a\u624d\u76f4\u63a5\u53d1\u51fa
        hold.onEvent(SpeechEvent.Final("\u5e2e\u6211\u8ba2\u7968"))
        hold.aim(cancel = false, send = true)
        hold.release()
        assertEquals(HoldToTalk.State.Done("\u5e2e\u6211\u8ba2\u7968", send = true), hold.state.value)
    }

    @Test
    fun sendArmedConvertsThenSends() {
        val session = pressed(live = false)
        now = 2_000
        hold.aim(cancel = false, send = true)
        hold.release()
        assertEquals(HoldToTalk.State.Converting, hold.state.value)
        assertEquals(1, session.released)
        hold.onEvent(SpeechEvent.Final("\u5e2e\u6211\u8ba2\u7968"))
        assertEquals(HoldToTalk.State.Done("\u5e2e\u6211\u8ba2\u7968", send = true), hold.state.value)
    }

    @Test
    fun sendArmedButTooShortIsNoMatch() {
        val session = pressed()
        now = 300
        hold.aim(cancel = false, send = true)
        hold.release()
        assertEquals(HoldToTalk.State.Problem(null), hold.state.value)
        assertEquals(0, session.released)
    }

    @Test
    fun cancelWinsOverSend() {
        val session = pressed()
        now = 2_000
        hold.aim(cancel = true, send = true)
        val s = hold.state.value as HoldToTalk.State.Listening
        assertTrue(s.cancelArmed)
        assertFalse(s.sendArmed)
        hold.release()
        assertEquals(HoldToTalk.State.Idle, hold.state.value)
        assertEquals(1, session.cancelled)
    }

    @Test
    fun nextPressStartsWithoutSend() {
        pressed()
        now = 2_000
        hold.aim(cancel = false, send = true)
        hold.release()
        hold.onEvent(SpeechEvent.Final("\u5e2e\u6211\u8ba2\u7968"))
        hold.reset()
        // \u4e0a\u4e00\u6bb5\u677e\u5f00\u5728\u300c\u677e\u5f00 \u53d1\u9001\u300d\u4e0a,\u4e0d\u5f71\u54cd\u4e0b\u4e00\u6bb5
        pressed()
        now = 4_000
        hold.release()
        hold.onEvent(SpeechEvent.Final("\u518d\u8ba2\u4e00\u5f20"))
        assertEquals(HoldToTalk.State.Done("\u518d\u8ba2\u4e00\u5f20", send = false), hold.state.value)
    }
}
