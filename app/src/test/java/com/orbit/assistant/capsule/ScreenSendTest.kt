package com.orbit.assistant.capsule

import org.junit.Rule
import com.orbit.assistant.i18n.ChineseTexts
import com.orbit.assistant.core.agent.TaskState
import com.orbit.assistant.chat.ui.ScreenCopy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** \u53cc\u51fb\u8fd8\u662f\u5355\u51fb\u3001\u622a\u5c4f\u9884\u89c8\u53d1\u8fdb\u54ea\u4e2a\u5bf9\u8bdd\u3001\u5e26\u5c4f\u5e55\u7684\u8bdd\u5728\u5217\u8868\u91cc\u600e\u4e48\u79f0\u547c\u3002 */
class ScreenSendTest {
    @get:Rule val texts = ChineseTexts()

    private fun taps() = DoubleTap(300, slopPx = 20f)

    @Test fun secondTapWithinTimeoutIsDouble() {
        val t = taps()
        assertEquals(DoubleTap.Tap.First, t.tap(1_000, 100f, 200f, source = 1))
        assertEquals(DoubleTap.Tap.Double, t.tap(1_250, 110f, 210f, source = 1))
        // \u53cc\u51fb\u4e4b\u540e\u5230\u65f6\u4e5f\u4e0d\u518d\u7b97\u5355\u51fb
        assertFalse(t.settle(1_400))
    }

    @Test fun distantSecondTapStartsANewSingleTap() {
        val t = taps()
        t.tap(1_000, 100f, 200f, source = 1)
        assertEquals(DoubleTap.Tap.First, t.tap(1_250, 140f, 200f, source = 1))
        assertEquals(DoubleTap.Tap.Double, t.tap(1_400, 135f, 205f, source = 1))
    }

    @Test fun secondTapFromAnotherSourceStartsANewSingleTap() {
        val t = taps()
        t.tap(1_000, 100f, 200f, source = 1)
        assertEquals(DoubleTap.Tap.First, t.tap(1_250, 100f, 200f, source = 2))
        assertEquals(DoubleTap.Tap.Double, t.tap(1_400, 105f, 200f, source = 2))
    }

    @Test fun singleTapSettlesAfterTimeout() {
        val t = taps()
        assertEquals(DoubleTap.Tap.First, t.tap(1_000, 0f, 0f, source = 1))
        assertFalse(t.settle(1_200))
        assertTrue(t.settle(1_300))
        assertFalse("\u53ea\u7b97\u4e00\u6b21", t.settle(1_400))
    }

    @Test fun lateSecondTapStartsOver() {
        val t = taps()
        t.tap(1_000, 0f, 0f, source = 1)
        assertEquals(DoubleTap.Tap.First, t.tap(1_400, 0f, 0f, source = 1))
        assertEquals(DoubleTap.Tap.Double, t.tap(1_600, 0f, 0f, source = 1))
    }

    @Test fun clockGoingBackStartsOver() {
        val t = taps()
        t.tap(1_000, 0f, 0f, source = 1)
        assertEquals(DoubleTap.Tap.First, t.tap(900, 0f, 0f, source = 1))
    }

    @Test fun resetForgetsTheFirstTap() {
        val t = taps()
        t.tap(1_000, 0f, 0f, source = 1)
        t.reset()
        assertFalse(t.settle(2_000))
        assertEquals(DoubleTap.Tap.First, t.tap(2_100, 0f, 0f, source = 1))
    }

    private fun run(key: String, conversation: String, state: TaskState, kind: CapsuleKind, onScreen: Boolean = false) =
        CardRun(CapsuleRun(key, conversation, state, goal = "g", onScreen = onScreen), kind, "")

    @Test fun screenGoesToTheConversationTheCardShows() {
        val running = run("a", "c1", TaskState.Running(1, ""), CapsuleKind.Running, onScreen = true)
        val done = run("b", "c2", TaskState.Succeeded("\u597d"), CapsuleKind.Done)
        assertEquals("c1", CapsuleCards.conversationOf(CapsuleCards.of(listOf(running), null)!!))
        assertEquals("c2", CapsuleCards.conversationOf(CapsuleCards.of(listOf(done), null)!!))
        // \u7a7a\u95f2\u5361\u7247:\u63a5\u7740\u6700\u8fd1\u7684\u5bf9\u8bdd;\u9009\u4e86\u65b0\u5bf9\u8bdd\u65f6\u7531\u8c03\u7528\u65b9\u65b0\u5f00
        assertEquals("c9", CapsuleCards.conversationOf(CardView.Chat("c9", title = "t")))
        assertNull(CapsuleCards.conversationOf(CardView.Chat("c9", fresh = true)))
        assertNull(CapsuleCards.conversationOf(CardView.Chat(null)))
        // \u597d\u51e0\u4ef6\u4e8b\u65f6\u5361\u7247\u53ea\u8bf4\u6392\u5728\u6700\u524d\u7684\u90a3\u4ef6,\u5c4f\u5e55\u53d1\u7ed9\u5b83\u6240\u5728\u7684\u5bf9\u8bdd
        val several = CapsuleCards.of(listOf(running, done))!!
        assertEquals(CardInputKind.Steer, CapsuleCards.input(several)?.kind)
        assertEquals("c1", CapsuleCards.conversationOf(several))
    }

    @Test fun inputKindDecidesHowTheScreenIsSent() {
        val running = run("a", "c1", TaskState.Running(1, ""), CapsuleKind.Running, onScreen = true)
        assertEquals(CardInputKind.Steer, CapsuleCards.input(CapsuleCards.of(listOf(running), null)!!)!!.kind)
        val asking = run("b", "c2", TaskState.WaitingInput("\u8bb0\u4e00\u7b14\u5417?", listOf("\u8bb0\u4e00\u7b14", "\u4e0d\u7528")), CapsuleKind.NeedAnswer)
        assertEquals(CardInputKind.Answer, CapsuleCards.input(CapsuleCards.of(listOf(asking), null)!!)!!.kind)
        assertEquals(CardInputKind.Start, CapsuleCards.input(CardView.Chat(null))!!.kind)
    }

    @Test fun plainTitles() {
        assertEquals("\u7b2c\u4e09\u6761\u6709\u6ca1\u6709\u5751?", ScreenCopy.plain("[[screen:s1]]\n\u7b2c\u4e09\u6761\u6709\u6ca1\u6709\u5751?"))
        assertEquals(ScreenCopy.TAG, ScreenCopy.plain("[[screen:s1]]"))
        assertEquals("\u666e\u901a\u7684\u4e00\u53e5\u8bdd", ScreenCopy.plain("\u666e\u901a\u7684\u4e00\u53e5\u8bdd"))
    }
}
