package com.orbit.assistant.core.screen.uistate

import com.orbit.assistant.core.prompt.Feedback
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class UnseenFieldTest {
    private fun line(text: String, top: Int, left: Int = 100) = VisibleTextLine(text, listOf(left, top, left + 400, top + 40))

    private val chat = listOf(line("\u5f20\u4e09", 50), line("\u660e\u5929\u89c1", 200))

    @Test fun typedTextNewlyOnScreenMatches() {
        val after = chat + line("\u597d\u7684, \u6211 7 \u70b9\u5230", 850)
        assertEquals(Verification.MATCH, UnseenField.verify("\u597d\u7684,\u62117\u70b9\u5230", chat, after, changed = true))
        // \u6807\u70b9\u3001\u7a7a\u683c\u8ba4\u5f97\u4e0d\u4e00\u6837\u4e5f\u7b97
        assertEquals(Verification.MATCH, UnseenField.verify("\u597d\u7684\uff0c\u6211 7 \u70b9\u5230\u3002", chat, after, changed = false))
    }

    @Test fun textAlreadyOnScreenMustAppearOnceMore() {
        // \u6253\u5b57\u524d\u804a\u5929\u8bb0\u5f55\u91cc\u5c31\u6709\u300c\u660e\u5929\u89c1\u300d:\u53ea\u51fa\u73b0\u90a3\u4e00\u6b21\u4e0d\u7b97\u6253\u8fdb\u53bb\u4e86
        assertEquals(Verification.UNKNOWN, UnseenField.verify("\u660e\u5929\u89c1", chat, chat + line("\u5176\u4ed6", 850), changed = true))
        assertEquals(Verification.MATCH, UnseenField.verify("\u660e\u5929\u89c1", chat, chat + line("\u660e\u5929\u89c1", 850), changed = true))
    }

    @Test fun longTextIsCheckedByItsEnds() {
        val typed = "\u4eca\u5929\u4e0b\u5348\u4e09\u70b9\u5728\u516c\u53f8\u697c\u4e0b\u7684\u5496\u5561\u5e97\u89c1\u9762\u53ef\u4ee5\u5417"
        // OCR \u628a\u4e2d\u95f4\u8ba4\u9519\u4e86\u4e00\u4e2a\u5b57,\u8fd8\u62c6\u6210\u4e86\u4e24\u884c
        val after = chat + line("\u4eca\u5929\u4e0b\u5348\u4e09\u70b9\u5728\u516c\u53f8\u697c\u4e0b", 800) + line("\u7684\u5496\u975e\u5e97\u89c1\u9762\u53ef\u4ee5\u5417", 850)
        assertEquals(Verification.MATCH, UnseenField.verify(typed, chat, after, changed = true))
        assertEquals(Verification.UNKNOWN, UnseenField.verify(typed, chat, chat + line("\u4eca\u5929\u4e0b\u5348\u4e09\u70b9", 800), changed = true))
    }

    @Test fun nothingChangedIsMismatchOnlyWhenBothReadsAgree() {
        assertEquals(Verification.MISMATCH, UnseenField.verify("\u4f60\u597d", chat, chat, changed = false))
        // \u8bfb\u4e0d\u5230\u5b57\u65f6\u4e0d\u731c
        assertEquals(Verification.UNKNOWN, UnseenField.verify("\u4f60\u597d", null, chat, changed = false))
        assertEquals(Verification.UNKNOWN, UnseenField.verify("\u4f60\u597d", chat, null, changed = false))
        assertEquals(Verification.UNKNOWN, UnseenField.verify("\u4f60\u597d", chat, chat, changed = true))
        // \u5168\u662f\u8868\u60c5\u3001\u6807\u70b9:\u6ca1\u6709\u80fd\u6bd4\u7684\u5b57
        assertEquals(Verification.UNKNOWN, UnseenField.verify("👍!!", chat, chat + line("👍", 850), changed = true))
    }

    @Test fun keyboardLinesAreIgnored() {
        val ime = listOf(0, 600, 999, 999)
        val keyboard = line("\u4f60\u597d", 700)
        assertEquals(chat, UnseenField.outside(chat + keyboard, ime))
        assertEquals(chat + keyboard, UnseenField.outside(chat + keyboard, null))
        // \u5019\u9009\u8bcd\u6761\u91cc\u7684\u5b57\u4e0d\u80fd\u5f53\u6210\u6846\u91cc\u7684\u5b57
        assertEquals(Verification.UNKNOWN, UnseenField.verify("\u4f60\u597d", chat, UnseenField.outside(chat + keyboard, ime), changed = true))
    }

    @Test fun pastedWithoutKeyboardIsReportedLikeWithIt() {
        val after = chat + line("\u597d\u7684", 850)
        for (keyboardUp in listOf(false, true)) {
            val r = UnseenField.typed("\u597d\u7684", chat, after, changed = true, keyboardUp = keyboardUp) as ActionResult.Ok
            assertEquals(Verification.MATCH, r.verification)
            assertEquals(Feedback["type.unseen_pasted"], r.hint)
        }
        // \u53d8\u4e86\u4f46\u627e\u4e0d\u5230\u8fd9\u6bb5\u5b57:\u4e0d\u731c,\u7167\u6837\u4ea4\u51fa
        val unknown = UnseenField.typed("\u597d\u7684", chat, chat + line("\u522b\u7684", 850), changed = true, keyboardUp = false) as ActionResult.Ok
        assertEquals(Verification.UNKNOWN, unknown.verification)
    }

    @Test fun nothingChangedWithoutKeyboardAsksToTapTheBoxFirst() {
        val r = UnseenField.typed("\u597d\u7684", chat, chat, changed = false, keyboardUp = false) as ActionResult.Failed
        assertEquals("no_focus", r.reason)
        assertEquals(Feedback["type.unseen_not_focused"], r.hint)
        // \u5f39\u7740\u8f93\u5165\u6cd5\u65f6\u7126\u70b9\u786e\u5b9e\u5728\u6846\u4e0a:\u7167\u65e7\u62a5\u6ca1\u6253\u8fdb\u53bb,\u7531\u8f93\u5165\u5de5\u5177\u8bf4
        val up = UnseenField.typed("\u597d\u7684", chat, chat, changed = false, keyboardUp = true) as ActionResult.Ok
        assertEquals(Verification.MISMATCH, up.verification)
    }

    @Test fun clearingWithoutKeyboardThatChangedNothingAsksToTapFirst() {
        val failed = UnseenField.cleared(ActionResult.Ok(changed = false), keyboardUp = false) as ActionResult.Failed
        assertEquals("no_focus", failed.reason)
        assertEquals(Feedback["clear.unseen_not_focused"], failed.hint)
        for ((changed, keyboardUp) in listOf(true to false, false to true, true to true)) {
            val r = UnseenField.cleared(ActionResult.Ok(changed = changed), keyboardUp) as ActionResult.Ok
            assertEquals(Feedback["clear.unseen_cleared"], r.hint)
        }
        val error = ActionResult.Failed("action_failed")
        assertTrue(UnseenField.cleared(error, keyboardUp = false) === error)
    }

    @Test fun atAPointNothingChangedMeansThePointDidNotTakeTheText() {
        for (keyboardUp in listOf(false, true)) {
            val r = UnseenField.typed("\u597d\u7684", chat, chat, changed = false, keyboardUp = keyboardUp, atPoint = true) as ActionResult.Failed
            assertEquals(UnseenField.POINT_NOT_TYPED, r.reason)
            assertEquals(Feedback["type.point_not_typed"], r.hint)
        }
        val ok = UnseenField.typed("\u597d\u7684", chat, chat + line("\u597d\u7684", 850), changed = true, keyboardUp = false, atPoint = true) as ActionResult.Ok
        assertEquals(Verification.MATCH, ok.verification)
        val cleared = UnseenField.cleared(ActionResult.Ok(changed = false), keyboardUp = true, atPoint = true) as ActionResult.Failed
        assertEquals(UnseenField.POINT_NOT_TYPED, cleared.reason)
        assertEquals(UnseenField.POINT_NOT_TYPED, (UnseenField.tapSwitched("com.example.web") as ActionResult.Failed).reason)
    }
}
