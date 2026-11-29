package com.orbit.assistant.calls

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CallFarewellPlaybackTest {
    @Test fun naturalClosingCanFinishWithoutACallerFarewellButOnlyAfterPlayback() {
        val turn = CallFarewellPlayback()
        turn.afterPairedFlush()
        turn.callerFinal("\u65f6\u95f4\u5730\u5740\u90fd\u6e05\u695a\u4e86\uff0c\u597d\u7684", complete = true)
        turn.assistantFinal("\u5468\u4e09\u4e0b\u5348\u4e24\u70b9\uff0c\u6211\u8bb0\u4e0b\u4e86\u3002\u90a3\u5c31\u5148\u8fd9\u6837\u3002")
        assertNull(turn.takeFence())
        turn.audioStarted()
        turn.audio(4_800)
        turn.audioEnded()
        val fence = checkNotNull(turn.takeFence())
        assertFalse(fence.explicit)
        assertFalse(fence.reached(2, 4_800, 480, 2_879, fresh = true, routed = true))
        assertFalse(fence.reached(0, 4_800, 480, 2_880, fresh = true, routed = true))
        assertFalse(fence.reached(2, 4_800, 480, 2_880, fresh = false, routed = true))
        assertFalse(fence.reached(2, 4_800, 480, 2_880, fresh = true, routed = false))
        assertTrue(fence.reached(2, 4_800, 480, 2_880, fresh = true, routed = true))
        assertNull(turn.takeFence())
    }

    @Test fun dialogueContinuesOnCourtesyQuestionsIncompleteSpeechAndInterruption() {
        val turn = CallFarewellPlayback()
        for ((caller, complete, reply) in listOf(
            Triple("\u8c22\u8c22", true, "\u4e0d\u5ba2\u6c14\uff0c\u60a8\u8fd8\u6709\u522b\u7684\u95ee\u9898\u5417\uff1f"),
            Triple("\u597d\u7684", true, "\u8c22\u8c22\u60a8\u3002"),
            Triple("\u6211\u8003\u8651\u4e00\u4e0b", true, "\u8fd9\u6837\u5427\u3002"),
            Triple("\u518d\u89c1", false, "\u597d\u7684\uff0c\u518d\u89c1"),
            Triple("\u6211\u8fd8\u6709\u4e2a\u95ee\u9898", true, "\u4f60\u521a\u624d\u662f\u8bf4‘\u90a3\u5c31\u5148\u8fd9\u6837’\u5417\uff1f"),
            Triple("\u600e\u4e48\u7ed3\u675f\u63a8\u9500\u7535\u8bdd", true, "\u9047\u5230\u63a8\u9500\u7535\u8bdd\uff0c\u60a8\u53ef\u4ee5\u8bf4\uff1a\u8c22\u8c22\uff0c\u6211\u4eec\u5c31\u804a\u5230\u8fd9\u91cc\u3002"),
            Triple("\u4e3e\u4e2a\u4f8b\u5b50", true, "\u6bd4\u5982\uff0c\u8c22\u8c22\u60a8\uff0c\u90a3\u5c31\u5148\u8fd9\u6837\u3002"),
            Triple("\u521a\u624d\u4ed6\u600e\u4e48\u8bf4", true, "\u5bf9\u65b9\u8bf4\uff0c\u8c22\u8c22\uff0c\u6211\u4eec\u5148\u8fd9\u6837\u5427\u3002"),
        )) {
            turn.afterPairedFlush()
            turn.callerFinal(caller, complete)
            turn.audioStarted()
            turn.audio(480)
            turn.audioEnded()
            turn.assistantFinal(reply)
            assertNull(turn.takeFence())
        }
        turn.callerFinal("\u597d\u7684\uff0c\u518d\u89c1", complete = true)
        turn.assistantFinal("\u597d\u7684\uff0c\u518d\u89c1")
        turn.audioStarted()
        turn.audio(480)
        turn.cancelCandidate()
        turn.audioEnded()
        assertNull(turn.takeFence())
    }

    @Test fun explicitFarewellWorksWhenAudioEndsBeforeText() {
        val turn = CallFarewellPlayback()
        turn.callerFinal("\u597d\u7684\uff0c\u518d\u89c1", complete = true)
        turn.audioStarted()
        turn.audio(480)
        turn.audioEnded()
        assertNull(turn.takeFence())
        turn.assistantFinal("\u597d\u7684\uff0c\u518d\u89c1")
        val fence = turn.takeFence()
        assertNotNull(fence)
        assertTrue(checkNotNull(fence).explicit)
    }
}
